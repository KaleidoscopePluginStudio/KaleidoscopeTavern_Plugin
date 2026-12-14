package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.TavernIds;
import ict.minesunshineone.tavern.block.NativeShapeBindings;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import ict.minesunshineone.tavern.block.entity.BottleStorageKind;
import ict.minesunshineone.tavern.recipe.StringLightRules;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

public final class StorageBlockShapes implements Listener,AutoCloseable {
    private final Predicate<String> fixedGlass;
    private final List<Predicate<String>> extraFixedGlass = new CopyOnWriteArrayList<>();
    public StorageBlockShapes(){this(id->false);}
    public StorageBlockShapes(Predicate<String> fixedGlass){this.fixedGlass=Objects.requireNonNull(fixedGlass);}
    public AutoCloseable registerFixedGlassPredicate(Predicate<String> predicate) {
        Objects.requireNonNull(predicate, "predicate");
        this.extraFixedGlass.add(predicate);
        return () -> this.extraFixedGlass.remove(predicate);
    }
    private boolean isFixedGlass(String id) {
        if (this.fixedGlass.test(id)) return true;
        for (Predicate<String> extra : this.extraFixedGlass) {
            if (extra.test(id)) return true;
        }
        return false;
    }
    private record Shape(Object box,Map<Direction,Object> directional,Object collisionOverride) implements BlockShape {
        Shape(Object box,Map<Direction,Object> directional){this(box,directional,null);}
        private Object shape(Object state) {
            if(directional==null)return box;
            var custom=state instanceof DelegatingBlockState value?value.blockState():null;
            return custom==null?box:directional.getOrDefault(custom.<Direction>get(custom.getProperty("facing")),box);
        }
        @Override public Object getShape(Object block,Object state,Object level,Object pos,Object context){return shape(state);}
        @Override public Object getCollisionShape(Object block,Object state,Object level,Object pos,Object context){return collisionOverride==null?shape(state):collisionOverride;}
        @Override public Object getSupportShape(Object block,Object state,Object level,Object pos){return collisionOverride==null?shape(state):collisionOverride;}
    }
    private final NativeShapeBindings bindings = new NativeShapeBindings();
    private volatile int lightStates;
    public int lightStates(){return lightStates;}
    static BlockShape lightShape(){
        var directions=new EnumMap<Direction,Object>(Direction.class);
        for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)){var box=StringLightRules.outline(facing);directions.put(facing,ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(box[0]/16,box[1]/16,box[2]/16,box[3]/16,box[4]/16,box[5]/16)));}
        return new Shape(directions.get(Direction.NORTH),Map.copyOf(directions),ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(0,0,0,0,0,0)));
    }
    @EventHandler(priority=EventPriority.MONITOR) public synchronized void reload(CraftEngineReloadEvent event) {
        close();
        var side=ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(1/16d,11/16d,0,15/16d,1,1));
        var holder=new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(0,11/16d,1/16d,1,1,15/16d)),Map.of(Direction.EAST,side,Direction.WEST,side));
        var racks=new EnumMap<BottleStorageKind,Shape>(BottleStorageKind.class);
        var lights=(Shape)lightShape();int lightCount=0;
        var taps = new EnumMap<Direction,BlockShape>(Direction.class);
        var glass=new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(.25,0,.25,.75,.625,.75)),null);
        var shaker=new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(.25,0,.25,.75,1,.75)),null);
        for(var kind:List.of(BottleStorageKind.HOLDER,BottleStorageKind.TILTED,BottleStorageKind.CIRCULAR)) {
            var directions=new EnumMap<Direction,Object>(Direction.class);
            for(var facing:List.of(Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST)) {
                var box=kind.shape(facing);directions.put(facing,ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(box.x()/16,box.y()/16,box.z()/16,box.maxX()/16,box.maxY()/16,box.maxZ()/16)));
            }
            racks.put(kind,new Shape(directions.get(Direction.NORTH),Map.copyOf(directions)));
        }
        try{for(var definition:CraftEngineBlocks.loadedBlocks().values()) {
            var id=definition.id().asString();
            var behavior=definition.defaultState().behavior();
            boolean sourceGlass=isFixedGlass(id)&&behavior.getFirst(DrinkBehavior.class)!=null;
            boolean isShaker=id.equals(TavernIds.SHAKER)&&behavior.getFirst(net.kaleidoscope.lib.block.WorkstationBehavior.class)!=null;
            boolean isTap = behavior.getFirst(TapBehavior.class) != null;
            if(!sourceGlass&&!isShaker&&!isTap&&behavior.getFirst(StringLightsBehavior.class)==null&&behavior.getFirst(BarCabinetBehavior.class)==null&&
                    behavior.getFirst(GlasswareHolderBehavior.class)==null&&behavior.getFirst(BottleRackBehavior.class)==null)continue;
            for(var state:definition.variantProvider().states()) {
                if (isTap) {
                    if (state.behavior().getFirst(TapBehavior.class) == null) continue;
                    var facing = state.<Direction>getProperty("facing");
                    if (facing == null || facing.valueClass() != Direction.class) continue;
                    var shape = taps.computeIfAbsent(state.get(facing), direction -> {
                        double[] b = TapShape.box(direction);
                        Object box = ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(
                                b[0]/16, b[1]/16, b[2]/16, b[3]/16, b[4]/16, b[5]/16));
                        return new NativeShapeBindings.Fixed(box, box);
                    });
                    Object raw = state.customBlockState().minecraftState();
                    bindings.add((DelegatingBlock) BlockStateUtils.getBlockOwner(raw), raw, shape, true);
                    continue;
                }
                var cabinet=state.behavior().getFirst(BarCabinetBehavior.class);double inset=cabinet==null?0:cabinet.shapeInset/16;
                var rack=state.behavior().getFirst(BottleRackBehavior.class);
                boolean light=state.behavior().getFirst(StringLightsBehavior.class)!=null;
                var shape=light?lights:sourceGlass?glass:isShaker?shaker:rack!=null?racks.get(rack.layout):cabinet==null?holder:new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(inset,inset,inset,1-inset,1-inset,1-inset)),null);
                Object nativeState=state.customBlockState().minecraftState();var owner=(DelegatingBlock)BlockStateUtils.getBlockOwner(nativeState);
                bindings.add(owner, nativeState, shape, !light);
                if(light)lightCount++;
            }
        }
        bindings.install();
        lightStates=lightCount;
        }catch(RuntimeException|Error error){try{close();}catch(RuntimeException cleanup){error.addSuppressed(cleanup);}throw error;}
    }
    @Override public synchronized void close() {
        lightStates=0;
        bindings.close();
    }
}
