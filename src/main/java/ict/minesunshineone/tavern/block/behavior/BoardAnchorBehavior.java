package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.*;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.material.*;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.inventory.EquipmentSlot;

/** Invisible physical halves keep water independently, with source partner-loss behavior. */
public final class BoardAnchorBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    public BoardAnchorBehavior(BlockDefinition block){super(block,block.defaultState().getProperty("waterlogged"));}
    @Override public void initControllerId(int index){ }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return new BoardAnchorPart(entity);}
    private static BoardAnchorPart partAt(Object level,Object blockPos){
        if(!LevelProxy.CLASS.isInstance(level)||blockPos==null)return null;
        var world=LevelProxy.INSTANCE.getWorld(level);var pos=LocationUtils.fromBlockPos(blockPos);
        if(world==null||!world.isChunkLoaded(pos.x()>>4,pos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return null;
        var storage=BukkitAdaptor.adapt(world).storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(pos,false);
        return entity==null?null:entity.controller.get(BoardAnchorPart.class,0);
    }
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){
        if(context.getPlayer()==null||context.isSecondaryUseActive())return InteractionResult.PASS;
        var pos=context.getClickedPos();return BoardAnchors.interact(new org.bukkit.Location((org.bukkit.World)context.getLevel().platformWorld(),pos.x(),pos.y(),pos.z()),(org.bukkit.entity.Player)context.getPlayer().platformPlayer(),context.getHand()==net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND?EquipmentSlot.HAND:EquipmentSlot.OFF_HAND);
    }
    @Override public Item itemToPickup(World world,BlockPos pos,ImmutableBlockState state,net.momirealms.craftengine.core.entity.player.Player player){return BoardAnchors.item(new org.bukkit.Location((org.bukkit.World)world.platformWorld(),pos.x(),pos.y(),pos.z()));}
    @Override public Object updateShape(Object block,Object[] args){
        Object original=super.updateShape(block,args);var state=BlockStateUtils.getOptionalCustomBlockState(original).orElse(null);if(state==null)return original;
        var half=state.<DoubleBlockHalf>getProperty("half");
        if(half!=null){
            boolean lower=state.get(half)==DoubleBlockHalf.LOWER;
            if(DirectionUtils.fromNMSDirection(args[updateShape$direction])!=(lower?Direction.UP:Direction.DOWN))return original;
            var neighbor=BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
            return neighbor!=null&&neighbor.owner().value()==blockDefinition&&neighbor.get(half)!=state.get(half)?original:BlocksProxy.AIR$defaultState;
        }
        var self=partAt(args[updateShape$level],args[updateShape$blockPos]);if(self==null)return original;
        boolean lower=!self.upper();
        Direction updatedDir=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if(updatedDir!=(lower?Direction.UP:Direction.DOWN))return original;
        var neighbor=BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        if(neighbor==null||neighbor.owner().value()!=blockDefinition)return BlocksProxy.AIR$defaultState;
        Object partnerPos=lower?LocationUtils.above(args[updateShape$blockPos]):LocationUtils.below(args[updateShape$blockPos]);
        var partner=partAt(args[updateShape$level],partnerPos);
        return partner!=null&&partner.upper()!=self.upper()?original:BlocksProxy.AIR$defaultState;
    }
    @Override public Object playerWillDestroy(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);if(state==null)return args[2];
        var half=state.<DoubleBlockHalf>getProperty("half");
        if(half!=null)return DoublePartDecoration.destroy(blockDefinition,half,args);
        var self=partAt(args[0],args[1]);if(self==null||!self.upper())return args[2];
        var player=ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if(!Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()!=GameMode.CREATIVE)return args[2];
        Object below=LocationUtils.below(args[1]);var pos=LocationUtils.fromBlockPos(below);var world=LevelProxy.INSTANCE.getWorld(args[0]);
        if(!Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return args[2];
        var lower=BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(args[0],below)).orElse(null);
        var lowerPart=partAt(args[0],below);
        if(lower==null||lower.owner().value()!=blockDefinition||lowerPart==null||lowerPart.upper())return args[2];
        boolean wet=FluidStateProxy.INSTANCE.getType(BlockGetterProxy.INSTANCE.getFluidState(args[0],below))==FluidsProxy.WATER;
        LevelWriterProxy.INSTANCE.setBlock(args[0],below,wet?BlocksProxy.WATER$defaultState:BlocksProxy.AIR$defaultState,UpdateFlags.UPDATE_NEIGHBORS|UpdateFlags.UPDATE_CLIENTS|UpdateFlags.UPDATE_SUPPRESS_DROPS);
        LevelUtils.levelEvent(args[0],args[3],WorldEvents.BLOCK_BREAK_EFFECT,below,lower.customBlockState().registryId());
        return args[2];
    }
}
