package ict.minesunshineone.tavern.api;

/**
 * Extension policy controlling whether removing a placed drink block retains water.
 */
@FunctionalInterface
public interface DrinkWaterPolicy {
    /**
     * @return {@code Boolean.TRUE} or {@code Boolean.FALSE} to override retention, or {@code null} to defer
     */
    Boolean retainWater(String itemId, boolean waterlogged, boolean manualPickup);
}
