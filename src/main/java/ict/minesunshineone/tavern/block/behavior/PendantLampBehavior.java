package ict.minesunshineone.tavern.block.behavior;

import net.kaleidoscope.lib.block.BlockControllers;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviorFactory;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/** Source pendant placement starts at the upper cell and creates its lit half below. */
public final class PendantLampBehavior extends BukkitBlockBehavior {
    public final Property<DoubleBlockHalf> half;
    private final Property<Direction> facing;
    private final Property<String> axis;
    public PendantLampBehavior(BlockDefinition definition,ConfigSection config){
        super(definition);half=BlockBehaviorFactory.getProperty(config.path(),definition,"half",DoubleBlockHalf.class);
        axis=definition.defaultState().getProperty("lamp_axis");
        facing=axis==null?definition.defaultState().getProperty("facing"):null;
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        var world=context.getLevel();var pos=context.getClickedPos();
        BlockPos below=pos.below();
        if(pos.y()<=world.worldHeight().getMinBuildHeight()||!world.getBlock(below).canBeReplaced(context))return null;
        if(world.platformWorld() instanceof org.bukkit.World bukkit){
            if(!BlockControllers.owned(bukkit,below))return null;
            if(context.getPlayer()!=null&&!BukkitCraftEngine.instance().antiGriefProvider().test(
                    (Player)context.getPlayer().platformPlayer(),Flag.PLACE,new Location(bukkit,below.x(),below.y(),below.z())))return null;
        }
        ImmutableBlockState placed=state.with(half,DoubleBlockHalf.UPPER);
        if(axis!=null)return placed.with(axis,context.getHorizontalDirection().axis()==Direction.Axis.X?"x":"z");
        return facing==null?placed:placed.with(facing,context.getHorizontalDirection());
    }
    @Override public boolean hasMultiState(ImmutableBlockState state){return state.get(half)==DoubleBlockHalf.UPPER;}
    @Override public boolean canPlaceMultiState(WorldAccessor world,BlockPos pos,ImmutableBlockState state){return pos.y()>world.worldHeight().getMinBuildHeight()&&world.getBlockState(pos.below()).replaceable();}
    @Override public void placeMultiState(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);if(state==null)return;
        BlockPos below=LocationUtils.fromBlockPos(args[1]).below();
        if(LevelProxy.CLASS.isInstance(args[0])){
            org.bukkit.World world=LevelProxy.INSTANCE.getWorld(args[0]);
            if(!BlockControllers.owned(world,below)||!world.getBlockAt(below.x(),below.y(),below.z()).isReplaceable())return;
        }
        LevelWriterProxy.INSTANCE.setBlock(args[0],LocationUtils.toBlockPos(below),state.with(half,DoubleBlockHalf.LOWER).customBlockState().minecraftState(),UpdateFlags.UPDATE_ALL);
    }
    @Override public Object updateShape(Object block,Object[] args){
        var state=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);if(state==null)return args[0];
        boolean lower=state.get(half)==DoubleBlockHalf.LOWER;
        if(DirectionUtils.fromNMSDirection(args[updateShape$direction])!=(lower?Direction.UP:Direction.DOWN))return args[0];
        var neighbor=BlockStateUtils.getOptionalCustomBlockState(args[updateShape$neighborState]).orElse(null);
        if(neighbor!=null&&neighbor.owner().value()==blockDefinition&&neighbor.get(half)!=state.get(half)){
            if(axis!=null)return state.with(axis,neighbor.get(axis)).customBlockState().minecraftState();
            return (facing==null?state:state.with(facing,neighbor.get(facing))).customBlockState().minecraftState();
        }
        return BlocksProxy.AIR$defaultState;
    }
    @Override public Object playerWillDestroy(Object block,Object[] args){return DoublePartDecoration.destroy(blockDefinition,half,args);}
}
