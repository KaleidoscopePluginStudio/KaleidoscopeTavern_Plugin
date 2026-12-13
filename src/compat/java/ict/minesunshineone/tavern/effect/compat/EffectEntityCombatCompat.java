package ict.minesunshineone.tavern.effect.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kaleidoscope.lib.compat.ItemCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.craftbukkit.event.CraftEventFactory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;

/** Multi-version (1.21.1-26.3) entity, combat, drop-capture, and Folia teleport helpers. */
final class EffectEntityCombatCompat {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private static volatile MethodHandle hurtHandle;
    private static volatile boolean hurtInitialized;

    private static volatile MethodHandle setTargetHandle;
    private static volatile boolean setTargetThreeArg;
    private static volatile boolean setTargetInitialized;

    private static volatile Method foliaWorldDataMethod;
    private static volatile Field foliaCaptureDropsField;
    private static volatile Field paperCaptureDropsField;

    private static volatile boolean foliaTeleportChecked;
    private static volatile MethodHandle foliaTeleportHandle;
    private static volatile long foliaTeleportBaseFlags;
    private static volatile long foliaTeleportUnmountFlag;

    private EffectEntityCombatCompat() { }

    static float maxHealth(org.bukkit.entity.LivingEntity entity) {
        return ((LivingEntity) CraftEntityProxy.INSTANCE.getEntity(entity)).getMaxHealth();
    }

    static void heal(org.bukkit.entity.LivingEntity entity, float amount) {
        ((LivingEntity) CraftEntityProxy.INSTANCE.getEntity(entity)).heal(amount);
    }

    static int tickCount(Player player) {
        return ((net.minecraft.world.entity.player.Player) CraftEntityProxy.INSTANCE.getEntity(player)).tickCount;
    }

    static void resetTakeXpDelay(Player player) {
        ((net.minecraft.world.entity.player.Player) CraftEntityProxy.INSTANCE.getEntity(player)).takeXpDelay = 0;
    }

    static void playerTouchOrb(org.bukkit.entity.ExperienceOrb orb, Player player) {
        net.minecraft.world.entity.player.Player nativePlayer =
                (net.minecraft.world.entity.player.Player) CraftEntityProxy.INSTANCE.getEntity(player);
        ((ExperienceOrb) CraftEntityProxy.INSTANCE.getEntity(orb)).playerTouch(nativePlayer);
    }

    static boolean isCropBlock(Object nmsBlock) {
        return nmsBlock instanceof CropBlock;
    }

    static void causeFoodExhaustion(Player player, float exhaustion) {
        ((net.minecraft.world.entity.player.Player) CraftEntityProxy.INSTANCE.getEntity(player)).causeFoodExhaustion(exhaustion);
    }

    static void clearMobTarget(org.bukkit.entity.Mob mob) {
        Mob nativeMob = (Mob) CraftEntityProxy.INSTANCE.getEntity(mob);
        if (!setTargetInitialized) {
            synchronized (EffectEntityCombatCompat.class) {
                if (!setTargetInitialized) {
                    MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                    try {
                        setTargetHandle = lookup.unreflect(Mob.class.getMethod(
                                "setTarget", LivingEntity.class, EntityTargetEvent.TargetReason.class))
                                .asType(MethodType.methodType(void.class, Mob.class, LivingEntity.class, EntityTargetEvent.TargetReason.class));
                        setTargetThreeArg = false;
                    } catch (NoSuchMethodException legacy) {
                        try {
                            setTargetHandle = lookup.unreflect(Mob.class.getMethod(
                                    "setTarget", LivingEntity.class, EntityTargetEvent.TargetReason.class, boolean.class))
                                    .asType(MethodType.methodType(void.class, Mob.class, LivingEntity.class, EntityTargetEvent.TargetReason.class, boolean.class));
                            setTargetThreeArg = true;
                        } catch (ReflectiveOperationException error) {
                            throw new IllegalStateException("Cannot resolve Mob.setTarget", error);
                        }
                    } catch (IllegalAccessException error) {
                        throw new IllegalStateException("Cannot unreflect Mob.setTarget", error);
                    }
                    setTargetInitialized = true;
                }
            }
        }
        try {
            if (setTargetThreeArg) {
                setTargetHandle.invokeExact(nativeMob, (LivingEntity) null, EntityTargetEvent.TargetReason.FORGOT_TARGET, true);
            } else {
                setTargetHandle.invokeExact(nativeMob, (LivingEntity) null, EntityTargetEvent.TargetReason.FORGOT_TARGET);
            }
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot clear mob target", error);
        }
    }

    static double[] eyeAndLook(org.bukkit.entity.LivingEntity actor) {
        LivingEntity nativeActor = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(actor);
        Vec3 eye = nativeActor.getEyePosition();
        Vec3 look = nativeActor.getLookAngle();
        return new double[]{eye.x, eye.y, eye.z, look.x, look.y, look.z};
    }

