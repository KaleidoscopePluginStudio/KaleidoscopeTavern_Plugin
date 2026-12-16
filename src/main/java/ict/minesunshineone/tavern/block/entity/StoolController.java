package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.api.StoolVariantExtension;
import ict.minesunshineone.tavern.block.entity.render.StoolBody;
import ict.minesunshineone.tavern.item.StoolSeats;
import java.util.function.Consumer;
import net.momirealms.craftengine.bukkit.entity.seat.BukkitSeat;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.entity.seat.SeatOwner;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;

/** Stools only sample their current passenger. */
public class StoolController extends BlockEntityController implements SeatOwner {
    protected final StoolSeats seats;
    protected final SeatConfig config;
    private final StoolVariantExtension extension;
    private BukkitSeat<StoolController> seat;
    private org.bukkit.entity.Entity nativeSeat;
    private final StoolBody body;
    private boolean loaded;
    private boolean removed;
    private boolean busy;
    private boolean occupied;
    private volatile boolean dirty = true;
    private long version = Long.MIN_VALUE;

    public StoolController(BlockEntity entity, StoolSeats seats, SeatConfig config, Key model) {
        this(entity, seats, config, model, null);
    }

    public StoolController(BlockEntity entity, StoolSeats seats, SeatConfig config, Key model, StoolVariantExtension extension) {
        this(entity, seats, config, model, extension, null, null);
    }

    public StoolController(BlockEntity entity, StoolSeats seats, SeatConfig config, Key model,
                           StoolVariantExtension extension, Key idleModel, Key baseModel) {
        super(entity);
        this.seats = seats;
        this.config = config;
        this.extension = extension;
        this.seat = new BukkitSeat<>(this, config);
        this.body = model == null ? null : new StoolBody(seats.plugin(), entity.pos, model, idleModel, baseModel);
    }

    private boolean valid() {
        return this.loaded && !this.removed && this.seats.active() && !CraftEngine.instance().isReloading()
                && this.blockEntity.world != null && this.blockEntity.isValid()
                && Bukkit.isOwnedByCurrentRegion((org.bukkit.World) this.blockEntity.world.world().platformWorld(),
                this.blockEntity.pos.x() >> 4, this.blockEntity.pos.z() >> 4);
    }

    protected org.bukkit.entity.Entity mountCustomSeat(org.bukkit.entity.Player actor, ImmutableBlockState state, int defaultYaw) {
        if (this.extension != null) {
            return this.extension.mountCustomSeat(this.blockEntity, state, actor, this.config, defaultYaw);
        }
        return null;
    }

    protected WorldPosition resolveSeatPosition(ImmutableBlockState state, int defaultYaw) {
        if (this.extension != null) {
            WorldPosition custom = this.extension.customSeatPosition(this.blockEntity, state, this.config, defaultYaw);
            if (custom != null) {
                return custom;
            }
        }
        return new WorldPosition(this.blockEntity.world.world(),
                this.blockEntity.pos.x() + 0.5, this.blockEntity.pos.y(), this.blockEntity.pos.z() + 0.5, 0, defaultYaw);
    }

    protected Direction resolveFacing(ImmutableBlockState state) {
        Property<Direction> property = state.getProperty("facing");
        return property == null ? Direction.NORTH : state.get(property);
    }

