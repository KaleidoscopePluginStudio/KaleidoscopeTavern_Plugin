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

/** Rack owners publish occupancy only; each player samples lock-free ChunkIndexedRegistry snapshots. */
public final class CircularRackParticles implements AutoCloseable {
    private record Entry(BlockPos pos, Object owner) { }

    private final KaleidoscopeTavernPlugin plugin;
    private final ChunkIndexedRegistry<Entry> registry = new ChunkIndexedRegistry<>();
    private final AutoCloseable tickHandle;
    private final AutoCloseable unloadHandle;
    private volatile boolean closed;

    public CircularRackParticles(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
        this.unloadHandle = this.registry.registerWorldUnloadCleanup(plugin);
        this.tickHandle = ClientTickService.register(plugin, () -> !this.closed && !this.registry.isEmpty()
                && plugin.features().enabled("rack-particles"), this::tickPlayer);
    }

    public void update(UUID worldId, BlockPos pos, Object owner, boolean occupied) {
        if (this.closed) return;
        long posKey = BlockPos.asLong(pos.x(), pos.y(), pos.z());
        World world = Bukkit.getWorld(worldId);
        synchronized (this.registry) {
            if (this.closed) return;
            if (occupied) {
                if (world == null) return;
                Entry existing = this.registry.get(world, posKey);
                if (existing != null && existing.owner == owner) return;
                this.registry.put(world, posKey, pos.x() >> 4, pos.z() >> 4, new Entry(pos, owner));
            } else {
                if (world == null) {
                    this.registry.removeWorld(worldId);
                    return;
                }
                Entry existing = this.registry.get(world, posKey);
                if (existing != null && existing.owner == owner) {
                    this.registry.remove(worldId, posKey);
                }
            }
        }
    }

    private void tickPlayer(Player player) {
        if (!plugin.features().enabled("rack-particles")) return;
        if (this.closed || this.registry.isEmpty(player.getWorld()) || !this.plugin.isEnabled()
                || !Bukkit.isOwnedByCurrentRegion(player)) return;
        int x = (int) Math.floor(player.getX());
        int y = (int) Math.floor(player.getY());
        int z = (int) Math.floor(player.getZ());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        this.registry.forEachInChunkRange(player, 2, entry -> {
            BlockPos pos = entry.pos;
            int count = DisplayTickSampling.sample(pos.x() - x, pos.y() - y, pos.z() - z, .125, random);
            for (int i = 0; i < count && !this.closed; i++) {
                double px = pos.x() + (random.nextBoolean() ? .125 + random.nextDouble() * .25 : .875 - random.nextDouble() * .25);
                double py = pos.y() + random.nextDouble();
                double pz = pos.z() + (random.nextBoolean() ? .125 + random.nextDouble() * .25 : .875 - random.nextDouble() * .25);
                player.spawnParticle(Particle.END_ROD, px, py, pz, 0, .01, .01, .01, 1);
            }
        });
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