    static float health(org.bukkit.entity.LivingEntity actor) {
        return ((LivingEntity) CraftEntityProxy.INSTANCE.getEntity(actor)).getHealth();
    }

    static float[] dimensions(org.bukkit.entity.LivingEntity entity) {
        LivingEntity nativeEntity = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(entity);
        return new float[]{nativeEntity.getBbHeight(), nativeEntity.getBbWidth()};
    }

    static int sonicBoomHit(org.bukkit.entity.LivingEntity actor, org.bukkit.entity.LivingEntity target, float damage) {
        LivingEntity nativeActor = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(actor);
        LivingEntity nativeTarget = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(target);
        DamageSource source = nativeActor.level().damageSources().sonicBoom(nativeActor);
        nativeTarget.lastDamageCancelled = false;
        boolean accepted = invokeHurt(nativeTarget, source, damage);
        return (accepted ? 1 : 0) | (!nativeTarget.lastDamageCancelled ? 2 : 0);
    }

    private static boolean invokeHurt(LivingEntity target, DamageSource source, float damage) {
        if (!hurtInitialized) {
            synchronized (EffectEntityCombatCompat.class) {
                if (!hurtInitialized) {
                    try {
                        if (VersionHelper.isOrAbove1_21_2) {
                            Method method = LivingEntity.class.getMethod("hurtServer", ServerLevel.class, DamageSource.class, float.class);
                            hurtHandle = MethodHandles.publicLookup().unreflect(method)
                                    .asType(MethodType.methodType(boolean.class, LivingEntity.class, ServerLevel.class, DamageSource.class, float.class));
                        } else {
                            Method method = LivingEntity.class.getMethod("hurt", DamageSource.class, float.class);
                            hurtHandle = MethodHandles.publicLookup().unreflect(method)
                                    .asType(MethodType.methodType(boolean.class, LivingEntity.class, DamageSource.class, float.class));
                        }
                        hurtInitialized = true;
                    } catch (ReflectiveOperationException error) {
                        throw new IllegalStateException("Cannot resolve LivingEntity hurt method", error);
                    }
                }
            }
        }
        try {
            if (VersionHelper.isOrAbove1_21_2) {
                return (boolean) hurtHandle.invokeExact(target, (ServerLevel) target.level(), source, damage);
            }
            return (boolean) hurtHandle.invokeExact(target, source, damage);
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot apply sonic boom damage", error);
        }
    }

    static float entityRandomFloat(org.bukkit.entity.LivingEntity entity) {
        return ((LivingEntity) CraftEntityProxy.INSTANCE.getEntity(entity)).getRandom().nextFloat();
    }

    static org.bukkit.inventory.ItemStack damageToOneRemaining(org.bukkit.inventory.ItemStack original) {
        ItemStack nativeCopy = (ItemStack) ItemCompat.asNMSCopy(original);
        if (nativeCopy.isDamageableItem()) {
            nativeCopy.setDamageValue(nativeCopy.getMaxDamage() - 1);
        }
        return ItemCompat.asBukkitCopy(nativeCopy);
    }

