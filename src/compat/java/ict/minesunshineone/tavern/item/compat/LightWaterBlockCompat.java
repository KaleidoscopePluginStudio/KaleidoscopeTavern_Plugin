package ict.minesunshineone.tavern.item.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import net.kaleidoscope.lib.compat.EntityClassResolver;
import net.kaleidoscope.lib.compat.EnvironmentCompat;
import net.kaleidoscope.lib.compat.ItemCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BukkitItemUtils;
import net.momirealms.craftengine.bukkit.util.DirectionUtils;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameEvent;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Statistic;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.inventory.EquipmentSlot;

/** Multi-version (1.21.1-26.3) string-light water bucket and block-interaction forwarding helpers. */
final class LightWaterBlockCompat {
    private static final BlockState WATER_BLOCK = Blocks.WATER.defaultBlockState();
    private static final FluidState WATER_STATE = WATER_BLOCK.getFluidState();

    private static final class CriteriaNative {
        static final Object PLACED_BLOCK;
        static final MethodHandle PLACED_TRIGGER;
        static final Object FILLED_BUCKET;
        static final MethodHandle FILLED_TRIGGER;

        static {
            try {
                Class<?> triggers = EntityClassResolver.criteriaTriggers();
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                PLACED_BLOCK = triggers.getField("PLACED_BLOCK").get(null);
                PLACED_TRIGGER = resolveTrigger(lookup, PLACED_BLOCK.getClass(), ServerPlayer.class, BlockPos.class)
                        .asType(MethodType.methodType(void.class, Object.class, ServerPlayer.class, BlockPos.class, ItemStack.class));
                FILLED_BUCKET = triggers.getField("FILLED_BUCKET").get(null);
                FILLED_TRIGGER = resolveTrigger(lookup, FILLED_BUCKET.getClass(), ServerPlayer.class)
                        .asType(MethodType.methodType(void.class, Object.class, ServerPlayer.class, ItemStack.class));
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot resolve CriteriaTriggers bindings", error);
            }
        }

        private static MethodHandle resolveTrigger(MethodHandles.Lookup lookup, Class<?> owner, Class<?>... prefix)
                throws ReflectiveOperationException {
            Class<?>[] modern = new Class<?>[prefix.length + 1];
            System.arraycopy(prefix, 0, modern, 0, prefix.length);
            modern[prefix.length] = EntityClassResolver.itemInstanceOrStack();
            try {
                return lookup.unreflect(owner.getMethod("trigger", modern));
            } catch (NoSuchMethodException fallback) {
                modern[prefix.length] = ItemStack.class;
                return lookup.unreflect(owner.getMethod("trigger", modern));
            }
        }
    }

    private static final class WaterNative {
        static final MethodHandle MAY_INTERACT;
        static final MethodHandle CAN_PLACE_LIQUID;
        static final MethodHandle PICKUP_BLOCK;

        static {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MAY_INTERACT = resolveActorMethod(lookup, Level.class, "mayInteract",
                    net.minecraft.world.entity.Entity.class, BlockPos.class)
                    .asType(MethodType.methodType(boolean.class, Level.class, net.minecraft.world.entity.Entity.class, BlockPos.class));
            CAN_PLACE_LIQUID = resolveActorMethod(lookup, LiquidBlockContainer.class, "canPlaceLiquid",
                    LivingEntity.class, BlockGetter.class, BlockPos.class, BlockState.class, Fluid.class)
                    .asType(MethodType.methodType(boolean.class, LiquidBlockContainer.class, LivingEntity.class, Level.class, BlockPos.class, BlockState.class, Fluid.class));
            PICKUP_BLOCK = resolveActorMethod(lookup, BucketPickup.class, "pickupBlock",
                    LivingEntity.class, LevelAccessor.class, BlockPos.class, BlockState.class)
                    .asType(MethodType.methodType(ItemStack.class, BucketPickup.class, LivingEntity.class, Level.class, BlockPos.class, BlockState.class));
        }

        private static MethodHandle resolveActorMethod(MethodHandles.Lookup lookup, Class<?> owner, String name,
                                                       Class<?> modernActor, Class<?>... rest) {
            Class<?>[] params = new Class<?>[rest.length + 1];
            System.arraycopy(rest, 0, params, 1, rest.length);
            params[0] = modernActor;
            try {
                return lookup.unreflect(owner.getMethod(name, params));
            } catch (ReflectiveOperationException legacy) {
                params[0] = net.minecraft.world.entity.player.Player.class;
                try {
                    return lookup.unreflect(owner.getMethod(name, params));
                } catch (ReflectiveOperationException error) {
                    throw new IllegalStateException("Cannot resolve " + owner.getSimpleName() + "." + name, error);
                }
            }
        }

