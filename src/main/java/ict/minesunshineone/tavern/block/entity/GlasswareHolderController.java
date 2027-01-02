package ict.minesunshineone.tavern.block.entity;
import ict.minesunshineone.tavern.TavernIds;

import ict.minesunshineone.tavern.block.entity.render.GlasswareHolderContents;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.util.PreparedPlayerOutput;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.*;

/** Four one-cup cells, with the source's creative insertion and one-at-a-time extraction. */
public final class GlasswareHolderController extends BlockEntityController {
    private static final Set<GlasswareHolderController> LOADED = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final String CUP=TavernIds.EMPTY_GLASSWARE;
    private final KaleidoscopeTavernPlugin plugin;
    private final ItemStack[] items=new ItemStack[4];
    private final GlasswareHolderContents contents;
    private boolean busy,destroyed,dirty=true;
    private long version=Long.MIN_VALUE;
    public GlasswareHolderController(BlockEntity entity,KaleidoscopeTavernPlugin plugin){super(entity);this.plugin=plugin;Arrays.fill(items,ItemStack.empty());contents=new GlasswareHolderContents(plugin,entity.pos);}
    public int capacity(){return items.length;}
    public List<ItemStack> storedItems(){return StorageControllerSupport.storedItems(items);}
    private org.bukkit.World world(){return StorageControllerSupport.world(blockEntity);}
    private Location location(){return StorageControllerSupport.center(blockEntity);}
    private boolean exists(){return StorageControllerSupport.isEntityLive(blockEntity,destroyed);}
    private boolean valid(){return plugin.isEnabled()&&!CraftEngine.instance().isReloading()&&exists();}
    private static ItemStack copy(ItemStack value){return StorageControllerSupport.copy(value);}
    private void changed(){dirty=true;if(blockEntity.world!=null)blockEntity.world.blockEntityChanged(blockEntity.pos);}
    public InteractionResult interact(Player player,int slot) {
        if(busy||!valid()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=world()||slot<0||slot>3)return InteractionResult.PASS;
        ItemStack held=copy(player.getInventory().getItemInMainHand());
        var transfer=GlasswareHolderRules.transfer(items[slot].isEmpty()?0:items[slot].getAmount(),held.isEmpty()?0:held.getAmount(),!held.isEmpty()&&Items.id(held).equals(CUP),player.getGameMode()==GameMode.CREATIVE);
        if(transfer.action()==GlasswareHolderRules.Action.PASS)return InteractionResult.PASS;
        if(transfer.action()==GlasswareHolderRules.Action.OCCUPIED)return InteractionResult.SUCCESS_AND_CANCEL;
        boolean insert=transfer.action()==GlasswareHolderRules.Action.PUT;
        if(insert&&held.asOne().serializeAsBytes().length>2_250_000)return InteractionResult.FAIL;
        ItemStack before=copy(items[slot]);var snapshot=StorageControllerSupport.snapshot(items);
        ItemStack hand=copy((insert?held:before).asQuantity(transfer.hand()));
        ItemStack stored=copy((insert?held:before).asQuantity(transfer.stored()));var sourceWorld=blockEntity.world;var state=blockEntity.blockState;Location origin=location();
        java.util.function.BooleanSupplier same=()->valid()&&blockEntity.world==sourceWorld&&blockEntity.blockState==state&&Arrays.equals(items,snapshot);
        busy=true;boolean committed;
        try{committed=PreparedPlayerOutput.replaceHand(player,org.bukkit.inventory.EquipmentSlot.HAND,held,hand,List.of(),plugin,
                ()->same.getAsBoolean()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld()&&BukkitCraftEngine.instance().antiGriefProvider().test(player,Flag.INTERACT,origin)&&same.getAsBoolean(),
                ()->{if(!same.getAsBoolean())return false;items[slot]=stored;return true;});}
        finally{busy=false;}
        if(!committed)return InteractionResult.SUCCESS_AND_CANCEL;changed();sync();
        if(valid()&&Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin,"minecraft:block.amethyst_block.place",1,1);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }
    public static void clearLoaded() { LOADED.clear(); }
    public static void refreshAll() {
        for (GlasswareHolderController controller : LOADED) {
            controller.scheduleRefresh();
        }
    }
    private void scheduleRefresh() {
        StorageControllerSupport.scheduleRefresh(plugin, blockEntity, destroyed, () -> LOADED.remove(this), () -> {
            if (!destroyed && blockEntity.isValid()) {
                dirty = true;
                sync();
            }
        });
    }
    private void sync(){long current=plugin.contentGeneration();if(!dirty&&version==current||!valid())return;version=current;contents.rebuild(items,current);dirty=false;}
    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(contents.display);}
    @Override public void onLoad(){LOADED.add(this);contents.display.activate();dirty=true;sync();}
    @Override public void onUnload(){LOADED.remove(this);contents.display.deactivate();}
    @Override public void onRemove(){if(destroyed)return;destroyed=true;LOADED.remove(this);contents.display.deactivate();ItemStack[] drops=StorageControllerSupport.snapshot(items);Arrays.fill(items,ItemStack.empty());if(blockEntity.world!=null&&net.kaleidoscope.lib.compat.GameRuleCompat.blockDrops(world()))for(var item:drops)if(!item.isEmpty())world().dropItem(location(),item);}
    @Override public void saveCustomData(CompoundTag tag){var data=new CompoundTag();data.putInt("version",1);StorageControllerSupport.saveSlots(data,items);tag.put("tavern_glassware_holder",data);}
    @Override public void loadCustomData(CompoundTag tag) {
        if(busy)throw new IllegalStateException("Cannot replace cup cells during a transfer");
        var data=tag.getCompound("tavern_glassware_holder");if(data==null)return;if(data.getInt("version",0)!=1)throw new IllegalArgumentException("Unknown glassware holder data version");
        var restored=StorageControllerSupport.loadSlots(data,4);
        System.arraycopy(restored,0,items,0,4);dirty=true;if(LOADED.contains(this))sync();
    }
}
