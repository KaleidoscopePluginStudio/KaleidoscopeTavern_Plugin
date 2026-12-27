package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.block.SeatExit;

import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.bukkit.api.event.FurnitureInteractEvent;
import net.momirealms.craftengine.bukkit.entity.furniture.behavior.SeatFurnitureBehaviorTemplate;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeatManager;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.persistence.PersistentDataType;

/** Track only spawned seats, so disable can remove them on their owning region. */
public final class StoolSeats implements Listener,AutoCloseable {
    private final KaleidoscopeTavernPlugin plugin;
    private static final class Tracked {
        final Entity entity;
        final BlockPos origin;
        boolean leaving;
        final Runnable retired;
        volatile ScheduledTask watch;
        Tracked(Entity entity, BlockPos origin, Runnable retired) {
            this.entity = entity;
            this.origin = origin;
            this.retired = retired;
        }
    }
    private final Map<UUID,Tracked> active=new ConcurrentHashMap<>();
    private final Map<EntityDismountEvent, Byte> exiting = new ConcurrentHashMap<>();
    private final java.util.Set<ict.minesunshineone.tavern.block.entity.StoolController> bodies = ConcurrentHashMap.newKeySet();
    private final List<Consumer<Entity>> removalHooks=new CopyOnWriteArrayList<>();
    private volatile boolean closed;
    public StoolSeats(KaleidoscopeTavernPlugin plugin){this.plugin=plugin;}
    public void registerBody(ict.minesunshineone.tavern.block.entity.StoolController controller) {
        if (!closed) bodies.add(controller);
    }
    public void unregisterBody(ict.minesunshineone.tavern.block.entity.StoolController controller) {
        bodies.remove(controller);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void reload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event) {
        if (closed) return;
        for (var controller : bodies) controller.wakeBody();
    }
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
    public boolean track(Entity entity, Runnable retired) {
        return track(entity, null, retired);
    }

    public boolean track(Entity entity, BlockPos origin, Runnable retired) {
        if(!active())return false;
        UUID id = entity.getUniqueId();
        Tracked tracked = new Tracked(entity, origin, retired);
        Tracked previous = active.put(id, tracked);
        if (previous != null) finish(previous);
        // Only watch actual seats. Retirement may run inside entity removal: no world access there.
        ScheduledTask watch = SafeScheduler.runEntityAtFixedRate(plugin, entity, task -> {
            if (active.get(id) != tracked) task.cancel();
            else if (!entity.isValid()) retire(id, tracked);
            else if (!tracked.leaving && entity.getPassengers().isEmpty()) destroy(entity);
        }, () -> retire(id, tracked), 20, 20);
        tracked.watch = watch;
        if (watch == null || !active() || active.get(id) != tracked) {
            if (!retire(id, tracked) && watch != null) watch.cancel();
            return false;
        }
        return true;
    }
    // CE 26.12 folds legacy hitbox seats into a seat behavior. Leave secondary placement alone.
    @EventHandler(ignoreCancelled = true)
    public void legacySeat(FurnitureInteractEvent event) {
        if (plugin.features().enabled("furniture-seating")) return;
        var id = event.furniture().id();
        if (!plugin.namespace().equals(id.namespace())
                || !(id.value().endsWith("_bar_stool") || id.value().endsWith("_sofa"))) return;
        if (event.furniture().config().behaviors().stream().noneMatch(SeatFurnitureBehaviorTemplate.class::isInstance)) return;
        if (!Bukkit.isOwnedByCurrentRegion(event.player()) || !event.player().isSneaking()) event.setCancelled(true);
    }

    // CE 26.11 removes marked seats at NORMAL, before vanilla sends the empty passenger list.
    // Temporarily take over just this exit, not mounting, unrelated seats or custom seat carriers.
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beginExit(EntityDismountEvent event) {
        if (active.isEmpty() || !active() || !(event.getEntity() instanceof Player)) return;
        Entity seat = event.getDismounted();
        if (!(seat instanceof ItemDisplay || seat instanceof ArmorStand) || !Bukkit.isOwnedByCurrentRegion(seat)) return;
        Tracked tracked = active.get(seat.getUniqueId());
        if (tracked == null || tracked.origin == null || tracked.entity != seat || !seat.isValid()) return;
        var data = seat.getPersistentDataContainer();
        Byte marker = data.get(BukkitSeatManager.SEAT_KEY, PersistentDataType.BYTE);
        if (marker == null) return;
        exiting.put(event, marker);
        data.remove(BukkitSeatManager.SEAT_KEY);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void finishExit(EntityDismountEvent event) {
        Byte marker = exiting.remove(event);
        if (marker == null) return;
        Entity seat = event.getDismounted();
        if (!seat.isValid()) return;
        seat.getPersistentDataContainer().set(BukkitSeatManager.SEAT_KEY, PersistentDataType.BYTE, marker);
        if (event.isCancelled()) return;
        Player player = (Player) event.getEntity();
        Tracked tracked = active.get(seat.getUniqueId());
        if (tracked == null || tracked.entity != seat) return;
        // Let vanilla send its empty passenger list before retiring this carrier. The periodic
        // orphan check must not race the one-tick handoff, including on long rides.
        Location anchor = seat.getLocation();
        tracked.leaving = true;
        if (!SafeScheduler.runEntity(plugin, seat, () -> {
            tracked.leaving = false;
            if (active.get(seat.getUniqueId()) != tracked || !seat.getPassengers().isEmpty()) return;
            destroy(seat);
            if (!Bukkit.isOwnedByCurrentRegion(player) || !player.isOnline() || player.isDead()
                    || player.isInsideVehicle() || player.getWorld() != anchor.getWorld()) return;
            Location current = player.getLocation();
            if (current.getBlockX() != tracked.origin.x() || current.getBlockZ() != tracked.origin.z()
                    || Math.abs(current.getY() - anchor.getY()) > 2) return;
            SeatExit.dismount(player, tracked.origin, current, anchor, seat instanceof ArmorStand);
        })) tracked.leaving = false;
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
        exiting.clear();
        bodies.clear();
        active.forEach((id, tracked) -> {
            if (retire(id, tracked)) remove(tracked.entity);
        });
    }
}
