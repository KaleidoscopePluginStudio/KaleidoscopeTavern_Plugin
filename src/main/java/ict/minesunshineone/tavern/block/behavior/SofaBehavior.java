package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.SofaController;
import ict.minesunshineone.tavern.block.entity.SofaNeighborhood;
import ict.minesunshineone.tavern.block.entity.SofaRules;
import ict.minesunshineone.tavern.item.StoolSeats;
import java.util.HashSet;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.Bukkit;

/** Both palette and entity-backed sofas participate in the same connection family. */
public final class SofaBehavior extends StoolBehavior {
    private final Key models;
    private final boolean stateManaged;

    public SofaBehavior(BlockDefinition definition, StoolSeats seats, ConfigSection config) {
        super(definition, seats, config);
        String prefix = config.getString("models", "");
        models = prefix.isEmpty() ? null : Key.of(prefix);
        var state = definition.defaultState();
        stateManaged = state.getProperty("facing") != null && state.getProperty("connection") != null;
        if (stateManaged && !new HashSet<>(state.<String>getProperty("connection").possibleValues()).equals(SofaRules.CONNECTIONS)) {
            throw new IllegalArgumentException("Connected sofa requires its six source connection states");
        }
    }

    /** Kept for the registration API. Pending work now belongs to one seat service, not each colour. */
    public ConnectedDecorationBehavior connectionUpdates() { return null; }

    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return new SofaController(entity, seats, seat, models);
    }

    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        return useWithoutItem(context, state);
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var next = super.updateStateForPlacement(context, state);
        if (next == null || !stateManaged) return next;
        var facing = next.get(next.<Direction>getProperty("facing"));
        String connection = SofaNeighborhood.initialConnection(seats, context.getLevel().storageWorld(),
                context.getClickedPos(), facing);
        return connection == null ? next : next.with(next.<String>getProperty("connection"), connection);
    }

    // StoolBehavior handles water and legacy facing. CE calls this hook after both placement
    // events pass. A rejected preview must never leave a direction for another block/load.
    @Override public void placeMultiState(Object block, Object[] args) {
        super.placeMultiState(block, args);
        if (stateManaged || !seats.active() || !LevelProxy.CLASS.isInstance(args[0])) return;
        var world = LevelProxy.INSTANCE.getWorld(args[0]);
        var pos = LocationUtils.fromBlockPos(args[1]);
        int x = pos.x() >> 4, z = pos.z() >> 4;
        if (world == null || !Bukkit.isOwnedByCurrentRegion(world, x, z) || !world.isChunkLoaded(x, z)) return;
        var level = BukkitAdaptor.adapt(world).storageWorld();
        var chunk = level == null ? null : level.getChunkAtIfLoaded(pos);
        var state = BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);
        if (chunk == null || !chunk.isActivated() || state == null || state.owner().value() != blockDefinition
                || level.getBlockStateAtIfLoaded(pos) != state) return;
        Direction looking = Direction.NORTH; // CE's default for a context without a player
        if (args[3] != null) {
            var placer = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
            if (!Bukkit.isOwnedByCurrentRegion(placer) || placer.getWorld() != world) return;
            looking = DirectionUtils.toDirection(placer.getFacing());
        }
        // Match CE's post-placement creation path; ordinary refreshes never create entities.
        var entity = level.getBlockEntityAtIfLoaded(pos, true);
        if (entity == null || !entity.isValid() || entity.blockState != state) return;
        var sofa = entity.controller.get(SofaController.class, 0);
        if (sofa != null) sofa.placed(looking.opposite());
    }

    @Override public Object updateShape(Object block, Object[] args) {
        Object wet = super.updateShape(block, args);
        Direction side = DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if (!side.axis().isVertical() && seats.active() && LevelProxy.CLASS.isInstance(args[updateShape$level])) {
            SofaNeighborhood.shapeChanged(seats, LevelProxy.INSTANCE.getWorld(args[updateShape$level]),
                    LocationUtils.fromBlockPos(args[updateShape$blockPos]), side);
        }
        return wet;
    }
}
