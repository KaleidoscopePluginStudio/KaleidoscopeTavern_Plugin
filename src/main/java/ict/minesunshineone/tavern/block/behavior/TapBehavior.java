package ict.minesunshineone.tavern.block.behavior;

import net.kaleidoscope.lib.block.BlockControllers;
import ict.minesunshineone.tavern.block.entity.TapController;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.SignalGetterProxy;
import org.bukkit.*;
import org.bukkit.entity.Player;

public final class TapBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    private final KaleidoscopeTavernPlugin plugin;
    @SuppressWarnings("unchecked")
    public TapBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin) { super(definition, (Property<Boolean>) definition.getProperty("waterlogged")); this.plugin = plugin; }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new TapController(entity, plugin); }
    private TapController controller(World world, BlockPos pos) {
        if (!plugin.isEnabled()) return null;
        return BlockControllers.interactive(world, pos, TapController.class);
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        var next = super.updateStateForPlacement(context, state);
        if (next == null) return null;
        Direction face = context.getClickedFace();
        Direction facing = face == Direction.UP || face == Direction.DOWN ? context.getHorizontalDirection().opposite() : face;
        if (context.getPlayer() != null && context.getLevel().platformWorld() instanceof World world) {
            Player player = (Player) context.getPlayer().platformPlayer();
            BlockPos attached = context.getClickedPos().relative(facing.opposite());
            if (!BlockControllers.owned(world, attached)
                    || !BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, new Location(world, attached.x(), attached.y(), attached.z()))) {
                return null;
            }
        }
        return next.with(next.<Direction>getProperty("facing"), facing);
    }
    @Override public void neighborChanged(Object block, Object[] args) {
        var pos = LocationUtils.fromBlockPos(args[2]); var world = LevelProxy.INSTANCE.getWorld(args[1]);
        var controller = controller(world, pos);
        if (controller == null) return;
        boolean powered = SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1], args[2])
                || SignalGetterProxy.INSTANCE.hasNeighborSignal(args[1], LocationUtils.toBlockPos(pos.above()));
        controller.powerChanged(powered);
    }
    @Override public void tick(Object block, Object[] args) {
        var pos = LocationUtils.fromBlockPos(args[2]);
        var world = LevelProxy.INSTANCE.getWorld(args[1]);
        var controller = controller(world, pos);
        if (controller != null) controller.scheduledExtraction();
    }
    // Vanilla wire connects to a signal-source block; the tap emits zero and remains only a receiver.
    @Override public boolean isSignalSource(Object block, Object[] args) { return true; }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.ADVENTURE) return InteractionResult.FAIL;
        var pos = context.getClickedPos(); var world = (World) context.getLevel().platformWorld();
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        var controller = controller(world, pos);
        if (controller == null) return InteractionResult.PASS;
        controller.interact(player); return InteractionResult.SUCCESS_AND_CANCEL;
    }
}
