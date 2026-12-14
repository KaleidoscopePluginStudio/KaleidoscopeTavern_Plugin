package ict.minesunshineone.tavern.block.behavior;

import net.momirealms.craftengine.core.util.Direction;

/** TapBlock's north box rotated about the block center. The attachment is opposite FACING. */
public final class TapShape {
    private TapShape() { }

    public static double[] box(Direction facing) {
        return switch (facing) {
            case NORTH -> new double[]{5, 5, 6, 11, 13, 16};
            case EAST  -> new double[]{0, 5, 5, 10, 13, 11};
            case SOUTH -> new double[]{5, 5, 0, 11, 13, 10};
            case WEST  -> new double[]{6, 5, 5, 16, 13, 11};
            default -> new double[]{0, 0, 0, 16, 16, 16};
        };
    }
}
