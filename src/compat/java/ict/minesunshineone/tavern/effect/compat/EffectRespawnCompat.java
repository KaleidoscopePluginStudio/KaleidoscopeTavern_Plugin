package ict.minesunshineone.tavern.effect.compat;

import ict.minesunshineone.tavern.effect.PlayerRespawnBridge;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.kaleidoscope.lib.compat.NativeHookInstaller;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArgument;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Native ServerPlayer respawn/clone hook installed through shared NativeHookInstaller. */
final class EffectRespawnCompat {
    private static final String RESPAWN_TARGET = "net.minecraft.server.level.ServerPlayer";

    private EffectRespawnCompat() { }

    @SuppressWarnings("unchecked")
    static AutoCloseable installPlayerRespawn(ClassLoader pluginLoader, Consumer<Object> handler) {
        boolean hasFoliaRespawn;
        AtomicReference<Consumer<Object>> handlers;
        AtomicBoolean installed;
        try {
            Class<?> playerClass = Class.forName(RESPAWN_TARGET);
            if (playerClass.getDeclaredMethod("restoreFrom", playerClass, boolean.class).getReturnType() != void.class) {
                throw new IllegalStateException("Native ServerPlayer.restoreFrom signature changed");
            }
            boolean foliaMethod = false;
            try {
                Class<?> reasonClass = Class.forName("org.bukkit.event.player.PlayerRespawnEvent$RespawnReason");
                foliaMethod = playerClass.getDeclaredMethod("respawn", Consumer.class, reasonClass, boolean.class).getReturnType() == void.class;
            } catch (ClassNotFoundException | NoSuchMethodException nonFolia) {
                foliaMethod = false;
            }
            hasFoliaRespawn = foliaMethod;
            Class<?> bridge = NativeHookInstaller.injectClass(playerClass.getClassLoader(), PlayerRespawnBridge.class);
            handlers = (AtomicReference<Consumer<Object>>) bridge.getField("handler").get(null);
            installed = (AtomicBoolean) bridge.getField("installed").get(null);
            if (handlers.get() != null) {
                throw new IllegalStateException("A player respawn callback is already active");
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind native player respawn", error);
        }
        if (!installed.compareAndSet(false, true)) {
            throw new IllegalStateException("A player respawn transformer is already installed");
        }
        boolean hookRespawn = hasFoliaRespawn;
        NativeHookInstaller.InstalledHook hook;
        try {
            hook = NativeHookInstaller.retransform("player respawn", Set.of(RESPAWN_TARGET),
                    (builder, type, loader, module, domain) -> {
                        DynamicType.Builder<?> out = builder.visit(Advice.to(CloneAdvice.class).on(
                                named("restoreFrom").and(takesArguments(2))
                                        .and(takesArgument(0, named(RESPAWN_TARGET)))
                                        .and(takesArgument(1, boolean.class))));
                        if (hookRespawn) {
                            out = out.visit(Advice.to(CompletionAdvice.class).on(
                                    named("respawn").and(takesArguments(3))
                                            .and(takesArgument(0, Consumer.class))
                                            .and(takesArgument(1, named("org.bukkit.event.player.PlayerRespawnEvent$RespawnReason")))
                                            .and(takesArgument(2, boolean.class))));
                        }
                        return out;
                    });
        } catch (Throwable error) {
            installed.set(false);
            throw error;
        }
        if (!handlers.compareAndSet(null, handler)) {
            try {
                hook.close();
            } finally {
                installed.set(false);
            }
            throw new IllegalStateException("Player respawn callback changed during installation");
        }
        AtomicBoolean closed = new AtomicBoolean();
        return () -> {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            handlers.compareAndSet(handler, null);
            try {
                hook.close();
            } finally {
                installed.set(false);
            }
        };
    }

    public static final class CompletionAdvice {
        @Advice.OnMethodEnter
        public static void enter(@Advice.Argument(value = 0, readOnly = false) Consumer<Object> callback) {
            callback = PlayerRespawnBridge.wrap(callback);
        }
    }

    public static final class CloneAdvice {
        @Advice.OnMethodExit
        public static void exit(@Advice.This Object actor) {
            PlayerRespawnBridge.restored(actor);
        }
    }
}
