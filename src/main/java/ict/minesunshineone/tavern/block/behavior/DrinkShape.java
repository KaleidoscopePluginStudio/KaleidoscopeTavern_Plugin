package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.NativeShapeBindings;
import ict.minesunshineone.tavern.block.entity.DrinkController;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import net.momirealms.craftengine.core.block.BlockShape;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.proxy.minecraft.world.phys.AABBProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.ShapesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.shapes.VoxelShapeProxy;

/** Compact drinks keep both count and facing in the controller, not the waterlogged state. */
final class DrinkShape {
    private DrinkShape() { }

    static BlockShape create(String id, List<double[][]> models, int maxCount) {
        var directions = new EnumMap<Direction, List<Object>>(Direction.class);
        var unique = new LinkedHashMap<List<Object>, Object>();
        for (var facing : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            var byCount = new ArrayList<Object>();
            for (double[][] parts : models.subList(0, Math.min(models.size(), maxCount))) {
                Object merged = bake(parts, facing);
                var boxes = VoxelShapeProxy.INSTANCE.toAabbs(merged);
                if (boxes.size() > 16) {
                    merged = bake(mergeCaps(parts), facing);
                    boxes = VoxelShapeProxy.INSTANCE.toAabbs(merged);
                    if (boxes.size() > 16) {
                        // Isolate the fallback to this count and rotation. Never poison the entire palette.
                        org.bukkit.Bukkit.getLogger().warning("Drink shape " + id + " count=" + (byCount.size() + 1)
                                + " facing=" + facing + " still has " + boxes.size() + " boxes; using its bounds");
                        merged = ShapesProxy.INSTANCE.create(VoxelShapeProxy.INSTANCE.bounds(merged));
                        boxes = VoxelShapeProxy.INSTANCE.toAabbs(merged);
                    }
                }
                if (boxes.isEmpty()) throw new IllegalArgumentException("Empty geometry");
                unique.putIfAbsent(boxes, merged);
                byCount.add(unique.get(boxes));
            }
            directions.put(facing, List.copyOf(byCount));
        }
        var variants = List.copyOf(unique.values());
        if (variants.size() == 1) return new NativeShapeBindings.Fixed(variants.getFirst(), variants.getFirst());
        return new ControllerShape<>(DrinkController.class, variants, drink -> {
            Direction facing = drink.facing();
            var counts = directions.get(facing == null ? Direction.NORTH : facing);
            return counts.get(Math.min(drink.modelCount(), counts.size()) - 1);
        });
    }

    private static Object bake(double[][] parts, Direction facing) {
        Object merged = ShapesProxy.INSTANCE.empty();
        for (double[] part : parts) {
            double[] b = rotate(part, facing);
            Object box = ShapesProxy.INSTANCE.create(AABBProxy.INSTANCE.newInstance(
                    unit(b[0]), unit(b[1]), unit(b[2]), unit(b[3]), unit(b[4]), unit(b[5])));
            merged = ShapesProxy.INSTANCE.or(merged, box);
        }
        return merged;
    }

    // A cap wider than its neck can generate four additional strips in NMS toAabbs().
    // Extend only that cap down over the neck. Never bridge separate bottles or edit provider data.
    static double[][] mergeCaps(double[][] parts) {
        var result = new ArrayList<>(Arrays.asList(parts));
        for (double[] cap : parts) {
            for (double[] neck : parts) {
                if (neck[4] != cap[1] || neck[0] < cap[0] || neck[2] < cap[2]
                        || neck[3] > cap[3] || neck[5] > cap[5]) continue;
                int index = result.indexOf(cap);
                if (index < 0 || !result.contains(neck)) continue;
                result.set(index, new double[]{cap[0], neck[1], cap[2], cap[3], cap[4], cap[5]});
                result.remove(neck);
                break;
            }
        }
        return result.toArray(double[][]::new);
    }

    // Snap once to ShapeWire's 1/256-block grid so collision and prediction agree.
    private static double unit(double pixel) {
        if (!Double.isFinite(pixel) || pixel < -16 || pixel > 32) throw new IllegalArgumentException("Invalid drink coordinate");
        return Math.round(pixel * 16) / 256d;
    }

    static double[] rotate(double[] b, Direction facing) {
        return switch (facing) {
            case NORTH -> b;
            case EAST -> new double[]{16-b[5], b[1], b[0], 16-b[2], b[4], b[3]};
            case SOUTH -> new double[]{16-b[3], b[1], 16-b[5], 16-b[0], b[4], 16-b[2]};
            case WEST -> new double[]{b[2], b[1], 16-b[3], b[5], b[4], 16-b[0]};
            default -> throw new IllegalArgumentException("Expected horizontal drink facing");
        };
    }
}
