package ict.minesunshineone.tavern.api;

import ict.minesunshineone.tavern.block.entity.BarrelController;
import org.bukkit.Location;
import org.bukkit.entity.Player;

/**
 * Extension hook invoked when a player interacts with a formed barrel before default barrel handling.
 */
@FunctionalInterface
public interface BarrelUseHandler {
    /**
     * @return {@code true} if the interaction was handled and default barrel interaction should be skipped
     */
    boolean onBarrelUse(Player player, BarrelController controller, Location clickedLocation);
}
