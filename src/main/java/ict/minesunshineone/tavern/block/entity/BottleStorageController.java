package ict.minesunshineone.tavern.block.entity;

import net.kaleidoscope.lib.recipe.ItemPolicy;
import ict.minesunshineone.tavern.TavernIds;

import ict.minesunshineone.tavern.block.entity.render.BottleStorageContents;
import ict.minesunshineone.tavern.item.*;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import ict.minesunshineone.tavern.recipe.CabinetItems;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.util.PreparedPlayerOutput;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.*;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import net.kaleidoscope.lib.compat.GameRuleCompat;
import org.bukkit.entity.Player;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.block.*;
import org.bukkit.inventory.*;
import org.bukkit.util.Vector;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Source bottle cells share persistence and guarded dispensing without opening a chest GUI. */
public final class BottleStorageController extends BlockEntityController {
    private static final Set<BottleStorageController> LOADED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final int[] EMPTY_SLOTS = new int[0];
    private final KaleidoscopeTavernPlugin plugin;
    private final Key profile;
    private final boolean comparator;
    private final BottleStorageKind kind;
    private final int size;
    private final int[] slots;
    private final ItemStack[] items;
    private final int[] epochs;
    private record Removed(ItemStack item, int epoch, long tick) { }
    private record Admission(Key id, int epoch, long tick) { }
    private final Removed[] removed;
    private final Admission[] admitted;
    private final Object container;
    private final Inventory inventory;
    private final BottleStorageContents contents;
    private boolean busy,destroyed,dirty=true,powered,poweredLoaded;
    private Boolean pendingPower;
    private long version=-1,contentVersion=-1,revision;
    private int lastSignal=-1,reservedSlot=-1;
    private ItemStack reserved=ItemStack.empty();
    private UUID particleWorld;
    public BottleStorageController(BlockEntity entity,KaleidoscopeTavernPlugin plugin,Key profile,boolean comparator,boolean automation,BottleStorageKind kind) {
        super(entity);this.plugin=plugin;this.profile=profile;this.comparator=comparator;this.kind=kind;size=kind.slots;
        slots=new int[size];for(int i=0;i<size;i++)slots[i]=i;
        items=new ItemStack[size];epochs=new int[size];removed=new Removed[size];admitted=new Admission[size];Arrays.fill(items,ItemStack.empty());contents=new BottleStorageContents(plugin,entity.pos,profile,kind);
        container=automation?CraftEngine.instance().platform().createContainer(new Container()):null;inventory=container==null?null:CraftInventoryProxy.INSTANCE.newInstance(container);
    }
    private org.bukkit.World world(){return (org.bukkit.World)blockEntity.world.world().platformWorld();}
    private Location location(){return new Location(world(),blockEntity.pos.x()+.5,blockEntity.pos.y()+.5,blockEntity.pos.z()+.5);}
    private boolean valid(){return !destroyed&&plugin.cabinetItems().active()&&blockEntity.world!=null&&blockEntity.isValid()&&world().isChunkLoaded(blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world(),blockEntity.pos.x()>>4,blockEntity.pos.z()>>4)&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState;}
    private boolean owned(){return !busy&&valid();}
    public Object container(){return owned()?container:null;}
    public int signal(){int count=0;for(ItemStack item:items)if(!item.isEmpty())count++;return count;}
    public int capacity(){return size;}
    public BottleStorageKind kind(){return kind;}
    public List<ItemStack> storedItems(){
        List<ItemStack> result=new ArrayList<>(size);
        for(ItemStack item:items)if(!item.isEmpty())result.add(copy(item));
        return result;
    }
    private static ItemStack copy(ItemStack item){return item.isEmpty()?ItemStack.empty():ItemStackUtils.ensureCraftItemStack(item.clone());}
    private void changed(){dirty=true;revision++;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);particles();if(!busy)sync();}
    private void particles(){if(kind==BottleStorageKind.CIRCULAR&&particleWorld!=null)plugin.circularRackParticles().update(particleWorld,blockEntity.pos,this,!destroyed&&signal()>0);}
    private void set(int slot,ItemStack item){items[slot]=copy(item);epochs[slot]++;removed[slot]=null;admitted[slot]=null;changed();}
    public net.momirealms.craftengine.core.entity.player.InteractionResult interact(Player player,int slot) {
        var pass=net.momirealms.craftengine.core.entity.player.InteractionResult.PASS;
        if(!owned()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world()||slot<0||slot>=size)return pass;
        long palette=plugin.cabinetItems().version();ItemStack held=copy(player.getInventory().getItemInMainHand());boolean insert=!held.isEmpty();
        if(insert&&plugin.cabinetItems().kind(profile,held)==CabinetItems.Kind.NONE){player.sendActionBar(Component.translatable(plugin.cabinetItems().bottle(held)?"message.kaleidoscope_tavern.rack.irregular":"message.kaleidoscope_tavern.rack.not_drink"));return net.momirealms.craftengine.core.entity.player.InteractionResult.FAIL;}
        if(insert&&!items[slot].isEmpty()||!insert&&items[slot].isEmpty())return pass;
        if(insert&&held.asOne().serializeAsBytes().length>2_250_000)return net.momirealms.craftengine.core.entity.player.InteractionResult.FAIL;
        ItemStack before=copy(items[slot]),result=insert?copy(player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1)):copy(before),stored=insert?copy(held.asOne()):ItemStack.empty();var snapshot=Arrays.stream(items).map(BottleStorageController::copy).toArray(ItemStack[]::new);
        var sourceWorld=blockEntity.world;var state=blockEntity.blockState;long serial=revision;Location origin=location();
        java.util.function.BooleanSupplier same=()->valid()&&blockEntity.world==sourceWorld&&blockEntity.blockState==state&&revision==serial&&Arrays.equals(items,snapshot)&&plugin.cabinetItems().version()==palette;
        busy=true;boolean committed;
        try{committed=PreparedPlayerOutput.replaceHand(player,EquipmentSlot.HAND,held,result,List.of(),plugin,
                ()->same.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld()&&BukkitCraftEngine.instance().antiGriefProvider().test(player,Flag.INTERACT,origin)&&same.getAsBoolean(),
                ()->{if(!same.getAsBoolean())return false;items[slot]=stored;epochs[slot]++;removed[slot]=null;admitted[slot]=null;return true;});}
        finally{busy=false;}
        if(!committed){drainPendingPower();return net.momirealms.craftengine.core.entity.player.InteractionResult.SUCCESS_AND_CANCEL;}
        changed();
        drainPendingPower();
        if(valid()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin,insert?"minecraft:block.stone.place":"minecraft:entity.item_frame.remove_item",1,1);
        return net.momirealms.craftengine.core.entity.player.InteractionResult.SUCCESS_AND_CANCEL;
    }
    public void powerChanged(boolean next) {
        if(busy){pendingPower=next;return;}if(!owned())return;
        var property=blockEntity.blockState.<Boolean>getProperty("powered");
        boolean previous=property!=null?blockEntity.blockState.get(property):powered;
        if(previous==next)return;
        busy=true;
        try {
            var event=new BlockRedstoneEvent(location().getBlock(),previous?15:0,next?15:0);event.callEvent();if(!valid())return;
            next=event.getNewCurrent()>0;if(previous==next)return;
            powered=next;poweredLoaded=true;
            if(property!=null) {
                var state=blockEntity.blockState.with(property,next);
                if(!LevelWriterProxy.INSTANCE.setBlock(blockEntity.world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),state.customBlockState().minecraftState(),UpdateFlags.UPDATE_CLIENTS))return;
                if(valid())blockEntity.setBlockState(state);
            }
            changed();
            if(CellarRules.rising(previous,next))emit();
        } finally {busy=false;}
        sync();
        drainPendingPower();
    }
    private void drainPendingPower() {
        while(pendingPower!=null&&owned()){boolean value=pendingPower;pendingPower=null;powerChanged(value);}
    }
    private void emit() {
        if(!valid()||CraftEngine.instance().isReloading())return;
        var candidates=new ArrayList<Integer>();for(int slot=0;slot<size;slot++)if(items[slot].getAmount()==1&&plugin.cabinetItems().bottle(items[slot]))candidates.add(slot);
        if(candidates.isEmpty())return;
        int slot=candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));ItemStack original=copy(items[slot]);String id=Items.id(original);
        if(!ItemPolicy.special(id)||(!id.equals(TavernIds.MOLOTOV)&&!plugin.effectProfiles().contains(id)))return;
        Direction facing=blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing"));
        var shot=kind.launch(facing,ThreadLocalRandom.current().nextDouble());
        Location origin=location(),spawn=origin.clone().add(shot.x(),shot.y(),shot.z());
        if(!Bukkit.isOwnedByCurrentRegion(spawn))return;
        Vector velocity=new Vector(shot.vx(),shot.vy(),shot.vz());
        reserved=original;reservedSlot=slot;set(slot,ItemStack.empty());long serial=revision;var state=blockEntity.blockState;boolean launched=false;
        try {
            var event=new BlockDispenseEvent(origin.getBlock(),original.clone(),velocity);event.callEvent();
            java.util.function.BooleanSupplier unchanged=()->valid()&&revision==serial&&blockEntity.blockState==state;
            if(event.isCancelled()||!unchanged.getAsBoolean())return;
            ItemStack emitted=event.getItem().asOne();Vector movement=event.getVelocity();
            if(emitted.isEmpty()||!finite(movement)||!emitted.isSimilar(original)&&plugin.cabinetItems().kind(profile,emitted)==CabinetItems.Kind.NONE)return;
            String emittedId=Items.id(emitted);
            if(emittedId.equals(TavernIds.MOLOTOV))launched=plugin.molotovs()!=null&&plugin.molotovs().launchFromBlock(spawn,emitted,movement,unchanged);
            else if(plugin.cabinetItems().bottle(emitted)&&plugin.effectProfiles().contains(emittedId))launched=DrinkSplash.launch(plugin,spawn,emitted,DrinkData.quality(emitted),movement,unchanged);
            if(launched&&!emittedId.equals(TavernIds.MOLOTOV))origin.getWorld().playSound(origin,plugin.bottlePopSound(profile),.9f,1);
        } finally {
            reserved=ItemStack.empty();reservedSlot=-1;
            if(!launched) {
                if(!destroyed&&items[slot].isEmpty())set(slot,original);
                else if(Bukkit.isOwnedByCurrentRegion(origin)&&origin.getWorld().isChunkLoaded(origin.getBlockX()>>4,origin.getBlockZ()>>4)
                        &&(!destroyed||GameRuleCompat.blockDrops(origin.getWorld())))origin.getWorld().dropItem(origin,original);
            }
            changed();
        }
    }
    private static boolean finite(Vector vector){return Double.isFinite(vector.getX())&&Double.isFinite(vector.getY())&&Double.isFinite(vector.getZ());}
    public static void clearLoaded() { LOADED.clear(); }
    public static void refreshAll() {
        for (BottleStorageController controller : LOADED) {
            controller.scheduleRefresh();
        }
    }
    private void scheduleRefresh() {
        if (destroyed || blockEntity.world == null || !blockEntity.isValid()) {
            LOADED.remove(this);
            return;
        }
        org.bukkit.World w = world();
        int cx = blockEntity.pos.x() >> 4;
        int cz = blockEntity.pos.z() >> 4;
        if (w.isChunkLoaded(cx, cz) && Bukkit.isOwnedByCurrentRegion(w, cx, cz)) {
            dirty = true;
            sync();
        } else {
            SafeScheduler.runRegion(plugin, w, cx, cz, () -> {
                if (!destroyed && blockEntity.isValid()) {
                    dirty = true;
                    sync();
                }
            });
        }
    }
    private void sync() {
        if(!dirty&&version==plugin.cabinetItems().version()&&contentVersion==plugin.contentGeneration()||!owned()||CraftEngine.instance().isReloading())return;
        if(version!=plugin.cabinetItems().version()||contentVersion!=plugin.contentGeneration()){version=plugin.cabinetItems().version();contentVersion=plugin.contentGeneration();contents.invalidate();}
        long before=revision;int signal=signal();
        if(comparator&&signal!=lastSignal){lastSignal=signal;LevelProxy.INSTANCE.updateNeighbourForOutputSignal(blockEntity.world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos),BlockStateUtils.getBlockOwner(blockEntity.blockState.customBlockState().minecraftState()));}
        if(!owned())return;contents.rebuild(items,blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing")));dirty=before!=revision;
    }
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(contents.display);}
    @Override public void preBlockStateChange(ImmutableBlockState state){
        dirty=true;
        if(state!=null&&!busy&&!destroyed&&plugin.cabinetItems().active()&&blockEntity.world!=null&&blockEntity.isValid()&&!CraftEngine.instance().isReloading()) {
            int cx=blockEntity.pos.x()>>4,cz=blockEntity.pos.z()>>4;
            if(world().isChunkLoaded(cx,cz)&&Bukkit.isOwnedByCurrentRegion(world(),cx,cz)) {
                contents.rebuild(items,state.get(state.<Direction>getProperty("facing")));
                dirty=false;
            }
        }
    }
    @Override public void onLoad(){
        LOADED.add(this);contents.display.activate();dirty=true;
        if(!poweredLoaded&&blockEntity.world!=null){
            var property=blockEntity.blockState.<Boolean>getProperty("powered");
            powered=property!=null?blockEntity.blockState.get(property):SignalGetterProxy.INSTANCE.hasNeighborSignal(blockEntity.world.world().minecraftWorld(),LocationUtils.toBlockPos(blockEntity.pos));
            poweredLoaded=true;
        }
        if(kind==BottleStorageKind.CIRCULAR){particleWorld=world().getUID();particles();}sync();
    }
    @Override public void onUnload(){LOADED.remove(this);contents.display.deactivate();if(particleWorld!=null){plugin.circularRackParticles().update(particleWorld,blockEntity.pos,this,false);particleWorld=null;}Arrays.fill(removed,null);Arrays.fill(admitted,null);}
    @Override public void onRemove(){if(destroyed)return;destroyed=true;onUnload();ItemStack[] drops=Arrays.stream(items).map(BottleStorageController::copy).toArray(ItemStack[]::new);Arrays.fill(items,ItemStack.empty());if(blockEntity.world!=null&&GameRuleCompat.blockDrops(world()))for(var item:drops)if(!item.isEmpty())world().dropItem(location(),item);}
    @Override public void saveCustomData(CompoundTag tag){var data=new CompoundTag();data.putInt("version",1);data.putBoolean("powered",powered);for(int slot=0;slot<size;slot++){var item=slot==reservedSlot&&!reserved.isEmpty()?reserved:items[slot];if(!item.isEmpty())data.putString("slot"+slot,Items.encodeBytes(item));}tag.put(kind.dataKey,data);}
    @Override public void loadCustomData(CompoundTag tag) {
        if(busy)throw new IllegalStateException("Cannot replace bottle inventory during an item transfer");
        var data=tag.getCompound(kind.dataKey);if(data==null)return;if(data.getInt("version",0)!=1)throw new IllegalArgumentException("Unknown bottle storage data version");var restored=new ItemStack[size];
        if(data.containsKey("powered")){powered=data.getBoolean("powered",false);poweredLoaded=true;}
        for(int slot=0;slot<size;slot++){String value=data.getString("slot"+slot,"");restored[slot]=value.isEmpty()?ItemStack.empty():copy(Items.decodeBytes(value));}
        System.arraycopy(restored,0,items,0,size);for(int slot=0;slot<size;slot++)epochs[slot]++;Arrays.fill(removed,null);Arrays.fill(admitted,null);dirty=true;particles();if(LOADED.contains(this))sync();
    }
    private final class Container implements BukkitContainer,WorldlyContainer,InventoryHolder {
        @Override public int containerSize(){return size;}
        @Override public boolean isEmpty(){return !owned()||Arrays.stream(items).allMatch(ItemStack::isEmpty);}
        @Override public Item getItem(int slot){return owned()&&slot>=0&&slot<size&&!items[slot].isEmpty()?ItemStackUtils.wrap(items[slot]):Item.empty();}
        @Override public Item removeItem(int slot,int amount){
            if(!owned()||slot<0||slot>=size||amount<=0||items[slot].isEmpty())return Item.empty();
            var before=copy(items[slot]);int count=Math.min(amount,before.getAmount());
            items[slot]=copy(before.asQuantity(before.getAmount()-count));epochs[slot]++;admitted[slot]=null;
            removed[slot]=new Removed(before,epochs[slot],world().getGameTime());
            changed();
            return ItemStackUtils.wrap(before.asQuantity(count));
        }
        @Override public Item removeItemNoUpdate(int slot){return removeItem(slot,Integer.MAX_VALUE);}
        @Override public void setItem(int slot,Item value) {
            if(!owned()||slot<0||slot>=size)return;ItemStack item=value.isEmpty()?ItemStack.empty():copy((ItemStack)value.platformItem());long now=world().getGameTime();var rollback=removed[slot];
            if(rollback!=null&&rollback.tick==now&&rollback.epoch==epochs[slot]&&item.equals(rollback.item)){set(slot,item);return;}if(item.isEmpty()){set(slot,item);return;}
            if(item.getAmount()>1)throw new IllegalArgumentException("Bottle storage cells hold one item");Key id=value.id();var admission=admitted[slot];
            boolean allowed=plugin.cabinetItems().classify(profile,value)!=CabinetItems.Kind.NONE||admission!=null&&admission.tick==now&&admission.epoch==epochs[slot]&&admission.id.equals(id)||!items[slot].isEmpty()&&Items.key(items[slot]).equals(id);
            if(!allowed)throw new IllegalArgumentException("Invalid stored bottle");set(slot,item);
        }
        @Override public int maxStackSize(){return 1;}
        @Override public void setMaxStackSize(int size){ }
        @Override public void setChanged(){if(owned())changed();}
        @Override public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player){return owned();}
        @Override public void clearContent(){if(owned())for(int slot=0;slot<size;slot++)set(slot,ItemStack.empty());}
        @Override public List<Item> contents(){var result=new ArrayList<Item>();for(int slot=0;slot<size;slot++)result.add(getItem(slot));return result;}
        @Override public WorldPosition position(){return blockEntity.world==null?null:new WorldPosition(blockEntity.world.world(),blockEntity.pos.x(),blockEntity.pos.y(),blockEntity.pos.z());}
        @Override public int[] getSlotsForFace(Direction side){return owned()?slots:EMPTY_SLOTS;}
        @Override public boolean canPlaceItem(int slot,Item item){if(!owned()||slot<0||slot>=size||!items[slot].isEmpty()||item.isEmpty()||plugin.cabinetItems().classify(profile,item)==CabinetItems.Kind.NONE)return false;admitted[slot]=new Admission(item.id(),epochs[slot],world().getGameTime());return true;}
        @Override public boolean canPlaceItemThroughFace(int slot,Item item,Direction side){return canPlaceItem(slot,item);}
        @Override public boolean canTakeItemThroughFace(int slot,Item item,Direction side){return owned()&&slot>=0&&slot<size&&items[slot].getAmount()==1;}
        @Override public void onOpen(HumanEntity player){ }
        @Override public void onClose(HumanEntity player){ }
        @Override public List<HumanEntity> getViewers(){return List.of();}
        @Override public InventoryHolder getOwner(){return this;}
        @Override public Inventory getInventory(){return inventory;}
    }
}
