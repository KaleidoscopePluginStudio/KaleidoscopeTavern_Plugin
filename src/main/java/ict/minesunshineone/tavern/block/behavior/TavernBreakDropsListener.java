package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.TavernIds;
import ict.minesunshineone.tavern.block.entity.BarrelController;
import ict.minesunshineone.tavern.block.entity.DrinkController;
import ict.minesunshineone.tavern.block.entity.PressingTubController;
import ict.minesunshineone.tavern.block.entity.ShakerController;
import net.kaleidoscope.lib.block.BlockControllers;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/** Consolidated MONITOR BlockBreakEvent drop-suppression dispatcher for Tavern custom blocks. */
public final class TavernBreakDropsListener implements Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null) {
            return;
        }
        boolean suppress = !event.isDropItems() || event.getPlayer().getGameMode() == GameMode.CREATIVE;
        BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        if (BarrelBehavior.isBarrel(state)) {
            BlockPos origin = BarrelBehavior.origin(block.getWorld(), pos, state);
            if (!BarrelBehavior.owned(block.getWorld(), origin)) {
                return;
            }
            BarrelController controller = BlockControllers.existing(block.getWorld(), origin, BarrelController.class);
            if (controller != null) {
                controller.suppressDrops(suppress);
            }
            return;
        }
        if (state.behavior().getFirst(DrinkBehavior.class) != null) {
            DrinkController controller = BlockControllers.existing(block.getWorld(), pos, DrinkController.class);
            if (controller != null) {
                if (!controller.pendingDelivery() && !suppress) {
                    controller.allowDrops();
                } else {
                    controller.suppressDrops();
                }
            }
            return;
        }
        if (state.behavior().getFirst(PressingTubBehavior.class) != null) {
            PressingTubController controller = BlockControllers.existing(block.getWorld(), pos, PressingTubController.class);
            if (controller != null) {
                controller.suppressDrops(suppress);
            }
            return;
        }
        if (TavernIds.SHAKER.equals(state.owner().value().id().asString())) {
            ShakerController controller = BlockControllers.existing(block.getWorld(), pos, ShakerController.class);
            if (controller != null) {
                controller.suppressDrops(suppress);
            }
        }
    }
}
