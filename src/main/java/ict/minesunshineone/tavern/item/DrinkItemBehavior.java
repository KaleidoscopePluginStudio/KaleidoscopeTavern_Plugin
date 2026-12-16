package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.recipe.ItemPolicy;

import ict.minesunshineone.tavern.block.entity.DrinkController;
import ict.minesunshineone.tavern.block.entity.DrinkFacing;
import java.util.List;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Empty containers place normally; filled drinks place while sneaking and otherwise remain drinkable. */
public final class DrinkItemBehavior extends BlockItemBehavior {
    private final boolean drinkable;
    public DrinkItemBehavior(Key block, boolean drinkable) { super(block); this.drinkable = drinkable; }
    public boolean isDrinkable() { return drinkable; }

    // CE dispatches cancellable events between placeBlock and loadCustomDataFromItem. Scope the
    // reservation to this synchronous call, including reentrant placements on the same region.
    private static final ThreadLocal<Hand> ACTIVE = new ThreadLocal<>();
    private static final class Rejected extends RuntimeException { }
    private static final class Hand {
        final BlockPlaceContext context;
        final Direction facing;
        final ItemStack held;
        final DrinkController.HandToken token = new DrinkController.HandToken();
        Location at;
        ImmutableBlockState state;
        BlockState previous;

        Hand(BlockPlaceContext context) {
            this.context = context;
            this.facing = DrinkFacing.placement(context);
            this.held = ItemStackUtils.getBukkitStack(context.getItem()).clone();
        }

        boolean valid() {
            if (!owned(context, context.getClickedPos()) || !owned(context, context.getAgainstPos())) return false;
            if (context.getPlayer() == null) return true;
            Player player = (Player) context.getPlayer().platformPlayer();
            var slot = context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
            return Bukkit.isOwnedByCurrentRegion(player) && player.isValid() && !player.isDead()
                    && player.getWorld() == context.getLevel().platformWorld()
                    && held.equals(player.getInventory().getItem(slot));
        }

        boolean reserved() {
            return at != null && DrinkController.ownsHandPlacement(at, token);
        }
    }

    private static boolean owned(UseOnContext context, BlockPos pos) {
        World world = (World) context.getLevel().platformWorld();
        return Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4)
                && world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4);
    }

    @Override public InteractionResult useOnBlock(UseOnContext context) {
        if (context.getPlayer() != null && !Bukkit.isOwnedByCurrentRegion((Player) context.getPlayer().platformPlayer())) {
            return InteractionResult.FAIL;
        }
        if (!drinkable || context.getPlayer() == null || context.isSecondaryUseActive()) {
            if (!owned(context, context.getClickedPos())) return InteractionResult.FAIL;
            return super.useOnBlock(context);
        }
        Player player = (Player) context.getPlayer().platformPlayer();
        player.startUsingItem(context.getHand() == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @Override public InteractionResult place(BlockPlaceContext context) {
        if (!ItemPolicy.placeable(context.getItem().id().asString())) return InteractionResult.FAIL;
        if (!owned(context, context.getClickedPos()) || !owned(context, context.getAgainstPos())) return InteractionResult.FAIL;
        if (context.getPlayer() != null && !Bukkit.isOwnedByCurrentRegion((Player) context.getPlayer().platformPlayer())) return InteractionResult.FAIL;
        Hand previous = ACTIVE.get();
        Hand hand = new Hand(context);
        ACTIVE.set(hand);
        try {
            return super.place(context);
        } catch (Rejected rejected) {
            return InteractionResult.FAIL;
        } finally {
            if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
            // CE usually reverted a cancelled placement itself. Never revert another actor's block.
            if (hand.reserved()) hand.previous.update(true, false);
        }
    }

    @Override protected boolean placeBlock(Location at, ImmutableBlockState state, List<BlockState> revert) {
        Hand hand = ACTIVE.get();
        if (hand == null || !hand.valid()) throw new Rejected();
        if (state.getProperty("facing") != null) return super.placeBlock(at, state, revert);
        hand.at = at;
        hand.state = state;
        hand.previous = revert.getFirst();
        // CE ignores a false return from this hook and would still debit the held item.
        if (!DrinkController.placeHand(at, state, hand.facing, hand.token)) throw new Rejected();
        return true;
    }

    /** Last CE hook after placement events and before the item is seeded and debited. */
    public static void verifyPlacement(Object world, BlockPos pos) {
        Hand hand = ACTIVE.get();
        if (hand == null || hand.at == null || hand.context.getLevel().minecraftWorld() != world
                || !hand.context.getClickedPos().equals(pos)) return;
        if (!hand.valid() || !hand.reserved() || CraftEngineBlocks.getCustomBlockState(hand.at.getBlock()) != hand.state) {
            throw new Rejected();
        }
    }
}
