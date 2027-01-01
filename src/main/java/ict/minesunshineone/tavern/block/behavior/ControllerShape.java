package ict.minesunshineone.tavern.block.behavior;

import java.util.List;
import java.util.function.Function;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.block.ClientShapes;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.BlockShape;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;

/** Finite per-position outlines, optionally with a single stable physical shape. */
record ControllerShape<T>(Class<T> type, List<Object> variants, Function<T, Object> select, Object fixedCollision)
        implements BlockShape, ClientShapes.Variants {
    ControllerShape(Class<T> type, List<Object> variants, Function<T, Object> select) {
        this(type, variants, select, null);
    }

    @Override public Object collision(Object outline) { return fixedCollision != null ? fixedCollision : outline; }
    @Override public List<Object> shapes(ImmutableBlockState state) { return variants; }
    @Override public Object current(BlockEntity entity) { return resolve(entity.controller.get(type, 0)); }

    private Object resolve(T controller) {
        return controller == null ? variants.getFirst() : select.apply(controller);
    }

    private Object shape(Object level, Object pos) {
        return resolve(LevelProxy.CLASS.isInstance(level) && pos != null ? BlockControllers.existing(
                LevelProxy.INSTANCE.getWorld(level), LocationUtils.fromBlockPos(pos), type) : null);
    }

    @Override public Object getShape(Object block, Object state, Object level, Object pos, Object context) { return shape(level, pos); }
    @Override public Object getCollisionShape(Object block, Object state, Object level, Object pos, Object context) {
        return fixedCollision != null ? fixedCollision : shape(level, pos);
    }
    @Override public Object getSupportShape(Object block, Object state, Object level, Object pos) {
        return getCollisionShape(block, state, level, pos, null);
    }
}
