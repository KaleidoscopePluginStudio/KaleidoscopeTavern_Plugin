package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.TavernIds;
import ict.minesunshineone.tavern.block.entity.BarrelController;
import ict.minesunshineone.tavern.block.entity.BarrelPartController;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.block.StructureEdits;
import net.kaleidoscope.lib.block.StructureNeighbors;
import net.kaleidoscope.lib.block.StructurePlacement;
import net.kaleidoscope.lib.block.StructureVolume;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.WorldAccessor;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/**
 * 3x3x3 multiblock barrel split into a root block ({@code kaleidoscope_tavern:barrel}, 8 states)
 * and 26 structural outer blocks ({@code kaleidoscope_tavern:barrel_part}, 26 states).
 */
public final class BarrelBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key BARREL_ID = Key.of("kaleidoscope_tavern:barrel");
    public static final Key BARREL_PART_ID = Key.of("kaleidoscope_tavern:barrel_part");
    private static final Key TAP_ID = Key.of(TavernIds.TAP);
    private static final StructureVolume VOLUME = new StructureVolume(3, 3, 3, 4);
    private static final int ROOT_SLOT = VOLUME.anchor();
    private static final StructureEdits PLACING = new StructureEdits();

    private record Structure(UUID world, BlockPos root) { }

    private static final Set<Structure> REMOVING = ConcurrentHashMap.newKeySet();
    public static void clearRemoving() { REMOVING.clear(); }
    private final KaleidoscopeTavernPlugin plugin;

    public BarrelBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin) {
        super(definition);
        this.plugin = plugin;
    }

    public static boolean isBarrel(ImmutableBlockState state) {
        return state != null && state.behavior().getFirst(BarrelBehavior.class) != null;
    }

    public static boolean root(ImmutableBlockState state) {
        return state != null && BARREL_ID.equals(state.owner().value().id());
    }

    private static int slotFromPart(int part) {
        return VOLUME.slotFromPart(part);
    }

    private static int slot(ImmutableBlockState state) {
        if (root(state)) {
            return ROOT_SLOT;
        }
        Property<Integer> partProperty = state.getProperty("part");
        if (partProperty == null) {
            return ROOT_SLOT;
        }
        return slotFromPart(state.get(partProperty, 0));
    }

    private static int slot(World world, BlockPos pos, ImmutableBlockState state) {
        if (root(state)) {
            return ROOT_SLOT;
        }
        Property<Integer> partProperty = state.getProperty("part");
        if (partProperty != null) {
            return slotFromPart(state.get(partProperty, 0));
        }
        if (world != null && owned(world, pos)) {
            var controller = BlockControllers.existing(world, pos, BarrelPartController.class);
            if (controller != null) {
                int part = controller.part();
                if (part >= 0) {
                    return slotFromPart(part);
                }
            }
            for (int dy = 0; dy >= -2; dy--) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        BlockPos candidate = pos.offset(dx, dy, dz);
                        if (!owned(world, candidate)) {
                            continue;
                        }
                        ImmutableBlockState candidateState = CraftEngineBlocks.getCustomBlockState(
                                world.getBlockAt(candidate.x(), candidate.y(), candidate.z()));
                        if (root(candidateState)) {
                            int y = -dy;
                            int col = 1 - dx;
                            int row = 1 - dz;
                            return VOLUME.slot(y, row * 3 + col);
                        }
                    }
                }
            }
        }
        return ROOT_SLOT;
    }

    public static int partIndex(int layer, int index) {
        return VOLUME.part(VOLUME.slot(layer, index));
    }

    public static int layer(ImmutableBlockState state) { return VOLUME.layer(slot(state)); }
    public static int index(ImmutableBlockState state) { return VOLUME.index(slot(state)); }
    public static int layer(World world, BlockPos pos, ImmutableBlockState state) { return VOLUME.layer(slot(world, pos, state)); }
    public static int index(World world, BlockPos pos, ImmutableBlockState state) { return VOLUME.index(slot(world, pos, state)); }

    public static BlockPos originFromPart(BlockPos pos, int part) {
        return VOLUME.origin(pos, slotFromPart(part));
    }

    public static BlockPos origin(BlockPos pos, ImmutableBlockState state) {
        return VOLUME.origin(pos, slot(state));
    }

    public static BlockPos origin(World world, BlockPos pos, ImmutableBlockState state) {
        return VOLUME.origin(pos, slot(world, pos, state));
    }

    /** The root is the bottom center; the outlet is one level up, centered on the front wall. */
    public static boolean isTapPort(BlockPos root, BlockPos part, Direction facing) {
        return facing.axis().isHorizontal() && root.above().relative(facing).equals(part);
    }

    public static boolean owned(World world, BlockPos pos) { return BlockControllers.owned(world, pos); }

    static List<Location> footprint(World world, BlockPos origin) {
        return VOLUME.slots().stream().map(slot -> BlockControllers.location(world, VOLUME.at(origin, slot))).toList();
    }

    /** Resolve both palette and entity-backed parts again after the external permission hook. */
    public static BarrelController controllerAt(World world, BlockPos clicked, ImmutableBlockState state, BlockPos expectedRoot) {
        if (!owned(world, clicked) || !owned(world, expectedRoot)
                || CraftEngineBlocks.getCustomBlockState(world.getBlockAt(clicked.x(), clicked.y(), clicked.z())) != state
                || !origin(world, clicked, state).equals(expectedRoot)
                || !root(CraftEngineBlocks.getCustomBlockState(world.getBlockAt(expectedRoot.x(), expectedRoot.y(), expectedRoot.z())))) {
            return null;
        }
        return BlockControllers.interactive(world, expectedRoot, BarrelController.class);
    }

    @Override
    public void initControllerId(int id) {
    }

    @Override
    public BlockEntityController createBlockEntityController(BlockEntity entity) {
        return root(entity.blockState)
                ? new BarrelController(entity, this.plugin)
                : new BarrelPartController(entity, this.plugin);
    }

    @Override
    public boolean hasMultiState(ImmutableBlockState state) {
        return root(state);
    }

    @Override
    public boolean canPlaceMultiState(WorldAccessor accessor, BlockPos pos, ImmutableBlockState state) {
        if (pos.y() + 2 >= accessor.worldHeight().getMaxBuildHeight()) {
            return false;
        }
        // Generation accessors are not live Bukkit worlds.
        World world = accessor instanceof net.momirealms.craftengine.core.world.World live
                && live.platformWorld() instanceof World bukkit ? bukkit : null;
        for (int slot : VOLUME.slots()) {
            if (slot == ROOT_SLOT) continue;
            var target = VOLUME.at(pos, slot);
            if (world != null && !owned(world, target)) return false;
            if (!accessor.getBlockState(target).replaceable()) return false;
        }
        return true;
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        World world = (World) context.getLevel().platformWorld();
        BlockPos origin = context.getClickedPos();
        if (origin.y() + 2 >= world.getMaxHeight() || CraftEngineBlocks.byId(BARREL_PART_ID) == null
                || !StructurePlacement.fits(context, footprint(world, origin))) return null;
        return StructureNeighbors.facing(state, context.getHorizontalDirection().opposite())
                .with(state.<Boolean>getProperty("open"), true);
    }

    static boolean readyForParts(World world, BlockPos origin) {
        for (int slot : VOLUME.slots()) {
            if (slot == ROOT_SLOT) continue;
            BlockPos target = VOLUME.at(origin, slot);
            if (!owned(world, target)) return false;
            Block block = world.getBlockAt(target.x(), target.y(), target.z());
            if (!block.isReplaceable() && !(block.getBlockData() instanceof org.bukkit.block.data.type.Snow snow
                    && snow.getLayers() == 1)) return false;
        }
        return true;
    }

    @Override
    public void placeMultiState(Object block, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        if (state == null || !hasMultiState(state)) {
            return;
        }
        BlockDefinition partDef = CraftEngineBlocks.byId(BARREL_PART_ID);
        if (partDef == null) {
            return;
        }
        ImmutableBlockState partDefault = partDef.defaultState();
        Property<Integer> partProp = partDefault.getProperty("part");
        BlockPos origin = LocationUtils.fromBlockPos(args[1]);
        World world = LevelProxy.INSTANCE.getWorld(args[0]);
        if (!owned(world, origin)) return;
        Location anchor = BlockControllers.location(world, origin);
        if (CraftEngineBlocks.getCustomBlockState(anchor.getBlock()) != state || !readyForParts(world, origin)) return;
        var cells = new ArrayList<StructurePlacement.Cell>(VOLUME.slots().size() - 1);
        for (int slot : VOLUME.slots()) {
            if (slot == ROOT_SLOT) continue;
            BlockPos target = VOLUME.at(origin, slot);
            var at = BlockControllers.location(world, target);
            var part = partProp == null ? partDefault : partDefault.with(partProp, VOLUME.part(slot));
            cells.add(new StructurePlacement.Cell(at, part));
        }
        // The CE hook runs after the root event. Do not let rollback of a part cascade into root loot.
        try (var ignored = PLACING.enter(anchor)) {
            StructurePlacement.parts(cells, part -> {
                var cell = cells.get(part);
                var target = BlockControllers.pos(cell.at());
                if (partProp == null) BarrelPartController.stagePart(world, target, part);
                try {
                    if (!LevelWriterProxy.INSTANCE.setBlock(args[0], LocationUtils.toBlockPos(target),
                            cell.state().customBlockState().minecraftState(), UpdateFlags.UPDATE_ALL)) return false;
                    if (partProp == null) {
                        var controller = BlockControllers.interactive(world, target, BarrelPartController.class);
                        if (controller != null) controller.setPart(part);
                    }
                    return owned(world, origin) && CraftEngineBlocks.getCustomBlockState(anchor.getBlock()) == state;
                } finally {
                    if (partProp == null) BarrelPartController.clearStagedPart();
                }
            });
        } catch (StructurePlacement.Rejected rejected) {
            this.plugin.getLogger().warning("Barrel part placement rolled back at " + origin);
        }
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!this.plugin.isEnabled() || context.getPlayer() == null) return InteractionResult.PASS;
        boolean tap = !context.getItem().isEmpty() && TAP_ID.equals(context.getItem().id());
        if (!tap && context.getHand() != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR) {
            return InteractionResult.FAIL;
        }
        World world = (World) context.getLevel().platformWorld();
        BlockPos clicked = context.getClickedPos();
        BlockPos pos = origin(world, clicked, state);
        if (!owned(world, clicked) || !owned(world, pos) || !BukkitCraftEngine.instance().antiGriefProvider()
                .test(player, Flag.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) {
            return InteractionResult.FAIL;
        }
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getWorld() != world) return InteractionResult.FAIL;
        BarrelController controller = controllerAt(world, clicked, state, pos);
        if (controller == null) return tap ? InteractionResult.FAIL : InteractionResult.PASS;
        if (tap) {
            // Only CE's block item may place and consume a tap. Never feed it into the barrel.
            Direction facing = StructureNeighbors.facing(controller.blockEntity().blockState);
            if (context.getClickedFace() != facing || !isTapPort(pos, clicked, facing)) return InteractionResult.FAIL;
            return owned(world, clicked.relative(facing)) ? InteractionResult.PASS : InteractionResult.FAIL;
        }
        var vessel = net.kaleidoscope.lib.fluid.PortableFluidItem.sneaking(context);
        if (vessel != null && controller.isOpen() && layer(world, clicked, state) == 2 && index(world, clicked, state) == 4) {
            return vessel.transferToPort(context, pos, controller);
        }
        if (this.plugin.tryBarrelUse(player, controller, new Location(world, clicked.x(), clicked.y(), clicked.z()))) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        controller.interactPart(player, layer(world, clicked, state), index(world, clicked, state));
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        // Sneaking must go through the same outlet and root permission checks.
        return true;
    }

    @Override
    public Object playerWillDestroy(Object block, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        if (isBarrel(state)) {
            Player player = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
            World world = LevelProxy.INSTANCE.getWorld(args[0]);
            BlockPos pos = LocationUtils.fromBlockPos(args[1]);
            BlockPos rootPos = origin(world, pos, state);
            BarrelController controller = owned(world, rootPos) ? BlockControllers.existing(world, rootPos, BarrelController.class) : null;
            boolean suppress = player.getGameMode() == GameMode.CREATIVE || (controller != null && controller.dropsSuppressed());
            if (controller != null && suppress) {
                controller.suppressDrops(true);
            }
            removeOthersFromOrigin(world, pos, rootPos, !suppress);
        }
        return args[2];
    }

    public void removeOthers(World world, BlockPos removed, ImmutableBlockState state, boolean drop) {
        removeOthersFromOrigin(world, removed, origin(world, removed, state), drop);
    }

    public void removeOthersFromOrigin(World world, BlockPos removed, BlockPos origin, boolean drop) {
        if (PLACING.contains(BlockControllers.location(world, origin))) return;
        Structure key = new Structure(world.getUID(), origin);
        if (!REMOVING.add(key)) {
            return;
        }
        AtomicInteger pending = new AtomicInteger(VOLUME.slots().size());
        for (int slot : VOLUME.slots()) {
            BlockPos target = VOLUME.at(origin, slot);
            Runnable remove = () -> {
                try {
                    if (target.equals(removed) || !owned(world, target)) {
                        return;
                    }
                    Block block = world.getBlockAt(target.x(), target.y(), target.z());
                    ImmutableBlockState current = CraftEngineBlocks.getCustomBlockState(block);
                    if (!isBarrel(current) || !origin(world, target, current).equals(origin)) {
                        return;
                    }
                    CraftEngineBlocks.remove(block, null, false, drop && root(current), false);
                } finally {
                    if (pending.decrementAndGet() == 0) {
                        REMOVING.remove(key);
                    }
                }
            };
            if (owned(world, target)) {
                remove.run();
            } else {
                try {
                    Bukkit.getRegionScheduler().execute(this.plugin, world, target.x() >> 4, target.z() >> 4, remove);
                } catch (RuntimeException rejected) {
                    if (pending.decrementAndGet() == 0) {
                        REMOVING.remove(key);
                    }
                }
            }
        }
    }
}
