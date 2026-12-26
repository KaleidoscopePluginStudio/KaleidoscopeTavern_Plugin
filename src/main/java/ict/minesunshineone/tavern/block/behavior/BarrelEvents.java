package ict.minesunshineone.tavern.block.behavior;

import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.block.StructureAccess;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.event.*;
import org.bukkit.event.block.BlockBreakEvent;

public final class BarrelEvents implements Listener {
    /** The outer shell is placed after both events. Reject conflicts while CE can still revert the root. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void placeBarrel(CustomBlockPlaceEvent event) {
        if (!BarrelBehavior.root(event.blockState())) return;
        var at = event.location();
        if (!BlockControllers.owned(at) || !BarrelBehavior.readyForParts(at.getWorld(), BlockControllers.pos(at))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void breakBarrel(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (!BarrelBehavior.isBarrel(state)) return;
        BlockPos origin = BarrelBehavior.origin(block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), state);
        if (!StructureAccess.canBreak(event.getPlayer(), BarrelBehavior.footprint(block.getWorld(), origin),
                BlockControllers::owned, (index, live) -> true)) {
            event.setCancelled(true);
            if (org.bukkit.Bukkit.isOwnedByCurrentRegion(event.getPlayer())) event.getPlayer().sendMessage("酒桶结构尚未全部加载，或其中一部分受到保护，暂时无法拆除。");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void drops(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = CraftEngineBlocks.getCustomBlockState(block);
        if (!BarrelBehavior.isBarrel(state)) return;
        BlockPos origin = BarrelBehavior.origin(block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), state);
        if (!BarrelBehavior.owned(block.getWorld(), origin)) return;
        var controller = BlockControllers.existing(block.getWorld(), origin, ict.minesunshineone.tavern.block.entity.BarrelController.class);
        if (controller != null) {
            controller.suppressDrops(!event.isDropItems() || event.getPlayer().getGameMode() == org.bukkit.GameMode.CREATIVE);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reload(CraftEngineReloadEvent event) {
        ict.minesunshineone.tavern.block.entity.BarrelController.wakeAll();
    }
}
