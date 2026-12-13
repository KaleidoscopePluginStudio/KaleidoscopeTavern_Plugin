package ict.minesunshineone.tavern.api;

import org.bukkit.Material;

/**
 * Extension rule for {@link ict.minesunshineone.tavern.compat.ItemLabels} runtime and migration repair.
 */
public interface ItemLabelRule {
    /** Extra Bukkit material to inspect beyond {@link Material#PAPER}, or {@code null} if only paper items apply. */
    default Material extraMaterial() {
        return null;
    }

    /** Returns whether the given custom item ID should repair missing lore from its template (and may use {@link #extraMaterial()}). */
    boolean repairsLore(String itemId);
}
