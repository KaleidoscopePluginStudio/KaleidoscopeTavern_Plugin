package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.BoardAnchorPart;
import ict.minesunshineone.tavern.block.entity.PendantLampRules;
import ict.minesunshineone.tavern.block.entity.SofaController;
import ict.minesunshineone.tavern.block.entity.SofaRules;
import ict.minesunshineone.tavern.block.entity.StepladderRules;
import ict.minesunshineone.tavern.block.entity.StoolBodyRules;
import java.util.*;
import net.kaleidoscope.lib.block.ClientShapes;
import net.kaleidoscope.lib.block.ShapeStateCache;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.type.DoubleBlockHalf;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.Bukkit;
import org.bukkit.event.*;

public final class StoolNative implements Listener,AutoCloseable {
    private static <T> T controllerAt(Object level,Object pos,Class<T> type){
        if(!LevelProxy.CLASS.isInstance(level)||pos==null)return null;
        var world=LevelProxy.INSTANCE.getWorld(level);var blockPos=LocationUtils.fromBlockPos(pos);
        if(world==null||!world.isChunkLoaded(blockPos.x()>>4,blockPos.z()>>4)||!Bukkit.isOwnedByCurrentRegion(world,blockPos.x()>>4,blockPos.z()>>4))return null;
        var storage=BukkitAdaptor.adapt(world).storageWorld();var entity=storage==null?null:storage.getBlockEntityAtIfLoaded(blockPos,false);
        return entity==null?null:entity.controller.get(type,0);
    }
    private record Shape(Object box,Map<Direction,Object> rotating,Map<Direction,Map<String,Object>> sofas,Map<Direction,List<Object>> steps,Object table,Object incense) implements BlockShape, ClientShapes.Variants {
        @Override public List<Object> shapes(ImmutableBlockState state) {
            if (state.behavior().getFirst(SofaBehavior.class) == null
                    || (state.getProperty("facing") != null && state.getProperty("connection") != null)) return List.of();
            return sofas.values().stream().flatMap(byJoin -> byJoin.values().stream()).distinct().toList();
        }
        @Override public Object current(BlockEntity entity) {
            var sofa = entity.controller.get(SofaController.class, 0);
            return sofa == null ? null : sofas.get(sofa.facing()).get(sofa.connection());
        }
        private Object shape(Object state,Object level,Object pos) {
            var custom=state instanceof DelegatingBlockState value?value.blockState():null;
            var behavior=custom==null?null:custom.behavior().getFirst(StoolBehavior.class);
            if(custom!=null&&custom.behavior().getFirst(TableBehavior.class)!=null)return table;
            if(custom!=null&&custom.behavior().getFirst(IncenseBehavior.class)!=null)return incense;
            var stepladder=custom==null?null:custom.behavior().getFirst(StepladderBehavior.class);
            if(stepladder!=null)return steps.get(custom.<Direction>get(custom.getProperty("facing"))).get(custom.get(stepladder.half)==DoubleBlockHalf.UPPER?1:0);
            if(custom!=null&&custom.behavior().getFirst(SofaBehavior.class)!=null){
                Property<Direction> fProp=custom.getProperty("facing");Property<String> cProp=custom.getProperty("connection");
                if(fProp!=null&&cProp!=null)return sofas.get(custom.get(fProp)).get(custom.get(cProp));
                SofaController sofa=controllerAt(level,pos,SofaController.class);
                return sofa!=null?sofas.get(sofa.facing()).get(sofa.connection()):sofas.get(Direction.NORTH).get("single");
            }
            return behavior!=null&&behavior.body!=null?rotating.get(custom.<Direction>get(custom.getProperty("facing"))):box;
        }
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context){return shape(state,level,pos);}
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return shape(state,level,pos);}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return shape(state,level,pos);}
    }
    private record LampShape(Map<Direction,List<Object>> outlines,Object empty) implements BlockShape {
        @Override public Object getShape(Object block,Object raw,Object level,Object pos,Object context){
            var state=raw instanceof DelegatingBlockState value?value.blockState():null;
            var behavior=state==null?null:state.behavior().getFirst(PendantLampBehavior.class);
            if(behavior==null)return empty;
            Property<String> axisProp=state.getProperty("lamp_axis");
            Direction dir=axisProp!=null?("x".equals(state.get(axisProp))?Direction.EAST:Direction.NORTH):state.<Direction>get(state.getProperty("facing"));
            return outlines.get(dir).get(state.get(behavior.half)==DoubleBlockHalf.UPPER?1:0);
        }
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return empty;}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return empty;}
    }
    private record BoardShape(Object lower,Object upper) implements BlockShape {
        private Object shape(Object raw,Object level,Object pos){
            var state=raw instanceof DelegatingBlockState value?value.blockState():null;
            if(state!=null){
                Property<DoubleBlockHalf> halfProp=state.getProperty("half");
                if(halfProp!=null)return state.get(halfProp)==DoubleBlockHalf.UPPER?upper:lower;
                BoardAnchorPart part=controllerAt(level,pos,BoardAnchorPart.class);
                if(part!=null)return part.upper()?upper:lower;
            }
            return lower;
        }
        @Override public Object getShape(Object block,Object raw,Object level,Object pos,Object context){return shape(raw,level,pos);}
        @Override public Object getCollisionShape(Object block,Object raw,Object level,Object pos,Object context){return shape(raw,level,pos);}
        @Override public Object getSupportShape(Object block,Object raw,Object level,Object pos){return shape(raw,level,pos);}
    }
    private record Binding(DelegatingBlock owner,List<Object> states,BlockShape previous,BlockShape installed,boolean collision) { }
    private final Map<DelegatingBlock,Binding> bindings=new IdentityHashMap<>();
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void reload(CraftEngineReloadEvent event) {
        close();
        var bottom=box(2,0,2,14,1,14);var pole=box(7,1,7,9,12,9);var cushion=box(3,12,3,13,15,13);
        var rotating=new EnumMap<Direction,Object>(Direction.class);
        var sofas=new EnumMap<Direction,Map<String,Object>>(Direction.class);
        var steps=new EnumMap<Direction,List<Object>>(Direction.class);
        var lamps=new EnumMap<Direction,List<Object>>(Direction.class);
        for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)) {
            Object merged=null;
            for(var part:StoolBodyRules.boxes(facing)){Object next=box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ());merged=merged==null?next:ShapesProxy.INSTANCE.or(merged,next);}
            rotating.put(facing,merged);
            var connections=new HashMap<String,Object>();
            for(String connection:SofaRules.CONNECTIONS){
                Object joined=null;
                for(var part:SofaRules.boxes(facing,connection)){Object next=box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ());joined=joined==null?next:ShapesProxy.INSTANCE.or(joined,next);}
                connections.put(connection,joined);
            }
            sofas.put(facing,Map.copyOf(connections));
            var halves=new ArrayList<Object>();
            for(boolean upper:new boolean[]{false,true}){
                Object joined=null;
                for(var part:StepladderRules.boxes(facing,upper)){Object next=box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ());joined=joined==null?next:ShapesProxy.INSTANCE.or(joined,next);}
                halves.add(joined);
            }
            steps.put(facing,List.copyOf(halves));
            var outlines=new ArrayList<Object>();
            for(boolean upper:new boolean[]{false,true}){var part=PendantLampRules.outline(facing,upper);outlines.add(box(part.x(),part.y(),part.z(),part.maxX(),part.maxY(),part.maxZ()));}
            lamps.put(facing,List.copyOf(outlines));
        }
        var shape=new Shape(ShapesProxy.INSTANCE.or(ShapesProxy.INSTANCE.or(bottom,pole),cushion),Map.copyOf(rotating),Map.copyOf(sofas),Map.copyOf(steps),box(0,13,0,16,16,16),box(5,0,5,11,7,11));
        var lampShape=new LampShape(Map.copyOf(lamps),box(0,0,0,0,0,0));
        var boardShape=new BoardShape(box(2,0,2,14,22,14),box(2,-16,2,14,6,14));
        for(var definition:CraftEngineBlocks.loadedBlocks().values())if(definition.defaultState().behavior().getFirst(StoolBehavior.class)!=null||definition.defaultState().behavior().getFirst(SofaBehavior.class)!=null||definition.defaultState().behavior().getFirst(StepladderBehavior.class)!=null||definition.defaultState().behavior().getFirst(TableBehavior.class)!=null||definition.defaultState().behavior().getFirst(PendantLampBehavior.class)!=null||definition.defaultState().behavior().getFirst(IncenseBehavior.class)!=null||definition.defaultState().behavior().getFirst(BoardAnchorBehavior.class)!=null)
            for(var state:definition.variantProvider().states()) {
                Object nativeState=state.customBlockState().minecraftState();var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(nativeState);var binding=bindings.get(owner);
                boolean lamp=state.behavior().getFirst(PendantLampBehavior.class)!=null;BlockShape selected=lamp?lampShape:state.behavior().getFirst(BoardAnchorBehavior.class)!=null?boardShape:shape;
                if(binding==null){binding=new Binding(owner,new ArrayList<>(),owner.shapeDelegate().value(),selected,BlockBehaviourProxy.INSTANCE.hasCollision(owner));bindings.put(owner,binding);owner.shapeDelegate().bindValue(selected);BlockBehaviourProxy.INSTANCE.setHasCollision(owner,!lamp);}
                binding.states.add(nativeState);ShapeStateCache.rebuildGeometry(nativeState);
                boolean dynamicSofa=state.behavior().getFirst(SofaBehavior.class)!=null&&(state.getProperty("facing")==null||state.getProperty("connection")==null);
                boolean dynamicBoard=state.behavior().getFirst(BoardAnchorBehavior.class)!=null&&state.getProperty("half")==null;
                if(dynamicSofa||dynamicBoard)BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.setCache(nativeState,null);
            }
    }
    private static Object box(double x,double y,double z,double maxX,double maxY,double maxZ){return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(x/16,y/16,z/16,maxX/16,maxY/16,maxZ/16));}
    @Override public synchronized void close() {
        for(var binding:bindings.values())if(binding.owner.shapeDelegate().value()==binding.installed){binding.owner.shapeDelegate().bindValue(binding.previous);BlockBehaviourProxy.INSTANCE.setHasCollision(binding.owner,binding.collision);for(Object state:binding.states)ShapeStateCache.rebuildGeometry(state);}
        bindings.clear();
    }
}
