package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.BarrelController;
import ict.minesunshineone.tavern.block.entity.BarrelPartController;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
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
import org.bukkit.inventory.ItemStack;

/**
 * 3x3x3 multiblock barrel split into a root block ({@code kaleidoscope_tavern:barrel}, 8 states)
 * and 26 structural outer blocks ({@code kaleidoscope_tavern:barrel_part}, 26 states).
 */
public final class BarrelBehavior extends BukkitBlockBehavior implements EntityBlock {
    public static final Key BARREL_ID = Key.of("kaleidoscope_tavern:barrel");
    public static final Key BARREL_PART_ID = Key.of("kaleidoscope_tavern:barrel_part");
    private static final int ROOT_SLOT = 4;

    private record Structure(UUID world, BlockPos root) { }

    private static final Set<Structure> REMOVING = ConcurrentHashMap.newKeySet();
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
        return part < ROOT_SLOT ? part : part + 1;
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
            var storage = BukkitAdaptor.adapt(world).storageWorld();
            var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos, false);
            var controller = entity == null ? null : entity.controller.get(BarrelPartController.class, 0);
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
                            return y * 9 + row * 3 + col;
                        }
                    }
                }
            }
        }
        return ROOT_SLOT;
    }

    public static int partIndex(int layer, int index) {
        int slot = layer * 9 + index;
        return slot < ROOT_SLOT ? slot : slot - 1;
    }

    public static int layer(ImmutableBlockState state) {
        return slot(state) / 9;
    }

    public static int index(ImmutableBlockState state) {
        return slot(state) % 9;
    }

    public static int layer(World world, BlockPos pos, ImmutableBlockState state) {
        return slot(world, pos, state) / 9;
    }

    public static int index(World world, BlockPos pos, ImmutableBlockState state) {
        return slot(world, pos, state) % 9;
    }

    public static BlockPos originFromPart(BlockPos pos, int part) {
        int slot = slotFromPart(part);
        int idx = slot % 9;
        return pos.offset(1 - idx % 3, -(slot / 9), 1 - idx / 3);
    }

    public static BlockPos origin(BlockPos pos, ImmutableBlockState state) {
        if (root(state)) {
            return pos;
        }
        int idx = index(state);
        return pos.offset(1 - idx % 3, -layer(state), 1 - idx / 3);
    }

    public static BlockPos origin(World world, BlockPos pos, ImmutableBlockState state) {
        if (root(state)) {
            return pos;
        }
        int slot = slot(world, pos, state);
        int idx = slot % 9;
        return pos.offset(1 - idx % 3, -(slot / 9), 1 - idx / 3);
    }

    public static boolean owned(World world, BlockPos pos) {
        int cx = pos.x() >> 4;
        int cz = pos.z() >> 4;
        return world.isChunkLoaded(cx, cz) && Bukkit.isOwnedByCurrentRegion(world, cx, cz);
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
        for (int y = 0; y < 3; y++) {
            for (int z = -1; z <= 1; z++) {
                for (int x = -1; x <= 1; x++) {
                    if (x == 0 && y == 0 && z == 0) {
                        continue;
                    }
                    if (!accessor.getBlockState(pos.offset(x, y, z)).replaceable()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    @Override
    public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        World world = (World) context.getLevel().platformWorld();
        Player player = context.getPlayer() == null ? null : (Player) context.getPlayer().platformPlayer();
        BlockPos origin = context.getClickedPos();
        if (origin.y() + 2 >= world.getMaxHeight()) {
            return null;
        }
        if (CraftEngineBlocks.byId(BARREL_PART_ID) == null) {
            return null;
        }
        for (int y = 0; y < 3; y++) {
            for (int z = -1; z <= 1; z++) {
                for (int x = -1; x <= 1; x++) {
                    BlockPos pos = origin.offset(x, y, z);
                    if (!owned(world, pos) || !context.getLevel().getBlock(pos).canBeReplaced(context)) {
                        return null;
                    }
                    if (player != null && !BukkitCraftEngine.instance().antiGriefProvider()
                            .test(player, Flag.PLACE, new Location(world, pos.x(), pos.y(), pos.z()))) {
                        return null;
                    }
                }
            }
        }
        return state.with(state.<Direction>getProperty("facing"), context.getHorizontalDirection().opposite())
                .with(state.<Boolean>getProperty("open"), true);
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
        for (int y = 0; y < 3; y++) {
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 3; col++) {
                    if (y == 0 && row == 1 && col == 1) {
                        continue;
                    }
                    int partIdx = partIndex(y, row * 3 + col);
                    BlockPos targetPos = origin.offset(col - 1, y, row - 1);
                    ImmutableBlockState part = partProp != null ? partDefault.with(partProp, partIdx) : partDefault;
                    if (partProp == null) {
                        BarrelPartController.stagePart(world, targetPos, partIdx);
                    }
                    LevelWriterProxy.INSTANCE.setBlock(
                            args[0],
                            LocationUtils.toBlockPos(targetPos),
                            part.customBlockState().minecraftState(),
                            UpdateFlags.UPDATE_ALL);
                    if (partProp == null && world != null && owned(world, targetPos)) {
                        var storage = BukkitAdaptor.adapt(world).storageWorld();
                        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(targetPos, true);
                        var controller = entity == null ? null : entity.controller.get(BarrelPartController.class, 0);
                        if (controller != null) {
                            controller.setPart(partIdx);
                        }
                    }
                }
            }
        }
    }

    @Override
    public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!this.plugin.isEnabled() || context.getPlayer() == null || context.getHand() != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == GameMode.SPECTATOR) {
            return InteractionResult.FAIL;
        }
        World world = (World) context.getLevel().platformWorld();
        BlockPos clicked = context.getClickedPos();
        BlockPos pos = origin(world, clicked, state);
        if (!owned(world, pos) || !BukkitCraftEngine.instance().antiGriefProvider()
                .test(player, Flag.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) {
            return InteractionResult.FAIL;
        }
        BlockEntity entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        BarrelController controller = entity == null ? null : entity.controller.get(BarrelController.class, 0);
        if (controller == null) {
            return InteractionResult.PASS;
        }
        if (this.plugin.tryBarrelUse(player, controller, new Location(world, clicked.x(), clicked.y(), clicked.z()))) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        controller.interactPart(player, layer(world, clicked, state), index(world, clicked, state));
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @Override
    public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) {
        // The source skips the barrel's status interaction when sneaking with the tap block item.
        // Let CE attempt ordinary item placement (including its own placement/protection checks).
        return !"kaleidoscope_tavern:tap".equals(Items.id((ItemStack) context.getItem().platformItem()));
    }

    @Override
    public Object playerWillDestroy(Object block, Object[] args) {
        ImmutableBlockState state = BlockStateUtils.getNullableCustomBlockState(args[2]);
        if (isBarrel(state)) {
            Player player = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
            removeOthers(
                    LevelProxy.INSTANCE.getWorld(args[0]),
                    LocationUtils.fromBlockPos(args[1]),
                    state,
                    player.getGameMode() != GameMode.CREATIVE);
        }
        return args[2];
    }

    public void removeOthers(World world, BlockPos removed, ImmutableBlockState state, boolean drop) {
        removeOthersFromOrigin(world, removed, origin(world, removed, state), drop);
    }

    public void removeOthersFromOrigin(World world, BlockPos removed, BlockPos origin, boolean drop) {
        Structure key = new Structure(world.getUID(), origin);
        if (!REMOVING.add(key)) {
            return;
        }
        AtomicInteger pending = new AtomicInteger(27);
        for (int y = 0; y < 3; y++) {
            for (int z = -1; z <= 1; z++) {
                for (int x = -1; x <= 1; x++) {
                    BlockPos target = origin.offset(x, y, z);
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
                        Bukkit.getRegionScheduler().execute(this.plugin, world, target.x() >> 4, target.z() >> 4, remove);
                    }
                }
            }
        }
    }
}
