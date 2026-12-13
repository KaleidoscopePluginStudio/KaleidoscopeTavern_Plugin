package ict.minesunshineone.tavern.api;

import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.block.Block;

/**
 * Extension hook for custom shatter audiovisual effects when a placed drink block is hit by a projectile.
 */
@FunctionalInterface
public interface DrinkShatterHandler {
    /**
     * @return {@code true} if custom break effects were emitted (suppressing the default glass sound and particles)
     */
    boolean onShatter(Block block, BlockPos pos, String itemId);
}
