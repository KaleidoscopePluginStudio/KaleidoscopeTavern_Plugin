package ict.minesunshineone.tavern.effect.compat;

import net.kaleidoscope.lib.compat.PacketTransport;
import ict.minesunshineone.tavern.effect.MovementRules;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.entity.Player;

/** Multi-version (1.21.1-26.3) player movement and jump-power compat bindings using invokeExact. */
final class EffectMovementCompat {
    private static final Method JUMP_POWER_METHOD = declaredMethod(LivingEntity.class, "getJumpPower");
    private static final MethodHandle JUMP_POWER_HANDLE = unreflectJumpPower(JUMP_POWER_METHOD);
    private static final MethodHandle KNOWN_MOVEMENT = optionalKnownMovement();
    private static final Field RECEIVED_MOVEMENT = optionalDeclaredField(ServerGamePacketListenerImpl.class, "receivedMovementThisTick");
    private static final Field RECEIVED_MOVE_PACKETS = RECEIVED_MOVEMENT != null ? null
            : optionalDeclaredField(ServerGamePacketListenerImpl.class, "receivedMovePacketCount");
    private static final Field KNOWN_MOVE_PACKETS = RECEIVED_MOVEMENT != null ? null
            : optionalDeclaredField(ServerGamePacketListenerImpl.class, "knownMovePacketCount");

    private EffectMovementCompat() { }

    static void validateMovement() {
        if (JUMP_POWER_METHOD.getReturnType() != float.class
                || (RECEIVED_MOVEMENT != null && RECEIVED_MOVEMENT.getType() != boolean.class)) {
            throw new IllegalStateException("Unsupported client movement bindings");
        }
    }

    static boolean playerMoved(Player player) {
        try {
            Object connection = ((ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player)).connection;
            if (RECEIVED_MOVEMENT != null) {
                return RECEIVED_MOVEMENT.getBoolean(connection);
            }
            if (RECEIVED_MOVE_PACKETS != null && KNOWN_MOVE_PACKETS != null) {
                return RECEIVED_MOVE_PACKETS.getInt(connection) != KNOWN_MOVE_PACKETS.getInt(connection);
            }
            return true;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    static MovementRules.Motion knownMovement(Player player) {
        ServerPlayer nativePlayer = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        Vec3 vector;
        if (KNOWN_MOVEMENT != null) {
            try {
                vector = (Vec3) KNOWN_MOVEMENT.invokeExact(nativePlayer);
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Cannot read ServerPlayer.getKnownMovement", error);
            }
        } else {
            vector = nativePlayer.getDeltaMovement();
        }
        return new MovementRules.Motion(vector.x, vector.y, vector.z);
    }

    static float jumpPower(Player player) {
        try {
            LivingEntity nativeActor = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(player);
            return (float) JUMP_POWER_HANDLE.invokeExact(nativeActor);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot read LivingEntity.getJumpPower", error);
        }
    }

    static void sendEntityMotion(Player player, int entityId, MovementRules.Motion velocity) {
        PacketTransport.send(BukkitAdaptor.adapt(player),
                new ClientboundSetEntityMotionPacket(entityId, new Vec3(velocity.x(), velocity.y(), velocity.z())));
    }

    private static MethodHandle unreflectJumpPower(Method method) {
        try {
            return MethodHandles.lookup().unreflect(method)
                    .asType(MethodType.methodType(float.class, LivingEntity.class));
        } catch (IllegalAccessException error) {
            throw new IllegalStateException("Cannot unreflect LivingEntity.getJumpPower", error);
        }
    }

    private static MethodHandle optionalKnownMovement() {
        try {
            return MethodHandles.publicLookup().findVirtual(
                    ServerPlayer.class, "getKnownMovement", MethodType.methodType(Vec3.class));
        } catch (ReflectiveOperationException absentOn1211) {
            return null;
        }
    }

    private static Method declaredMethod(Class<?> owner, String name) {
        try {
            Method method = owner.getDeclaredMethod(name);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static Field optionalDeclaredField(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException absent) {
            return null;
        }
    }
}
