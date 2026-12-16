package ict.minesunshineone.tavern.api;

import net.momirealms.craftengine.core.block.BlockDefinition;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * Extension hook allowing downstream addons to customize stool block waterlogging, interaction, and seat mounting
 * for blocks that reuse the {@code kaleidoscope_tavern:stool} behavior.
 */
public interface StoolVariantExtension {
    /** Returns whether this extension applies to the given stool block definition. */
    boolean matches(BlockDefinition definition);

    /** Returns whether CraftEngine's built-in boolean waterlogging should be disabled for matching definitions. */
    default boolean disableWaterlogging() {
        return false;
    }

    /** Optional definition validation called during {@code StoolBehavior} construction. */
    default void validateDefinition(BlockDefinition definition) {
    }

    /** Optional override for placement state. Return {@code null} to use default stool placement logic. */
    default ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state, Direction facing) {
        return null;
    }

    /** Optional override for {@code updateShape}. Return {@code null} to fall back to super. */
    default Object updateShape(Object block, Object[] args) {
        return null;
    }

    /** Optional override for {@code pickupBlock}. Return {@code null} to fall back to super. */
    default Object pickupBlock(Object block, Object[] args) {
        return null;
    }

    /** Gate new mounts only. Variants may use their own feature switch instead of the host default. */
    default boolean seatingEnabled(boolean hostEnabled) {
        return hostEnabled;
    }

    /** Whether static (non-rotating) stools require an empty main hand and non-sneaking non-riding player. */
    default boolean requireEmptyMainHandWhenStatic() {
        return false;
    }

    /**
     * Optional custom native seat mount. Return a mounted {@link Entity} to bypass CraftEngine's {@code BukkitSeat},
     * or {@code null} to use standard seat mounting.
     */
    default Entity mountCustomSeat(BlockEntity entity, ImmutableBlockState state, Player actor, SeatConfig config, int defaultYaw) {
        return null;
    }

    /**
     * Optional custom {@link WorldPosition} for standard CraftEngine {@code BukkitSeat} mounting.
     * Return {@code null} to use the default stool seat position and yaw.
     */
    default WorldPosition customSeatPosition(BlockEntity entity, ImmutableBlockState state, SeatConfig config, int defaultYaw) {
        return null;
    }
}
