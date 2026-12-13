package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.block.behavior.SofaBehavior;
import ict.minesunshineone.tavern.item.StoolSeats;
import java.util.*;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One cached CE display per visible sofa; no ticker and no per-state waterlogged palette allocation. */
public final class SofaController extends StoolController {
    private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
    private record PendingPlacement(UUID world, long pos, Direction facing) { }
    private static final ThreadLocal<PendingPlacement> PENDING = new ThreadLocal<>();

    private final StoolSeats seats;
    private final Key models;
    private final ItemDisplaySlots display;
    private final Map<String,Item> cache=new HashMap<>();
    private long generation=Long.MIN_VALUE;
    private String shown;
    private volatile Direction facing=Direction.NORTH;
    private volatile String connection="single";
    private boolean facingLoaded;
    private boolean removed;

    public SofaController(BlockEntity entity,StoolSeats seats,SeatConfig seat,Key models){super(entity,seats,seat,null);this.seats=seats;this.models=models;display=new ItemDisplaySlots(seats.plugin(),entity.pos,1,0);}

    public static void stagePlacement(World world, BlockPos pos, Direction facing) {
        if (world != null && pos != null && facing != null && !facing.axis().isVertical()) {
            PENDING.set(new PendingPlacement(world.getUID(), pos.asLong(), facing));
        }
    }

    private static Direction consumePlacement(UUID worldId, BlockPos pos) {
        PendingPlacement pending = PENDING.get();
        if (pending != null && pending.world.equals(worldId) && pending.pos == pos.asLong()) {
            PENDING.remove();
            return pending.facing;
        }
        return null;
    }

    private boolean stateManaged(ImmutableBlockState state) {
        return state.getProperty("facing") != null && state.getProperty("connection") != null;
    }

    public Direction facing() {
        Property<Direction> property = this.blockEntity.blockState.getProperty("facing");
        return property != null ? this.blockEntity.blockState.get(property) : this.facing;
    }

    public String connection() {
        Property<String> property = this.blockEntity.blockState.getProperty("connection");
        return property != null ? this.blockEntity.blockState.get(property) : this.connection;
    }

    @Override
    protected Direction resolveFacing(ImmutableBlockState state) {
        Property<Direction> property = state.getProperty("facing");
        return property != null ? state.get(property) : this.facing;
    }

