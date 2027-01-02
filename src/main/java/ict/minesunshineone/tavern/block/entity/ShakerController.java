package ict.minesunshineone.tavern.block.entity;
import ict.minesunshineone.tavern.TavernIds;

import net.kaleidoscope.lib.block.LoadedControllers;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.compat.GameRuleCompat;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.recipe.CraftingPolicy;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import ict.minesunshineone.tavern.item.DrinkData;
import ict.minesunshineone.tavern.item.DrinkTooltipText;
import ict.minesunshineone.tavern.item.ShakerData;
import ict.minesunshineone.tavern.item.ShakerItemBehavior;
import net.kyori.adventure.text.Component;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import ict.minesunshineone.tavern.block.entity.render.ShakerElement;
import ict.minesunshineone.tavern.block.entity.render.ShakerPose;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.Bukkit;
import java.util.*;

/** A placed shaker is a three-slot filling vessel; shaking is performed while held. */
public final class ShakerController extends WorkstationController {
    private static final class ChunkSnapshot {
        static final ChunkSnapshot EMPTY = new ChunkSnapshot(new Long2IntOpenHashMap(0), Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE);
        final Long2IntOpenHashMap counts;
        final int minCx, maxCx, minCz, maxCz;
        ChunkSnapshot(Long2IntOpenHashMap counts, int minCx, int maxCx, int minCz, int maxCz) {
            this.counts = counts;
            this.minCx = minCx;
            this.maxCx = maxCx;
            this.minCz = minCz;
            this.maxCz = maxCz;
        }
    }
    private static final class WorldChunks {
        final Long2IntOpenHashMap mutable = new Long2IntOpenHashMap();
        volatile ChunkSnapshot snapshot = ChunkSnapshot.EMPTY;
        synchronized void add(long chunk) {
            mutable.addTo(chunk, 1);
            rebuild();
        }
        synchronized boolean remove(long chunk) {
            int remaining = mutable.addTo(chunk, -1) - 1;
            if (remaining <= 0) {
                mutable.remove(chunk);
            }
            rebuild();
            return mutable.isEmpty();
        }
        private void rebuild() {
            if (mutable.isEmpty()) {
                snapshot = ChunkSnapshot.EMPTY;
                return;
            }
            Long2IntOpenHashMap copy = new Long2IntOpenHashMap(mutable.size());
            int minCx = Integer.MAX_VALUE, maxCx = Integer.MIN_VALUE, minCz = Integer.MAX_VALUE, maxCz = Integer.MIN_VALUE;
            ObjectIterator<Long2IntMap.Entry> it = mutable.long2IntEntrySet().fastIterator();
            while (it.hasNext()) {
                Long2IntMap.Entry entry = it.next();
                long key = entry.getLongKey();
                copy.put(key, entry.getIntValue());
                int cx = (int) (key >> 32);
                int cz = (int) key;
                if (cx < minCx) minCx = cx;
                if (cx > maxCx) maxCx = cx;
                if (cz < minCz) minCz = cz;
                if (cz > maxCz) maxCz = cz;
            }
            snapshot = new ChunkSnapshot(copy, minCx, maxCx, minCz, maxCz);
        }
    }
    private static final java.util.concurrent.atomic.AtomicInteger ACTIVE = new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.concurrent.ConcurrentHashMap<UUID, WorldChunks> CHUNK_COUNTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final LoadedControllers<ShakerController> LOADED = new LoadedControllers<>();
    public static void clearTracking() { ACTIVE.set(0); CHUNK_COUNTS.clear(); LOADED.clear(); }
    public static void wakeAll() {
        LOADED.onRegions(controller -> {
            controller.ingredientHint = null;
            controller.ticker.wakeUp();
        });
    }
    private final SleepingBlockEntityTicker<ShakerController> ticker =
            new SleepingBlockEntityTicker<>((level, pos, state, controller) -> controller.tick());
    public static boolean hasActive() { return ACTIVE.get() > 0; }
    public static boolean hasInWorld(org.bukkit.World world) {
        if (ACTIVE.get() <= 0 || world == null) return false;
        WorldChunks chunks = CHUNK_COUNTS.get(world.getUID());
        return chunks != null && !chunks.snapshot.counts.isEmpty();
    }
    public static boolean hasInRange(org.bukkit.World world, int minChunkX, int maxChunkX, int minChunkZ, int maxChunkZ) {
        if (ACTIVE.get() <= 0 || world == null) return false;
        WorldChunks chunks = CHUNK_COUNTS.get(world.getUID());
        if (chunks == null) return false;
        ChunkSnapshot snap = chunks.snapshot;
        if (snap.counts.isEmpty() || maxChunkX < snap.minCx || minChunkX > snap.maxCx || maxChunkZ < snap.minCz || minChunkZ > snap.maxCz) {
            return false;
        }
        int startX = Math.max(minChunkX, snap.minCx);
        int endX = Math.min(maxChunkX, snap.maxCx);
        int startZ = Math.max(minChunkZ, snap.minCz);
        int endZ = Math.min(maxChunkZ, snap.maxCz);
        for (int cx = startX; cx <= endX; cx++) {
            for (int cz = startZ; cz <= endZ; cz++) {
                if (snap.counts.containsKey(chunkKey(cx, cz))) return true;
            }
        }
        return false;
    }
    private static long chunkKey(int cx, int cz) { return ((long) cx << 32) | (cz & 0xffffffffL); }
    private boolean tracked;
    private UUID trackedWorld;
    private long trackedChunk;
    private void track() {
        if (tracked || blockEntity.world == null) return;
        tracked = true;
        ACTIVE.incrementAndGet();
        trackedWorld = ((org.bukkit.World) blockEntity.world.world().platformWorld()).getUID();
        trackedChunk = chunkKey(blockEntity.pos.x() >> 4, blockEntity.pos.z() >> 4);
        CHUNK_COUNTS.computeIfAbsent(trackedWorld, k -> new WorldChunks()).add(trackedChunk);
    }
    private void untrack() {
        if (!tracked) return;
        tracked = false;
        ACTIVE.decrementAndGet();
        UUID worldId = trackedWorld;
        long chunk = trackedChunk;
        trackedWorld = null;
        if (worldId != null) {
            WorldChunks chunks = CHUNK_COUNTS.get(worldId);
            if (chunks != null && chunks.remove(chunk)) {
                CHUNK_COUNTS.remove(worldId, chunks);
            }
        }
    }
    private boolean suppressDrops, initialized;
    private final ShakerElement model;
    private long animationStart=Long.MIN_VALUE;
    private net.kyori.adventure.text.Component ingredientHint;
    private long hintGeneration=Long.MIN_VALUE;
    public ShakerController(BlockEntity entity, AddonPlugin plugin) { super(entity, plugin, "shaker"); model=new ShakerElement(plugin,entity.pos); }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(model.display);}
    @Override protected void processChanged(){ingredientHint=null;ticker.wakeUp();}
    @Override public void preBlockStateChange(ImmutableBlockState state){ticker.wakeUp();}
    public net.kyori.adventure.text.Component ingredientHint(){
        if(!sourceOwned())return net.kyori.adventure.text.Component.empty();
        long generation=plugin.contentGeneration();
        if(ingredientHint==null||hintGeneration!=generation){ingredientHint=ict.minesunshineone.tavern.item.ShakerOverlay.ingredients(inputs,tavern().cocktailIngredients());hintGeneration=generation;}
        return ingredientHint;
    }
    public ItemStack pendingResult() { return pending == null ? null : pending.clone(); }
    @Override public void onLoad(){initialized=initialized||!ShakerItemBehavior.placing(blockEntity);LOADED.add(this, plugin);track();ingredientHint=null;animationStart=Long.MIN_VALUE;model.display.activate();model.reset();ticker.wakeUp();tick();}
    @Override public void onUnload(){LOADED.remove(this);untrack();ingredientHint=null;model.display.deactivate();animationStart=Long.MIN_VALUE;}
    private Location location() { return new Location((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    private KaleidoscopeTavernPlugin tavern() { return (KaleidoscopeTavernPlugin) plugin; }
    @Override public void loadCustomData(CompoundTag tag) {
        super.loadCustomData(tag);
        initialized = true;
    }
    @Override public void loadCustomDataFromItem(Item item) {
        ItemStack stack = (ItemStack) item.platformItem();
        inputs.clear(); inputs.addAll(ShakerData.ingredients(stack)); pending = ShakerData.result(stack); remaining = 0; changed();
        if (ShakerData.legacy(stack)) legacyContainers();
        initialized = true;
    }
    private ItemStack prepareIngredient(ItemStack item) {
        if(!initialized||delivering()||!sourceOwned())return null;
        var ingredient = tavern().cocktailIngredients().get(Items.id(item));
        if (pending != null || inputs.size() >= 3 || ingredient == null || DrinkData.quality(item) < tavern().brewingSettings().shaker().requiredQuality(ingredient.minimumQuality())) return null;
        var added=item.asOne();var next = new ArrayList<>(inputs); next.add(added);
        var packed = Items.create(TavernIds.SHAKER, 1);
        if (packed == null) return null;
        ShakerData.write(packed, next, null, tavern().cocktailIngredients());
        return added;
    }
    private boolean canFill(ItemStack added) {
        if (CraftEngine.instance().isReloading() || !CraftingPolicy.allowed(null, null)) return false;
        if (inputs.size() < 2 || !CraftingPolicy.restricted()) return true;
        // Only the last slot fixes a combination. A denied two-input mix can still become a valid three-input one.
        var ids = List.of(Items.id(inputs.getFirst()), Items.id(inputs.get(1)), Items.id(added));
        return !tavern().recipes().blocked("shaker", ids);
    }
    @Override public boolean insert(ItemStack item) {
        var before=copyItems(inputs);var added=prepareIngredient(item);
        if(added==null||!sourceOwned()||pending!=null||!before.equals(inputs)||!canFill(added))return false;
        inputs.add(added);animationStart=location().getWorld().getGameTime();changed();return true;
    }
    @Override public net.momirealms.craftengine.core.entity.player.InteractionResult use(Player player) {
        ItemStack held=player.getInventory().getItemInMainHand();
        if(!held.isEmpty()&&tavern().cocktailIngredients().get(Items.id(held))==null)return net.momirealms.craftengine.core.entity.player.InteractionResult.PASS;
        return super.use(player);
    }
    @Override public void interact(Player player) {
        if(!initialized||delivering()||!sourceOwned()||!Bukkit.isOwnedByCurrentRegion(player))return;
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.isEmpty()) {
            var originalInputs=copyItems(inputs);var originalOutputs=copyItems(outputs);var originalPending=pending==null?null:pending.clone();
            ItemStack shaker = packed();
            if (shaker == null) { message(player, "雪克杯尚未在 CE 注册，材料已保留"); return; }
            var location = location();
            var rewards=new ArrayList<ItemStack>();rewards.add(shaker);rewards.addAll(originalOutputs);
            if(!take(player,rewards,()->originalInputs.equals(inputs)&&originalOutputs.equals(outputs)&&Objects.equals(originalPending,pending),this::removeForPickup))return;
            player.getWorld().playSound(location, "minecraft:block.lantern.break", org.bukkit.SoundCategory.BLOCKS, 1, 1); return;
        }
        var ingredient = tavern().cocktailIngredients().get(Items.id(held));
        if (ingredient == null) return;
        int currentQuality = DrinkData.quality(held);
        int requiredQuality = tavern().brewingSettings().shaker().requiredQuality(ingredient.minimumQuality());
        if (currentQuality < requiredQuality) {
            Component requiredTier = DrinkTooltipText.tier(requiredQuality);
            if (currentQuality > 0) {
                Component currentTier = DrinkTooltipText.tier(currentQuality);
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.shaker.brew_level_too_low_detail",
                        currentTier, Component.text(currentQuality), requiredTier, Component.text(requiredQuality))
                        .fallback("基酒品质不足：当前 %s（%s/6），需要 %s 及以上（%s/6）"));
            } else {
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.shaker.brew_level_ungraded",
                        requiredTier, Component.text(requiredQuality))
                        .fallback("基酒品质不足：未发酵，需要 %s 及以上（%s/6）"));
            }
            return;
        }
        ItemStack container = ingredient.container().isEmpty() ? null : Items.create(ingredient.container(), 1);
        if (!ingredient.container().isEmpty() && container == null) { message(player, "材料容器尚未在 CE 注册，未装填"); return; }
        var before=copyItems(inputs);var added=prepareIngredient(held);
        if (added==null) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.shaker.full")
                    .fallback("雪克杯已经装满（3/3）；空手拿起后长按右键摇制"));
            return;
        }
        if (!canFill(added)) {
            message(player, "该调酒配方已停用，未装填");
            return;
        }
        // The original consumes one portion and returns its container immediately, including creative.
        long start=location().getWorld().getGameTime();
        if(!consume(player,EquipmentSlot.HAND,container==null?List.of():List.of(container),()->pending==null&&before.equals(inputs)&&canFill(added),()->{inputs.add(added);animationStart=start;}))return;
        var location = location().add(0.5, 0.75, 0.5);
        player.getWorld().playSound(location, container == null ? "minecraft:entity.item_frame.add_item" : "minecraft:item.bottle.empty", org.bukkit.SoundCategory.BLOCKS, 0.75f, 1);
        player.getWorld().spawnParticle(Particle.BUBBLE_POP, location, 8, 0.2, 0.3, 0.2, 0);
        int minimum = tavern().brewingSettings().shaker().minimumIngredients();
        if (minimum != 3) {
            player.sendActionBar(Component.text("雪克杯 " + inputs.size() + "/3；至少 " + minimum + " 份可摇制"));
            return;
        }
        player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.shaker.added", Component.text(inputs.size()))
                .fallback("雪克杯 %s/3；空手拿起后长按右键摇制"));
    }
    private boolean removeForPickup(){
        var world=blockEntity.world;var original=blockEntity.blockState;boolean removed=false;suppressDrops=true;
        try{
            removed=LevelProxy.INSTANCE.removeBlock(world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),false);return removed;
        }catch(RuntimeException failure){
            // A neighbour callback can throw after removal; never undo a delivered copy if its source is gone.
            if(!blockEntity.isValid()&&Bukkit.isOwnedByCurrentRegion(location())&&location().getWorld().isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&world.getBlockStateAtIfLoaded(blockEntity.pos)!=original){
                removed=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Shaker removed but its neighbour callback failed; prepared contents retained",failure);return true;
            }
            throw failure;
        }finally{if(removed){inputs.clear();outputs.clear();pending=null;}else suppressDrops=false;}
    }
    private ItemStack packed() {
        ItemStack shaker = Items.create(TavernIds.SHAKER, 1);
        if (shaker != null) ShakerData.write(shaker, inputs, pending, tavern().cocktailIngredients());
        return shaker;
    }
    public void suppressDrops(boolean suppress) { suppressDrops = suppress; }
    @Override public boolean begin() { return false; }
    @Override public void tick() {
        if (animationStart == Long.MIN_VALUE && model.isIdleUpToDate()) {
            ticker.sleep();
            return;
        }
        if (delivering() || !sourceOwned()) return;
        long age = animationStart == Long.MIN_VALUE ? -1 : ((org.bukkit.World) blockEntity.world.world().platformWorld()).getGameTime() - animationStart;
        model.render(age);
        if (age >= ShakerPose.DURATION) animationStart = Long.MIN_VALUE;
        if (animationStart == Long.MIN_VALUE && model.isIdleUpToDate()) ticker.sleep();
    }
    @Override public void onRemove() {
        try {
            if (!initialized || suppressDrops || blockEntity.world == null) return;
            var world = (org.bukkit.World) blockEntity.world.world().platformWorld();
            if (GameRuleCompat.blockDrops(world)) {
                ItemStack shaker = packed();
                if (shaker == null) throw new IllegalStateException("Cannot return a shaker while its CE item is unavailable");
                var location = location().add(0.5, 0.5, 0.5);
                world.dropItem(location, shaker);
                for (ItemStack extra : outputs) world.dropItem(location, extra);
            }
            inputs.clear(); outputs.clear(); pending = null;
        } finally { initialized = false; LOADED.remove(this); untrack(); model.display.deactivate(); }
    }
    @Override protected void saveProcess(CompoundTag data) { data.putBoolean("shaker_native", true); }
    @Override protected void loadProcess(CompoundTag data) {
        ingredientHint=null;
        remaining = 0;
        if (data.getBoolean("shaker_native", false)) return;
        // The v0.1 station included a glass in its recipe; keep that legacy inventory recoverable.
        var iterator = inputs.iterator();
        while (iterator.hasNext()) {
            var item = iterator.next();
            if (Items.id(item).equals(TavernIds.EMPTY_GLASSWARE)) { outputs.add(item); iterator.remove(); }
        }
        while (inputs.size() > 3) outputs.add(inputs.removeLast());
        legacyContainers();
        if (pending == null) for (int index = 0; index < outputs.size(); index++) {
            var item = outputs.get(index);
            if (!Items.id(item).equals(TavernIds.EMPTY_BOTTLE) && !Items.id(item).equals(TavernIds.EMPTY_GLASSWARE)) {
                pending = outputs.remove(index); break;
            }
        }
    }
    private void legacyContainers() {
        for (ItemStack ingredient : inputs) {
            var definition = tavern().cocktailIngredients().get(Items.id(ingredient));
            if (definition == null || definition.container().isEmpty()) continue;
            ItemStack container = Items.create(definition.container(), 1);
            if (container == null) throw new IllegalStateException("Missing legacy shaker container: " + definition.container());
            outputs.add(container);
        }
    }
}
