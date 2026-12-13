package ict.minesunshineone.tavern.item;

import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.event.*;
import org.bukkit.event.world.EntitiesUnloadEvent;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Track only spawned seats, so disable can remove them on their owning region. */
public final class StoolSeats implements Listener,AutoCloseable {
    private final KaleidoscopeTavernPlugin plugin;
    private static final class Tracked {
        final Entity entity;
        final Runnable retired;
        volatile ScheduledTask watch;
        Tracked(Entity entity, Runnable retired) { this.entity = entity; this.retired = retired; }
    }
    private final Map<UUID,Tracked> active=new ConcurrentHashMap<>();
    private final List<Consumer<Entity>> removalHooks=new CopyOnWriteArrayList<>();
    private volatile boolean closed;
    public StoolSeats(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public AutoCloseable registerRemovalHook(Consumer<Entity> hook) {
        Objects.requireNonNull(hook, "hook");
        this.removalHooks.add(hook);
        return () -> this.removalHooks.remove(hook);
    }

    public void unregisterRemovalHook(Consumer<Entity> hook) {
        this.removalHooks.remove(hook);
    }
    public boolean active(){return !closed&&plugin.isEnabled();}
    public KaleidoscopeTavernPlugin plugin(){return plugin;}
    public long version(){return plugin.contentGeneration();}
    public boolean track(Entity entity,Runnable retired) {
        if(!active())return false;
        UUID id = entity.getUniqueId();
        Tracked tracked = new Tracked(entity, retired);
        Tracked previous = active.put(id, tracked);
        if (previous != null) finish(previous);
        // Only watch actual seats. Retirement may run inside entity removal: no world access there.
        ScheduledTask watch = SafeScheduler.runEntityAtFixedRate(plugin, entity, task -> {
            if (active.get(id) != tracked) task.cancel();
            else if (!entity.isValid()) retire(id, tracked);
            else if (entity.getPassengers().isEmpty()) destroy(entity);
        }, () -> retire(id, tracked), 20, 20);
        tracked.watch = watch;
        if (watch == null || !active() || active.get(id) != tracked) {
            if (!retire(id, tracked) && watch != null) watch.cancel();
            return false;
        }
        return true;
    }
    private void finish(Tracked tracked) {
        if (tracked.watch != null) tracked.watch.cancel();
        tracked.retired.run();
    }
    private boolean retire(UUID id, Tracked tracked) {
        if (!active.remove(id, tracked)) return false;
        finish(tracked);
        return true;
    }
    private void forget(Entity entity) {
        UUID id = entity.getUniqueId();
        Tracked tracked = active.get(id);
        if (tracked != null && tracked.entity == entity) retire(id, tracked);
    }
    public void destroy(BukkitSeat<?> seat) {
        var entity=seat.getSeatEntity();if(entity==null)return;
        destroy(entity);
    }
    public void destroy(Entity entity) {
        forget(entity);
        remove(entity);
    }
    private void remove(Entity entity) {
        if(Bukkit.isOwnedByCurrentRegion(entity)){if(entity.isValid()||!entity.getPassengers().isEmpty())removeOwned(entity);return;}
        // CE remains enabled while its dependent addon is being disabled.
        var owner=Bukkit.getPluginManager().getPlugin("CraftEngine");
        SafeScheduler.runEntity(owner, entity, () -> { if (entity.isValid()) removeOwned(entity); });
    }
    private void removeOwned(Entity entity) {
        ict.minesunshineone.tavern.block.entity.WetSofaSeat.beforeRemove(entity);
        for(Consumer<Entity> hook:this.removalHooks)hook.accept(entity);
        entity.remove();
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void unloaded(EntitiesUnloadEvent event) {
        // Seat entities are non-persistent. Their controller also calls destroy on unload.
        if (!active.isEmpty()) for (Entity entity : event.getEntities()) forget(entity);
    }
    @Override public void close() {
        closed = true;
        HandlerList.unregisterAll(this);
        active.forEach((id, tracked) -> {
            if (retire(id, tracked)) remove(tracked.entity);
        });
    }
}
