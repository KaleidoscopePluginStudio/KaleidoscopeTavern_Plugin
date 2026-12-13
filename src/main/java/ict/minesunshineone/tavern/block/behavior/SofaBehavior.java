package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.SofaController;
import ict.minesunshineone.tavern.item.StoolSeats;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.World;

/** The source sofa combines IConnectionBlock, waterlogging and its existing seat lifecycle. */
public final class SofaBehavior extends StoolBehavior {
    private final ConnectedDecorationBehavior connections;
    private final Key models;
    public SofaBehavior(BlockDefinition definition,StoolSeats seats,ConfigSection config){
        super(definition,seats,config);
        String prefix=config.getString("models","");models=prefix.isEmpty()?null:Key.of(prefix);
        boolean stateManaged=definition.defaultState().getProperty("facing")!=null&&definition.defaultState().getProperty("connection")!=null;
        connections=stateManaged?new ConnectedDecorationBehavior(definition,seats.plugin(),SofaBehavior.class,seats::active):null;
    }
    public ConnectedDecorationBehavior connectionUpdates(){return connections;}
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity){return models==null?super.createBlockEntityController(entity):new SofaController(entity,seats,seat,models);}
    @Override public InteractionResult useOnBlock(UseOnContext context,ImmutableBlockState state){return useWithoutItem(context,state);}
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        ImmutableBlockState next=super.updateStateForPlacement(context,state);
        if(connections!=null)return connections.updateStateForPlacement(context,next);
        SofaController.stagePlacement((World)context.getLevel().platformWorld(),context.getClickedPos(),context.getHorizontalDirection().opposite());
        return next;
    }
    @Override public Object updateShape(Object block,Object[] args){
        Object wet=super.updateShape(block,args);
        if(connections!=null)return connections.update(args,wet);
        Direction side=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if(side!=Direction.UP&&side!=Direction.DOWN&&seats.active()){
            SofaController.refreshNeighborhood(LevelProxy.INSTANCE.getWorld(args[updateShape$level]),LocationUtils.fromBlockPos(args[updateShape$blockPos]),true);
        }
        return wet;
    }
    @Override public void onPlace(Object block,Object[] args){
        if(connections!=null){connections.onPlace(block,args);return;}
        if(seats.active()){
            SofaController.refreshNeighborhood(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]),true);
        }
    }
    @Override public void affectNeighborsAfterRemoval(Object block,Object[] args){
        if(connections!=null){connections.affectNeighborsAfterRemoval(block,args);return;}
        super.affectNeighborsAfterRemoval(block,args);
        if(seats.active()){
            SofaController.refreshNeighborhood(LevelProxy.INSTANCE.getWorld(args[1]),LocationUtils.fromBlockPos(args[2]),false);
        }
    }
}
