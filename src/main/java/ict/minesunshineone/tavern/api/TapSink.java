package ict.minesunshineone.tavern.api;

import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.World;

/**
 * Extension hook for custom blocks placed beneath a Tavern tap that accept tapped fluids.
 */
public interface TapSink {
    /**
     * Checks whether the block at {@code below} can receive {@code fluidId}
     * (e.g. {@code "minecraft:water"} or {@code "minecraft:lava"}).
     *
     * @return a non-null extraction session if accepted, or {@code null} otherwise
     */
    Session match(World world, BlockPos below, String fluidId);

    interface Session {
        /** Re-verifies the sink still exists and accepts the fluid right before committing the tap source. */
        boolean isValid();

        /** Commits the fluid transfer into the sink after the tap source has been committed. */
        boolean fill();
    }
}
