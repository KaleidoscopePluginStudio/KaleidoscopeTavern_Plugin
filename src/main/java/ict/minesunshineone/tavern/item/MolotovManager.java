package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.recipe.ItemPolicy;
import ict.minesunshineone.tavern.TavernIds;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Native throwable physics plus an owned display passenger, without vanilla snowball hit damage. */
public final class MolotovManager implements Listener, AutoCloseable {
    private static final NamespacedKey MARKER = key("molotov_projectile"), ALLOWED = key("molotov_hit_allowed"), DONE = key("molotov_detonated");
    private static final NamespacedKey PLAYER = key("molotov_player"), BODY = key("molotov_body"), ORIGINAL = key("molotov_original");
    private static final NamespacedKey CONSUMED = key("molotov_consumed");
    public record Launch(boolean launched, boolean consume) { }
    private static final class Flight {
        final Snowball projectile;
        volatile ItemDisplay body;
        volatile ScheduledTask task;
        volatile boolean hitPending, retired;
        Flight(Snowball projectile) { this.projectile = projectile; }
    }
    private final KaleidoscopeTavernPlugin plugin;
    private final MolotovFire fire;
    private NativeMolotovHitBridge nativeHit;
    private final Map<UUID, Flight> flights = new ConcurrentHashMap<>();
    private final Object lifecycle = new Object();
    private volatile boolean closed;
    public MolotovManager(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; fire = new MolotovFire(plugin); }
    private static NamespacedKey key(String path) { return new NamespacedKey("kaleidoscope_tavern", path); }
    public static boolean marked(Entity entity) { return entity instanceof Snowball && entity.getPersistentDataContainer().has(MARKER, PersistentDataType.BYTE); }
    private static UUID player(Snowball projectile) {
        String value = projectile.getPersistentDataContainer().get(PLAYER, PersistentDataType.STRING);
        return value == null ? null : UUID.fromString(value);
    }
    public void start() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        nativeHit = new NativeMolotovHitBridge(this::nativeHit);
        for (World world : Bukkit.getWorlds()) for (Chunk chunk : world.getLoadedChunks()) {
            int x = chunk.getX(), z = chunk.getZ();
            SafeScheduler.runRegion(plugin, world, x, z, () -> {
                if (closed || !world.isChunkLoaded(x, z)) return;
                Chunk loaded = world.getChunkAt(x, z, false);
                if (!loaded.isEntitiesLoaded()) return;
                for (Entity entity : loaded.getEntities()) if (entity instanceof Snowball || entity instanceof ItemDisplay) restore(entity);
            });
        }
    }
    public Launch launch(LivingEntity player, ItemStack original) {
        return launch(player, original, () -> true);
    }
    public Launch launch(LivingEntity player, ItemStack original, java.util.function.BooleanSupplier unchanged) {
        if (closed || !ItemPolicy.special(TavernIds.MOLOTOV)) return new Launch(false, false);
        if (!Items.id(original).equals(TavernIds.MOLOTOV)) throw new IllegalArgumentException("A molotov launch requires its original item");
        if (!Bukkit.isOwnedByCurrentRegion(player)) throw new IllegalStateException("Launch molotovs on the shooter's entity scheduler");
        Location location = player.getEyeLocation().subtract(0, .1, 0);
        Snowball projectile = create(location, original, player instanceof Player ? player.getUniqueId() : null, player);
        if (projectile == null) return new Launch(false, false);
        if (!unchanged.getAsBoolean()) { discard(projectile); return new Launch(false, false); }
        boolean consume = true;
        if (player instanceof Player human) {
            var event = new PlayerLaunchProjectileEvent(human, original.asOne(), projectile);
            if (!event.callEvent()) { discard(projectile); return new Launch(false, false); }
            consume = event.shouldConsume();
        }
        if (!Bukkit.isOwnedByCurrentRegion(projectile) || !projectile.isValid() || closed || !ItemPolicy.special(TavernIds.MOLOTOV) || !unchanged.getAsBoolean() || ensureBody(projectile) == null || !unchanged.getAsBoolean()) { discard(projectile); return new Launch(false, false); }
        boolean debited = consume && (!(player instanceof Player human) || human.getGameMode() != GameMode.CREATIVE);
        if (debited) projectile.getPersistentDataContainer().set(CONSUMED, PersistentDataType.BYTE, (byte) 1);
        track(projectile);
        return new Launch(true, consume);
    }
    public void stationary(Location location, ProjectileSource actor) {
        if (closed || !ItemPolicy.special(TavernIds.MOLOTOV)) return;
        ItemStack original = Items.create(TavernIds.MOLOTOV, 1);
        Snowball projectile = original == null ? null : create(location, original, actor instanceof Player player ? player.getUniqueId() : null, null);
        if (projectile == null) return;
        if (closed || ensureBody(projectile) == null) { discard(projectile); return; }
        track(projectile);
    }
    public boolean launchFromBlock(Location location,ItemStack original,org.bukkit.util.Vector velocity,java.util.function.BooleanSupplier unchanged) {
        if(closed||!ItemPolicy.special(TavernIds.MOLOTOV)||!Bukkit.isOwnedByCurrentRegion(location)||!unchanged.getAsBoolean()||!Items.id(original).equals(TavernIds.MOLOTOV))return false;
        Snowball projectile=create(location,original,null,null,velocity);
        if(projectile==null)return false;
        if(closed||!ItemPolicy.special(TavernIds.MOLOTOV)||!unchanged.getAsBoolean()||ensureBody(projectile) == null||!unchanged.getAsBoolean()){discard(projectile);return false;}
        projectile.getPersistentDataContainer().set(CONSUMED, PersistentDataType.BYTE, (byte) 1);
        track(projectile);return true;
    }
    private Snowball create(Location location, ItemStack original, UUID owner, LivingEntity shooter) {
        return create(location,original,owner,shooter,null);
    }
    private Snowball create(Location location,ItemStack original,UUID owner,LivingEntity shooter,org.bukkit.util.Vector velocity) {
        ItemStack blank = Items.create("show:kaleidoscope_tavern/molotov_carrier", 1);
        ItemStack model = Items.create("show:kaleidoscope_tavern/drink/molotov/1", 1);
        if (blank == null || model == null) { plugin.getLogger().warning("Molotov CE render helpers are unavailable; reload the updated content pack."); return null; }
        byte[] stored = original.asOne().serializeAsBytes();
        if (stored.length > 2_097_152) throw new IllegalArgumentException("Molotov item data is too large");
        Snowball projectile = location.getWorld().spawn(location, Snowball.class, snowball -> {
            var data = snowball.getPersistentDataContainer(); data.set(MARKER, PersistentDataType.BYTE, (byte) 1);
            data.set(ORIGINAL, PersistentDataType.BYTE_ARRAY, stored);
            if (owner != null) data.set(PLAYER, PersistentDataType.STRING, owner.toString());
            snowball.setItem(blank); snowball.setSilent(true); snowball.setPersistent(true);
            if (shooter != null) { snowball.setShooter(shooter); NativeMolotov.shoot(snowball, shooter); }
            else if(velocity!=null)snowball.setVelocity(velocity);
        });
        return projectile.isValid() ? projectile : null;
    }
    private ItemDisplay ensureBody(Snowball projectile) {
        if (closed || !Bukkit.isOwnedByCurrentRegion(projectile) || !projectile.isValid()) return null;
        for (Entity passenger : projectile.getPassengers()) if (passenger instanceof ItemDisplay body && Bukkit.isOwnedByCurrentRegion(body) && belongs(body, projectile)) {
            bindBody(projectile, body);
            return body;
        }
        ItemStack model = Items.create("show:kaleidoscope_tavern/drink/molotov/1", 1);
        if (model == null) return null;
        Location location = projectile.getLocation(); location.setYaw(0); location.setPitch(0);
        ItemDisplay body = location.getWorld().spawn(location, ItemDisplay.class, display -> {
            display.getPersistentDataContainer().set(BODY, PersistentDataType.STRING, projectile.getUniqueId().toString());
            display.setItemStack(model); display.setPersistent(true); display.setGravity(false); display.setInvulnerable(true);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            display.setInterpolationDuration(1); display.setInterpolationDelay(0); display.setTeleportDuration(1);
            display.setViewRange(1); display.setDisplayWidth(1); display.setDisplayHeight(1);
            pose(projectile, display);
        });
        if (closed || !Bukkit.isOwnedByCurrentRegion(body) || !body.isValid()
                || !Bukkit.isOwnedByCurrentRegion(projectile) || !projectile.isValid() || !projectile.addPassenger(body)) {
            cleanOrphan(body);
            return null;
        }
        bindBody(projectile, body);
        return body;
    }
    private void bindBody(Snowball projectile, ItemDisplay body) {
        Flight flight = flights.get(projectile.getUniqueId());
        if (flight == null || flight.projectile != projectile || flight.body == body) return;
        ItemDisplay old = flight.body;
        flight.body = body;
        if (old != null) cleanOrphan(old);
    }
    // A saved passenger can already belong to a reloaded carrier. Never remove it by UUID alone.
    private void cleanOrphan(ItemDisplay body) {
        // Run under the dependency so a disable between retirement and the next tick cannot strand a display.
        SafeScheduler.runEntity(Bukkit.getPluginManager().getPlugin("CraftEngine"), body, () -> {
            if (!body.isValid() || !body.getPersistentDataContainer().has(BODY)) return;
            if (body.getVehicle() instanceof Snowball carrier) {
                if (!Bukkit.isOwnedByCurrentRegion(carrier)) return;
                if (carrier.isValid() && marked(carrier) && !carrier.getPersistentDataContainer().has(DONE)
                        && belongs(body, carrier)) return;
            }
            body.remove();
        });
    }
    private static void pose(Snowball projectile, ItemDisplay body) {
        float angle = (projectile.getTicksLived() % 180) * (float) Math.PI / 180;
        var rotation = new Quaternionf().rotateY(angle * 20).rotateX(angle * 14);
        body.setRotation(0, 0);
        // Source block rendering raises the rotation center by half of its 0.5 scale.
        body.setTransformation(new Transformation(new Vector3f(0,.25f,0), rotation, new Vector3f(.5f), new Quaternionf()));
        body.setInterpolationDelay(0);
    }
    private static boolean belongs(ItemDisplay body, Snowball projectile) { return projectile.getUniqueId().toString().equals(body.getPersistentDataContainer().get(BODY, PersistentDataType.STRING)); }
    private void syncNativeHitActive() {
        NativeMolotovHitBridge bridge = this.nativeHit;
        if (bridge != null) bridge.setActive(!this.closed && !this.flights.isEmpty());
    }
    private void track(Snowball projectile) {
        synchronized (lifecycle) {
            if (closed || !Bukkit.isOwnedByCurrentRegion(projectile) || !projectile.isValid()) return;
            UUID id = projectile.getUniqueId();
            Flight old = flights.get(id);
            if (old != null && old.projectile == projectile) return;
            if (old != null) retire(id, old);
            Flight flight = new Flight(projectile);
            flight.task = SafeScheduler.runEntityAtFixedRate(plugin, projectile, task -> {
                if (closed || flights.get(id) != flight) { task.cancel(); return; }
                if (!projectile.isValid()) { retire(id, flight); return; }
                ItemDisplay body = flight.body;
                if (body == null || !body.isValid() || body.getVehicle() != projectile) {
                    body = ensureBody(projectile);
                }
                if (body != null && Bukkit.isOwnedByCurrentRegion(body)) pose(projectile, body);
            }, () -> {
                flight.retired = true;
                if (!flight.hitPending) retire(id, flight);
            }, 1, 1);
            if (flight.task != null) flights.put(id, flight);
            syncNativeHitActive();
        }
    }
    private void retire(UUID id, Flight flight) {
        synchronized (lifecycle) {
            if (!flights.remove(id, flight)) return;
            syncNativeHitActive();
        }
        flight.task.cancel();
        if (flight.body != null) cleanOrphan(flight.body);
    }
    private void restore(Entity entity) {
        if (closed || !(entity instanceof Snowball || entity instanceof ItemDisplay)) return;
        if (!Bukkit.isOwnedByCurrentRegion(entity)) { SafeScheduler.runEntity(plugin, entity, () -> restore(entity)); return; }
        if (marked(entity)) track((Snowball) entity);
        else if (entity instanceof ItemDisplay body && body.getPersistentDataContainer().has(BODY)) {
            SafeScheduler.runEntityDelayed(plugin, body, () -> {
                if (closed || !body.isValid()) return;
                Entity vehicle = body.getVehicle();
                if (vehicle != null && !Bukkit.isOwnedByCurrentRegion(vehicle)) return;
                if (vehicle instanceof Snowball snowball && snowball.isValid() && marked(snowball) && belongs(body, snowball)) {
                    track(snowball);
                    bindBody(snowball, body);
                } else body.remove();
            }, 2);
        }
    }
    @EventHandler(priority = EventPriority.MONITOR) public void added(EntityAddToWorldEvent event) { restore(event.getEntity()); }
    @EventHandler(priority = EventPriority.MONITOR) public void loaded(EntitiesLoadEvent event) { for (Entity entity : event.getEntities()) restore(entity); }
    @EventHandler(priority = EventPriority.MONITOR)
    public void collision(ProjectileHitEvent event) {
        if (!marked(event.getEntity())) return;
        UUID id = event.getEntity().getUniqueId();
        Flight flight = flights.get(id);
        if (flight != null && flight.projectile == event.getEntity() && !flight.hitPending) {
            // Removal can precede native onHit exit. Arm the fallback here, not in the
            // critical retirement callback, so the last hook survives until onHit returns.
            flight.hitPending = true;
            if (!SafeScheduler.runRegion(plugin, event.getEntity().getLocation(), () -> {
                flight.hitPending = false;
                if (flight.retired) retire(id, flight);
            })) flight.hitPending = false;
        }
        event.getEntity().getPersistentDataContainer().set(ALLOWED, PersistentDataType.BYTE, (byte) (event.isCancelled() ? 0 : 1));
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void unloaded(EntitiesUnloadEvent event) {
        if (flights.isEmpty()) return;
        for (Entity entity : event.getEntities()) {
            if (!(entity instanceof Snowball)) continue;
            UUID id = entity.getUniqueId();
            Flight flight = flights.get(id);
            if (flight != null && flight.projectile == entity) retire(id, flight);
        }
    }
    /** Called after native onHit finishes, so projectile block behaviors and cancellation already ran. */
    public void nativeHit(Projectile raw) {
        if (closed || !(raw instanceof Snowball projectile) || !marked(projectile)) return;
        var data = projectile.getPersistentDataContainer();
        boolean allowed = data.getOrDefault(ALLOWED, PersistentDataType.BYTE, (byte) 0) == 1 && !data.has(DONE);
        data.set(DONE, PersistentDataType.BYTE, (byte) 1);
        UUID id = projectile.getUniqueId();
        Flight flight = flights.get(id);
        if (flight != null && flight.projectile == projectile) retire(id, flight);
        if (allowed && ItemPolicy.special(TavernIds.MOLOTOV)) fire.ignite(projectile, player(projectile), NativeMolotov.facing(projectile), projectile.getLocation());
    }
    private void discard(Snowball projectile) {
        if (!Bukkit.isOwnedByCurrentRegion(projectile)) {
            SafeScheduler.runEntity(plugin, projectile, () -> discard(projectile));
            return;
        }
        for (Entity passenger : projectile.getPassengers()) if (passenger instanceof ItemDisplay body && Bukkit.isOwnedByCurrentRegion(body) && belongs(body, projectile)) passenger.remove();
        if (projectile.isValid()) projectile.remove();
    }
    @Override public void close() {
        List<Flight> closing;
        synchronized (lifecycle) {
            if (closed) return;
            closed = true; closing = List.copyOf(flights.values()); flights.clear();
            syncNativeHitActive();
        }
        HandlerList.unregisterAll(this);
        fire.close();
        var schedulerOwner = Bukkit.getPluginManager().getPlugin("CraftEngine");
        for (Flight flight : closing) {
            if (flight.task != null) flight.task.cancel();
            SafeScheduler.runEntity(schedulerOwner, flight.projectile, () -> {
                if (!flight.projectile.isValid()) return;
                var pdc = flight.projectile.getPersistentDataContainer();
                boolean refund = pdc.getOrDefault(CONSUMED, PersistentDataType.BYTE, (byte) 0) == 1;
                byte[] stored = refund ? pdc.get(ORIGINAL, PersistentDataType.BYTE_ARRAY) : null;
                Location location = flight.projectile.getLocation();
                discard(flight.projectile);
                if (!refund || !net.kaleidoscope.lib.compat.GameRuleCompat.blockDrops(location.getWorld())) return;
                ItemStack returned = null;
                try { if (stored != null && stored.length > 0 && stored.length <= 2_097_152) returned = ItemStack.deserializeBytes(stored).asOne(); }
                catch (RuntimeException error) { plugin.getLogger().warning("Invalid saved molotov stack during disable; returning the default item."); }
                if (returned == null || !Items.id(returned).equals(TavernIds.MOLOTOV)) returned = Items.create(TavernIds.MOLOTOV, 1);
                if (returned != null) location.getWorld().dropItem(location, returned);
            });
            ItemDisplay body = flight.body;
            if (body != null) SafeScheduler.runEntity(schedulerOwner, body, () -> {
                if (body.isValid() && belongs(body, flight.projectile)) body.remove();
            });
        }
        if (nativeHit != null) nativeHit.close();
    }
}
