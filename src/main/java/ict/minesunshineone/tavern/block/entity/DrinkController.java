package ict.minesunshineone.tavern.block.entity;

import net.kaleidoscope.lib.recipe.ItemPolicy;

import ict.minesunshineone.tavern.TavernIds;
import ict.minesunshineone.tavern.item.TavernDataComponents;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.compat.GameRuleCompat;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.util.NativeBlockUpdates;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.EmptyBlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class DrinkController extends WorkstationController {
    private final SleepingBlockEntityTicker<DrinkController> ticker =
            new SleepingBlockEntityTicker<>((level, pos, state, controller) -> controller.tick());

    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }

    private record Pending(UUID world, long pos) { }
    private record Placement(ImmutableBlockState state, Direction facing, Object token) { }
    public static final class HandToken { }
    private record Change(boolean committed, DrinkController receiver) { }
    private record MutationContext(
            CEWorld world,
            BlockPos pos,
            ImmutableBlockState original,
            ImmutableBlockState originalCustom,
            BlockData originalData,
            CompoundTag saved,
            BlockData removal,
            Object token) { }

    private static final ThreadLocal<Map<Pending, Placement>> PENDING = new ThreadLocal<>();
    private static final Placement CLAIMED = new Placement(null, null, null);
    private static final Change REFUSED = new Change(false, null);

    private final int maxCount;
    private final String itemId;
    private final String storedItem;
    private final boolean populateDefault;
    private final boolean bottled;
    private final ItemDisplaySlots display;
    private final DrinkFacing drinkFacing = new DrinkFacing();
    private boolean missingFacingReported;
    private boolean suppressDrops;
    private boolean dirty = true;
    private boolean countDirty;
    private boolean pendingDelivery;
    private Object pendingToken;

    public DrinkController(BlockEntity entity, AddonPlugin plugin, int maxCount, boolean bottled, String storedItem, boolean populateDefault) {
        super(entity, plugin, "drink");
        this.maxCount = maxCount;
        this.bottled = bottled;
        this.itemId = entity.blockState.owner().value().id().asString();
        this.storedItem = storedItem;
        this.populateDefault = populateDefault;
        this.display = ItemDisplaySlots.forContainer(plugin, entity.pos, 1);
    }

    public String itemId() { return itemId; }
    public boolean pendingDelivery() { return pendingDelivery; }

    public int modelCount() { return Math.max(1, Math.min(maxCount, inputs.size())); }

    public Direction facing() {
        return drinkFacing.resolve(blockEntity.blockState);
    }

    /** Keep the receiver's orientation and fluid across both compact and directional packs. */
    public ImmutableBlockState replacementState(ImmutableBlockState template) {
        if (!owned() || pendingDelivery) return null;
        return drinkFacing.replacement(blockEntity.blockState, template);
    }

    private Location location() {
        return new Location((World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z());
    }

    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(Consumer<BlockEntityElement> consumer) { consumer.accept(display); }
    // The persisted input stacks drive rendering and drops. Only old/custom packs mirror their
    // size into a block property; the bundled format does not issue a block update per bottle.
    private void invalidateDisplay(ImmutableBlockState state) {
        ticker.wakeUp();
        dirty = true;
        countDirty = state.getProperty("count") != null;
    }

    @Override protected void processChanged() { invalidateDisplay(blockEntity.blockState); }
    @Override public void preBlockStateChange(ImmutableBlockState state) { invalidateDisplay(state); }

    @Override
    public void onLoad() {
        var pending = PENDING.get();
        if (pending != null) {
            Pending key = new Pending(((World) blockEntity.world.world().platformWorld()).getUID(), blockEntity.pos.asLong());
            Placement placement = pending.get(key);
            if (placement != null && placement.state() == blockEntity.blockState) {
                // Only the first matching entity may claim this placement, even during nested events.
                pending.put(key, CLAIMED);
                pendingDelivery = true;
                suppressDrops = true;
                pendingToken = placement.token();
                if (placement.facing() != null) drinkFacing.set(placement.facing());
            }
        }
        display.activate();
        if (inputs.isEmpty() && !bottled && populateDefault && !pendingDelivery) {
            int count = blockEntity.blockState.get(blockEntity.blockState.<Integer>getProperty("count"), 1);
            ItemStack fallback = Items.create(storedItem, 1);
            if (fallback != null && itemId.equals(TavernIds.WATER_BOTTLE)) {
                fallback.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(PotionType.WATER));
            }
            if (fallback != null) {
                for (int index = 0; index < Math.min(maxCount, count); index++) {
                    inputs.add(fallback.asOne());
                }
            }
        }
        if (inputs.size() > maxCount || inputs.stream().anyMatch(item -> item.getAmount() != 1 || !Items.id(item).equals(storedItem))) {
            throw new IllegalArgumentException("Invalid drink group contents");
        }
        invalidateDisplay(blockEntity.blockState);
        syncLegacyCount();
        render();
    }

    @Override public void onUnload() { display.deactivate(); }
    @Override public void loadCustomDataFromItem(Item item) {
        if (pendingDelivery && !(pendingToken instanceof HandToken)) {
            throw new IllegalStateException("Cannot seed a reserved drink receiver");
        }
        seed((ItemStack) item.platformItem());
        if (pendingToken instanceof HandToken) allowDrops();
    }

    public boolean add(ItemStack item) {
        if (pendingDelivery || delivering() || !owned() || item.isEmpty() || inputs.size() >= maxCount || !Items.id(item).equals(storedItem)) {
            return false;
        }
        inputs.add(item.asOne());
        changed();
        syncLegacyCount();
        return true;
    }

    public void seed(ItemStack item) {
        if (delivering()) {
            throw new IllegalStateException("Drink group is delivering an item");
        }
        if (!Items.id(item).equals(storedItem)) {
            throw new IllegalArgumentException("Wrong stored item for " + itemId);
        }
        inputs.clear();
        inputs.add(item.asOne());
        changed();
        if (!pendingDelivery) {
            syncLegacyCount();
        }
    }

    private void syncLegacyCount() {
        if (!countDirty || pendingDelivery || delivering() || !owned()) {
            return;
        }
        var state = blockEntity.blockState;
        var count = state.<Integer>getProperty("count");
        if (count != null && !inputs.isEmpty()) {
            int size = inputs.size();
            var next = state.with(count, size);
            if (next != state) {
                blockEntity.world.world().setBlockState(blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z(), next, UpdateFlags.UPDATE_ALL);
                if (!blockEntity.isValid() || blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos) != next) {
                    return;
                }
                blockEntity.setBlockState(next);
            }
            countDirty = inputs.size() != size;
        } else {
            countDirty = false;
        }
    }

    private boolean owned() {
        return sourceOwned()
                && blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos) == blockEntity.blockState
                && blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos, false) == blockEntity;
    }

    private boolean removeContents(boolean manualPickup) {
        var world = blockEntity.world;
        var original = blockEntity.blockState;
        boolean previous = suppressDrops;
        boolean removed = false;
        suppressDrops = true;
        try {
            boolean wet = original.get(original.<Boolean>getProperty("waterlogged"), false);
            boolean keepWater = plugin instanceof KaleidoscopeTavernPlugin tavern
                    ? tavern.retainDrinkWater(itemId, wet, manualPickup)
                    : wet;
            BlockData remainder = Bukkit.createBlockData(keepWater ? Material.WATER : Material.AIR);
            removed = LevelWriterProxy.INSTANCE.setBlock(
                    world.world().minecraftWorld(),
                    LocationUtils.toBlockPos(blockEntity.pos),
                    BlockStateUtils.blockDataToBlockState(remainder),
                    UpdateFlags.UPDATE_ALL);
            return removed;
        } catch (RuntimeException failure) {
            if (!blockEntity.isValid() && known(location()) && world.getBlockStateAtIfLoaded(blockEntity.pos) != original) {
                removed = true;
                plugin.getLogger().log(Level.WARNING, "Drink group removed but neighbour callback failed; committed result retained", failure);
                return true;
            }
            throw failure;
        } finally {
            if (removed) {
                inputs.clear();
                outputs.clear();
                pending = null;
            } else {
                suppressDrops = previous;
            }
        }
    }

    public boolean interact(Player player, InteractionHand hand) {
        if (pendingDelivery) {
            return true;
        }
        if (delivering() || !owned() || !Bukkit.isOwnedByCurrentRegion(player) || player.getWorld() != location().getWorld()) {
            return false;
        }
        EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        Location origin = location();
        ItemStack held = player.getInventory().getItem(slot).clone();
        var before = copyItems(inputs);
        BooleanSupplier same = () -> !pendingDelivery && owned() && before.equals(inputs);
        boolean taking = held.isEmpty();
        if (taking) {
            boolean last = before.size() <= 1;
            List<ItemStack> reward = before.isEmpty() ? List.of() : List.of(before.getLast());
            if (!claimConfirmed(player, reward, same, () -> {
                if (last) {
                    return removeContents(true);
                }
                inputs.removeLast();
                return true;
            })) {
                return true;
            }
            syncLegacyCount();
        } else {
            if (!ItemPolicy.placeable(held) || inputs.size() >= maxCount || !Items.id(held).equals(storedItem)) {
                return false;
            }
            ItemStack added = held.asOne();
            ItemStack remaining = player.getGameMode() == GameMode.CREATIVE ? held : held.asQuantity(held.getAmount() - 1);
            if (!replaceHand(player, slot, held, remaining, same, () -> {
                inputs.add(added);
                return true;
            })) {
                return true;
            }
            syncLegacyCount();
        }
        if (Bukkit.isOwnedByCurrentRegion(player) && player.getWorld() == origin.getWorld()) {
            origin.getWorld().playSound(
                    origin,
                    taking && !bottled ? "minecraft:block.stone.place" : "minecraft:block.glass.place",
                    taking && !bottled ? SoundCategory.PLAYERS : SoundCategory.BLOCKS,
                    1,
                    taking ? 1 : .8f);
        }
        return true;
    }

    @Override public void interact(Player player) { interact(player, InteractionHand.MAIN_HAND); }
    public void suppressDrops() { suppressDrops = true; }

    // Dirty/physics notifications belong after the source commit, not inside its final field update.
    public void allowDrops() {
        suppressDrops = false;
        pendingDelivery = false;
        pendingToken = null;
        ticker.wakeUp();
    }

    /** A prepared receiver must not mint default drops before the source transaction commits. */
    public static boolean placePending(Location location, ImmutableBlockState state) {
        Direction facing = DrinkFacing.property(state);
        return facing != null && placePending(location, state, facing, UpdateFlags.UPDATE_ALL, new Object());
    }

    public static boolean placeHand(Location location, ImmutableBlockState state, Direction facing, HandToken token) {
        return token != null && facing != null && facing.axis().isHorizontal()
                && placePending(location, state, facing, UpdateFlags.UPDATE_ALL_IMMEDIATE, token);
    }

    public static boolean ownsHandPlacement(Location location, HandToken token) {
        if (token == null || !known(location)) return false;
        var storage = BukkitAdaptor.adapt(location.getWorld()).storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(LocationUtils.toBlockPos(location), false);
        var controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        // Water can change during a placement event. Identity, not the original variant, owns rollback.
        return controller != null && controller.pendingToken == token && entity.isValid()
                && CraftEngineBlocks.getCustomBlockState(location.getBlock()) == entity.blockState;
    }

    private static boolean placePending(Location location, ImmutableBlockState state, Direction facing, int flags, Object token) {
        if (!known(location)) return false;
        var previous = PENDING.get();
        Map<Pending, Placement> targets = previous == null ? new HashMap<>() : previous;
        BlockPos pos = new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        Pending target = new Pending(location.getWorld().getUID(), pos.asLong());
        if (targets.putIfAbsent(target, new Placement(state, facing, token)) != null) {
            return false;
        }
        PENDING.set(targets);
        try {
            if (!CraftEngineBlocks.place(location, state, flags, false) || !known(location)) {
                return false;
            }
            var entity = BukkitAdaptor.adapt(location.getWorld()).storageWorld().getBlockEntityAtIfLoaded(pos, true);
            var controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
            if (controller != null && controller.pendingToken == token && controller.blockEntity.blockState == state) {
                controller.inputs.clear();
                controller.invalidateDisplay(controller.blockEntity.blockState);
                return true;
            }
            return false;
        } finally {
            targets.remove(target);
            if (previous == null) {
                PENDING.remove();
            }
        }
    }

    public boolean matches(ImmutableBlockState state, ItemStack single) {
        return matches(state, List.of(single));
    }

    public boolean matches(ImmutableBlockState state, List<ItemStack> contents) {
        return !pendingDelivery && owned() && blockEntity.blockState == state
                && inputs.equals(contents) && outputs.isEmpty() && pending == null;
    }

    /** Quiet replacement keeps neighbour callbacks outside the inventory/source commit. */
    public DrinkController replaceWith(ImmutableBlockState next, ItemStack item, BooleanSupplier sourceValid, Runnable recoverCarrier) {
        return replaceWith(next, item, sourceValid, () -> true, recoverCarrier);
    }

    public DrinkController replaceWith(ImmutableBlockState next, ItemStack item, BooleanSupplier valid, BooleanSupplier commit, Runnable recover) {
        if (!sourceOwned()) {
            return null;
        }
        return mutate(this, location(), next, facing(), item, valid, commit, recover).receiver();
    }

    public boolean removeWith(BooleanSupplier valid, BooleanSupplier commit, Runnable recover) {
        if (!sourceOwned()) {
            return false;
        }
        return mutate(this, location(), null, null, null, valid, commit, recover).committed();
    }

    static DrinkController placeWith(Location location, ImmutableBlockState next, Direction facing, ItemStack item, BooleanSupplier valid, BooleanSupplier commit) {
        if (!known(location) || !location.getBlock().getType().isAir() || CraftEngineBlocks.getCustomBlockState(location.getBlock()) != null) {
            return null;
        }
        return mutate(null, location, next, facing, item, valid, commit, () -> { }).receiver();
    }

    /** Compatibility for callers using a directional definition; compact callers must supply a facing. */
    public static DrinkController placeDispensed(Location location, ImmutableBlockState next, ItemStack item, BooleanSupplier valid, BooleanSupplier commit) {
        return placeDispensed(location, next, DrinkFacing.property(next), item, valid, commit);
    }

    /** The dispenser caller validates CE placement/collision before entering this quiet transaction. */
    public static DrinkController placeDispensed(Location location, ImmutableBlockState next, Direction facing, ItemStack item, BooleanSupplier valid, BooleanSupplier commit) {
        if (!known(location)) {
            return null;
        }
        var world = BukkitAdaptor.adapt(location.getWorld()).storageWorld();
        if (world == null || world.getBlockEntityAtIfLoaded(LocationUtils.toBlockPos(location), false) != null) {
            return null;
        }
        return mutate(null, location, next, facing, item, valid, commit, () -> { }).receiver();
    }

    private static boolean canMutatePrevious(DrinkController previous) {
        return !previous.pendingDelivery
                && previous.owned()
                && previous.inputs.size() == 1
                && previous.outputs.isEmpty()
                && previous.pending == null;
    }

    private static MutationContext captureContext(DrinkController previous, Location location, ImmutableBlockState next) {
        CEWorld world = BukkitAdaptor.adapt(location.getWorld()).storageWorld();
        BlockPos pos = LocationUtils.toBlockPos(location);
        ImmutableBlockState original = previous == null ? null : previous.blockEntity.blockState;
        ImmutableBlockState originalCustom = CraftEngineBlocks.getCustomBlockState(location.getBlock());
        BlockData originalData = location.getBlock().getBlockData();
        CompoundTag saved = new CompoundTag();
        if (previous != null) {
            previous.saveCustomData(saved);
        }
        BlockData removal = null;
        if (next == null) {
            boolean wet = original != null && original.get(original.<Boolean>getProperty("waterlogged"), false);
            removal = Bukkit.createBlockData(wet ? Material.WATER : Material.AIR);
        }
        return new MutationContext(world, pos, original, originalCustom, originalData, saved, removal, new Object());
    }

    private static DrinkController stagePlacement(MutationContext ctx, Location location, ImmutableBlockState next, Direction facing, ItemStack item) {
        if (!placePending(location, next, facing, UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS, ctx.token())) {
            return null;
        }
        var entity = ctx.world().getBlockEntityAtIfLoaded(ctx.pos(), false);
        DrinkController filled = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        if (filled == null || filled.pendingToken != ctx.token() || filled.blockEntity.blockState != next) {
            return null;
        }
        filled.seed(item);
        return filled;
    }

    private static boolean stageRemoval(MutationContext ctx, Location location, DrinkController previous) {
        if (previous == null || !setQuiet(location, ctx.originalData(), ctx.removal())) {
            return false;
        }
        ctx.world().getChunkAtIfLoaded(ctx.pos()).removeBlockEntity(ctx.pos());
        ctx.world().setBlockStateAtIfLoaded(ctx.pos(), EmptyBlockDefinition.STATE);
        return true;
    }

    private static boolean verifyStaged(MutationContext ctx, Location location, ImmutableBlockState next, Direction facing, ItemStack item, DrinkController filled) {
        if (next != null) {
            return ctx.world().getBlockEntityAtIfLoaded(ctx.pos(), false) == filled.blockEntity
                    && filled.blockEntity.blockState == next
                    && filled.pendingToken == ctx.token()
                    && filled.facing() == facing
                    && filled.inputs.size() == 1
                    && filled.inputs.getFirst().equals(item);
        }
        return location.getBlock().getBlockData().equals(ctx.removal())
                && ctx.world().getBlockEntityAtIfLoaded(ctx.pos(), false) == null;
    }

    private static boolean rollbackMutation(MutationContext ctx, DrinkController previous, Location location, ImmutableBlockState next, boolean removed) {
        if (!known(location)) {
            return previous == null;
        }
        var live = ctx.world().getBlockEntityAtIfLoaded(ctx.pos(), false);
        var own = live == null ? null : live.controller.get(DrinkController.class, 0);
        if (previous != null && live == previous.blockEntity && live.isValid() && live.blockState == ctx.original()) {
            previous.allowDrops();
            return true;
        }
        boolean ownsStagedPlacement = own != null && own.pendingToken == ctx.token() && live.blockState == next;
        boolean ownsStagedRemoval = removed && live == null && location.getBlock().getBlockData().equals(ctx.removal());
        if (!ownsStagedPlacement && !ownsStagedRemoval) {
            return previous == null;
        }
        if (previous != null) {
            return restorePreviousBlock(ctx, location);
        }
        if (setQuiet(location, location.getBlock().getBlockData(), ctx.originalData())) {
            ctx.world().getChunkAtIfLoaded(ctx.pos()).removeBlockEntity(ctx.pos());
            ctx.world().setBlockStateAtIfLoaded(ctx.pos(), ctx.originalCustom() == null ? EmptyBlockDefinition.STATE : ctx.originalCustom());
        }
        return true;
    }

    private static boolean restorePreviousBlock(MutationContext ctx, Location location) {
        if (!placePending(location, ctx.original(), null, UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS, ctx.token())) {
            return false;
        }
        var returned = ctx.world().getBlockEntityAtIfLoaded(ctx.pos(), false);
        var controller = returned == null ? null : returned.controller.get(DrinkController.class, 0);
        if (controller == null || controller.pendingToken != ctx.token() || returned.blockState != ctx.original()) {
            return false;
        }
        controller.loadCustomData(ctx.saved());
        controller.allowDrops();
        return true;
    }

    private static Change mutate(DrinkController previous, Location location, ImmutableBlockState next, Direction facing, ItemStack item,
                                 BooleanSupplier valid, BooleanSupplier commit, Runnable recover) {
        if (!known(location) || (previous != null && !canMutatePrevious(previous))) {
            return REFUSED;
        }
        if (next != null && (facing == null || facing.axis().isVertical())) return REFUSED;
        MutationContext ctx = captureContext(previous, location, next);
        boolean committed = false;
        boolean removed = false;
        DrinkController filled = null;
        if (previous != null) {
            previous.pendingDelivery = true;
            previous.suppressDrops = true;
        }
        try {
            if (!valid.getAsBoolean() || !known(location) || (previous != null && !previous.owned())) {
                return REFUSED;
            }
            if (next != null) {
                filled = stagePlacement(ctx, location, next, facing, item);
                if (filled == null || filled.facing() != facing) {
                    return REFUSED;
                }
            } else {
                if (!stageRemoval(ctx, location, previous)) {
                    return REFUSED;
                }
                removed = true;
            }
            if (!valid.getAsBoolean() || !known(location) || !verifyStaged(ctx, location, next, facing, item, filled)) {
                return REFUSED;
            }
            if (!commit.getAsBoolean()) {
                return REFUSED;
            }
            if (filled != null) {
                filled.allowDrops();
            }
            committed = true;
            return new Change(true, filled);
        } finally {
            try {
                if (!committed) {
                    boolean restored = false;
                    try {
                        restored = rollbackMutation(ctx, previous, location, next, removed);
                    } catch (RuntimeException failure) {
                        if (previous != null) {
                            previous.plugin.getLogger().log(Level.WARNING, "Cannot restore original drink receiver", failure);
                        }
                    }
                    if (!restored) {
                        if (filled != null && filled.pendingToken == ctx.token()) {
                            filled.inputs.clear();
                            filled.invalidateDisplay(filled.blockEntity.blockState);
                        }
                        recover.run();
                    }
                }
            } finally {
                if (previous != null) {
                    previous.hideIfRemoved();
                }
                if (filled != null) {
                    filled.hideIfRemoved();
                }
            }
        }
    }

    private void hideIfRemoved() {
        if (!blockEntity.isValid()) {
            try {
                display.deactivate();
            } catch (RuntimeException | LinkageError failure) {
                plugin.getLogger().log(Level.WARNING, "Cannot hide replaced drink visual; item commit retained", failure);
            }
        }
    }

    private static boolean known(Location location) {
        return Bukkit.isOwnedByCurrentRegion(location)
                && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    public static void publish(Location location, ImmutableBlockState before, ImmutableBlockState after) {
        if (!known(location) || CraftEngineBlocks.getCustomBlockState(location.getBlock()) != after) {
            return;
        }
        publishNative(location, before.customBlockState().minecraftState(), after.customBlockState().minecraftState());
    }

    public static void publish(Location location, BlockData before, BlockData after) {
        if (!known(location) || !location.getBlock().getBlockData().equals(after)) {
            return;
        }
        publishNative(location, BlockStateUtils.blockDataToBlockState(before), BlockStateUtils.blockDataToBlockState(after));
    }

    private static void publishNative(Location location, Object before, Object after) {
        NativeBlockUpdates.publish(location, before, after);
    }

    static boolean setQuiet(Location location, BlockData before, BlockData after) {
        if (!known(location) || !location.getBlock().getBlockData().equals(before)) {
            return false;
        }
        var world = BukkitAdaptor.adapt(location.getWorld());
        try {
            return LevelWriterProxy.INSTANCE.setBlock(
                    world.minecraftWorld(),
                    LocationUtils.toBlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ()),
                    BlockStateUtils.blockDataToBlockState(after),
                    UpdateFlags.UPDATE_SKIP_ALL_SIDEEFFECTS)
                    || location.getBlock().getBlockData().equals(after);
        } catch (RuntimeException failure) {
            if (known(location) && location.getBlock().getBlockData().equals(after)) {
                return true;
            }
            throw failure;
        }
    }

    @Override protected void saveProcess(CompoundTag data) {
        data.putBoolean("drink_pending_delivery", pendingDelivery);
        drinkFacing.save(blockEntity.blockState, data);
    }
    @Override protected void loadProcess(CompoundTag data) {
        drinkFacing.load(blockEntity.blockState, data);
        invalidateDisplay(blockEntity.blockState);
        pendingDelivery = data.getBoolean("drink_pending_delivery", false);
        suppressDrops = pendingDelivery;
    }

    /** Returns complete contents after confirmed removal, or null when the source was retained. */
    public List<ItemStack> shatter() {
        if (pendingDelivery || delivering() || !owned()) {
            return null;
        }
        List<ItemStack> contents = inputs.stream().map(ItemStack::asOne).toList();
        return removeContents(false) ? contents : null;
    }

    private void render() {
        if (pendingDelivery || blockEntity.world == null || !dirty) {
            return;
        }
        Direction facing = facing();
        if (facing == null) {
            dirty = false;
            if (!missingFacingReported) {
                missingFacingReported = true;
                plugin.getLogger().warning("Missing or invalid drink_facing for " + itemId + " at " + blockEntity.pos
                        + "; check the offline migration. Contents retained, rendering skipped.");
            }
            return;
        }
        int count = modelCount();
        String modelName = itemId.startsWith(TavernIds.NAMESPACE + ":")
                ? itemId.substring(itemId.indexOf(':') + 1)
                : itemId.replace(':', '/');
        Item helper = Item.byId(Key.of("show:kaleidoscope_tavern/drink/" + modelName + "/" + count));
        if (helper == null) {
            return;
        }
        if (!inputs.isEmpty()) {
            var colors = ItemStackUtils.wrap(inputs.getFirst()).getComponentAsJson("minecraft:custom_model_data");
            if (colors != null) {
                helper.setJsonComponent("minecraft:custom_model_data", colors);
            }
            if (storedItem.equals("minecraft:potion") && inputs.getFirst().getItemMeta() instanceof PotionMeta potion) {
                helper.setJavaComponent("minecraft:custom_model_data", Map.of("colors", List.of(TavernDataComponents.potionColorRgb(potion))));
            }
        }
        // Cancel the item display renderer's half-turn before applying the blockstate yaw.
        int yaw = DrinkFacing.yaw(facing) - 180;
        display.publish(List.of(new ItemDisplaySlots.Draw(
                new ItemDisplaySlots.Appearance(helper, new Vector3f(1), new Quaternionf().rotateY((float) Math.toRadians(-yaw)), (byte) 0, -1),
                new Vector3f())));
        dirty = false;
    }

    @Override
    public void tick() {
        if (pendingDelivery || delivering()) return;
        if ((countDirty || dirty) && owned()) {
            syncLegacyCount();
            render();
        }
        // Retry missing model helpers and legacy count synchronization; only settled groups sleep.
        if (!dirty && !countDirty) ticker.sleep();
    }

    @Override public boolean insert(ItemStack item) { return add(item); }
    @Override public boolean begin() { return false; }

    @Override
    public void onRemove() {
        display.deactivate();
        if (suppressDrops || pendingDelivery || (blockEntity.world != null && !GameRuleCompat.blockDrops(location().getWorld()))) {
            inputs.clear();
            outputs.clear();
        }
        super.onRemove();
    }
}
