package ict.minesunshineone.tavern.item.compat;

import ict.minesunshineone.tavern.item.ItemCompatBridge;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** Multi-version (1.21.1-26.3) wearer pose, swing animation, entity targeting, and particle/shadow helpers. */
final class WearerCompat {
    private static final class SwingNative {
        static final MethodHandle GET_SWING_ANIMATION;
        static final MethodHandle GET_CURRENT_SWING;
        static final MethodHandle SWING_HAND;
        static final MethodHandle GET_ATTACK_ANIM;
        static final Field SWINGING_ARM_FIELD;

        static {
            MethodHandle swingAnim = null;
            MethodHandle currentSwing = null;
            MethodHandle swingHand = null;
            MethodHandle attackAnim = null;
            Field swingingArm = null;
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            try {
                Method animMethod = LivingEntity.class.getMethod("getSwingAnimation", float.class);
                Method curMethod = LivingEntity.class.getMethod("getCurrentSwing");
                swingAnim = lookup.unreflect(animMethod)
                        .asType(MethodType.methodType(float.class, LivingEntity.class, float.class));
                currentSwing = lookup.unreflect(curMethod)
                        .asType(MethodType.methodType(Object.class, LivingEntity.class));
                swingHand = lookup.unreflect(curMethod.getReturnType().getMethod("hand"))
                        .asType(MethodType.methodType(Object.class, Object.class));
            } catch (ReflectiveOperationException legacy) {
                try {
                    attackAnim = lookup.unreflect(LivingEntity.class.getMethod("getAttackAnim", float.class))
                            .asType(MethodType.methodType(float.class, LivingEntity.class, float.class));
                    swingingArm = LivingEntity.class.getField("swingingArm");
                } catch (ReflectiveOperationException error) {
                    throw new IllegalStateException("Cannot resolve LivingEntity swing API", error);
                }
            }
            GET_SWING_ANIMATION = swingAnim;
            GET_CURRENT_SWING = currentSwing;
            SWING_HAND = swingHand;
            GET_ATTACK_ANIM = attackAnim;
            SWINGING_ARM_FIELD = swingingArm;
        }
    }

    private WearerCompat() { }

    static void releaseUsingItem(Player player) {
        ((LivingEntity) CraftEntityProxy.INSTANCE.getEntity(player)).releaseUsingItem();
    }

    static Object rootVehicle(Entity entity) {
        return ((net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(entity)).getRootVehicle();
    }

    static boolean selectableEntity(Entity actor, Object playerVehicle) {
        net.minecraft.world.entity.Entity raw = (net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(actor);
        return raw.getRootVehicle() != playerVehicle && raw.isPickable() && !raw.isSpectator();
    }

    static ItemCompatBridge.WearSnapshot inspectWearer(org.bukkit.entity.LivingEntity actor, boolean isPlayer, boolean sleeping, boolean fallFlying) {
        LivingEntity nativeActor = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(actor);
        int fallTicks = fallFlying ? nativeActor.getFallFlyingTicks() : 0;
        int deathTicks = nativeActor.deathTime;
        int bed = -1;
        if (sleeping) {
            Direction direction = nativeActor.getBedOrientation();
            if (direction != null) {
                bed = switch (direction) {
                    case SOUTH -> 0;
                    case WEST -> 1;
                    case NORTH -> 2;
                    case EAST -> 3;
                    default -> -1;
                };
            }
        }
        float standingEyeHeight = bed >= 0 ? nativeActor.getEyeHeight(Pose.STANDING) : 0f;
        float scale = nativeActor.getScale();
        float swingProgress = 0f;
        boolean swingOffHand = false;
        if (isPlayer) {
            try {
                if (SwingNative.GET_SWING_ANIMATION != null) {
                    float progress = (float) SwingNative.GET_SWING_ANIMATION.invokeExact(nativeActor, 1f);
                    if (progress > 0f) {
                        Object swing = SwingNative.GET_CURRENT_SWING.invokeExact(nativeActor);
                        if (swing != null) {
                            swingProgress = progress;
                            swingOffHand = SwingNative.SWING_HAND.invokeExact(swing) == InteractionHand.OFF_HAND;
                        }
                    }
                } else {
                    float progress = (float) SwingNative.GET_ATTACK_ANIM.invokeExact(nativeActor, 1f);
                    if (progress > 0f) {
                        swingProgress = progress;
                        swingOffHand = SwingNative.SWINGING_ARM_FIELD.get(nativeActor) == InteractionHand.OFF_HAND;
                    }
                }
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Cannot inspect wearer swing state", error);
            }
        }
        boolean capeShown = !(nativeActor instanceof net.minecraft.world.entity.player.Player nativePlayer)
                || nativePlayer.isModelPartShown(PlayerModelPart.CAPE);
        return new ItemCompatBridge.WearSnapshot(fallTicks, deathTicks, bed, standingEyeHeight, scale, swingProgress, swingOffHand, capeShown);
    }

    static boolean isRemoved(org.bukkit.entity.LivingEntity actor) {
        return ((net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(actor)).isRemoved();
    }

    static net.kyori.adventure.text.Component noShadow(net.kyori.adventure.text.Component component) {
        if (!VersionHelper.isOrAbove1_21_4) {
            return component;
        }
        return ShadowSupport.clear(component);
    }

    static void spawnEffectParticle(World world, Location location, int count,
                                    double dx, double dy, double dz, double extra, org.bukkit.Color color, float power) {
        if (Particle.EFFECT.getDataType() == Void.class) {
            world.spawnParticle(Particle.EFFECT, location, count, dx, dy, dz, extra);
        } else {
            SpellSupport.spawn(world, location, count, dx, dy, dz, extra, color, power);
        }
    }

    private static final class ShadowSupport {
        static net.kyori.adventure.text.Component clear(net.kyori.adventure.text.Component component) {
            return component.shadowColor(net.kyori.adventure.text.format.ShadowColor.none());
        }
    }

    private static final class SpellSupport {
        static void spawn(World world, Location location, int count,
                          double dx, double dy, double dz, double extra, org.bukkit.Color color, float power) {
            world.spawnParticle(Particle.EFFECT, location, count, dx, dy, dz, extra, new Particle.Spell(color, power));
        }
    }
}
