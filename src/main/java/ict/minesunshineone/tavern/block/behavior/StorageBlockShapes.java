package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.TavernIds;
import ict.minesunshineone.tavern.block.NativeShapeBindings;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.util.Direction;
import ict.minesunshineone.tavern.block.entity.BarrelPartController;
import ict.minesunshineone.tavern.block.entity.BottleStorageKind;
import net.kaleidoscope.lib.block.BlockControllers;
import ict.minesunshineone.tavern.recipe.StringLightRules;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

public final class StorageBlockShapes implements Listener,AutoCloseable {
    private final List<Function<String, List<double[][]>>> drinkShapes = new CopyOnWriteArrayList<>();
    private final Predicate<String> fixedGlass;
    private final List<Predicate<String>> extraFixedGlass = new CopyOnWriteArrayList<>();
    public StorageBlockShapes(){this(id->false);}
    public StorageBlockShapes(Predicate<String> fixedGlass){this.fixedGlass=Objects.requireNonNull(fixedGlass);}
    public AutoCloseable registerFixedGlassPredicate(Predicate<String> predicate) {
        Objects.requireNonNull(predicate, "predicate");
        this.extraFixedGlass.add(predicate);
        return () -> this.extraFixedGlass.remove(predicate);
    }
    /** Supply north-facing model-pixel boxes per count (1..N), or null for unrelated block IDs.
     * Each box is [minX,minY,minZ,maxX,maxY,maxZ]. Register before the CE reload. */
    public AutoCloseable registerDrinkShapes(Function<String, List<double[][]>> provider) {
        drinkShapes.add(Objects.requireNonNull(provider, "provider"));
        return () -> drinkShapes.remove(provider);
    }
    private BlockShape drinkShape(String id, DrinkBehavior drink, BlockShape glass) {
        if (drink == null) return null;
        try {
            var models = DrinkModels.boxes(id);
            for (var provider : drinkShapes) {
                if (models != null) break;
                models = provider.apply(id);
            }
            if (models != null && !models.isEmpty()) return DrinkShape.create(id, models, drink.maxCount);
        } catch (RuntimeException invalid) {
            org.bukkit.Bukkit.getLogger().log(java.util.logging.Level.WARNING,
                    "Cannot bind drink geometry for " + id + "; retaining its fallback shape", invalid);
        }
        return isFixedGlass(id) ? glass : null;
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
    // The root occupies the bottom centre. The other 26 cells share a single raw state;
    // retain the 4px recessed selection faces, but never let movement depend on whether
    // the root chunk or client shape grant is available. Every carrier is a full barrier.
    private static BlockShape barrelParts() {
        var boxes = List.of(box(0, 0, 16, 16), box(4, 0, 16, 16), box(0, 0, 12, 16),
                box(0, 4, 16, 16), box(0, 0, 16, 12));
        return new ControllerShape<>(BarrelPartController.class, boxes, part -> {
            var entity = part.blockEntity();
            if (part.part() < 0 || entity.world == null) return boxes.getFirst();
            var root = BarrelBehavior.originFromPart(entity.pos, part.part());
            if (!BlockControllers.owned((org.bukkit.World) entity.world.world().platformWorld(), root)) return boxes.getFirst();
            var state = entity.world.getBlockStateAtIfLoaded(root);
            if (state == null || state.isEmpty() || !BarrelBehavior.root(state)) return boxes.getFirst();
            var facing = state.<Direction>get(state.getProperty("facing"));
            if (facing.axis() == Direction.Axis.Z) {
                int dx = entity.pos.x() - root.x();
                return boxes.get(dx < 0 ? 1 : dx > 0 ? 2 : 0);
            }
            int dz = entity.pos.z() - root.z();
            return boxes.get(dz < 0 ? 3 : dz > 0 ? 4 : 0);
        }, boxes.getFirst());
    }
    private static Object box(double x, double z, double maxX, double maxZ) {
        return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(x / 16, 0, z / 16, maxX / 16, 1, maxZ / 16));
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
            if (definition.id().equals(BarrelBehavior.BARREL_PART_ID) && behavior.getFirst(BarrelBehavior.class) != null) {
                var parts = barrelParts();
                for (var state : definition.variantProvider().states()) {
                    Object raw = state.customBlockState().minecraftState();
                    bindings.add((DelegatingBlock) BlockStateUtils.getBlockOwner(raw), raw, parts, true);
                }
                continue;
            }
            var drink = drinkShape(id, behavior.getFirst(DrinkBehavior.class), glass);
            boolean isShaker=id.equals(TavernIds.SHAKER)&&behavior.getFirst(net.kaleidoscope.lib.block.WorkstationBehavior.class)!=null;
            boolean isTap = behavior.getFirst(TapBehavior.class) != null;
            if(drink==null&&!isShaker&&!isTap&&behavior.getFirst(StringLightsBehavior.class)==null&&behavior.getFirst(BarCabinetBehavior.class)==null&&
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
                var shape=light?lights:drink!=null?drink:isShaker?shaker:rack!=null?racks.get(rack.layout):cabinet==null?holder:new Shape(ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(inset,inset,inset,1-inset,1-inset,1-inset)),null);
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
