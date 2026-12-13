package ict.minesunshineone.tavern.effect.compat;

import ict.minesunshineone.tavern.effect.WaterWalkingBridge;
import ict.minesunshineone.tavern.effect.WaterWalkingHandle;
import java.lang.reflect.Field;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import net.kaleidoscope.lib.compat.NativeHookInstaller;
import net.minecraft.world.entity.LivingEntity;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Native Entity.collide hook for water walking, guarded to LivingEntity via NativeHookInstaller. */
final class EffectWaterWalkingCompat {
    private static final String WATER_TARGET = "net.minecraft.world.entity.Entity";

    private EffectWaterWalkingCompat() { }

    @SuppressWarnings("unchecked")
    static WaterWalkingHandle installWaterWalking(ClassLoader pluginLoader, BiFunction<Object, Object, Object> handler) {
        ConcurrentMap<UUID, BiFunction<Object, Object, Object>> handlers;
        AtomicBoolean installed;
        Field activeField;
        try {
            Class<?> actorClass = Class.forName(WATER_TARGET);
            Class<?> vectorClass = Class.forName("net.minecraft.world.phys.Vec3");
            if (actorClass.getDeclaredMethod("collide", vectorClass).getReturnType() != vectorClass
                    || actorClass.getDeclaredField("uuid").getType() != UUID.class) {
                throw new IllegalStateException("Incompatible native collision method/UUID field");
            }
            Class<?> bridge = NativeHookInstaller.injectClass(actorClass.getClassLoader(), WaterWalkingBridge.class);
            handlers = (ConcurrentMap<UUID, BiFunction<Object, Object, Object>>) bridge.getField("handlers").get(null);
            installed = (AtomicBoolean) bridge.getField("installed").get(null);
            activeField = bridge.getField("active");
            if (!handlers.isEmpty()) {
                throw new IllegalStateException("A water walking callback is already active");
            }
            activeField.setBoolean(null, false);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind native water walking", error);
        }
        if (!installed.compareAndSet(false, true)) {
            throw new IllegalStateException("An entity water collision transformer is already installed");
        }
        NativeHookInstaller.InstalledHook hook;
        try {
            hook = NativeHookInstaller.retransform("water walking", Set.of(WATER_TARGET),
                    (builder, type, loader, module, domain) -> builder.visit(
                            Advice.to(CollisionAdvice.class).on(
                                    named("collide").and(takesArguments(1))
                                            .and(takesArgument(0, named("net.minecraft.world.phys.Vec3"))))));
        } catch (Throwable error) {
            installed.set(false);
            throw error;
        }
        return new WaterWalkingHandle() {
            private volatile boolean closed;

            private void syncActive() {
                try {
                    activeField.setBoolean(null, !handlers.isEmpty());
                } catch (IllegalAccessException error) {
                    throw new IllegalStateException("Cannot toggle WaterWalkingBridge.active", error);
                }
            }

            @Override
            public synchronized void active(UUID id, boolean value) {
                if (!this.closed && value) {
                    handlers.put(id, handler);
                    if (this.closed) {
                        handlers.remove(id, handler);
                    }
                } else {
                    handlers.remove(id, handler);
                }
                syncActive();
            }

            @Override
            public synchronized void disableAll() {
                handlers.entrySet().removeIf(entry -> entry.getValue() == handler);
                syncActive();
            }

            @Override
            public boolean ready() {
                return !this.closed;
            }

            @Override
            public synchronized void close() {
                if (this.closed) {
                    return;
                }
                this.closed = true;
                disableAll();
                try {
                    hook.close();
                } finally {
                    installed.set(false);
                }
            }
        };
    }

    public static final class CollisionAdvice {
        @Advice.OnMethodExit
        public static void exit(@Advice.This Object actor,
                                @Advice.FieldValue("uuid") UUID id,
                                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object movement) {
            if (WaterWalkingBridge.active && actor instanceof LivingEntity) {
                movement = WaterWalkingBridge.adjust(id, actor, movement);
            }
        }
    }
}