    private static boolean readable(World world, BlockPos pos) {
        if (!world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4)
                || !Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4)) {
            return false;
        }
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var chunk = storage == null ? null : storage.getChunkAtIfLoaded(pos);
        return chunk != null && chunk.isActivated();
    }

    private static SofaRules.Neighbor neighborAt(World world, BlockPos pos) {
        var state = CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(), pos.y(), pos.z()));
        if (state == null || state.behavior().getFirst(SofaBehavior.class) == null) {
            return null;
        }
        Property<Direction> facingProp = state.getProperty("facing");
        Property<String> connProp = state.getProperty("connection");
        if (facingProp != null && connProp != null) {
            return new SofaRules.Neighbor(state.get(facingProp), state.get(connProp));
        }
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        var entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos, false);
        var sofa = entity == null ? null : entity.controller.get(SofaController.class, 0);
        if (sofa == null || sofa.removed) {
            return null;
        }
        return new SofaRules.Neighbor(sofa.facing(), sofa.connection());
    }

    public boolean recomputeConnection() {
        if (this.removed || this.blockEntity.world == null || stateManaged(this.blockEntity.blockState)) {
            return false;
        }
        World world = (World) this.blockEntity.world.world().platformWorld();
        BlockPos pos = this.blockEntity.pos;
        Direction currentFacing = this.facing;
        BlockPos leftPos = pos.relative(currentFacing.clockWise());
        BlockPos rightPos = pos.relative(currentFacing.counterClockWise());
        BlockPos frontPos = pos.relative(currentFacing);
        if (!readable(world, leftPos) || !readable(world, rightPos) || !readable(world, frontPos)) {
            return false;
        }
        String next = SofaRules.connection(currentFacing, neighborAt(world, leftPos), neighborAt(world, rightPos), neighborAt(world, frontPos));
        if (next.equals(this.connection)) {
            return false;
        }
        this.connection = next;
        this.blockEntity.world.blockEntityChanged(pos);
        rebuild(this.blockEntity.blockState);
        return true;
    }

    public static void refreshNeighborhood(World world, BlockPos origin, boolean includeOrigin) {
        if (world == null || origin == null) {
            return;
        }
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        if (storage == null) {
            return;
        }
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> queued = new HashSet<>();
        if (includeOrigin) {
            queue.add(origin);
            queued.add(origin);
        }
        for (Direction dir : HORIZONTAL) {
            BlockPos adj = origin.relative(dir);
            if (queued.add(adj)) {
                queue.add(adj);
            }
        }
        int steps = 0;
        while (!queue.isEmpty() && steps < 32) {
            BlockPos target = queue.removeFirst();
            queued.remove(target);
            if (!readable(world, target)) {
                continue;
            }
            var entity = storage.getBlockEntityAtIfLoaded(target, false);
            var sofa = entity == null ? null : entity.controller.get(SofaController.class, 0);
            if (sofa == null || sofa.removed || sofa.stateManaged(sofa.blockEntity.blockState)) {
                continue;
            }
            steps++;
            if (sofa.recomputeConnection()) {
                for (Direction dir : HORIZONTAL) {
                    BlockPos adj = target.relative(dir);
                    if (queued.add(adj)) {
                        queue.add(adj);
                    }
                }
            }
        }
    }

    private void rebuild(ImmutableBlockState state){
        if(generation!=seats.version()){cache.clear();shown=null;generation=seats.version();}
        Property<Direction> facingProp=state.getProperty("facing");
        Property<String> connProp=state.getProperty("connection");
        Direction currentFacing=facingProp!=null?state.get(facingProp):this.facing;
        String currentConnection=connProp!=null?state.get(connProp):this.connection;
        String frame=currentFacing.name()+"/"+currentConnection;
        if(frame.equals(shown))return;
        Item item=cache.computeIfAbsent(currentConnection,value->Item.byId(Key.of(models.asString()+"/"+value)));
        if(item==null||item.isEmpty()){display.publish(Collections.singletonList(null));shown=null;return;}
        // ItemDisplayRenderer applies a built-in 180-degree Y rotation before rendering plain block models.
        float angle=-StoolBodyRules.facingYaw(currentFacing);
        display.publish(List.of(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(item,new Vector3f(1),new Quaternionf().rotateY((float)Math.toRadians(angle)),(byte)0,-1),new Vector3f())));shown=frame;
    }

    @Override public boolean hasElement(){return true;}
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer){consumer.accept(display);}

    @Override
    public void saveCustomData(CompoundTag tag) {
        if (!stateManaged(this.blockEntity.blockState)) {
            tag.putString("sofa_facing", this.facing.name());
            tag.putString("sofa_connection", this.connection);
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        String savedFacing = tag.getString("sofa_facing", "");
        if (!savedFacing.isEmpty()) {
            try {
                Direction parsed = Direction.valueOf(savedFacing);
                if (!parsed.axis().isVertical()) {
                    this.facing = parsed;
                    this.facingLoaded = true;
                }
            } catch (IllegalArgumentException ignored) { }
        }
        String savedConnection = tag.getString("sofa_connection", "");
        if (SofaRules.CONNECTIONS.contains(savedConnection)) {
            this.connection = savedConnection;
        }
    }

    @Override
    public void onLoad(){
        super.onLoad();
        this.removed = false;
        display.activate();
        if (!stateManaged(this.blockEntity.blockState) && this.blockEntity.world != null) {
            World world = (World) this.blockEntity.world.world().platformWorld();
            if (!this.facingLoaded) {
                Direction staged = consumePlacement(world.getUID(), this.blockEntity.pos);
                if (staged != null && !staged.axis().isVertical()) {
                    this.facing = staged;
                    this.facingLoaded = true;
                    this.blockEntity.world.blockEntityChanged(this.blockEntity.pos);
                }
            }
            recomputeConnection();
            rebuild(this.blockEntity.blockState);
            refreshNeighborhood(world, this.blockEntity.pos, false);
        } else {
            rebuild(blockEntity.blockState);
        }
    }

    @Override public void preBlockStateChange(ImmutableBlockState state){super.preBlockStateChange(state);rebuild(state);}
    @Override public void onUnload(){display.deactivate();super.onUnload();}

    @Override
    public void onRemove() {
        this.removed = true;
        World world = this.blockEntity.world == null ? null : (World) this.blockEntity.world.world().platformWorld();
        BlockPos pos = this.blockEntity.pos;
        boolean dynamic = !stateManaged(this.blockEntity.blockState);
        super.onRemove();
        if (dynamic && world != null) {
            refreshNeighborhood(world, pos, false);
        }
    }
}
