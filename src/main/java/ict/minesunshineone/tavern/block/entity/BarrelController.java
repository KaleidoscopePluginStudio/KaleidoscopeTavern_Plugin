package ict.minesunshineone.tavern.block.entity;
import ict.minesunshineone.tavern.TavernIds;

import net.kaleidoscope.lib.block.LoadedControllers;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.item.Items;
import ict.minesunshineone.tavern.item.BrewOrigin;
import ict.minesunshineone.tavern.item.DrinkData;
import ict.minesunshineone.tavern.item.DrinkTooltipText;
import net.kyori.adventure.text.Component;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import ict.minesunshineone.tavern.recipe.BarrelRecipe;
import ict.minesunshineone.tavern.recipe.BrewingSettings;
import net.kaleidoscope.lib.recipe.CraftingPolicy;
import ict.minesunshineone.tavern.recipe.BarrelFluids;
import ict.minesunshineone.tavern.block.behavior.BarrelBehavior;
import ict.minesunshineone.tavern.block.entity.render.BarrelContentsElement;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.Location;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class BarrelController extends WorkstationController implements net.kaleidoscope.lib.fluid.FluidPort {
    /** Legacy/default batch capacity; use capacity() for live barrels. */
    public static final int CAPACITY = 4000;
    private static final String FAILED_BATCH = "kaleidoscope_tavern:empty";
    private static final String VINEGAR = "kaleidoscope_tavern:vinegar";
    private static final LoadedControllers<BarrelController> LOADED = new LoadedControllers<>();
    private final SleepingBlockEntityTicker<BarrelController> ticker =
            new SleepingBlockEntityTicker<>((level, pos, state, controller) -> controller.tick());
    private final BarrelFermentation brew = new BarrelFermentation();
    private boolean clockSaved;
    private String fluid = "";
    private int fluidAmount;
    private String recipeId = "";
    private boolean legacy;
    private boolean recoverInputs;
    private int legacyQuality, legacyUnitTime = 2400, legacyAgeing;
    private final BarrelContentsElement contentsElement;
    private boolean renderDirty = true;
    private int renderTick;
    private long batchSerial;
    private boolean suppressDrops;
    private boolean destroyed;
    public record Serving(long batch, int quality, int remaining, ItemStack item) {
        public Serving { item = item.asOne(); }
        @Override public ItemStack item() { return item.asOne(); }
    }

    public BarrelController(BlockEntity entity, AddonPlugin plugin) { super(entity, plugin, "barrel"); contentsElement = new BarrelContentsElement(plugin, entity.pos); }
    public static void clearLoaded() { LOADED.clear(); }
    public static void wakeAll() {
        LOADED.onRegions(controller -> {
            controller.renderDirty = true;
            controller.ticker.wakeUp();
        });
    }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(contentsElement.display); }
    @Override protected void processChanged() { renderDirty = true; ticker.wakeUp(); }
    @Override public void onLoad() { LOADED.add(this, plugin); contentsElement.display.activate(); renderDirty = true; ticker.wakeUp(); renderContents(); }
    @Override public void onUnload() { LOADED.remove(this); contentsElement.display.deactivate(); }
    @Override public void preBlockStateChange(net.momirealms.craftengine.core.block.ImmutableBlockState state) { renderDirty = true; ticker.wakeUp(); }
    private void renderContents() {
        if (blockEntity.world == null) return;
        org.bukkit.World world = (org.bukkit.World) blockEntity.world.world().platformWorld();
        boolean refresh = renderDirty;
        if (refresh) {
            renderDirty = !contentsElement.rebuild(inputs, fluid, fluidAmount, capacity(),
                    brew.open && !legacy && !recoverInputs && BarrelBehavior.isBarrel(blockEntity.blockState));
            contentsElement.animate(world.getGameTime());
            return;
        }
        if (!contentsElement.animates()) return;
        if (++renderTick % 5 == 0 && contentsElement.display.hasViewers() && hasNearbyViewer(world, 2)) {
            contentsElement.animate(world.getGameTime());
        }
    }

    private boolean hasNearbyViewer(org.bukkit.World world, int chunkRadius) {
        int cx = blockEntity.pos.x() >> 4;
        int cz = blockEntity.pos.z() >> 4;
        if (!world.isChunkLoaded(cx, cz)) {
            return false;
        }
        for (Player viewer : world.getChunkAt(cx, cz).getPlayersSeeingChunk()) {
            if (!viewer.isOnline() || viewer.getWorld() != world) {
                continue;
            }
            int px = ((int) Math.floor(viewer.getX())) >> 4;
            int pz = ((int) Math.floor(viewer.getZ())) >> 4;
            if (Math.abs(px - cx) <= chunkRadius && Math.abs(pz - cz) <= chunkRadius) {
                return true;
            }
        }
        return false;
    }
    private KaleidoscopeTavernPlugin tavern() { return (KaleidoscopeTavernPlugin) plugin; }
    public boolean isOpen() { return brew.open; }
    public int quality() { return legacy ? legacyQuality : brew.quality; }
    public int unitTime() { return legacy ? legacyUnitTime : brew.unitTime; }
    public boolean isBrewing() { return legacy ? (pending != null || (!outputs.isEmpty() && legacyQuality > 0)) : (!recoverInputs && brew.quality > 0 && !outputs.isEmpty()); }
    public boolean isRecoveringInputs() { return recoverInputs; }
    public int fluidAmount() { return fluidAmount; }
    @Override public int amount() { return fluidAmount; }
    private boolean portReady() {
        return !destroyed && !delivering() && sourceOwned() && !legacy && !recoverInputs && brew.open
                && brew.quality == 0 && inputs.isEmpty() && !CraftEngine.instance().isReloading();
    }
    @Override public boolean insertExact(String id, int volume, boolean simulate) {
        if (!portReady() || volume != BUCKET) return false;
        var mapping = tavern().barrelFluids().empty("minecraft:bucket", id, volume);
        var batch = rules();
        if (mapping == null || mapping.amount() != volume || !acceptsFluid(mapping, batch)) return false;
        if (!simulate) { addFluid(mapping, batch); changed(); }
        return true;
    }
    @Override public boolean extractExact(String id, int volume, boolean simulate) {
        if (!portReady() || volume != BUCKET || volume > fluidAmount || !fluid.equals(id) || missingFluid()) return false;
        if (!simulate) { fluidAmount -= volume; if (fluidAmount == 0) fluid = ""; changed(); }
        return true;
    }
    private BrewingSettings.Barrel rules() {
        return fluidAmount > 0 || brew.quality > 0 ? brew.rules : tavern().brewingSettings().barrel();
    }
    public int capacity() { return rules().capacityMb(); }
    public int maxQuality() { return legacy ? 6 : rules().maxQuality(); }
    public String fluid() { return fluid; }
    public String outputId() { return outputs.isEmpty() ? "" : Items.id(outputs.getFirst()); }
    public boolean dropsSuppressed() { return suppressDrops; }
    public void suppressDrops(boolean suppress) { this.suppressDrops = suppress; }
    public enum Acceleration { NOT_BREWING, MAXIMUM, APPLIED }
    public Acceleration accelerate() { return accelerate(false); }
    public Acceleration accelerate(boolean maximum) {
        if(delivering() || !plugin.isEnabled() || blockEntity.world==null || !blockEntity.isValid()
                || !BarrelBehavior.owned((org.bukkit.World)blockEntity.world.world().platformWorld(),blockEntity.pos)) return Acceleration.NOT_BREWING;
        if(legacy || recoverInputs || brew.quality<=0 || outputs.isEmpty()) return Acceleration.NOT_BREWING;
        if(brew.quality>=maxQuality()) return Acceleration.MAXIMUM;
        BarrelRecipe recipe=tavern().barrelRecipes().get(recipeId);brew.unitTime=recipe==null?2400:recipe.unitTime();
        if(!brew.accelerate(maximum)) return Acceleration.NOT_BREWING;
        batchSerial++;changed();return Acceleration.APPLIED;
    }
    @Override public int remainingTicks() { return legacy ? pending == null ? legacyAgeing : remaining : brew.remaining; }

    public boolean openLid() { boolean result = brew.openLid(); if (result) { syncLid(); changed(); } return result; }
    public void closeLid() { closeLid(null); }
    private void closeLid(Player player) {
        brew.seal(player != null && fluidAmount == capacity() ? player.getName() : "");
        syncLid(); changed();
    }
    private void syncLid() {
        var state = blockEntity.blockState;
        var property = state.<Boolean>getProperty("open");
        if (property != null) {
            var next = state.with(property, brew.open);
            CraftEngineBlocks.place(new Location((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()), next, false);
            blockEntity.setBlockState(next);
        }
    }
    public void interactPart(Player player, int layer, int index) {
        if(delivering()||!sourceOwned())return;
        if (!BarrelBehavior.isBarrel(blockEntity.blockState) || legacy || recoverInputs) { interact(player); return; }
        if (layer != 2) {
            if (!brew.open && brew.quality == 0 && !player.getInventory().getItemInMainHand().isEmpty()) {
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.closed_need_open")
                        .fallback("请先右键顶盖打开酒桶，再倒入液体或添加原料"));
            } else {
                info(player);
            }
            return;
        }
        if (!brew.open) {
            if (openLid()) sound(player, "minecraft:block.barrel.open");
            else player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.brewing_unable_to_open")
                    .fallback("无法在酿造过程中打开酒桶！"));
            return;
        }
        if (index != 4) {
            if (player.getInventory().getItemInMainHand().isEmpty()) { closeLid(player); sound(player, "minecraft:block.barrel.close"); }
            return;
        }
        handleContents(player);
    }
    @Override public boolean begin() {
        if (delivering() || legacy || recoverInputs) return false;
        closeLid(); return true;
    }
    private boolean missingFluid() {
        return fluidAmount > 0 && tavern().barrelFluids().byFluid(fluid) == null;
    }
    private boolean acceptsFluid(BarrelFluids.Container container, BrewingSettings.Barrel batch) {
        return !legacy && !recoverInputs && brew.open && brew.quality == 0 && inputs.isEmpty()
                && !CraftEngine.instance().isReloading() && container.equals(tavern().barrelFluids().filled(container.filled()))
                && fluidAmount + container.amount() <= batch.capacityMb() && (fluidAmount == 0 || fluid.equals(container.fluid()));
    }
    private void addFluid(BarrelFluids.Container container, BrewingSettings.Barrel batch) {
        brew.rules = batch;
        fluid = container.fluid();
        fluidAmount += container.amount();
    }
    private int ingredientRoom(ItemStack item) {
        if (item == null || item.isEmpty()) return 0;
        if (legacy || recoverInputs || !brew.open || brew.quality > 0 || fluidAmount != capacity()
                || CraftEngine.instance().isReloading() || missingFluid() || tavern().barrelFluids().container(Items.id(item))) return 0;
        int capacity = Math.min(16, item.getMaxStackSize());
        for (ItemStack input : inputs) if (input.isSimilar(item) && input.getAmount() < capacity) return capacity - input.getAmount();
        return inputs.size() < 4 ? capacity : 0;
    }
    private void addIngredient(ItemStack item, int amount) {
        var prepared=prepareIngredients(item,amount);if(prepared==null)throw new IllegalArgumentException("Invalid barrel ingredient quantity");
        inputs.clear();inputs.addAll(prepared);changed();
    }
    private List<ItemStack> prepareIngredients(ItemStack item,int amount){
        if(amount<1||amount>ingredientRoom(item))return null;var prepared=new ArrayList<>(copyItems(inputs));
        for(var input:prepared)if(input.isSimilar(item)&&input.getAmount()<Math.min(16,input.getMaxStackSize())){input.add(amount);return prepared;}
        prepared.add(item.asQuantity(amount));return prepared;
    }
    @Override public boolean insert(ItemStack item) {
        if (delivering() || item == null || item.isEmpty()) return false;
        BarrelFluids.Container container = tavern().barrelFluids().filled(Items.id(item));
        var batch = rules();
        if (container != null && acceptsFluid(container, batch)) { addFluid(container, batch); changed(); return true; }
        if (ingredientRoom(item) <= 0) return false;
        addIngredient(item, 1); return true;
    }
    @Override public void interact(Player player) {
        if(delivering()||!sourceOwned())return;
        if (legacy) { legacyInteract(player); return; }
        if (recoverInputs) {
            var before=copyItems(inputs);
            if(claim(player,before,()->recoverInputs&&before.equals(inputs),()->{inputs.clear();recoverInputs=false;}))message(player, "旧版未开工材料已完整退回；新酒桶先装满液体，再投料关盖");return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.isEmpty() && player.isSneaking()) {
            if (brew.open) { closeLid(player); sound(player, "minecraft:block.barrel.close"); }
            else if (openLid()) sound(player, "minecraft:block.barrel.open");
            else {
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.brewing_unable_to_open")
                        .fallback("无法在酿造过程中打开酒桶！"));
                return;
            }
            info(player); return;
        }
        if (!brew.open && brew.quality == 0 && !held.isEmpty()) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.closed_need_open")
                    .fallback("请先打开酒桶顶盖，再倒入液体或添加原料"));
            return;
        }
        if (!brew.open || brew.quality > 0) { info(player); return; }
        handleContents(player);
    }
    private void handleContents(Player player) {
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.isEmpty()) {
            if (!inputs.isEmpty()) {var before=copyItems(inputs);if(claim(player,List.of(before.getLast()),()->brew.open&&brew.quality==0&&before.equals(inputs),()->inputs.removeLast()))sound(player, "minecraft:entity.item_frame.remove_item");}
            info(player); return;
        }
        if (CraftEngine.instance().isReloading()) return;
        if (missingFluid()) {
            message(player, "液体容器暂不可用，已保留桶内液体和原料。请恢复对应容器后再取用");
            return;
        }
        String id = Items.id(held);
        BarrelFluids.Container filled = tavern().barrelFluids().filled(id);
        if (filled != null) {
            ItemStack empty = Items.create(filled.empty(), 1);
            var batch = rules();
            if (empty != null && acceptsFluid(filled, batch)) {
                String originalFluid=fluid;int originalAmount=fluidAmount;
                if(exchange(player,org.bukkit.inventory.EquipmentSlot.HAND,empty,()->originalFluid.equals(fluid)&&originalAmount==fluidAmount&&batch.equals(rules())&&acceptsFluid(filled, batch),()->addFluid(filled, batch))) {
                    sound(player, "minecraft:item.bucket.empty");
                    player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.fluid_level",
                            Component.text(fluidAmount / 1000), Component.text(capacity() / 1000))
                            .fallback("液面 %s / %s 桶"));
                }
            } else if (!inputs.isEmpty()) {
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.add_fluid_ingredient_not_empty")
                        .fallback("需要先把酒桶里的原料清空，才能添加流体！"));
            } else if (fluidAmount > 0 && !fluid.equals(filled.fluid())) {
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.fluid_mismatch")
                        .fallback("桶内已有不同液体，无法混合！"));
            } else {
                player.sendActionBar(capacity() != CAPACITY ? Component.text("酒桶容量 " + capacity() + " mB，无法继续添加此容器")
                        : Component.translatable("message.kaleidoscope_tavern.barrel.fluid_full",
                        Component.text(capacity() / 1000))
                        .fallback("酒桶液体已满（%s / 4 桶），可添加原料或关盖酿造"));
            }
            return;
        }
        BarrelFluids.Container empty = tavern().barrelFluids().empty(id, fluid, fluidAmount);
        if (empty != null) {
            if (!inputs.isEmpty()) {
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.remove_fluid_ingredient_not_empty")
                        .fallback("需要先把酒桶里的原料清空，才能取回流体！"));
                return;
            }
            ItemStack result = Items.create(empty.filled(), 1);
            if (result == null) { message(player, "液体容器未注册，桶内存量已保留"); return; }
            String originalFluid=fluid;int originalAmount=fluidAmount;
            if (exchange(player, org.bukkit.inventory.EquipmentSlot.HAND, result,
                    () -> brew.open && brew.quality == 0 && inputs.isEmpty() && originalFluid.equals(fluid) && originalAmount == fluidAmount
                            && !CraftEngine.instance().isReloading() && empty.equals(tavern().barrelFluids().empty(id, fluid, fluidAmount)),
                    () -> { fluidAmount -= empty.amount(); if (fluidAmount == 0) fluid = ""; })) {
                sound(player, "minecraft:item.bucket.fill");
                player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.fluid_level",
                        Component.text(fluidAmount / 1000), Component.text(capacity() / 1000))
                        .fallback("液面 %s / %s 桶"));
            }
            return;
        }
        if (fluidAmount < capacity() && !tavern().barrelFluids().container(id)) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.add_ingredient_fluid_not_full")
                    .fallback("需要先把酒桶装满流体，才能添加原料！"));
            return;
        }
        int amount = Math.min(held.getAmount(), ingredientRoom(held));
        if (amount > 0) {
            var before=copyItems(inputs);var prepared=prepareIngredients(held,amount);ItemStack original=held.clone(),remaining=player.getGameMode()==org.bukkit.GameMode.CREATIVE?original:original.asQuantity(original.getAmount()-amount);
            String originalFluid=fluid;int originalAmount=fluidAmount;
            if(prepared!=null&&replaceHand(player,org.bukkit.inventory.EquipmentSlot.HAND,original,remaining,()->before.equals(inputs)&&originalFluid.equals(fluid)&&originalAmount==fluidAmount&&ingredientRoom(original)>=amount,()->{inputs.clear();inputs.addAll(prepared);return true;}))sound(player, "minecraft:entity.item_frame.add_item");
        } else if (fluidAmount == capacity() && !tavern().barrelFluids().container(id)) {
            player.sendActionBar(Component.translatable("message.kaleidoscope_tavern.barrel.add_ingredient_no_space")
                    .fallback("酒桶已满，无法添加更多原料！"));
            return;
        }
        info(player);
    }
    private void info(Player player) {
        if (brew.quality > 0) {
            var output=outputs.isEmpty()?ItemStack.empty():outputs.getFirst();
            player.sendActionBar(brewingInfo(output.isEmpty()?Component.empty():ict.minesunshineone.tavern.item.TavernDataComponents.effectiveName(output),output.getAmount(),brew.quality,brew.remaining,maxQuality()));
        }
        else message(player, (brew.open ? "开盖" : "关盖") + "；液体 " + fluidAmount + "/" + capacity() + " mB；原料 " + inputs.size() + "/4 槽；"
                + (BarrelBehavior.isBarrel(blockEntity.blockState) ? "顶部中心投料/取回，顶部边缘空手关盖" : "潜行空手切换盖子"));
    }
    static Component brewingInfo(Component name,int count,int quality,int remaining) {
        return brewingInfo(name, count, quality, remaining, 6);
    }
    private static Component brewingInfo(Component name,int count,int quality,int remaining,int maximum) {
        if(quality<=0||count<=0)return Component.translatable("message.kaleidoscope_tavern.barrel.not_brewing");
        Component level=DrinkTooltipText.tier(quality);
        return quality>=maximum?Component.translatable("message.kaleidoscope_tavern.barrel.brew_info.full",name,Component.text(count),level)
                :Component.translatable("message.kaleidoscope_tavern.barrel.brew_info.next",name,Component.text(count),level,Component.text(DrinkTooltipText.duration(Math.max(0,remaining))));
    }
    private void sound(Player player, String sound) {
        var world=player.getWorld();
        var at=new org.bukkit.Location(world,blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);
        boolean lid=sound.startsWith("minecraft:block.barrel.");
        // The source uses its opening cue for both lid directions, two blocks above the controller.
        if(lid){at.add(0,2,0);sound="minecraft:block.barrel.open";}
        boolean transfer=sound.startsWith("minecraft:entity.item_frame.");
        var random=java.util.concurrent.ThreadLocalRandom.current();
        world.playSound(at,sound,org.bukkit.SoundCategory.BLOCKS,transfer?.5f+random.nextFloat():1,transfer?.6f+random.nextFloat()*.7f:1);
    }
    private void startBatch(org.bukkit.World world) {
        // A sealed save can outlive its fluid provider. Do not turn an unavailable batch into vinegar.
        if (CraftEngine.instance().isReloading() || !tavern().barrelBrewingEnabled()
                || !CraftingPolicy.allowed(null, null) || missingFluid()) return;
        var recipes = tavern().barrelRecipes();
        long generation = recipes.revision();
        var ingredients = inputs.stream().map(Items::id).toList();
        BarrelRecipe recipe = recipes.match(fluid, ingredients);
        // A denied match is not a failed fermentation. Never filter the index used by existing batches.
        if (!tavern().allowsBrewing(recipe)) return;
        if (recipe == null) {
            if (recipes.unavailable(fluid, ingredients) || !CraftingPolicy.allowedResult(VINEGAR)) return;
            var manager = CraftEngine.instance().itemManager();
            for (var item : inputs) if (manager.getBuildableItem(Items.key(item)).isEmpty()) return;
        }
        int count = recipe == null ? 16 : BarrelRecipe.yield(inputs.stream().map(ItemStack::getAmount).toList());
        String output = recipe == null ? VINEGAR : recipe.result();
        ItemStack result = Items.create(output, count);
        if (result == null || result.isEmpty() || !output.equals(Items.id(result))) return;
        if (CraftEngine.instance().isReloading() || recipes.revision() != generation
                || !tavern().allowsBrewing(recipe) || (recipe == null && !CraftingPolicy.allowedResult(output))) return;
        if (!brew.start(recipe == null ? 2400 : recipe.unitTime(), world.getFullTime())) return;
        recipeId = recipe == null ? FAILED_BATCH : recipe.id();
        batchSerial++;
        outputs.clear(); outputs.add(result); inputs.clear(); fluid = ""; fluidAmount = 0; changed();
    }
    private boolean canSleep() {
        if (delivering() || renderDirty || contentsElement.animates()) return false;
        if (legacy) return pending == null && (outputs.isEmpty() || legacyQuality <= 0 || legacyQuality >= 6);
        return recoverInputs || brew.open || brew.quality >= maxQuality()
                || (brew.quality == 0 && fluidAmount != capacity());
    }
    @Override public void tick() {
        if (delivering() || !plugin.isEnabled()) return;
        renderContents();
        if (legacy) {
            legacyTick();
            if (canSleep()) ticker.sleep();
            return;
        }
        if (recoverInputs || brew.open || brew.quality >= maxQuality()
                || (brew.quality == 0 && fluidAmount != capacity())) {
            if (canSleep()) ticker.sleep();
            return;
        }
        // Save the partial interval even when unloading before the next check. No per-tick render refresh.
        if (clockSaved) {
            clockSaved = false;
            blockEntity.world.blockEntityChanged(blockEntity.pos);
        }
        if (!brew.tickLoaded(blockEntity.pos.hashCode())) return;
        if (brew.quality > 0) {
            if (brew.remaining <= 0) {
                BarrelRecipe recipe = tavern().barrelRecipes().get(recipeId);
                brew.unitTime = recipe == null ? 2400 : recipe.unitTime();
            }
            if (brew.check()) changed();
        }
        else startBatch((org.bukkit.World) blockEntity.world.world().platformWorld());
        if (canSleep()) ticker.sleep();
    }
    public Set<String> carriers() {
        if (brew.quality == 0 || outputs.isEmpty()) return Set.of();
        BarrelRecipe recipe = tavern().barrelRecipes().get(recipeId);
        if (recipe != null) return recipe.carriers();
        return FAILED_BATCH.equals(recipeId) ? Set.of(TavernIds.EMPTY_BOTTLE) : Set.of();
    }
    public Serving offerServing() {
        if (delivering() || !sourceOwned() || legacy || recoverInputs || brew.quality <= 0 || outputs.isEmpty()) return null;
        BarrelRecipe recipe = tavern().barrelRecipes().get(recipeId);
        // An absent/retargeted recipe must never convert an existing batch into a different drink.
        if (CraftEngine.instance().isReloading() || (recipe == null ? !FAILED_BATCH.equals(recipeId) : recipe.carriers().isEmpty())) return null;
        String resultId = recipe == null ? VINEGAR : recipe.result();
        if (!resultId.equals(outputId())) return null;
        ItemStack result = Items.create(resultId, 1);
        if (result == null) return null;
        if (DrinkData.bottled(tavern(),Items.id(result))) DrinkData.bottle(result, brew.quality, brew.origin);
        return new Serving(batchSerial, brew.quality, outputs.getFirst().getAmount(), result);
    }
    public boolean validServing(Serving serving) {
        return !delivering() && sourceOwned() && !legacy && !recoverInputs && brew.quality>0 && serving!=null && serving.remaining>0 && serving.batch==batchSerial && serving.quality==brew.quality && !outputs.isEmpty() && serving.remaining==outputs.getFirst().getAmount();
    }
    public boolean commitServing(Serving serving) {
        if (!validServing(serving)) return false;
        changed();
        outputs.getFirst().subtract(1);
        if (outputs.getFirst().isEmpty()) { outputs.clear(); recipeId = ""; brew.reset(); inputs.clear(); fluid = ""; fluidAmount = 0; batchSerial++; }
        return true;
    }
    public ItemStack extractOne() {
        Serving serving = offerServing();
        return commitServing(serving) ? serving.item() : null;
    }
    private void legacyTick() {
        if (pending != null) {
            if (--remaining <= 0) {
                legacyQuality = Math.max(2, legacyQuality); DrinkData.quality(pending, legacyQuality); super.finish();
                legacyAgeing = legacyUnitTime * legacyQuality;
            } else if (remaining % 20 == 0) changed();
        } else if (!outputs.isEmpty() && legacyQuality > 0 && legacyQuality < 6) {
            if (--legacyAgeing <= 0) {
                legacyQuality++; DrinkData.quality(outputs.getFirst(), legacyQuality); legacyAgeing = legacyUnitTime * legacyQuality;
            }
            if (legacyAgeing % 20 == 0) changed();
        }
    }
    private void legacyInteract(Player player) {
        if (pending != null) { message(player, "旧版批次加工中，剩余 " + Math.max(0, (remaining + 19) / 20) + " 秒"); return; }
        if (!player.getInventory().getItemInMainHand().isEmpty()) { message(player, "旧版成品保留中，请空手取回后使用新规则"); return; }
        var originalOutputs=copyItems(outputs);var originalInputs=copyItems(inputs);var rewards=new ArrayList<>(originalOutputs);rewards.addAll(originalInputs);
        if(claim(player,rewards,()->legacy&&pending==null&&originalOutputs.equals(outputs)&&originalInputs.equals(inputs),()->{outputs.clear();inputs.clear();legacy=false;brew.reset();brew.open=true;}))message(player, "旧版成品已完整取回；新酒桶装满液体并通过龙头出酒");
    }
    @Override public void onRemove() {
        if (destroyed) return;
        destroyed = true;
        LOADED.remove(this);
        contentsElement.display.deactivate();
        BarrelBehavior behavior = blockEntity.blockState.behavior().getFirst(BarrelBehavior.class);
        if (behavior != null && BarrelBehavior.isBarrel(blockEntity.blockState)) {
            behavior.removeOthers((org.bukkit.World) blockEntity.world.world().platformWorld(), blockEntity.pos, blockEntity.blockState, !suppressDrops);
        }
        if (suppressDrops || (blockEntity.world != null && !net.kaleidoscope.lib.compat.GameRuleCompat.blockDrops((org.bukkit.World) blockEntity.world.world().platformWorld()))) {
            inputs.clear();
            outputs.clear();
        } else if (!legacy) {
            outputs.clear(); // New outputs represent unbottled wine; breaking a barrel does not supply containers.
        }
        super.onRemove(); fluid = ""; fluidAmount = 0; recipeId = ""; brew.reset();
    }
    @Override protected void saveProcess(CompoundTag data) {
        data.putInt("barrel_version", 2); data.putBoolean("legacy_batch", legacy); data.putBoolean("recover_inputs", recoverInputs);
        if (!brew.origin.brewer().isEmpty()) data.putString("brewer_name", brew.origin.brewer());
        if (brew.origin.year() > 0) data.putInt("brew_year", brew.origin.year());
        data.putBoolean("open", brew.open); data.putInt("quality", brew.quality); data.putInt("brew_time", brew.remaining); data.putInt("unit_time", brew.unitTime);
        data.putInt("brew_check_in", brew.ticksToCheck());
        if (!legacy && (fluidAmount > 0 || brew.quality > 0)) {
            data.putInt("brew_capacity_mb", brew.rules.capacityMb());
            data.putInt("brew_max_quality", brew.rules.maxQuality());
            data.putInt("brew_interval", brew.rules.checkInterval());
        }
        clockSaved = true;
        data.putString("fluid", fluid); data.putInt("fluid_amount", fluidAmount); data.putString("recipe_id", recipeId);
        data.putInt("legacy_quality", legacyQuality); data.putInt("legacy_unit_time", legacyUnitTime); data.putInt("legacy_ageing", legacyAgeing);
    }
    @Override protected void loadProcess(CompoundTag data) {
        batchSerial++;
        brew.origin = BrewOrigin.UNKNOWN;
        brew.rules = BrewingSettings.DEFAULT.barrel();
        brew.restoreClock(0);
        clockSaved = true;
        if (data.getInt("barrel_version", 0) < 2) {
            legacy = pending != null || !outputs.isEmpty(); recoverInputs = !legacy && !inputs.isEmpty();
            legacyQuality = Math.clamp(data.getInt("quality", pending == null ? 2 : 1), 0, 6);
            legacyUnitTime = Math.clamp(data.getInt("unit_time", 2400), 1, Integer.MAX_VALUE / 6);
            legacyAgeing = Math.max(0, data.getInt("ageing", legacyUnitTime * legacyQuality)); return;
        }
        legacy = data.getBoolean("legacy_batch", false); recoverInputs = data.getBoolean("recover_inputs", false);
        brew.open = data.getBoolean("open", true); brew.quality = Math.clamp(data.getInt("quality", 0), 0, 6);
        brew.unitTime = Math.clamp(data.getInt("unit_time", 2400), 1, Integer.MAX_VALUE / 6); brew.remaining = Math.max(-1, data.getInt("brew_time", -1));
        fluid = data.getString("fluid", ""); fluidAmount = data.getInt("fluid_amount", 0); recipeId = data.getString("recipe_id", "");
        // Pre-snapshot saves used 4000 mB / six tiers / 97 ticks, even when not yet sealed.
        if (!legacy && (fluidAmount > 0 || brew.quality > 0)) {
            brew.rules = new BrewingSettings.Barrel(data.getInt("brew_capacity_mb", CAPACITY),
                    Math.max(brew.quality, data.getInt("brew_max_quality", 6)),
                    data.getInt("brew_interval", BarrelFermentation.INTERVAL));
        }
        // A sealed full barrel can be saved before its first fermentation check. Never date an active old batch on load.
        if (!legacy && !recoverInputs && !brew.open && (brew.quality > 0 || fluidAmount == capacity())) {
            brew.restoreClock(data.getInt("brew_check_in", 0));
            brew.origin = new BrewOrigin(data.getString("brewer_name", ""), brew.quality > 0 ? data.getInt("brew_year", 0) : 0);
        }
        legacyQuality = Math.clamp(data.getInt("legacy_quality", 0), 0, 6); legacyUnitTime = Math.clamp(data.getInt("legacy_unit_time", 2400), 1, Integer.MAX_VALUE / 6);
        legacyAgeing = Math.max(0, data.getInt("legacy_ageing", 0));
        if (fluidAmount < 0 || fluidAmount > brew.rules.capacityMb() || fluidAmount > 0 && fluid.isBlank()) throw new IllegalArgumentException("Invalid saved barrel fluid");
        if (!legacy && !recoverInputs && (inputs.size() > 4 || inputs.stream().anyMatch(item -> item.getAmount() > Math.min(16, item.getMaxStackSize())))) throw new IllegalArgumentException("Invalid saved barrel ingredients");
        if (!legacy && !recoverInputs && (pending != null || outputs.size() > 1 || outputs.stream().anyMatch(item -> item.getAmount() > 16)
                || (brew.quality > 0) != !outputs.isEmpty())) throw new IllegalArgumentException("Invalid saved barrel batch");
        renderDirty = true;
        ticker.wakeUp();
    }
}
