package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.TableRules;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.chunk.ChunkLoadSubscriptions;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import org.bukkit.*;
import java.util.*;
import java.util.concurrent.*;

/** Original table pairing; a pending placement resolves its chosen axis before later neighbor axes. */
public final class TableBehavior extends WaterloggedBlockBehavior implements ConnectionLifecycle {
    private record Spot(UUID world,BlockPos pos) { }
    private static final class Pending {
        final ImmutableBlockState before;final long generation,activation;final Direction.Axis first;
        final Set<Direction.Axis> later=new LinkedHashSet<>();
        ChunkLoadSubscriptions.Owner waiting;
        Pending(ImmutableBlockState before,long generation,long activation,Direction.Axis first){this.before=before;this.generation=generation;this.activation=activation;this.first=first;}
        synchronized void cancelWait(){if(waiting!=null){waiting.cancelAll();waiting=null;}}
    }
    private final AddonPlugin plugin;
    private final Property<?> axis;
    private final boolean stringAxis;
    private final Property<Integer> position;
    private final Map<Spot,Pending> pending=new ConcurrentHashMap<>();
    public TableBehavior(BlockDefinition definition,AddonPlugin plugin){
        super(definition,definition.defaultState().getProperty("waterlogged"));this.plugin=plugin;
        Property<?> resolvedAxis=definition.defaultState().getProperty("table_axis");
        axis=resolvedAxis!=null?resolvedAxis:definition.defaultState().getProperty("axis");position=definition.defaultState().getProperty("position");
        if (axis == null || position == null) {
            throw new IllegalArgumentException("Table requires axis and position properties");
        }
        if (axis.valueClass() == String.class) {
            stringAxis = true;
            if (!new HashSet<>(axis.possibleValues()).equals(Set.of("x", "z"))
                    || !new HashSet<>(position.possibleValues()).equals(Set.of(0, 1, 2, 3))) {
                throw new IllegalArgumentException("Table requires two horizontal axes and four source row positions");
            }
        } else {
            stringAxis = false;
            if (!new HashSet<>(axis.possibleValues()).equals(Set.of(Direction.Axis.X, Direction.Axis.Z))
                    || !new HashSet<>(position.possibleValues()).equals(Set.of(0, 1, 2, 3))) {
                throw new IllegalArgumentException("Table requires two horizontal axes and four source row positions");
            }
        }
    }
    @SuppressWarnings("unchecked")
    private Direction.Axis readAxis(ImmutableBlockState state) {
        if (stringAxis) {
            String raw = state.get((Property<String>) axis);
            return "x".equalsIgnoreCase(raw) ? Direction.Axis.X : Direction.Axis.Z;
        }
        return state.get((Property<Direction.Axis>) axis);
    }
    @SuppressWarnings("unchecked")
    private ImmutableBlockState withAxis(ImmutableBlockState state, Direction.Axis value) {
        if (stringAxis) {
            return state.with((Property<String>) axis, value == Direction.Axis.X ? "x" : "z");
        }
        return state.with((Property<Direction.Axis>) axis, value);
    }
    private boolean active(){return plugin.isEnabled()&&!CraftEngine.instance().isReloading();}
    private static List<BlockPos> neighbors(BlockPos pos,Direction.Axis axis){return axis==Direction.Axis.X?List.of(pos.relative(Direction.EAST),pos.relative(Direction.WEST)):List.of(pos.relative(Direction.SOUTH),pos.relative(Direction.NORTH));}
    private TableRules.State value(ImmutableBlockState state){return new TableRules.State(readAxis(state),state.get(position));}
    private TableRules.State neighbor(World world,BlockPos pos){
        var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        return state!=null&&state.owner().value()==blockDefinition?value(state):null;
    }
    private TableRules.State[] readLocalNeighbors(World world,List<BlockPos> positions){
        return new TableRules.State[]{neighbor(world,positions.get(0)),neighbor(world,positions.get(1))};
    }
    private ImmutableBlockState connect(ImmutableBlockState state,Direction.Axis check,TableRules.State[] values){
        var next=TableRules.update(value(state),check,values[0],values[1]);return withAxis(state,next.axis()).with(position,next.position());
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context,ImmutableBlockState state){
        var next=super.updateStateForPlacement(context,state);if(!active())return null;
        Direction.Axis check=context.getHorizontalDirection().axis()==Direction.Axis.X?Direction.Axis.Z:Direction.Axis.X;
        World world=(World)context.getLevel().platformWorld();var pos=context.getClickedPos();var positions=neighbors(pos,check);
        if(CrossRegionConnections.allReadable(world,positions))return connect(next,check,readLocalNeighbors(world,positions));
        request(world,pos,next,check);return next;
    }
    @Override public Object updateShape(Object block,Object[] args){
        Object original=super.updateShape(block,args);var state=BlockStateUtils.getOptionalCustomBlockState(original).orElse(null);
        if(state==null||!active())return original;
        var check=DirectionUtils.fromNMSDirection(args[updateShape$direction]).axis();if(check==Direction.Axis.Y)return original;
        World world=LevelProxy.INSTANCE.getWorld(args[updateShape$level]);var pos=LocationUtils.fromBlockPos(args[updateShape$blockPos]);
        if(!CrossRegionConnections.readable(world,pos)){
            if(world.isChunkLoaded(pos.x()>>4,pos.z()>>4))try{Bukkit.getRegionScheduler().run(plugin,world,pos.x()>>4,pos.z()>>4,task->{if(CrossRegionConnections.readable(world,pos))recheck(world,pos,check);else request(world,pos,state,check);});}catch(RuntimeException stopped){if(active())throw stopped;}
            return original;
        }
        var spot=new Spot(world.getUID(),pos);var before=pending.get(spot);
        if(before!=null&&live(spot,before)&&before.before==state){before.later.add(check);return original;}
        discard(spot);if(!TableRules.canCheck(value(state),check))return original;
        var positions=neighbors(pos,check);
        if(CrossRegionConnections.allReadable(world,positions))return connect(state,check,readLocalNeighbors(world,positions)).customBlockState().minecraftState();
        request(world,pos,state,check);return original;
    }
    private void request(World world,BlockPos pos,ImmutableBlockState state,Direction.Axis check){
        if(!active())return;
        var spot=new Spot(world.getUID(),pos);var token=new Pending(state,plugin.contentGeneration(),plugin.activation(),check);var previous=pending.put(spot,token);if(previous!=null)previous.cancelWait();
        var positions=neighbors(pos,check);var level=BukkitAdaptor.adapt(world).storageWorld();
        long[] chunks=CrossRegionConnections.distinctChunks(pos,positions);
        if(!CrossRegionConnections.chunksReady(level,chunks)){
            synchronized(token){
                if(!live(spot,token))return;
                token.waiting=CrossRegionConnections.subscribeChunks(plugin,world,pos,level,chunks,this::active,()->live(spot,token),()->discard(spot,token),()->{
                    discard(spot,token);
                    if(state!=null&&CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()))!=state)return;
                    recheck(world,pos,check);for(var later:token.later)recheck(world,pos,later);
                });
            }
            return;
        }
        if(state==null){discard(spot,token);recheck(world,pos,check);return;}
        CrossRegionConnections.readNeighbors(plugin,world,pos,positions,this::active,()->live(spot,token),this::neighbor,TableRules.State[]::new,
                values->{
                    if(!live(spot,token)){discard(spot,token);return;}
                    if(!CrossRegionConnections.readable(world,pos)){request(world,pos,state,check);return;}
                    if(CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()))!=state){discard(spot,token);return;}
                    discard(spot,token);var next=connect(state,check,values);
                    if(next!=state)CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),next,UpdateFlags.UPDATE_ALL,false);
                    for(var deferred:token.later)recheck(world,pos,deferred);
                },
                ()->discard(spot,token),
                ()->{if(active()&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation&&!pending.containsKey(spot))request(world,pos,state,check);},
                "Table neighbor read aborted; current row retained");
    }
    private void recheck(World world,BlockPos pos,Direction.Axis check){
        if(!active()||!CrossRegionConnections.readable(world,pos))return;var state=CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
        if(state==null||state.owner().value()!=blockDefinition)return;
        var spot=new Spot(world.getUID(),pos);var before=pending.get(spot);if(before!=null&&live(spot,before)){before.later.add(check);return;}
        if(!TableRules.canCheck(value(state),check))return;var positions=neighbors(pos,check);
        if(!CrossRegionConnections.allReadable(world,positions)){request(world,pos,state,check);return;}
        var next=connect(state,check,readLocalNeighbors(world,positions));
        if(next!=state)CraftEngineBlocks.place(new Location(world,pos.x(),pos.y(),pos.z()),next,UpdateFlags.UPDATE_ALL,false);
    }
    private boolean live(Spot spot,Pending token){return active()&&pending.get(spot)==token&&plugin.contentGeneration()==token.generation&&plugin.activation()==token.activation;}
    private void discard(Spot spot){var previous=pending.remove(spot);if(previous!=null)previous.cancelWait();}
    private boolean discard(Spot spot,Pending token){boolean removed=pending.remove(spot,token);token.cancelWait();return removed;}
    public boolean currentDefinition(){return CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null)==blockDefinition;}
    public void clearPending(boolean refresh){
        for(var entry:List.copyOf(pending.entrySet())){
            var spot=entry.getKey();var token=entry.getValue();if(!discard(spot,token))continue;
            if(refresh&&plugin.isEnabled()){
                World world=Bukkit.getWorld(spot.world);if(world==null)continue;
                try{Bukkit.getRegionScheduler().run(plugin,world,spot.pos.x()>>4,spot.pos.z()>>4,task->{
                    if(!active())return;
                    var definition=CraftEngine.instance().blockManager().blockById(blockDefinition.id()).orElse(null);
                    var current=definition==null?null:definition.defaultState().behavior().getFirst(TableBehavior.class);
                    if(current!=null){
                        current.request(world,spot.pos,null,token.first);
                        var next=current.pending.get(spot);
                        if(next!=null)next.later.addAll(token.later);else for(var later:token.later)current.recheck(world,spot.pos,later);
                    }
                });}catch(RuntimeException stopped){if(active())throw stopped;}
            }
        }
    }
    @Override public void affectNeighborsAfterRemoval(Object block,Object[] args){World world=LevelProxy.INSTANCE.getWorld(args[1]);discard(new Spot(world.getUID(),LocationUtils.fromBlockPos(args[2])));super.affectNeighborsAfterRemoval(block,args);}
    @Override public boolean isPathFindable(Object block,Object[] args){return false;}
}
