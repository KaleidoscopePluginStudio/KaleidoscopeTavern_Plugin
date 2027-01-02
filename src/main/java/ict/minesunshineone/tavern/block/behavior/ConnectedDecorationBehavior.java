package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.SofaRules;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.core.block.behavior.BlockBehavior;
import java.util.function.BooleanSupplier;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.chunk.ChunkLoadSubscriptions;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;
import java.util.*;
import java.util.concurrent.*;

/** Source IConnectionBlock implementation shared by sofas and the counter, with separate neighbor families. */
public class ConnectedDecorationBehavior extends BukkitBlockBehavior implements ConnectionLifecycle {
    private record Spot(UUID world,BlockPos pos) { }
    private static final class Pending {
        final long generation,activation;final Direction facing;
        ChunkLoadSubscriptions.Owner waiting;
        Pending(long generation,long activation,Direction facing){this.generation=generation;this.activation=activation;this.facing=facing;}
        synchronized void cancelWait(){if(waiting!=null){waiting.cancelAll();waiting=null;}}
    }
    private final AddonPlugin plugin;
    private final Class<? extends BlockBehavior> family;
    private final BooleanSupplier ready;
    private final ConcurrentMap<Spot,Pending> pending=new ConcurrentHashMap<>();
    protected ConnectedDecorationBehavior(BlockDefinition definition,AddonPlugin plugin,Class<? extends BlockBehavior> family,BooleanSupplier ready){
        super(definition);this.plugin=plugin;this.family=family;this.ready=ready;
        if(!new HashSet<>(definition.defaultState().<String>getProperty("connection").possibleValues()).equals(SofaRules.CONNECTIONS))throw new IllegalArgumentException("Connected decoration requires its six source connection states");
    }
    private SofaRules.Neighbor neighbor(World world,BlockPos pos){
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        if(state==null||state.behavior().getFirst(family)==null)return null;
        return new SofaRules.Neighbor(state.get(state.<Direction>getProperty("facing")),state.get(state.<String>getProperty("connection")));
    }
    private boolean active(){return plugin.isEnabled()&&ready.getAsBoolean()&&!CraftEngine.instance().isReloading();}
    private static List<BlockPos> neighbors(BlockPos pos,Direction facing){return List.of(pos.relative(facing.clockWise()),pos.relative(facing.counterClockWise()),pos.relative(facing));}
    private static ImmutableBlockState connect(ImmutableBlockState state,SofaRules.Neighbor[] values){
        return state.with(state.<String>getProperty("connection"),SofaRules.connection(state.get(state.<Direction>getProperty("facing")),values[0],values[1],values[2]));
    }
    private SofaRules.Neighbor[] readLocalNeighbors(World world,List<BlockPos> positions){
        return new SofaRules.Neighbor[]{neighbor(world,positions.get(0)),neighbor(world,positions.get(1)),neighbor(world,positions.get(2))};
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        if(state==null||!active())return null;
        var next=state.with(state.<Direction>getProperty("facing"),context.getHorizontalDirection().opposite());World world=(World)context.getLevel().platformWorld();
        var positions=neighbors(context.getClickedPos(),next.get(next.<Direction>getProperty("facing")));
        if(CrossRegionConnections.allReadable(world,positions))return connect(next,readLocalNeighbors(world,positions));
        return next;
    }
    @Override public void onPlace(Object block,Object[] args){
        if(!active())return;
        var previous=BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);if(previous!=null&&previous.owner().value()==blockDefinition)return;
        var pos=LocationUtils.fromBlockPos(args[2]);World world=LevelProxy.INSTANCE.getWorld(args[1]);
        discard(new Spot(world.getUID(),pos));
        var placed=BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if(placed==null||CrossRegionConnections.readable(world,pos)&&CrossRegionConnections.allReadable(world,neighbors(pos,placed.get(placed.<Direction>getProperty("facing")))))return;
        long generation=plugin.contentGeneration(),activation=plugin.activation();
        // Let CE finish publishing the placed block/entity before the boundary read can commit.
        Bukkit.getRegionScheduler().run(plugin,world,pos.x()>>4,pos.z()>>4,task->{
            if(!active()||plugin.contentGeneration()!=generation||plugin.activation()!=activation)return;
            if(!CrossRegionConnections.readable(world,pos)){refresh(world,pos,placed);return;}
            var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
            if(state!=null&&state.owner().value()==blockDefinition)refresh(world,pos,state);
        });
    }
    @Override public void affectNeighborsAfterRemoval(Object block,Object[] args){
        World world=LevelProxy.INSTANCE.getWorld(args[1]);discard(new Spot(world.getUID(),LocationUtils.fromBlockPos(args[2])));
        super.affectNeighborsAfterRemoval(block,args);
    }
    @Override public Object updateShape(Object block,Object[] args){
        return update(args,args[0]);
    }
    Object update(Object[] args,Object wet){
        var state=BlockStateUtils.getOptionalCustomBlockState(wet).orElse(null);
        if(state==null||!active())return wet;
        World world=LevelProxy.INSTANCE.getWorld(args[updateShape$level]);var pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);
        var facing=state.get(state.<Direction>getProperty("facing"));var side=DirectionUtils.fromNMSDirection(args[updateShape$direction]);
        if(!SofaRules.update(facing,state.get(state.<String>getProperty("connection")),side))return wet;
        discard(new Spot(world.getUID(),pos));
        var positions=neighbors(pos,facing);
        if(CrossRegionConnections.readable(world,pos)&&CrossRegionConnections.allReadable(world,positions))return connect(state,readLocalNeighbors(world,positions)).customBlockState().minecraftState();
        refresh(world,pos,state);return wet;
    }
    private void refresh(World world,BlockPos pos,ImmutableBlockState state){
        refresh(world,pos,state,state.get(state.<Direction>getProperty("facing")));
    }
    private void refresh(World world,BlockPos pos,ImmutableBlockState state,Direction facing){
        if(!active())return;
        var spot=new Spot(world.getUID(),pos);var token=new Pending(plugin.contentGeneration(),plugin.activation(),facing);var previous=pending.put(spot,token);if(previous!=null)previous.cancelWait();
        var positions=neighbors(pos,facing);var level=BukkitAdaptor.adapt(world).storageWorld();
        long[] chunks=CrossRegionConnections.distinctChunks(pos,positions);
        if(!CrossRegionConnections.chunksReady(level,chunks)){
            synchronized(token){
                if(!live(spot,token))return;
                token.waiting=CrossRegionConnections.subscribeChunks(plugin,world,pos,level,chunks,this::active,()->live(spot,token),()->discard(spot,token),()->{
                    discard(spot,token);
                    if(state!=null&&CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()))!=state)return;
                    recheck(world,pos);
                });
            }
            return;
        }
        if(state==null){discard(spot,token);recheck(world,pos);return;}
        CrossRegionConnections.readNeighbors(plugin,world,pos,positions,this::active,()->live(spot,token),this::neighbor,SofaRules.Neighbor[]::new,
                values->{try{
                    if(!live(spot,token))return;
                    if(!CrossRegionConnections.readable(world,pos)){refresh(world,pos,state,facing);return;}
                    if(CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()))!=state)return;
                    var next=connect(state,values);if(next!=state)CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),next,UpdateFlags.UPDATE_ALL,false);
                }finally{discard(spot,token);}},
                ()->discard(spot,token),
                ()->{if(active()&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation&&!pending.containsKey(spot))refresh(world,pos,state,facing);},
                "Decoration neighbor read aborted; current connection retained");
    }
    private void recheck(World world,BlockPos pos){
        if(!active()||!CrossRegionConnections.readable(world,pos))return;
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        if(state!=null&&state.owner().value()==blockDefinition)refresh(world,pos,state);
    }
    private boolean live(Spot spot,Pending token){return active()&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation&&pending.get(spot)==token;}
    private void discard(Spot spot){var previous=pending.remove(spot);if(previous!=null)previous.cancelWait();}
    private boolean discard(Spot spot,Pending token){boolean removed=pending.remove(spot,token);token.cancelWait();return removed;}
    @Override public boolean currentDefinition(){return CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null)==blockDefinition;}
    @Override public void clearPending(boolean refresh){
        for(var entry:List.copyOf(pending.entrySet())){
            var spot=entry.getKey();var token=entry.getValue();if(!discard(spot,token))continue;
            if(refresh&&plugin.isEnabled()){
                World world=Bukkit.getWorld(spot.world);if(world==null)continue;
                try{Bukkit.getRegionScheduler().run(plugin,world,spot.pos.x()>>4,spot.pos.z()>>4,task->{
                    if(!active())return;
                    var definition=CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null);if(definition==null)return;
                    var behavior=definition.defaultState().behavior();var current=behavior.getFirst(ConnectedDecorationBehavior.class);
                    if(current==null){var sofa=behavior.getFirst(SofaBehavior.class);if(sofa!=null)current=sofa.connectionUpdates();}
                    if(current!=null)current.refresh(world,spot.pos,null,token.facing);
                });}catch(RuntimeException stopped){if(active())throw stopped;}
            }
        }
    }
}
