package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.item.StoolSeats;
import java.util.concurrent.ConcurrentHashMap;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.world.WorldUnloadEvent;

/** Loaded sofas publish immutable views. No Folia worker reads another region's blocks or controllers. */
public final class SofaNeighborhood implements Listener {
    private static volatile SofaNeighborhood current;
    private final StoolSeats seats;
    private final long activation;
    private final ConcurrentHashMap<Spot, Entry> loaded = new ConcurrentHashMap<>();
    private final SofaRefreshQueue<Owner, Entry> queue = new SofaRefreshQueue<>(32, this::schedule, this::refresh);

    private record Owner(CEWorld level, int x, int z) { }
    private record Spot(CEWorld level, BlockPos pos) { }

    // A new identity on every load, even when CE reactivates the very same block entity.
    static final class Entry {
        final Spot spot;
        final Owner owner;
        volatile SofaRules.Neighbor view;

        Entry(CEWorld level, BlockPos pos, SofaRules.Neighbor view) {
            this.spot = new Spot(level, pos.immutable());
            this.owner = new Owner(level, pos.x() >> 4, pos.z() >> 4);
            this.view = view;
        }
    }

    private SofaNeighborhood(StoolSeats seats) {
        this.seats = seats;
        activation = seats.plugin().activation();
    }

    static synchronized SofaNeighborhood attach(StoolSeats seats) {
        if (!seats.active()) return null;
        if (current == null || current.seats != seats || !current.active()) {
            if (current != null) current.close();
            var service = new SofaNeighborhood(seats);
            Bukkit.getPluginManager().registerEvents(service, seats.plugin());
            current = service;
        }
        return current;
    }

    private boolean active() {
        return current == this && seats.active() && seats.plugin().activation() == activation;
    }

    Entry register(CEWorld level, BlockPos pos, SofaRules.Neighbor view) {
        Entry entry = new Entry(level, pos, view);
        Entry old = loaded.put(entry.spot, entry);
        if (old != null) queue.discard(old.owner, old);
        return entry;
    }

    void unregister(Entry entry) {
        if (!loaded.remove(entry.spot, entry)) return;
        queue.discard(entry.owner, entry);
        // CE detaches the chunk before deactivating its entities. Unloaded is not air.
        if (ready(entry.spot.level, entry.spot.pos)) notifyNeighbors(entry.spot);
    }

    void publish(Entry entry, SofaRules.Neighbor view) {
        if (!view.equals(entry.view) && loaded.get(entry.spot) == entry) {
            entry.view = view;
            notifyNeighbors(entry.spot);
        }
    }

    void request(Entry entry) {
        if (active() && loaded.get(entry.spot) == entry && entry.spot.level.getChunkAtIfLoaded(entry.spot.pos) != null) {
            queue.request(entry.owner, entry);
        }
    }

    void placed(Entry entry) {
        request(entry);
        notifyNeighbors(entry.spot);
    }

    public static void shapeChanged(StoolSeats seats, World world, BlockPos pos, Direction side) {
        SofaNeighborhood service = current;
        if (service == null || service.seats != seats || !service.active() || world == null) return;
        Entry entry = service.loaded.get(new Spot(BukkitAdaptor.adapt(world).storageWorld(), pos));
        if (entry != null) service.changed(entry, side);
    }

    private void notifyNeighbors(Spot spot) {
        for (Direction dir : SofaRules.HORIZONTAL) {
            Entry neighbor = loaded.get(new Spot(spot.level, spot.pos.relative(dir)));
            if (neighbor != null) changed(neighbor, dir.opposite());
        }
    }

    private void changed(Entry entry, Direction side) {
        var view = entry.view;
        if (SofaRules.update(view.facing(), view.connection(), side)) request(entry);
    }

    private static boolean ready(CEWorld level, BlockPos pos) {
        // CEWorld uses a concurrent loaded-chunk index and CEChunk publishes activation via volatile.
        var chunk = level.getChunkAtIfLoaded(pos);
        return chunk != null && chunk.isActivated();
    }

    private SofaRules.Neighbor view(CEWorld level, BlockPos pos) {
        Entry entry = loaded.get(new Spot(level, pos));
        return entry == null ? null : entry.view;
    }

    public static String initialConnection(StoolSeats seats, CEWorld level, BlockPos pos, Direction facing) {
        var service = current;
        if (service == null || service.seats != seats || level == null || !service.active()) return null;
        return service.connection(level, pos, facing);
    }

    private void schedule(Owner owner, Runnable task) {
        World world = (World) owner.level.world().platformWorld();
        try {
            Bukkit.getRegionScheduler().run(seats.plugin(), world, owner.x, owner.z, ignored -> task.run());
        } catch (RuntimeException stopped) {
            if (active()) throw stopped;
            queue.clear();
        }
    }

    private void refresh(Entry entry) {
        if (!active() || CraftEngine.instance().isReloading() || loaded.get(entry.spot) != entry) return;
        CEWorld level = entry.spot.level;
        BlockPos pos = entry.spot.pos;
        World world = (World) level.world().platformWorld();
        if (!Bukkit.isOwnedByCurrentRegion(world, entry.owner.x, entry.owner.z)
                || !world.isChunkLoaded(entry.owner.x, entry.owner.z) || !ready(level, pos)
                || BukkitAdaptor.adapt(world).storageWorld() != level) return;
        var entity = level.getBlockEntityAtIfLoaded(pos, false);
        if (entity == null || !entity.isValid() || entity.blockState != level.getBlockStateAtIfLoaded(pos)) return;
        var sofa = entity.controller.get(SofaController.class, 0);
        if (sofa == null || !sofa.matches(entry)) return;
        String next = connection(level, pos, sofa.facing());
        if (active() && !CraftEngine.instance().isReloading() && loaded.get(entry.spot) == entry) {
            sofa.applyConnection(next); // null preserves the saved connection but permits a model reload
        }
    }

    private String connection(CEWorld level, BlockPos pos, Direction facing) {
        return SofaRules.connectionAt(pos, facing, target -> ready(level, target), target -> view(level, target));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reload(CraftEngineReloadEvent event) {
        queue.clear();
        loaded.values().forEach(this::request);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unload(WorldUnloadEvent event) {
        loaded.forEach((spot, entry) -> {
            if (spot.level.world().platformWorld() == event.getWorld() && loaded.remove(spot, entry)) {
                queue.discard(entry.owner, entry);
            }
        });
    }

    @EventHandler
    public void disable(PluginDisableEvent event) {
        if (event.getPlugin() == seats.plugin()) close();
    }

    private void close() {
        synchronized (SofaNeighborhood.class) {
            if (current == this) current = null;
        }
        queue.clear();
        loaded.clear();
        HandlerList.unregisterAll(this);
    }
}
