package ict.minesunshineone.tavern.block.entity;

import java.util.Locale;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.libraries.nbt.Tag;

/** A directional pack owns its orientation. Only compact drinks persist it in workstation data. */
public final class DrinkFacing {
    static final String KEY = "drink_facing";
    private Direction direction;
    private Tag invalid;

    static Direction parse(String value) {
        return switch (value) {
            case "north" -> Direction.NORTH;
            case "east" -> Direction.EAST;
            case "south" -> Direction.SOUTH;
            case "west" -> Direction.WEST;
            default -> null;
        };
    }

    public static Direction placement(BlockPlaceContext context) {
        // Mirror CE's block_state override even when the compact definition lacks that property.
        String override = context.getItem().blockState().map(properties -> properties.get("facing")).orElse("");
        return placement(context.getHorizontalDirection(), override);
    }

    static Direction placement(Direction horizontal, String override) {
        Direction explicit = parse(override.toLowerCase(Locale.ROOT));
        return explicit != null ? explicit : horizontal.opposite();
    }

    static Direction property(ImmutableBlockState state) {
        var property = state.<Direction>getProperty("facing");
        return property == null ? null : state.get(property);
    }

    public static ImmutableBlockState orient(ImmutableBlockState state, Direction direction) {
        var property = state.<Direction>getProperty("facing");
        return property == null ? state : state.with(property, direction);
    }

    Direction resolve(ImmutableBlockState state) {
        Direction property = property(state);
        return property != null ? property : direction;
    }

    ImmutableBlockState replacement(ImmutableBlockState current, ImmutableBlockState template) {
        Direction direction = resolve(current);
        if (direction == null) return null;
        var next = orient(template, direction);
        var oldWater = current.<Boolean>getProperty("waterlogged");
        var newWater = next.<Boolean>getProperty("waterlogged");
        if (oldWater == null) return next;
        boolean wet = current.get(oldWater);
        if (newWater == null) return wet ? null : next;
        return next.with(newWater, wet);
    }

    void set(Direction value) {
        if (value == null || value.axis().isVertical()) throw new IllegalArgumentException("Expected horizontal drink facing");
        direction = value;
        invalid = null;
    }

    void load(ImmutableBlockState state, CompoundTag data) {
        if (state.getProperty("facing") != null) return;
        direction = parse(data.getString(KEY, ""));
        // Do not destroy an unrecognized value on autosave or substitute a guessed orientation.
        invalid = direction == null ? data.get(KEY) : null;
    }

    void save(ImmutableBlockState state, CompoundTag data) {
        if (state.getProperty("facing") != null) return;
        if (direction != null) data.putString(KEY, direction.name().toLowerCase(Locale.ROOT));
        else if (invalid != null) data.put(KEY, invalid);
    }

    static int yaw(Direction direction) {
        return switch (direction) {
            case NORTH -> 0;
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> throw new IllegalArgumentException("Expected horizontal drink facing");
        };
    }
}
