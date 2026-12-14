package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.api.StoolVariantExtension;
import ict.minesunshineone.tavern.block.entity.StoolController;
import ict.minesunshineone.tavern.item.StoolSeats;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;

/** CE supplies mounting, dismounting and waterlogging; the block owns its seat lifecycle. */
public class StoolBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    private static final List<StoolVariantExtension> VARIANTS = new CopyOnWriteArrayList<>();

    protected final StoolSeats seats;
    protected final SeatConfig seat;
    public final Key body;
    private final Key idleModel;
    private final Key baseModel;
    protected final StoolVariantExtension extension;
    private int controllerId;

    public static AutoCloseable registerVariant(StoolVariantExtension extension) {
        Objects.requireNonNull(extension, "extension");
        VARIANTS.add(extension);
        return () -> VARIANTS.remove(extension);
    }

    private static StoolVariantExtension resolveExtension(BlockDefinition definition) {
        for (StoolVariantExtension candidate : VARIANTS) {
            if (candidate.matches(definition)) {
                return candidate;
            }
        }
        return null;
    }

    private static Property<Boolean> resolveWaterlogged(BlockDefinition definition, StoolVariantExtension extension) {
        if (extension != null && extension.disableWaterlogging()) {
            return null;
        }
        Property<?> property = definition.defaultState().getProperty("waterlogged");
        if (property != null && property.valueClass() == Boolean.class) {
            @SuppressWarnings("unchecked")
            Property<Boolean> boolProp = (Property<Boolean>) property;
            return boolProp;
        }
        return null;
    }

    public StoolBehavior(BlockDefinition definition, StoolSeats seats, ConfigSection config) {
        this(definition, seats, config, resolveExtension(definition));
    }

    private StoolBehavior(BlockDefinition definition, StoolSeats seats, ConfigSection config, StoolVariantExtension extension) {
        this(definition, seats, config, resolveWaterlogged(definition, extension), extension);
    }

    protected StoolBehavior(BlockDefinition definition, StoolSeats seats, ConfigSection config, Property<Boolean> waterloggedProperty) {
        this(definition, seats, config, waterloggedProperty, null);
    }

    protected StoolBehavior(BlockDefinition definition, Property<Boolean> waterloggedProperty, StoolSeats seats, ConfigSection config) {
        this(definition, seats, config, waterloggedProperty, null);
    }

    private StoolBehavior(BlockDefinition definition, StoolSeats seats, ConfigSection config,
                          Property<Boolean> waterloggedProperty, StoolVariantExtension extension) {
        super(definition, waterloggedProperty);
        this.seats = seats;
        this.extension = extension;
        if (extension != null) {
            extension.validateDefinition(definition);
        }
        String model = config.getString("body", "");
        this.body = model.isEmpty() ? null : Key.of(model);
        this.idleModel = config.getIdentifier("idle_model");
        this.baseModel = config.getIdentifier("base_model");
        if ((idleModel == null) != (baseModel == null) || (idleModel != null && body == null)) {
            throw new IllegalArgumentException("A folding stool requires body, idle_model and base_model together");
        }
        this.seat = SeatConfig.fromConfig(config.getNonNullValue("seat", "map"));
        var position = this.seat.position();
        // Keep mounting inside the block's owning chunk, including boundary blocks.
        if (!Float.isFinite(position.x) || !Float.isFinite(position.y) || !Float.isFinite(position.z) || !Float.isFinite(this.seat.yRot())
                || Math.abs(position.x) >= 0.5 || Math.abs(position.z) >= 0.5 || position.y < -0.6 || position.y > 1.4
                || (!Float.isNaN(this.seat.forcePlayerRotation()) && !Float.isFinite(this.seat.forcePlayerRotation()))) {
            throw new IllegalArgumentException("Invalid stool seat position/rotation");
        }
    }

    protected final int controllerId() {
        return this.controllerId;
    }

    @Override
    public void initControllerId(int id) {
        this.controllerId = id;
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new StoolController(entity, this.seats, this.seat, this.body, this.extension, idleModel, baseModel);
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (this.body != null) {
            return useWithoutItem(context, state);
        }
        if (this.extension != null && this.extension.requireEmptyMainHandWhenStatic()) {
            return context.getHand() == InteractionHand.MAIN_HAND
                    && context.getItem().isEmpty()
                    && !context.isSecondaryUseActive()
                    ? useWithoutItem(context, state)
                    : InteractionResult.PASS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        Direction facing = context.getHorizontalDirection().opposite();
        if (this.extension != null) {
            ImmutableBlockState custom = this.extension.updateStateForPlacement(context, state, facing);
            if (custom != null) {
                return custom;
            }
        }
        ImmutableBlockState next = super.updateStateForPlacement(context, state);
        Property<Direction> facingProperty = next.getProperty("facing");
        return facingProperty == null ? next : next.with(facingProperty, facing);
    }

    @Override
    public Object updateShape(Object block, Object[] args) {
        if (this.extension != null) {
            Object custom = this.extension.updateShape(block, args);
            if (custom != null) {
                return custom;
            }
        }
        return super.updateShape(block, args);
    }

    @Override
    public boolean canPlaceLiquid(Object block, Object[] args) {
        if (this.extension != null && this.extension.disableWaterlogging()) {
            return false;
        }
        return super.canPlaceLiquid(block, args);
    }

    @Override
    public boolean placeLiquid(Object block, Object[] args) {
        if (this.extension != null && this.extension.disableWaterlogging()) {
            return false;
        }
        return super.placeLiquid(block, args);
    }

    @Override
    public Object pickupBlock(Object block, Object[] args) {
        if (this.extension != null) {
            Object custom = this.extension.pickupBlock(block, args);
            if (custom != null) {
                return custom;
            }
        }
        return super.pickupBlock(block, args);
    }

    @Override
    public InteractionResult useWithoutItem(UseOnContext context, ImmutableBlockState state) {
        if (!this.seats.active() || context.getPlayer() == null) {
            return InteractionResult.PASS;
        }
        if (this.body == null && this.extension != null && this.extension.requireEmptyMainHandWhenStatic()
                && (context.getHand() != InteractionHand.MAIN_HAND
                        || !context.getItem().isEmpty()
                        || context.isSecondaryUseActive()
                        || (context.getPlayer().platformPlayer() instanceof org.bukkit.entity.Player rider && rider.isInsideVehicle()))) {
            return InteractionResult.PASS;
        }
        org.bukkit.entity.Player player = (org.bukkit.entity.Player) context.getPlayer().platformPlayer();
        var pos = context.getClickedPos();
        var world = (org.bukkit.World) context.getLevel().platformWorld();
        if (!Bukkit.isOwnedByCurrentRegion(player)
                || !Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4)
                || player.getGameMode() == GameMode.SPECTATOR
                || !BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) {
            return InteractionResult.FAIL;
        }
        var storage = context.getLevel().storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos);
        var controller = entity == null ? null : entity.controller.get(StoolController.class, this.controllerId);
        return controller != null && controller.sit(context.getPlayer()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }
}
