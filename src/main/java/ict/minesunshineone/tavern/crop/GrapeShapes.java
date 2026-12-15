package ict.minesunshineone.tavern.crop;

import ict.minesunshineone.tavern.block.NativeShapeBindings;
import ict.minesunshineone.tavern.block.NativeShapeBindings.Fixed;
import ict.minesunshineone.tavern.block.behavior.*;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import org.bukkit.event.*;
import java.util.*;

/** Native shape delegates; vanilla client carrier selection/collision still needs client acceptance. */
public final class GrapeShapes implements Listener, AutoCloseable {
    private final NativeShapeBindings bindings = new NativeShapeBindings();

    public static void registerCrops(org.bukkit.plugin.Plugin owner) {
        // Keep the original grape bonus for all three cultivars, without treating hanging fruit as field crops.
        for (String id : List.of("grape_crop", "ice_grape_crop", "gold_grape_crop")) {
            net.kaleidoscope.lib.block.CropRegistry.registerAge(owner, "kaleidoscope_tavern:" + id, 5, false, true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public synchronized void reload(CraftEngineReloadEvent event) {
        close();
        var trellises = new EnumMap<TrellisType, Fixed>(TrellisType.class);
        Object empty = box(new double[]{0,0,0,0,0,0});
        var fruit = new Fixed(box(new double[]{2,6,2,14,16,14}), empty);
        var wild = new Fixed(box(new double[]{1,0,1,15,16,15}), empty);
        try {
            for (var definition : CraftEngineBlocks.loadedBlocks().values()) {
                for (var state : definition.variantProvider().states()) {
                    var trellis = state.behavior().getFirst(TrellisBehavior.class);
                    Fixed shape;
                    if (trellis != null) {
                        shape = trellises.computeIfAbsent(trellis.trellisType(state),
                                type -> new Fixed(union(type.boxes(true)), union(type.boxes(false))));
                    } else if (state.behavior().getFirst(GrapeCropBehavior.class) != null) {
                        shape = fruit;
                    } else if (state.behavior().getFirst(WildGrapevineBehavior.class) != null) {
                        shape = wild;
                    } else continue;
                    Object raw = state.customBlockState().minecraftState();
                    bindings.add((DelegatingBlock) BlockStateUtils.getBlockOwner(raw), raw, shape, trellis != null);
                }
            }
            bindings.install();
        } catch (RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }
    private static Object box(double[] bounds) {
        return ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(bounds[0]/16, bounds[1]/16, bounds[2]/16, bounds[3]/16, bounds[4]/16, bounds[5]/16));
    }
    private static Object union(List<double[]> boxes) {
        Object result = box(boxes.getFirst());
        for (int i = 1; i < boxes.size(); i++) result = ShapesProxy.INSTANCE.or(result, box(boxes.get(i)));
        return result;
    }
    @Override public synchronized void close() {
        bindings.close();
    }
}
