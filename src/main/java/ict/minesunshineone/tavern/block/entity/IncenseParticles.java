package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.block.DisplayTickSampling;
import net.kaleidoscope.lib.scheduler.ClientTickService;
import net.kaleidoscope.lib.util.ChunkIndexedRegistry;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Reuses rack display-tick sampling with lock-free ChunkIndexedRegistry snapshots. */
public final class IncenseParticles implements AutoCloseable {
    private record Entry(BlockPos pos, Object owner, Particle particle, Object data, double offset, double range) { }

    private final KaleidoscopeTavernPlugin plugin;
    private final ChunkIndexedRegistry<Entry> registry = new ChunkIndexedRegistry<>();
    private final AutoCloseable tickHandle;
    private final AutoCloseable unloadHandle;
    private volatile boolean closed;

    public IncenseParticles(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
        this.unloadHandle = this.registry.registerWorldUnloadCleanup(plugin);
        this.tickHandle = ClientTickService.register(plugin, () -> !this.closed && !this.registry.isEmpty()
                && plugin.features().enabled("incense-particles"), this::tickPlayer);
    }

    public boolean active() { return !this.closed && this.plugin.isEnabled(); }

    public void remove(UUID world, BlockPos pos, Object owner) { update(world, pos, owner, false, null, null, 0, 0); }

    public void update(UUID worldId, BlockPos pos, Object owner, boolean open, Particle particle, Object data, double offset, double range) {
        if (this.closed) return;
        long posKey = BlockPos.asLong(pos.x(), pos.y(), pos.z());
        World world = Bukkit.getWorld(worldId);
        synchronized (this.registry) {
            if (this.closed) return;
            if (open) {
                if (world == null) return;
                this.registry.put(world, posKey, pos.x() >> 4, pos.z() >> 4,
                        new Entry(pos, owner, particle, data, offset, range));
            } else {
                if (world == null) {
                    this.registry.removeWorld(worldId);
                    return;
                }
                Entry previous = this.registry.get(world, posKey);
                if (previous != null && previous.owner == owner) {
                    this.registry.remove(worldId, posKey);
                }
            }
        }
    }

    private void tickPlayer(Player player) {
        if (!plugin.features().enabled("incense-particles")) return;
        if (!active() || this.registry.isEmpty(player.getWorld()) || !Bukkit.isOwnedByCurrentRegion(player)) return;
        int x = (int) Math.floor(player.getX());
        int y = (int) Math.floor(player.getY());
        int z = (int) Math.floor(player.getZ());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        this.registry.forEachInChunkRange(player, 2, entry -> {
            BlockPos pos = entry.pos;
            int dx = pos.x() - x, dy = pos.y() - y, dz = pos.z() - z;
            if (dx * dx + dy * dy + dz * dz <= 24 * 24 && random.nextInt(3) == 0) {
                double bx = pos.x() + 0.5 + (random.nextDouble() - 0.5) * 0.24;
                double by = pos.y() + 0.45 + random.nextDouble() * 0.15;
                double bz = pos.z() + 0.5 + (random.nextDouble() - 0.5) * 0.24;
                player.spawnParticle(Particle.SMOKE, bx, by, bz, 0, 0, 0.03, 0, 1.0);
                if (entry.particle != null) {
                    spawn(player, entry.particle, entry.data,
                            pos.x() + 0.5 + (random.nextDouble() - 0.5) * 1.2,
                            pos.y() + 0.55 + random.nextDouble() * 0.8,
                            pos.z() + 0.5 + (random.nextDouble() - 0.5) * 1.2);
                }
            }
            if (entry.particle == null) {
                return;
            }
            int sampled = DisplayTickSampling.sample(dx, dy, dz, random);
            for (int index = 0; index < sampled && !this.closed; index++) {
                for (int particle = 0; particle < 5; particle++) {
                    spawn(player, entry.particle, entry.data,
                            pos.x() + .5 + (random.nextDouble() - .5) * 32,
                            pos.y() + .5 + entry.offset + random.nextDouble() * entry.range,
                            pos.z() + .5 + (random.nextDouble() - .5) * 32);
                }
            }
        });
    }

    private static void spawn(Player player, Particle particle, Object data, double x, double y, double z) {
        if (data != null) {
            player.spawnParticle(particle, x, y, z, 1, 0, 0, 0, 0, data);
        } else {
            player.spawnParticle(particle, x, y, z, 1, 0, 0, 0, 0);
        }
    }

    @Override
    public void close() {
        this.closed = true;
        this.registry.clear();
        try {
            this.unloadHandle.close();
        } catch (Exception ignored) { }
        try {
            this.tickHandle.close();
        } catch (Exception ignored) { }
    }
}