    public boolean sit(Player player) {
        boolean enabled = this.seats.plugin().features().enabled("furniture-seating");
        if (this.extension != null) enabled = this.extension.seatingEnabled(enabled);
        if (!enabled) return false;
        org.bukkit.entity.Player actor = (org.bukkit.entity.Player) player.platformPlayer();
        if (this.busy || !valid() || !Bukkit.isOwnedByCurrentRegion(actor)
                || actor.getWorld() != this.blockEntity.world.world().platformWorld()) {
            return false;
        }
        if (this.nativeSeat != null) {
            if (Bukkit.isOwnedByCurrentRegion(this.nativeSeat) && this.nativeSeat.isValid() && !this.nativeSeat.getPassengers().isEmpty()) {
                return false;
            }
            destroyNativeSeat();
        }
        org.bukkit.entity.Entity existing = this.seat.getSeatEntity();
        if (existing != null) {
            if (!Bukkit.isOwnedByCurrentRegion(existing)) {
                BukkitSeat<StoolController> old = this.seat;
                this.seat = new BukkitSeat<>(this, this.config);
                this.seats.destroy(old);
            } else if (this.seat.isOccupied()) {
                return false;
            }
        }
        ImmutableBlockState state = this.blockEntity.blockState;
        Direction facing = resolveFacing(state);
        int yaw = switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
        this.busy = true;
        try {
            boolean nativeWet = this instanceof SofaController
                    && state.get(state.<Boolean>getProperty("waterlogged"))
                    && this.config.position().x == 0 && this.config.position().z == 0
                    && Float.compare(this.config.position().y, -0.05f) == 0
                    && !this.config.limitPlayerRotation()
                    && Float.isNaN(this.config.forcePlayerRotation());
            org.bukkit.entity.Entity entity;
            boolean usedNative;
            org.bukkit.entity.Entity customMounted = mountCustomSeat(actor, state, yaw);
            if (customMounted != null) {
                this.nativeSeat = customMounted;
                entity = customMounted;
                usedNative = true;
            } else if (nativeWet) {
                this.nativeSeat = WetSofaSeat.mount(actor,
                        this.blockEntity.pos.x() + 0.5, this.blockEntity.pos.y(), this.blockEntity.pos.z() + 0.5,
                        org.bukkit.Location.normalizeYaw(yaw + this.config.yRot()), this.config.position().y);
                entity = this.nativeSeat;
                usedNative = true;
            } else {
                boolean mounted = this.seat.spawnSeat(player, resolveSeatPosition(state, yaw));
                if (!mounted) {
                    return false;
                }
                entity = this.seat.getSeatEntity();
                usedNative = false;
            }
            if (!valid() || this.blockEntity.blockState != state || entity == null
                    || !Bukkit.isOwnedByCurrentRegion(entity) || !Bukkit.isOwnedByCurrentRegion(actor)
                    || !entity.isValid() || actor.getVehicle() != entity
                    || !this.seats.track(entity, this.blockEntity.pos, () -> this.dirty = true)) {
                if (usedNative) {
                    destroyNativeSeat();
                } else {
                    this.seats.destroy(this.seat);
                }
                return false;
            }
            this.occupied = true;
            this.dirty = true;
        } finally {
            this.busy = false;
        }
        updateBody();
        return true;
    }

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return this.body == null ? null : createTickerHelper((BlockEntityTicker<StoolController>) (level, pos, block, value) -> value.updateBody());
    }

    private void updateBody() {
        if (this.body == null || (!this.dirty && !this.occupied && this.version == this.seats.version()) || !valid() || this.busy) {
            return;
        }
        this.dirty = false;
        this.version = this.seats.version();
        Direction facing = resolveFacing(this.blockEntity.blockState);
        float baseYaw = StoolBodyRules.facingYaw(facing);
        float yaw = baseYaw;
        if (this.occupied) {
            org.bukkit.entity.Entity entity = this.seat.getSeatEntity();
            if (entity != null && Bukkit.isOwnedByCurrentRegion(entity) && entity.isValid()) {
                var passengers = entity.getPassengers();
                if (!passengers.isEmpty()
                        && passengers.getFirst() instanceof org.bukkit.entity.LivingEntity actor
                        && Bukkit.isOwnedByCurrentRegion(actor)) {
                    float current = actor.getBodyYaw();
                    if (Float.isFinite(current)) {
                        yaw = current;
                    }
                } else {
                    this.occupied = false;
                }
            } else {
                this.occupied = false;
                BukkitSeat<StoolController> old = this.seat;
                this.seat = new BukkitSeat<>(this, this.config);
                this.seats.destroy(old);
            }
        }
        this.body.update(baseYaw, yaw, this.occupied, this.version);
    }

    @Override
    public boolean hasElement() {
        return this.body != null;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        if (this.body != null) {
            consumer.accept(this.body.display);
        }
    }

    @Override
    public void preBlockStateChange(ImmutableBlockState state) {
        this.dirty = true;
    }

    @Override
    public void saveSeatEntityData(CompoundTag data) {
        data.putString("type", "kaleidoscope_tavern:stool");
    }

    @Override
    public void onLoad() {
        this.loaded = true;
        this.dirty = true;
        if (this.body != null) {
            this.body.display.activate();
            updateBody();
        }
    }

    private void destroyNativeSeat() {
        org.bukkit.entity.Entity entity = this.nativeSeat;
        this.nativeSeat = null;
        if (entity != null) {
            this.seats.destroy(entity);
        }
    }

    @Override
    public void onUnload() {
        this.loaded = false;
        this.occupied = false;
        destroyNativeSeat();
        this.seats.destroy(this.seat);
        if (this.body != null) {
            this.body.display.deactivate();
        }
    }

    @Override
    public void onRemove() {
        this.removed = true;
        onUnload();
    }
}