    static SoundCategory entitySoundSource(Entity entity) {
        return SoundCategory.valueOf(((net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(entity)).getSoundSource().name());
    }

    static boolean zenithTeleport(org.bukkit.entity.LivingEntity actor, Location destination, Consumer<Entity> onDelivered) {
        ensureFoliaTeleportProbed();
        if (foliaTeleportHandle != null) {
            try {
                net.minecraft.world.entity.Entity nativeEntity = (net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(actor);
                Vec3 motion = nativeEntity.getDeltaMovement();
                Vec3 position = new Vec3(destination.getX(), destination.getY(), destination.getZ());
                long flags = foliaTeleportBaseFlags | (actor.isInsideVehicle() ? foliaTeleportUnmountFlag : 0L);
                Consumer<Object> callback = delivered -> {
                    if (delivered instanceof net.minecraft.world.entity.Entity nativeDelivered) {
                        onDelivered.accept(nativeDelivered.getBukkitEntity());
                    }
                };
                return (boolean) foliaTeleportHandle.invokeExact(
                        nativeEntity,
                        (ServerLevel) BukkitAdaptor.adapt(destination.getWorld()).minecraftWorld(),
                        position,
                        Float.valueOf(destination.getYaw()),
                        Float.valueOf(destination.getPitch()),
                        motion,
                        PlayerTeleportEvent.TeleportCause.PLUGIN,
                        flags,
                        callback);
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Folia native teleportAsync failed", error);
            }
        }
        Vector preservedVelocity = actor.getVelocity().clone();
        if (actor.isInsideVehicle()) {
            actor.leaveVehicle();
        }
        actor.teleportAsync(destination, PlayerTeleportEvent.TeleportCause.PLUGIN).thenAccept(ok -> {
            if (Boolean.TRUE.equals(ok)) {
                actor.setVelocity(preservedVelocity);
                onDelivered.accept(actor);
            }
        });
        return true;
    }

    private static void ensureFoliaTeleportProbed() {
        if (foliaTeleportChecked) {
            return;
        }
        synchronized (EffectEntityCombatCompat.class) {
            if (foliaTeleportChecked) {
                return;
            }
            if (VersionHelper.hasFoliaPatch) {
                try {
                    Class<?> entityClass = net.minecraft.world.entity.Entity.class;
                    Method method = entityClass.getMethod("teleportAsync",
                            ServerLevel.class, Vec3.class, Float.class, Float.class, Vec3.class,
                            PlayerTeleportEvent.TeleportCause.class, long.class, Consumer.class);
                    long loadChunk = entityClass.getField("TELEPORT_FLAG_LOAD_CHUNK").getLong(null);
                    long teleportPassengers = entityClass.getField("TELEPORT_FLAG_TELEPORT_PASSENGERS").getLong(null);
                    long unmount = entityClass.getField("TELEPORT_FLAG_UNMOUNT").getLong(null);
                    foliaTeleportBaseFlags = loadChunk | teleportPassengers;
                    foliaTeleportUnmountFlag = unmount;
                    foliaTeleportHandle = MethodHandles.publicLookup().unreflect(method)
                            .asType(MethodType.methodType(boolean.class,
                                    net.minecraft.world.entity.Entity.class, ServerLevel.class, Vec3.class,
                                    Float.class, Float.class, Vec3.class,
                                    PlayerTeleportEvent.TeleportCause.class, long.class, Consumer.class));
                } catch (ReflectiveOperationException ignored) {
                    foliaTeleportHandle = null;
                }
            }
            foliaTeleportChecked = true;
        }
    }

    static Object beginCaptureDrops(World world, List<Object> drops) {
        Level level = (Level) CraftWorldProxy.INSTANCE.getWorld(world);
        try {
            if (VersionHelper.hasFoliaPatch) {
                Method getter = foliaWorldDataMethod;
                if (getter == null) {
                    getter = Level.class.getMethod("getCurrentWorldData");
                    foliaWorldDataMethod = getter;
                }
                Object data = getter.invoke(level);
                if (data == null) {
                    return null;
                }
                Field field = foliaCaptureDropsField;
                if (field == null) {
                    field = data.getClass().getField("captureDrops");
                    foliaCaptureDropsField = field;
                }
                Object previous = field.get(data);
                field.set(data, drops);
                return new Object[]{data, previous};
            }
            Field field = paperCaptureDropsField;
            if (field == null) {
                field = Level.class.getField("captureDrops");
                paperCaptureDropsField = field;
            }
            Object previous = field.get(level);
            field.set(level, drops);
            return new Object[]{level, previous};
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot swap level captureDrops", error);
        }
    }

    static void endCaptureDrops(World world, Object token) {
        if (!(token instanceof Object[] pair) || pair.length < 2 || pair[0] == null) {
            return;
        }
        try {
            Field field = VersionHelper.hasFoliaPatch ? foliaCaptureDropsField : paperCaptureDropsField;
            if (field != null) {
                field.set(pair[0], pair[1]);
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot restore level captureDrops", error);
        }
    }

    static boolean destroyBlock(World world, Player player, int x, int y, int z, boolean dropItems) {
        Level level = (Level) CraftWorldProxy.INSTANCE.getWorld(world);
        ServerPlayer actor = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        return level.destroyBlock(new BlockPos(x, y, z), dropItems, actor, 512);
    }

    @SuppressWarnings("unchecked")
    static void handleBlockDropItemEvent(Block block, BlockState before, Player player, List<Object> drops) {
        ServerPlayer actor = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        CraftEventFactory.handleBlockDropItemEvent(block, before, actor, (List<ItemEntity>) (List<?>) drops);
    }

    static void wearRandomArmor(Player player, World world, Runnable onNoArmor) {
        ServerPlayer actor = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        Level level = (Level) CraftWorldProxy.INSTANCE.getWorld(world);
        List<EquipmentSlot> slots = new ArrayList<>(4);
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!actor.getItemBySlot(slot).isEmpty()) {
                slots.add(slot);
            }
        }
        if (!slots.isEmpty()) {
            EquipmentSlot selected = slots.get(level.getRandom().nextInt(slots.size()));
            ItemStack armor = actor.getItemBySlot(selected);
            if (armor.isDamageableItem()) {
                armor.hurtAndBreak(1, actor, selected);
            }
        } else {
            onNoArmor.run();
        }
    }
}
