package ict.minesunshineone.tavern.block;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.kaleidoscope.lib.block.ClientShapes;
import net.kaleidoscope.lib.block.ShapeStateCache;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.BlockShape;
import net.momirealms.craftengine.core.block.DelegatingBlock;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;

/** One CE reload generation. Stage every raw state before publishing any owner delegate. */
public final class NativeShapeBindings implements AutoCloseable {
    private final Map<DelegatingBlock, Binding> pending = new IdentityHashMap<>();
    private final List<Binding> installed = new ArrayList<>();
    private final Access access;

    interface Access {
        boolean collision(DelegatingBlock owner);
        void collision(DelegatingBlock owner, boolean value);
        void rebuild(Object state);
    }

    public NativeShapeBindings() {
        this(new Access() {
            public boolean collision(DelegatingBlock owner) { return BlockBehaviourProxy.INSTANCE.hasCollision(owner); }
            public void collision(DelegatingBlock owner, boolean value) { BlockBehaviourProxy.INSTANCE.setHasCollision(owner, value); }
            public void rebuild(Object state) { ShapeStateCache.rebuildGeometry(state); }
        });
    }

    NativeShapeBindings(Access access) { this.access = access; }

    public record Fixed(Object outline, Object collision) implements BlockShape {
        @Override public Object getShape(Object block, Object state, Object level, Object pos, Object context) { return outline; }
        @Override public Object getCollisionShape(Object block, Object state, Object level, Object pos, Object context) { return collision; }
        @Override public Object getSupportShape(Object block, Object state, Object level, Object pos) { return collision; }
    }

    private static final class Binding implements BlockShape, ClientShapes.Variants {
        final DelegatingBlock owner;
        final BlockShape previous;
        final boolean previousCollision;
        final Map<Object, BlockShape> shapes = new IdentityHashMap<>(1);
        boolean collision;

        Binding(DelegatingBlock owner, boolean previousCollision) {
            this.owner = owner;
            this.previous = owner.shapeDelegate().value();
            this.previousCollision = previousCollision;
        }

        private ClientShapes.Variants variants(ImmutableBlockState state) {
            var shape = shapes.getOrDefault(state.customBlockState().minecraftState(), previous);
            return shape instanceof ClientShapes.Variants variants ? variants : null;
        }
        @Override public List<Object> shapes(ImmutableBlockState state) {
            var variants = variants(state);
            return variants == null ? List.of() : variants.shapes(state);
        }
        @Override public Object collision(ImmutableBlockState state, Object outline) {
            var variants = variants(state);
            return variants == null ? outline : variants.collision(state, outline);
        }
        @Override public Object current(BlockEntity entity) {
            var variants = variants(entity.blockState);
            return variants == null ? null : variants.current(entity);
        }
        @Override public Object getShape(Object block, Object state, Object level, Object pos, Object context) {
            return shapes.getOrDefault(state, previous).getShape(block, state, level, pos, context);
        }
        @Override public Object getCollisionShape(Object block, Object state, Object level, Object pos, Object context) {
            return shapes.getOrDefault(state, previous).getCollisionShape(block, state, level, pos, context);
        }
        @Override public Object getSupportShape(Object block, Object state, Object level, Object pos) {
            return shapes.getOrDefault(state, previous).getSupportShape(block, state, level, pos);
        }
    }

    public void add(DelegatingBlock owner, Object state, BlockShape shape, boolean collision) {
        Binding binding = pending.computeIfAbsent(owner, key -> new Binding(key, access.collision(key)));
        binding.shapes.put(state, shape);
        binding.collision |= collision;
    }

    public void install() {
        try {
            for (Binding binding : pending.values()) {
                installed.add(binding);
                binding.owner.shapeDelegate().bindValue(binding);
                access.collision(binding.owner, binding.collision);
                binding.shapes.forEach((state, shape) -> {
                    access.rebuild(state);
                    // A compact state's geometry is per position, not the cache's empty-world sample.
                    if (shape instanceof ClientShapes.Variants) BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.setCache(state, null);
                });
            }
            pending.clear();
        } catch (RuntimeException | Error failure) {
            try { close(); } catch (RuntimeException | Error restore) { failure.addSuppressed(restore); }
            throw failure;
        }
    }

    @Override public void close() {
        pending.clear();
        IllegalStateException failure = null;
        for (Binding binding : installed.reversed()) {
            if (binding.owner.shapeDelegate().value() != binding) continue;
            binding.owner.shapeDelegate().bindValue(binding.previous);
            try {
                access.collision(binding.owner, binding.previousCollision);
            } catch (RuntimeException | Error error) {
                if (failure == null) failure = new IllegalStateException("Cannot restore native block shapes");
                failure.addSuppressed(error);
            }
            for (Object state : binding.shapes.keySet()) {
                try { access.rebuild(state); }
                catch (RuntimeException | Error error) {
                    if (failure == null) failure = new IllegalStateException("Cannot restore native block shapes");
                    failure.addSuppressed(error);
                }
            }
        }
        installed.clear();
        if (failure != null) throw failure;
    }
}
