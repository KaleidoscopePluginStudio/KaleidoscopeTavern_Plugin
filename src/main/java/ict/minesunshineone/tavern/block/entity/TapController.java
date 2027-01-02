package ict.minesunshineone.tavern.block.entity;
import ict.minesunshineone.tavern.TavernIds;

import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kaleidoscope.lib.util.OwnedEntityCleanup;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import ict.minesunshineone.tavern.api.TapSink;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.fluid.FluidPort;
import net.kaleidoscope.lib.hud.BlockHudAccess;
import ict.minesunshineone.tavern.block.behavior.DrinkBehavior;
import ict.minesunshineone.tavern.block.behavior.BarrelBehavior;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import ict.minesunshineone.tavern.recipe.TapSources;
import ict.minesunshineone.tavern.recipe.TapRules;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import org.bukkit.*;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.data.type.Beehive;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.CauldronLevelChangeEvent;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.Set;

/** A 30-tick extraction rechecks both the source and the physical carrier before committing. */
public final class TapController extends WorkstationController {
    private final SleepingBlockEntityTicker<TapController> ticker =
            new SleepingBlockEntityTicker<>((level, pos, state, controller) -> controller.tick());

    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(ticker);
    }

    public static final int EXTRACTION_TICKS = 30;
    private boolean open;
    private boolean emptyTurn;
    private int elapsed;
    private boolean lavaDrip;
    private int legacyScheduleDelay;
    private boolean triggered;
    private boolean triggeredLoaded;
    private boolean busy;
    private long lifecycle;
    private UUID lastUser;
    private final ArrayDeque<Boolean> pendingPower=new ArrayDeque<>();
    private record Receiver(Item dropped, ImmutableBlockState placed, DrinkController storage) { }
    private record Flow(BarrelController barrel, TapSources.Source rule, BlockPos source, BlockData sourceData,
                        ImmutableBlockState sourceCustom, Receiver receiver, BlockData cauldron, TapSink.Session sink) { }
    private record Offer(ItemStack item, String block, Set<String> carriers, int quality, int remainingAfter, BooleanSupplier valid, BooleanSupplier commit) { }
    public TapController(BlockEntity entity, AddonPlugin plugin) { super(entity, plugin, "tap"); }
    public boolean isOpen() { return open; }
    public int elapsedTicks() { return elapsed; }
    public BarrelController attachedBarrel() {
        if (!validRoot()) return null;
        BlockPos source = blockEntity.pos.relative(facing().opposite());
        if (!owned(source)) return null;
        var attached = world().getBlockAt(source.x(), source.y(), source.z());
        var custom = CraftEngineBlocks.getCustomBlockState(attached);
        if (!BarrelBehavior.isBarrel(custom)) return null;
        return barrel(source, custom);
    }
    @Override public void onLoad(){
        lifecycle++;
        if (open || !pendingPower.isEmpty()) ticker.wakeUp(); else ticker.sleep();
        if (!triggeredLoaded) {
            var prop = blockEntity.blockState.<Boolean>getProperty("triggered");
            if (prop != null) {
                triggered = blockEntity.blockState.get(prop, false);
            }
            triggeredLoaded = true;
        }
    }
    @Override public void onUnload(){lifecycle++;}
    private World world() { return (World) blockEntity.world.world().platformWorld(); }
    private Location location() { return new Location(world(), blockEntity.pos.x() + 0.5, blockEntity.pos.y() + 0.5, blockEntity.pos.z() + 0.5); }
    private Direction facing() { return blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing"), Direction.NORTH); }
    private KaleidoscopeTavernPlugin tavern() { return (KaleidoscopeTavernPlugin) plugin; }
    private boolean validRoot(){return sourceOwned()&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    private BooleanSupplier scope(){
        var rootWorld=blockEntity.world;var state=blockEntity.blockState;long version=lifecycle,activation=plugin.activation(),generation=plugin.contentGeneration();
        var current=validRoot()?CraftEngineBlocks.getCustomBlockState(location().getBlock()):null;
        // CE can replace an equivalent state object on reload without replacing this controller.
        boolean same=current!=null&&(current==state||current.getNbtToSave().equals(state.getNbtToSave()));
        return ()->same&&validRoot()&&blockEntity.world==rootWorld&&blockEntity.blockState==state&&lifecycle==version&&plugin.activation()==activation&&plugin.contentGeneration()==generation
                &&!CraftEngine.instance().isReloading()&&CraftEngineBlocks.getCustomBlockState(location().getBlock())==current;
    }
    private boolean owned(BlockPos pos) {
        int cx = pos.x() >> 4, cz = pos.z() >> 4;
        return world().isChunkLoaded(cx, cz) && Bukkit.isOwnedByCurrentRegion(world(), cx, cz);
    }
    private static boolean isWaterlogged(ImmutableBlockState state) {
        // A neighboring custom block may use a non-Boolean legacy water flag.
        var property = state.getProperty("waterlogged");
        if (property == null) return false;
        Object value = state.get(property);
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }
    private BarrelController barrel(BlockPos attached, ImmutableBlockState state) {
        if (!BarrelBehavior.isBarrel(state)) return null;
        BlockPos root = BarrelBehavior.origin(world(), attached, state);
        if (!owned(root)) return null;
        ImmutableBlockState rootState = CraftEngineBlocks.getCustomBlockState(world().getBlockAt(root.x(), root.y(), root.z()));
        if (!BarrelBehavior.root(rootState)) return null;
        if (rootState.get(rootState.<Direction>getProperty("facing"), Direction.NORTH) != facing()) return null;
        if (!BarrelBehavior.root(state) && !BarrelBehavior.isTapPort(root, attached, facing())) return null;
        var entity = blockEntity.world.getBlockEntityAtIfLoaded(root);
        return entity == null ? null : entity.controller.get(BarrelController.class, 0);
    }
    private Flow flow() {
        BlockPos source = blockEntity.pos.relative(facing().opposite()), below = blockEntity.pos.below();
        if (!owned(source) || !owned(below)) return null;
        var attached = world().getBlockAt(source.x(), source.y(), source.z());
        var custom = CraftEngineBlocks.getCustomBlockState(attached);
        if (BarrelBehavior.isBarrel(custom)) {
            var barrel = barrel(source, custom);
            var receiver = barrel == null ? null : receiver(barrel.carriers());
            return receiver == null ? null : new Flow(barrel, null, source, attached.getBlockData(), custom, receiver, null, null);
        }
        BlockData sourceData = attached.getBlockData();
        boolean wet = custom == null ? sourceData instanceof Waterlogged water && water.isWaterlogged()
                : isWaterlogged(custom);
        String id = custom == null ? attached.getType().getKey().toString() : custom.owner().value().id().asString();
        var rule = tavern().tapSources().get(id, wet);
        if (rule == null) return null;
        if (rule.kind() == TapRules.Kind.WATER || rule.kind() == TapRules.Kind.LAVA) {
            String fluidId = rule.kind() == TapRules.Kind.LAVA ? "minecraft:lava" : "minecraft:water";
            if (rule.kind() == TapRules.Kind.LAVA && !tavern().infiniteLavaFromTap()) return null;
            for (TapSink sink : tavern().tapSinks()) {
                TapSink.Session session = sink.match(world(), below, fluidId);
                if (session != null) {
                    return new Flow(null, rule, source, sourceData, custom, null, null, session);
                }
            }
            var port = BlockControllers.existing(world(), below, FluidPort.Storage.class);
            if (port != null && port.insertExact(fluidId, FluidPort.BUCKET, true)) {
                return new Flow(null, rule, source, sourceData, custom, null, null, new TapSink.Session() {
                    @Override public boolean isValid() {
                        return BlockControllers.existing(world(), below, FluidPort.Storage.class) == port
                                && port.insertExact(fluidId, FluidPort.BUCKET, true);
                    }
                    @Override public boolean fill() { return port.insertExact(fluidId, FluidPort.BUCKET, false); }
                });
            }
        }
        var destination = world().getBlockAt(below.x(), below.y(), below.z());
        var receiver = receiver(Set.of(TavernIds.EMPTY_BOTTLE));
        if (receiver != null && receiver.dropped != null) receiver = null; // These source behaviors require a placed bottle.
        if (receiver != null && !tavern().allowsBottling(rule)) return null;
        boolean vanilla=CraftEngineBlocks.getCustomBlockState(destination)==null;
        TapRules.Target target = receiver != null ? TapRules.Target.EMPTY_BOTTLE : vanilla&&destination.getType() == Material.CAULDRON ? TapRules.Target.EMPTY_CAULDRON
                : vanilla&&destination.getType() == Material.WATER_CAULDRON ? TapRules.Target.WATER_CAULDRON : TapRules.Target.OTHER;
        int honey = sourceData instanceof Beehive hive ? hive.getHoneyLevel() : 0;
        int water = destination.getBlockData() instanceof Levelled level ? level.getLevel() : 0;
        if (!TapRules.matches(rule.kind(), honey, target, water, tavern().infiniteLavaFromTap())) return null;
        return new Flow(null, rule, source, sourceData, custom, receiver, receiver == null ? destination.getBlockData() : null, null);
    }
    private Item carrier(Set<String> accepted) {
        BlockPos below = blockEntity.pos.below();
        if (accepted.isEmpty() || !owned(below)) return null;
        var box = new org.bukkit.util.BoundingBox(below.x(), below.y(), below.z(), below.x() + 1, below.y() + 1, below.z() + 1);
        World world = world();
        if (BlockHudAccess.ownedSearchArea(world, below.x(), below.z(), below.x() + 1, below.z() + 1)) {
            for (org.bukkit.entity.Entity entity : world.getNearbyEntities(box, e -> e instanceof Item)) {
                Item item = (Item) entity;
                if (Bukkit.isOwnedByCurrentRegion(item) && item.isValid() && accepted.contains(Items.id(item.getItemStack()))) return item;
            }
            return null;
        }
        for (int x = Math.floorDiv(below.x() - 1, 16); x <= Math.floorDiv(below.x() + 1, 16); x++) {
            for (int z = Math.floorDiv(below.z() - 1, 16); z <= Math.floorDiv(below.z() + 1, 16); z++) {
                if (!world.isChunkLoaded(x, z) || !Bukkit.isOwnedByCurrentRegion(world, x, z)) continue;
                for (org.bukkit.entity.Entity entity : world.getChunkAt(x, z).getEntities()) {
                    if (entity instanceof Item item && Bukkit.isOwnedByCurrentRegion(item) && item.isValid()
                            && box.overlaps(item.getBoundingBox()) && accepted.contains(Items.id(item.getItemStack()))) return item;
                }
            }
        }
        return null;
    }
    private Receiver receiver(Set<String> accepted) {
        BlockPos below = blockEntity.pos.below();
        if (!owned(below)) return null;
        var block = world().getBlockAt(below.x(), below.y(), below.z());
        ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(block);
        if (state != null && accepted.contains(state.owner().value().id().asString())) {
            BlockEntity entity = blockEntity.world.getBlockEntityAtIfLoaded(below);
            DrinkController storage = entity == null ? null : entity.controller.get(DrinkController.class, 0);
            if (storage != null && !storage.pendingDelivery() && storage.contents().size() == 1) return new Receiver(null, state, storage);
        }
        Item dropped = carrier(accepted);
        return dropped == null ? null : new Receiver(dropped, null, null);
    }
    private boolean visual(boolean value) {
        if(!validRoot())return false;
        Property<Boolean> property = blockEntity.blockState.getProperty("open");
        changed();open=value;
        // Native extraction keeps its original scheduled deadline; the visual tick follows open/queued state.
        ticker.wakeUp();
        if (property != null) {
            var state = blockEntity.blockState.with(property, value);
            CraftEngineBlocks.place(location(), state, false);
            if(!validRoot())return false;
            if(CraftEngineBlocks.getCustomBlockState(location().getBlock())!=state){open=blockEntity.blockState.get(property,false);return false;}
            blockEntity.setBlockState(state);
        }
        return true;
    }
    @Override public void interact(Player player) {
        if(busy||!sourceOwned()||!Bukkit.isOwnedByCurrentRegion(player))return;
        busy=true;
        try{
            if(!outputs.isEmpty()){if(player.getInventory().getItemInMainHand().isEmpty())returnItems(player,outputs,outputs.size());else message(player,"有待取回的容器，请空手右键");return;}
            if (open) { resumeLegacySchedule(); close(); return; }
            start(player);
        }finally{busy=false;}
    }
    private void start(Player player) {
        if(!sourceOwned()||!outputs.isEmpty()||!owned(blockEntity.pos.below())||!owned(blockEntity.pos.relative(facing().opposite()))||player!=null&&!Bukkit.isOwnedByCurrentRegion(player))return;
        Location destination = location().subtract(0, 1, 0);
        Location source = location().add(facing().opposite().stepX(), 0, facing().opposite().stepZ());
        var current=scope();var origin=player==null?null:player.getLocation();
        BooleanSupplier contextValid=()->current.getAsBoolean()&&owned(blockEntity.pos.below())&&owned(blockEntity.pos.relative(facing().opposite()))
                &&(player==null||Bukkit.isOwnedByCurrentRegion(player)&&origin.equals(player.getLocation()));
        if(player!=null)for(var flag:new Flag[]{Flag.BREAK,Flag.PLACE,Flag.INTERACT}){
            if(!contextValid.getAsBoolean())return;
            boolean allowed=BukkitCraftEngine.instance().antiGriefProvider().test(player,flag,flag==Flag.INTERACT?source:destination);
            if(!contextValid.getAsBoolean())return;
            if(!allowed){message(player,"龙头来源或下方容器受到保护，无法取液");return;}
        }
        if(!contextValid.getAsBoolean())return;
        Flow flow = flow();
        emptyTurn = flow == null;
        lavaDrip = flow != null && (flow.barrel != null ? flow.barrel.outputId().equals(TavernIds.MOLOTOV) : flow.rule.lavaDrip());
        elapsed = 0; lastUser = player == null ? null : player.getUniqueId(); if(!current.getAsBoolean()||!visual(true))return;
        if (flow != null) scheduleExtraction(EXTRACTION_TICKS);
        world().playSound(location(), "minecraft:block.iron_trapdoor.open", org.bukkit.SoundCategory.BLOCKS, 1, 0.8f);
        if (emptyTurn && player != null) {
            player.sendActionBar(diagnoseEmptyTurn());
        }
    }

    private Component diagnoseEmptyTurn() {
        BlockPos source = blockEntity.pos.relative(facing().opposite());
        BlockPos below = blockEntity.pos.below();
        if (owned(source)) {
            var attached = world().getBlockAt(source.x(), source.y(), source.z());
            var custom = CraftEngineBlocks.getCustomBlockState(attached);
            if (BarrelBehavior.isBarrel(custom)) {
                var barrel = barrel(source, custom);
                if (barrel == null || barrel.quality() <= 0) {
                    return Component.translatable("message.kaleidoscope_tavern.barrel.tap_extract_not_brewing")
                            .fallback("酿造还未开始，无法取酒！");
                }
                if (barrel.outputId().isEmpty()) {
                    return Component.translatable("message.kaleidoscope_tavern.barrel.tap_extract_empty")
                            .fallback("酒桶已空，无法取酒！");
                }
                if (owned(below) && !world().getBlockAt(below.x(), below.y(), below.z()).getType().isAir()) {
                    return Component.translatable("message.kaleidoscope_tavern.barrel.tap_extract_invalid_container")
                            .fallback("无法将酒取到这个容器里！");
                }
                return Component.translatable("message.kaleidoscope_tavern.barrel.tap_extract_empty_container")
                        .fallback("你需要在下方放置一个容器来取酒！");
            }
        }
        return Component.translatable("message.kaleidoscope_tavern.tap.cannot_extract")
                .fallback("来源或下方容器不满足取液条件");
    }
    private void scheduleExtraction(int delay) {
        // The original block schedules one native tick per block type and position. Closing does
        // not cancel it; reopening while it is queued must not move its existing deadline.
        Object raw = blockEntity.blockState.customBlockState().minecraftState();
        LevelAccessorProxy.INSTANCE.scheduleTick$0(blockEntity.world.world().minecraftWorld(),
                LocationUtils.toBlockPos(blockEntity.pos), BlockStateUtils.getBlockOwner(raw), delay);
    }

    private void resumeLegacySchedule() {
        if (legacyScheduleDelay == 0 || !validRoot()) return;
        scheduleExtraction(legacyScheduleDelay);
        legacyScheduleDelay = 0;
        changed();
    }

    public void powerChanged(boolean powered) {
        if(!sourceOwned())return;
        if (busy) {
            if (pendingPower.isEmpty() || pendingPower.peekLast() != powered) pendingPower.addLast(powered);
            ticker.wakeUp();
            return;
        }
        busy=true;
        try{powerChangedNow(powered);}finally{busy=false;}
    }
    private void powerChangedNow(boolean powered) {
        if (!plugin.isEnabled()) return;
        var property = blockEntity.blockState.<Boolean>getProperty("triggered");
        boolean previous = property != null ? blockEntity.blockState.get(property, false) : this.triggered;
        if (previous == powered) return;
        var current=scope();
        var event = new BlockRedstoneEvent(location().getBlock(), previous ? 15 : 0, powered ? 15 : 0);
        Bukkit.getPluginManager().callEvent(event);
        if (!current.getAsBoolean()) return;
        powered = event.getNewCurrent() > 0;
        if (powered == previous) return;
        boolean start = TapRules.risingEdge(powered, previous) && !open;
        this.triggered = powered;
        this.triggeredLoaded = true;
        changed();
        if (property != null) {
            var next = blockEntity.blockState.with(property, powered);
            CraftEngineBlocks.place(location(), next, net.momirealms.craftengine.core.block.UpdateFlags.UPDATE_NONE, false);
            if(!validRoot()||CraftEngineBlocks.getCustomBlockState(location().getBlock())!=next)return;
            blockEntity.setBlockState(next);
        }
        if (start) start(null);
    }
    private void close() {
        if (!blockEntity.isValid()) { open = false; elapsed = 0; emptyTurn = false; return; }
        boolean updated=visual(false); elapsed = 0; emptyTurn = false;if(!updated)return;
        world().playSound(location(), "minecraft:block.iron_trapdoor.close", org.bukkit.SoundCategory.BLOCKS, 1, 0.8f);
    }
    @Override public void tick() {
        if (busy || !plugin.isEnabled()) return;
        if (!open && pendingPower.isEmpty()) { ticker.sleep(); return; }
        if(!sourceOwned())return;
        if (open) resumeLegacySchedule();
        int queued=pendingPower.size();for(int i=0;i<queued&&sourceOwned();i++)powerChanged(pendingPower.removeFirst());
        if(!outputs.isEmpty()){if(open){busy=true;try{close();}finally{busy=false;}}return;}
        if (!open || queued>0&&!sourceOwned()) return;
        busy=true;try{tickOpen();}finally{busy=false;}
    }
    private void tickOpen(){
        if (elapsed < EXTRACTION_TICKS) elapsed++;
        if (emptyTurn) {
            if (elapsed % 2 == 0 && plugin.features().enabled("tap-particles")) world().spawnParticle(Particle.CLOUD, location().subtract(0, 0.25, 0), 1, 0.1, 0.1, 0.1, 0.01);
            if (elapsed > 5) close();
            return;
        }
        if (elapsed <= 5 && plugin.features().enabled("tap-particles")) {
            world().spawnParticle(lavaDrip ? Particle.DRIPPING_LAVA : Particle.DRIPPING_WATER, location().subtract(0, 0.25, 0), 1);
        }
    }

    public void scheduledExtraction() {
        if (busy || !open || !validRoot()) return;
        busy = true;
        try {
            if (outputs.isEmpty()) finishExtraction();
            else close();
        }
        finally { busy = false; }
    }

    private void finishExtraction(){
        var destinationLocation = location().subtract(0, 1, 0);
        var world = world();
        UUID userId = lastUser;
        lastUser = null;
        close();
        if (!blockEntity.isValid()) return;
        Flow flow = flow();
        Offer[] committedOffer = {null};
        if (flow != null && transfer(flow, committedOffer)) {
            String sound = flow.cauldron == null && flow.sink == null ? "minecraft:block.brewing_stand.brew" : flow.rule.kind() == TapRules.Kind.LAVA ? "minecraft:block.lava.pop" : "minecraft:entity.axolotl.splash";
            world.playSound(destinationLocation, sound, org.bukkit.SoundCategory.BLOCKS, 1, 1);
            world.spawnParticle(Particle.WAX_OFF, destinationLocation, 10, 0.25, 0.25, 0.25, 0.1);
            if (userId != null && flow.barrel != null && committedOffer[0] != null) {
                Player actor = Bukkit.getPlayer(userId);
                if (actor != null && actor.isOnline()) {
                    Offer offer = committedOffer[0];
                    Component drinkName = ict.minesunshineone.tavern.item.TavernDataComponents.effectiveName(offer.item());
                    Component level = ict.minesunshineone.tavern.item.DrinkTooltipText.tier(offer.quality());
                    Component notice = offer.remainingAfter() > 0
                            ? Component.translatable("message.kaleidoscope_tavern.tap.extracted_remaining",
                                    drinkName, level, Component.text(offer.remainingAfter()))
                                    .fallback("接出 %s（%s），还剩 %s 瓶")
                            : Component.translatable("message.kaleidoscope_tavern.tap.extracted_empty",
                                    drinkName, level)
                                    .fallback("接出 %s（%s），桶已空");
                    SafeScheduler.runEntity(plugin, actor, () -> {
                        if (actor.isOnline() && actor.getWorld() == world) {
                            actor.sendActionBar(notice);
                        }
                    });
                }
            }
        }
    }
    private boolean validDropped(Receiver receiver, Set<String> accepted) {
        BlockPos below = blockEntity.pos.below();
        return receiver.dropped == null || Bukkit.isOwnedByCurrentRegion(receiver.dropped) && receiver.dropped.isValid()
                && accepted.contains(Items.id(receiver.dropped.getItemStack())) && receiver.dropped.getBoundingBox().overlaps(
                    new org.bukkit.util.BoundingBox(below.x(), below.y(), below.z(), below.x() + 1, below.y() + 1, below.z() + 1));
    }
    private boolean sourceMatches(Flow flow) {
        if (!owned(flow.source) || (flow.receiver != null && flow.rule != null && !tavern().allowsBottling(flow.rule))) return false;
        var source = world().getBlockAt(flow.source.x(), flow.source.y(), flow.source.z());
        return source.getBlockData().equals(flow.sourceData)&&Objects.equals(CraftEngineBlocks.getCustomBlockState(source),flow.sourceCustom)
                &&(flow.cauldron==null||flow.rule==null||flow.rule.kind()!=TapRules.Kind.LAVA||tavern().infiniteLavaFromTap());
    }
    private boolean commit(Flow flow) {
        if(!sourceMatches(flow))return false;
        var source = world().getBlockAt(flow.source.x(), flow.source.y(), flow.source.z());
        if (flow.rule.kind() == TapRules.Kind.HONEY) {
            var honey = (Beehive) flow.sourceData.clone();
            if (honey.getHoneyLevel() <= 0) return false;
            honey.setHoneyLevel(honey.getHoneyLevel() - 1);return DrinkController.setQuiet(source.getLocation(),flow.sourceData,honey);
        }
        return true;
    }
    private Offer offer(Flow flow) {
        if (flow.barrel != null) {
            var serving = flow.barrel.offerServing();
            return serving == null ? null : new Offer(serving.item(), Items.id(serving.item()), flow.barrel.carriers(),
                    serving.quality(), Math.max(0, serving.remaining() - 1),
                    ()->flow.barrel.validServing(serving), () -> flow.barrel.commitServing(serving));
        }
        ItemStack item = Items.create(flow.rule.item(), 1);
        if (item == null) return null;
        if (flow.rule.kind() == TapRules.Kind.WATER && item.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta)
            item.editMeta(org.bukkit.inventory.meta.PotionMeta.class, meta -> meta.setBasePotionType(org.bukkit.potion.PotionType.WATER));
        return new Offer(item, flow.rule.block(), Set.of(TavernIds.EMPTY_BOTTLE), 0, 0, ()->sourceMatches(flow), () -> commit(flow));
    }
    private boolean transfer(Flow flow, Offer[] committedOffer) {
        BooleanSupplier active=scope();
        if(!active.getAsBoolean()||!sourceMatches(flow))return false;
        var notifications=new ArrayList<Runnable>();boolean done=transfer(flow,active,notifications,committedOffer);
        if(done){
            if(flow.rule!=null&&flow.rule.kind()==TapRules.Kind.HONEY){
                var source=new Location(world(),flow.source.x(),flow.source.y(),flow.source.z());var honey=(Beehive)flow.sourceData.clone();honey.setHoneyLevel(honey.getHoneyLevel()-1);
                notifications.add(()->DrinkController.publish(source,flow.sourceData,honey));
            }
            for(var notification:notifications)try{notification.run();}catch(RuntimeException|LinkageError failure){plugin.getLogger().log(java.util.logging.Level.WARNING,"Tap source committed but a block notification failed",failure);}
        }
        return done;
    }
    private boolean transfer(Flow flow,BooleanSupplier active,List<Runnable> notifications,Offer[] committedOffer) {
        if (flow.sink != null) {
            BlockPos below = blockEntity.pos.below();
            if (!active.getAsBoolean() || !owned(below) || !flow.sink.isValid() || !commit(flow)) return false;
            return flow.sink.fill();
        }
        if (flow.cauldron != null) {
            BlockPos below = blockEntity.pos.below(); var destination = world().getBlockAt(below.x(), below.y(), below.z());
            BlockData result = Bukkit.createBlockData(flow.rule.kind() == TapRules.Kind.LAVA ? Material.LAVA_CAULDRON : Material.WATER_CAULDRON);
            if (result instanceof Levelled water) water.setLevel(3);
            var state = destination.getState(); state.setBlockData(result);
            var event = new CauldronLevelChangeEvent(destination, null, CauldronLevelChangeEvent.ChangeReason.UNKNOWN, state);
            if (!event.callEvent() || !active.getAsBoolean() || !owned(below) || !sourceMatches(flow) || !destination.getBlockData().equals(flow.cauldron)) return false;
            result = event.getNewState().getBlockData();
            if (!event.getNewState().update(true, true)) return false;
            if (!owned(below)||!destination.getBlockData().equals(result)) return false;
            if (!active.getAsBoolean()||!commit(flow)) { if(owned(below)&&destination.getBlockData().equals(result))destination.setBlockData(flow.cauldron, true); return false; }
            return true;
        }
        Receiver receiver = flow.receiver;
        Offer offer = offer(flow);
        if (offer == null) return false;
        BooleanSupplier ready=()->active.getAsBoolean()&&sourceMatches(flow)&&offer.valid.getAsBoolean();
        if(!ready.getAsBoolean())return false;
        ItemStack result = offer.item();
        BlockPos below = blockEntity.pos.below();
        if (!owned(below)) return false;
        var destination = world().getBlockAt(below.x(), below.y(), below.z());
        Set<String> accepted = offer.carriers();
        if (!validDropped(receiver, accepted)) return false;
        ItemStack carrier=receiver.dropped!=null?receiver.dropped.getItemStack().clone():receiver.storage.contents().getFirst().clone();
        if(receiver.storage!=null&&!receiver.storage.matches(receiver.placed,carrier))return false;
        var definition = CraftEngineBlocks.byId(Key.of(offer.block()));
        var behavior = definition == null ? null : definition.defaultState().behavior().getFirst(DrinkBehavior.class);
        boolean bottle = behavior != null;
        if (bottle && !behavior.storedItem.equals(Items.id(result))) return false;
        if (flow.barrel == null && !bottle) return false;
        if (bottle && (receiver.placed != null || destination.getType().isAir())) {
            // A placed receiver owns its direction. Keep a directional pack's configured default
            // for a loose carrier; a compact one takes the tap's actual horizontal direction.
            ImmutableBlockState next = receiver.storage == null ? definition.defaultState()
                    : receiver.storage.replacementState(definition.defaultState());
            if (next == null) return false;
            DrinkController filled;
            if (receiver.storage != null) {
                filled = receiver.storage.replaceWith(next, result, ready,
                        () -> ready.getAsBoolean() && offer.commit.getAsBoolean(), () -> recoverCarrier(carrier));
            } else {
                Direction direction = DrinkFacing.property(next);
                if (direction == null) direction = DrinkFacing.property(blockEntity.blockState);
                filled = DrinkController.placeWith(destination.getLocation(), next, direction, result, ready,
                        () -> TapTransfers.charge(receiver.dropped, carrier, ready, offer.commit));
            }
            if(filled==null)return false;
            committedOffer[0]=offer;
            var location=destination.getLocation();var placed=next;
            if(receiver.placed!=null)notifications.add(()->DrinkController.publish(location,receiver.placed,placed));
            else {BlockData old=Bukkit.createBlockData(Material.AIR),after=destination.getBlockData();notifications.add(()->DrinkController.publish(location,old,after));}
            return true;
        }
        Item[] offered={null};boolean done=false;var original=destination.getBlockData();
        try{
            Item produced=world().dropItem(location().subtract(0,1,0),result,item->{offered[0]=item;item.setPickupDelay(10);});
            BooleanSupplier outputValid=()->ready.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(produced)&&produced.isValid()&&produced.getItemStack().equals(result);
            if(!outputValid.getAsBoolean()||!validDropped(receiver,accepted))return false;
            if(receiver.dropped!=null)done=TapTransfers.charge(receiver.dropped,carrier,()->outputValid.getAsBoolean()&&owned(below)&&destination.getBlockData().equals(original),offer.commit);
            else if(receiver.storage.matches(receiver.placed,carrier)){
                done=receiver.storage.removeWith(outputValid,()->outputValid.getAsBoolean()&&offer.commit.getAsBoolean(),()->recoverCarrier(carrier));
                if(done){var location=destination.getLocation();var after=destination.getBlockData();notifications.add(()->DrinkController.publish(location,original,after));}
            }
            if(done)committedOffer[0]=offer;
            return done;
        }finally{if(!done&&offered[0]!=null)OwnedEntityCleanup.discard(offered[0],plugin.getLogger());}
    }
    private void recoverCarrier(ItemStack carrier){
        outputs.add(carrier.clone());changed();
    }
    @Override public boolean insert(ItemStack item) { return false; }
    @Override public boolean begin() { return false; }
    @Override protected void saveProcess(CompoundTag data) { data.putBoolean("tap_open", open); data.putBoolean("empty_turn", emptyTurn); data.putBoolean("lava_drip", lavaDrip); data.putInt("elapsed", elapsed);data.putBoolean("native_extraction", legacyScheduleDelay == 0);data.putBoolean("tap_triggered", triggered);data.putString("tap_power_edges",pendingPower.stream().map(value->value?"1":"0").collect(java.util.stream.Collectors.joining())); }
    @Override protected void loadProcess(CompoundTag data) {
        lifecycle++;
        var edges=new ArrayDeque<Boolean>();for(char value:data.getString("tap_power_edges","").toCharArray()){if(value!='0'&&value!='1')throw new IllegalArgumentException("Invalid saved tap power edge");edges.addLast(value=='1');}
        open=data.getBoolean("tap_open",false);emptyTurn=data.getBoolean("empty_turn",false);lavaDrip=data.getBoolean("lava_drip",false);elapsed=Math.clamp(data.getInt("elapsed",0),0,EXTRACTION_TICKS);pendingPower.clear();pendingPower.addAll(edges);
        if (data.containsKey("tap_triggered")) { triggered = data.getBoolean("tap_triggered", false); triggeredLoaded = true; }
        legacyScheduleDelay = !data.getBoolean("native_extraction", false) && open && !emptyTurn
                ? Math.max(1, EXTRACTION_TICKS - elapsed) : 0;
    }
}
