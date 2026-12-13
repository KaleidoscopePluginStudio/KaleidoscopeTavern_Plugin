package ict.minesunshineone.tavern.block.entity;

import net.kaleidoscope.lib.block.StructureNeighbors;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.core.world.BlockPos;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;

/** Original IConnectionBlock rules and sofa geometry; the behavior keeps the two connection families separate. */
public final class SofaRules {
    public static final Set<String> CONNECTIONS=Set.of("single","left","right","middle","left_corner","right_corner");
    public record Neighbor(Direction facing,String connection) { }
    public record Box(double x,double y,double z,double maxX,double maxY,double maxZ) { }
    static final List<Direction> HORIZONTAL = StructureNeighbors.HORIZONTAL;
    private static final Set<String> LEFT_JOIN = Set.of("single", "right", "right_corner");
    private static final Set<String> RIGHT_JOIN = Set.of("single", "left", "left_corner");
    private SofaRules(){ }

    static Neighbor load(CompoundTag tag) {
        String raw = tag.getString("sofa_facing", "");
        Direction facing = Direction.NORTH;
        for (Direction side : HORIZONTAL) {
            if (side.name().equals(raw)) facing = side;
        }
        String connection = tag.getString("sofa_connection", "");
        return new Neighbor(facing, CONNECTIONS.contains(connection) ? connection : "single");
    }

    static void save(CompoundTag tag, Neighbor view) {
        tag.putString("sofa_facing", view.facing().name());
        tag.putString("sofa_connection", view.connection());
    }

    /** null means unavailable, not an empty adjacent block. Never persist a partial result. */
    static String connectionAt(BlockPos pos, Direction facing, Predicate<BlockPos> ready,
                               Function<BlockPos, Neighbor> view) {
        var sides = StructureNeighbors.sides(facing);
        var neighbors = StructureNeighbors.snapshot(List.of(pos.relative(sides.getFirst()),
                pos.relative(sides.getLast()), pos.relative(facing)), ready, view);
        return neighbors == null ? null : connection(facing, neighbors.get(0), neighbors.get(1), neighbors.get(2));
    }

    public static String connection(Direction facing,Neighbor left,Neighbor right,Neighbor front){
        boolean a=left!=null&&(left.facing==facing||left.facing==facing.counterClockWise()&&LEFT_JOIN.contains(left.connection));
        boolean b=right!=null&&(right.facing==facing||right.facing==facing.clockWise()&&RIGHT_JOIN.contains(right.connection));
        if(a&&b)return "middle";
        if(front!=null&&front.facing==facing.clockWise()&&!front.connection.equals("left_corner"))return b?"left":"right_corner";
        if(front!=null&&front.facing==facing.counterClockWise()&&!front.connection.equals("right_corner"))return a?"right":"left_corner";
        return a?"right":b?"left":"single";
    }
    public static boolean update(Direction facing,String connection,Direction side){
        if(connection.equals("left_corner")&&side==facing.clockWise()||connection.equals("right_corner")&&side==facing.counterClockWise())return false;
        return side==facing||side==facing.clockWise()||side==facing.counterClockWise();
    }
    public static List<Box> boxes(Direction facing,String connection){
        var parts=new ArrayList<Box>();parts.add(new Box(0,0,0,16,8,16));
        parts.add(switch(facing){case SOUTH->new Box(0,8,0,16,18,5);case EAST->new Box(0,8,0,5,18,16);case WEST->new Box(11,8,0,16,18,16);default->new Box(0,8,11,16,18,16);});
        if(connection.equals("left_corner")||connection.equals("right_corner")){
            boolean left=connection.equals("left_corner");
            parts.add(switch(facing){
                case SOUTH->left?new Box(0,8,0,5,18,16):new Box(11,8,0,16,18,16);
                case EAST->left?new Box(0,8,11,16,18,16):new Box(0,8,0,16,18,5);
                case WEST->left?new Box(0,8,0,16,18,5):new Box(0,8,11,16,18,16);
                default->left?new Box(11,8,0,16,18,16):new Box(0,8,0,5,18,16);
            });
        }
        return List.copyOf(parts);
    }
}
