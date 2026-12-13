package ict.minesunshineone.tavern.item.compat;

import java.util.function.Consumer;
import net.kaleidoscope.lib.compat.EntityClassResolver;
import net.kaleidoscope.lib.compat.NativeHookInstaller;
import net.kaleidoscope.lib.hook.NativeHookRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Snowball;
import org.bukkit.persistence.PersistentDataType;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Molotov projectile launching, fire placement, and native Snowball hit hook via NativeHookInstaller. */
final class MolotovCompat {
    private volatile NativeHookInstaller.SlottedHook hook;

    void shootMolotov(Snowball projectile, org.bukkit.entity.LivingEntity shooter) {
        Location direction = shooter.getLocation();
        ((Projectile) CraftEntityProxy.INSTANCE.getEntity(projectile)).shootFromRotation(
                (net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(shooter),
                direction.getPitch(), direction.getYaw(), 0f, .8f, 1f);
    }

    Object molotovFacing(Snowball projectile) {
        return ((net.minecraft.world.entity.Entity) CraftEntityProxy.INSTANCE.getEntity(projectile)).getDirection();
    }

    private static boolean ownsArea(World world, int x, int z, int radius) {
        int minX = (x - radius) >> 4;
        int maxX = (x + radius) >> 4;
        int minZ = (z - radius) >> 4;
        int maxZ = (z + radius) >> 4;
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                if (!world.isChunkLoaded(cx, cz) || !Bukkit.isOwnedByCurrentRegion(world, cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    BlockData molotovFire(Location location, Object facing) {
        World world = location.getWorld();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        if (y < world.getMinHeight() || y >= world.getMaxHeight()
                || !ownsArea(world, x, z, 1) || !world.getBlockAt(x, y, z).getType().isAir()) {
            return null;
        }
        Level level = (Level) CraftWorldProxy.INSTANCE.getWorld(world);
        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = BaseFireBlock.getState(level, pos);
        if (state.canSurvive(level, pos)) {
            return BlockStateUtils.fromBlockData(state);
        }
        if (ownsArea(world, x, z, 22) && BaseFireBlock.canBePlacedAt(level, pos, (Direction) facing)) {
            return BlockStateUtils.fromBlockData(state);
        }
        return null;
    }

    AutoCloseable installMolotovHit(Consumer<org.bukkit.entity.Projectile> onHit) {
        Class<?> snowballClass = EntityClassResolver.snowball();
        Object[] binding = new Object[]{new NamespacedKey("kaleidoscope_tavern", "molotov_projectile"), onHit};
        NativeHookInstaller.SlottedHook installed = NativeHookInstaller.installSlotted(
                snowballClass.getClassLoader(),
                TavernItemCompat.KEY_MOLOTOV_HIT,
                binding,
                named(snowballClass.getName()),
                1,
                false,
                false,
                slot -> (builder, type, loader, module, domain) -> builder
                        .visit(NativeHookInstaller.adviceForSlot(MolotovDamageAdvice.class, slot)
                                .on(named("onHitEntity").and(takesArguments(1))))
                        .visit(NativeHookInstaller.adviceForSlot(MolotovHitAdvice.class, slot)
                                .on(named("onHit").and(takesArguments(1)))));
        this.hook = installed;
        return () -> {
            this.hook = null;
            installed.close();
        };
    }

    void setMolotovActive(boolean active) {
        NativeHookInstaller.SlottedHook current = this.hook;
        if (current != null) {
            current.setActive(active);
        }
    }

    public static final class MolotovDamageAdvice {
        @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class)
        public static boolean enter(@Advice.This Object entity, @NativeHookInstaller.HookSlot int slot) {
            if ((NativeHookRegistry.activeMask & (1L << slot)) == 0L) {
                return false;
            }
            Object raw = NativeHookRegistry.getSlot(slot);
            if (!(raw instanceof Object[] binding) || binding.length < 1 || !(binding[0] instanceof NamespacedKey key)) {
                return false;
            }
            Entity bukkit = ((net.minecraft.world.entity.Entity) entity).getBukkitEntity();
            return bukkit instanceof org.bukkit.entity.Projectile projectile
                    && !projectile.getPersistentDataContainer().isEmpty()
                    && projectile.getPersistentDataContainer().has(key, PersistentDataType.BYTE);
        }
    }

    public static final class MolotovHitAdvice {
        @Advice.OnMethodExit
        @SuppressWarnings("unchecked")
        public static void exit(@Advice.This Object entity, @NativeHookInstaller.HookSlot int slot) {
            if ((NativeHookRegistry.activeMask & (1L << slot)) == 0L) {
                return;
            }
            try {
                Object raw = NativeHookRegistry.getSlot(slot);
                if (!(raw instanceof Object[] binding) || binding.length < 2
                        || !(binding[0] instanceof NamespacedKey key)
                        || !(binding[1] instanceof Consumer<?> handler)) {
                    return;
                }
                Entity bukkit = ((net.minecraft.world.entity.Entity) entity).getBukkitEntity();
                if (!(bukkit instanceof org.bukkit.entity.Projectile projectile)
                        || projectile.getPersistentDataContainer().isEmpty()
                        || !projectile.getPersistentDataContainer().has(key, PersistentDataType.BYTE)) {
                    return;
                }
                ((Consumer<org.bukkit.entity.Projectile>) handler).accept(projectile);
            } catch (Throwable error) {
                Bukkit.getLogger().log(java.util.logging.Level.SEVERE, "Native molotov hit callback failed", error);
            }
        }
    }
}