        static boolean mayInteract(Level level, net.minecraft.world.entity.Entity actor, BlockPos pos) {
            try {
                return (boolean) MAY_INTERACT.invokeExact(level, actor, pos);
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Cannot invoke Level.mayInteract", error);
            }
        }

        static boolean canPlaceLiquid(LiquidBlockContainer container, LivingEntity actor,
                                      Level level, BlockPos pos, BlockState state, Fluid fluid) {
            try {
                return (boolean) CAN_PLACE_LIQUID.invokeExact(container, actor, level, pos, state, fluid);
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Cannot invoke LiquidBlockContainer.canPlaceLiquid", error);
            }
        }

        static ItemStack pickupBlock(BucketPickup pickup, LivingEntity actor,
                                     Level level, BlockPos pos, BlockState state) {
            try {
                return (ItemStack) PICKUP_BLOCK.invokeExact(pickup, actor, level, pos, state);
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Cannot invoke BucketPickup.pickupBlock", error);
            }
        }
    }

    private static final class InteractionNative {
        static final Object FAIL;
        static final MethodHandle CONSUMES_ACTION;

        static {
            try {
                Class<?> type = net.minecraft.world.InteractionResult.class;
                FAIL = type.getField("FAIL").get(null);
                CONSUMES_ACTION = MethodHandles.publicLookup().unreflect(type.getMethod("consumesAction"))
                        .asType(MethodType.methodType(boolean.class, Object.class));
            } catch (ReflectiveOperationException error) {
                throw new ExceptionInInitializerError(error);
            }
        }

        static boolean isFail(Object result) {
            return FAIL.equals(result);
        }

        static boolean consumesAction(Object result) {
            if (result == null) {
                return false;
            }
            try {
                return (boolean) CONSUMES_ACTION.invokeExact(result);
            } catch (Throwable error) {
                if (error instanceof Error err) {
                    throw err;
                }
                throw new IllegalStateException("Cannot inspect InteractionResult.consumesAction()", error);
            }
        }
    }

    private static final class GameModeFrame implements AutoCloseable {
        final ServerPlayerGameMode mode;
        final boolean interactResult, firedInteract;
        final BlockPos interactPosition;
        final InteractionHand interactHand;
        final ItemStack interactItemStack;

        GameModeFrame(ServerPlayerGameMode mode) {
            this.mode = mode;
            this.interactResult = mode.interactResult;
            this.firedInteract = mode.firedInteract;
            this.interactPosition = mode.interactPosition;
            this.interactHand = mode.interactHand;
            this.interactItemStack = mode.interactItemStack;
        }

        @Override
        public void close() {
            this.mode.interactResult = this.interactResult;
            this.mode.firedInteract = this.firedInteract;
            this.mode.interactPosition = this.interactPosition;
            this.mode.interactHand = this.interactHand;
            this.mode.interactItemStack = this.interactItemStack;
        }
    }

    private LightWaterBlockCompat() { }

    private static BlockPos blockPos(Location location) {
        return new BlockPos(location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    private static boolean ownedLocation(Location location) {
        return location.getBlockY() >= location.getWorld().getMinHeight()
                && location.getBlockY() < location.getWorld().getMaxHeight()
                && location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)
                && Bukkit.isOwnedByCurrentRegion(location);
    }

    private static boolean insideWater(Block block, BlockState state, Level level, BlockPos position, ServerPlayer player, boolean sneaking) {
        boolean replace = state.canBeReplaced(Fluids.WATER);
        boolean accepts = block instanceof LiquidBlockContainer container && WaterNative.canPlaceLiquid(container, player, level, position, state, Fluids.WATER);
        return state.isAir() || (!sneaking && (replace || accepts));
    }

    static boolean permittedWater(Player player, Location location) {
        if (!Bukkit.isOwnedByCurrentRegion(player) || !ownedLocation(location)) {
            return false;
        }
        Level level = (Level) BukkitAdaptor.adapt(location.getWorld()).minecraftWorld();
        BlockPos position = blockPos(location);
        return WaterNative.mayInteract(level, (net.minecraft.world.entity.Entity) BukkitAdaptor.adapt(player).minecraftEntity(), position)
                && level.getWorldBorder().isWithinBounds(position);
    }

    static InteractionResult interactWater(Player player, EquipmentSlot hand, Location anchor, BlockFace face, BooleanSupplier valid) {
        org.bukkit.inventory.ItemStack held = player.getInventory().getItem(hand);
        boolean filling = held.getType() == Material.BUCKET;
        if ((!filling && held.getType() != Material.WATER_BUCKET) || player.hasCooldown(held.getType())) {
            return InteractionResult.FAIL;
        }
        Location adjacent = anchor.clone().add(face.getModX(), face.getModY(), face.getModZ());
        if (!permittedWater(player, anchor) || !ownedLocation(adjacent)) {
            return InteractionResult.FAIL;
        }
        Level level = (Level) BukkitAdaptor.adapt(anchor.getWorld()).minecraftWorld();
        ServerPlayer actor = (ServerPlayer) BukkitAdaptor.adapt(player).minecraftEntity();
        BlockPos root = blockPos(anchor);
        Direction direction = (Direction) DirectionUtils.toNMSDirection(net.momirealms.craftengine.core.util.Direction.valueOf(face.name()));
        if (!WaterNative.mayInteract(level, actor, root) || !actor.mayUseItemAt(blockPos(adjacent), direction, (ItemStack) ItemCompat.unwrap(held))) {
            return InteractionResult.FAIL;
        }
        Location target = anchor;
        BlockPos position = root;
        BlockState state = level.getBlockState(root);
        Block block = state.getBlock();
        if (filling) {
            if (!(block instanceof BucketPickup) || !state.getFluidState().isSource()) {
                return InteractionResult.FAIL;
            }
        } else if (!insideWater(block, state, level, position, actor, player.isSneaking())) {
            target = adjacent;
            position = blockPos(target);
            state = level.getBlockState(position);
            block = state.getBlock();
            if (!insideWater(block, state, level, position, actor, false)) {
                return InteractionResult.FAIL;
            }
        }
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, filling ? Flag.INTERACT : Flag.PLACE, target)) {
            return InteractionResult.FAIL;
        }
        if (!level.getWorldBorder().isWithinBounds(position)) {
            return InteractionResult.FAIL;
        }
        org.bukkit.inventory.ItemStack before = held.clone();
        PlayerBucketEvent event = filling
                ? new PlayerBucketFillEvent(player, target.getBlock(), anchor.getBlock(), face, Material.BUCKET,
                new org.bukkit.inventory.ItemStack(Material.WATER_BUCKET), hand)
                : new PlayerBucketEmptyEvent(player, target.getBlock(), anchor.getBlock(), face, Material.WATER_BUCKET,
                new org.bukkit.inventory.ItemStack(Material.BUCKET), hand);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled() || !valid.getAsBoolean() || !Bukkit.isOwnedByCurrentRegion(player) || !ownedLocation(target)
                || level.getBlockState(position) != state || !before.equals(player.getInventory().getItem(hand))) {
            return InteractionResult.FAIL;
        }
        held = player.getInventory().getItem(hand);
        org.bukkit.inventory.ItemStack output = event.getItemStack() == null
                ? org.bukkit.inventory.ItemStack.empty()
                : event.getItemStack().clone();
        ItemStack outputNative = (ItemStack) ItemCompat.unwrap(output);
        ItemStack nativeHeld = (ItemStack) ItemCompat.unwrap(held);
        ItemStack taken = null;
        boolean evaporates = !filling && EnvironmentCompat.waterEvaporates(target.getWorld(), target);
        if (filling) {
            taken = WaterNative.pickupBlock((BucketPickup) block, actor, level, position, state);
            if (taken.isEmpty()) {
                return InteractionResult.FAIL;
            }
        } else if (!evaporates) {
            if (block instanceof LiquidBlockContainer container) {
                if (!container.placeLiquid(level, position, state, WATER_STATE)) {
                    return InteractionResult.FAIL;
                }
            } else {
                if (state.canBeReplaced(Fluids.WATER) && !state.liquid()) {
                    level.destroyBlock(position, true);
                }
                if (!level.setBlock(position, WATER_BLOCK, UpdateFlags.UPDATE_ALL_IMMEDIATE) && !state.getFluidState().isSource()) {
                    return InteractionResult.FAIL;
                }
            }
        }
        if (evaporates) {
            ThreadLocalRandom random = ThreadLocalRandom.current();
            target.getWorld().playSound(target, Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS,
                    .5f, 2.6f + (random.nextFloat() - random.nextFloat()) * .8f);
            for (int i = 0; i < 8; i++) {
                player.spawnParticle(Particle.LARGE_SMOKE,
                        target.clone().add(random.nextDouble(), random.nextDouble(), random.nextDouble()), 1, 0, 0, 0, 0);
            }
        } else {
            target.getWorld().playSound(filling ? player.getLocation() : target.clone().add(.5, .5, .5),
                    filling ? Sound.ITEM_BUCKET_FILL : Sound.ITEM_BUCKET_EMPTY,
                    filling ? SoundCategory.PLAYERS : SoundCategory.BLOCKS, 1, 1);
            target.getWorld().sendGameEvent(player, filling ? GameEvent.FLUID_PICKUP : GameEvent.FLUID_PLACE,
                    target.clone().add(.5, .5, .5).toVector());
        }
        try {
            if (!filling) {
                CriteriaNative.PLACED_TRIGGER.invokeExact(CriteriaNative.PLACED_BLOCK, actor, root, nativeHeld);
            }
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot trigger PLACED_BLOCK advancement", error);
        }
        player.incrementStatistic(Statistic.USE_ITEM, before.getType());
        boolean keepDefaultCreativeBucket = !filling && player.getGameMode() == GameMode.CREATIVE
                && output.equals(new org.bukkit.inventory.ItemStack(Material.BUCKET));
        ItemStack returned = keepDefaultCreativeBucket ? nativeHeld : ItemUtils.createFilledResult(nativeHeld, actor, outputNative);
        try {
            if (filling) {
                CriteriaNative.FILLED_TRIGGER.invokeExact(CriteriaNative.FILLED_BUCKET, actor, taken);
            }
        } catch (Throwable error) {
            if (error instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException("Cannot trigger FILLED_BUCKET advancement", error);
        }
        player.getInventory().setItem(hand, ItemCompat.asCraftMirror(returned));
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    static InteractionResult interactBlock(InteractEntityContext context, Location anchor, BooleanSupplier valid) {
        if (context.getPlayer() == null) {
            return InteractionResult.FAIL;
        }
        var viewer = context.getPlayer();
        Player player = (Player) viewer.platformPlayer();
        var face = context.getClickedFace();
        if (player.isHandRaised() || BukkitItemUtils.isDebugStick(context.getItem())) {
            return InteractionResult.FAIL;
        }
        Location adjacent = anchor.clone().add(face.stepX(), face.stepY(), face.stepZ());
        World world = anchor.getWorld();
        var center = new net.momirealms.craftengine.core.world.Vec3d(anchor.getBlockX() + .5, anchor.getBlockY() + .5, anchor.getBlockZ() + .5);
        if (player.getWorld() != world || !permittedWater(player, anchor)
                || adjacent.getBlockY() < world.getMinHeight() || adjacent.getBlockY() >= world.getMaxHeight()
                || !viewer.canInteractPoint(center, 1)
                || !world.isChunkLoaded(adjacent.getBlockX() >> 4, adjacent.getBlockZ() >> 4)
                || !Bukkit.isOwnedByCurrentRegion(adjacent) || !valid.getAsBoolean()) {
            return InteractionResult.FAIL;
        }
        var at = context.getClickLocation();
        BlockPos position = new BlockPos(anchor.getBlockX(), anchor.getBlockY(), anchor.getBlockZ());
        BlockHitResult hit = new BlockHitResult(new Vec3(at.x, at.y, at.z), (Direction) DirectionUtils.toNMSDirection(face), position, false);
        ServerPlayer actor = (ServerPlayer) BukkitAdaptor.adapt(player).minecraftEntity();
        Level level = (Level) BukkitAdaptor.adapt(world).minecraftWorld();
        InteractionHand hand = context.getHand() == net.momirealms.craftengine.core.entity.player.InteractionHand.MAIN_HAND
                ? InteractionHand.MAIN_HAND
                : InteractionHand.OFF_HAND;
        BooleanSupplier stillValid = () -> player.getWorld() == world
                && Bukkit.isOwnedByCurrentRegion(player)
                && Bukkit.isOwnedByCurrentRegion(anchor)
                && viewer.canInteractPoint(center, 1)
                && !player.isHandRaised()
                && valid.getAsBoolean();
        if (!stillValid.getAsBoolean() || viewer.hasInteractionInThisTick()) {
            return InteractionResult.FAIL;
        }
        ServerPlayerGameMode mode = actor.gameMode;
        try (GameModeFrame ignored = new GameModeFrame(mode)) {
            mode.interactResult = false;
            mode.firedInteract = false;
            ItemStack held = actor.getItemInHand(hand);
            Object result = mode.useItemOn(actor, level, held, hand, hit);
            if (mode.interactResult || InteractionNative.isFail(result)) {
                return InteractionResult.FAIL;
            }
            if (InteractionNative.consumesAction(result) || viewer.hasInteractionInThisTick()) {
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            if (!stillValid.getAsBoolean()) {
                return InteractionResult.FAIL;
            }
            held = actor.getItemInHand(hand);
            if (!held.isEmpty()) {
                result = mode.useItem(actor, level, held, hand);
                if (InteractionNative.isFail(result)) {
                    return InteractionResult.FAIL;
                }
                if (InteractionNative.consumesAction(result) || viewer.hasInteractionInThisTick()) {
                    return InteractionResult.SUCCESS_AND_CANCEL;
                }
            }
            return InteractionResult.PASS;
        }
    }
}
