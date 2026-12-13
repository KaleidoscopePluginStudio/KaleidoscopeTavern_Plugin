package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.item.StoolSeats;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.seat.SeatConfig;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Location;
import org.bukkit.World;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One cached CE display per visible sofa. No repeating task or block entity ticker. */
public final class SofaController extends StoolController {
    private final Key models;
    private final ItemDisplaySlots display;
    private final Map<String, Item> cache = new HashMap<>();
    private final boolean stateManaged;
    private SofaNeighborhood neighborhood;
    private SofaNeighborhood.Entry entry;
    private long generation = Long.MIN_VALUE;
    private String shown;
    private volatile SofaRules.Neighbor saved = new SofaRules.Neighbor(Direction.NORTH, "single");
    private boolean placedOrLoaded;
    private boolean loaded;

    public SofaController(BlockEntity entity, StoolSeats seats, SeatConfig seat, Key models) {
        super(entity, seats, seat, null);
        this.models = models;
        display = models == null ? null : new ItemDisplaySlots(seats.plugin(), entity.pos, 1, 0);
        stateManaged = entity.blockState.getProperty("facing") != null && entity.blockState.getProperty("connection") != null;
    }

    public Direction facing() { return resolveFacing(blockEntity.blockState); }
    public String connection() { return connection(blockEntity.blockState); }

    @Override protected Direction resolveFacing(ImmutableBlockState state) {
        Property<Direction> property = state.getProperty("facing");
        return property == null ? saved.facing() : state.get(property);
    }

    private String connection(ImmutableBlockState state) {
        Property<String> property = state.getProperty("connection");
        return property == null ? saved.connection() : state.get(property);
    }

    private SofaRules.Neighbor view(ImmutableBlockState state) {
        return stateManaged ? new SofaRules.Neighbor(resolveFacing(state), connection(state)) : saved;
    }

    public void placed(Direction facing) {
        if (placedOrLoaded || stateManaged || facing.axis().isVertical() || entry == null) return;
        placedOrLoaded = true;
        String connection = SofaNeighborhood.initialConnection(seats, blockEntity.world, blockEntity.pos, facing);
        saved = new SofaRules.Neighbor(facing, connection == null ? "single" : connection);
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        neighborhood.publish(entry, saved);
        neighborhood.request(entry);
        rebuild(blockEntity.blockState);
    }

    boolean matches(SofaNeighborhood.Entry expected) { return entry == expected; }

    void applyConnection(String next) {
        var state = blockEntity.blockState;
        if (next == null || next.equals(connection(state))) {
            if (generation != seats.version()) rebuild(state);
            return;
        }
        if (stateManaged) {
            // Only legacy packs have a connection property. Preserve facing and waterlogging.
            var pos = blockEntity.pos;
            var world = (World) blockEntity.world.world().platformWorld();
            CraftEngineBlocks.place(new Location(world, pos.x(), pos.y(), pos.z()),
                    state.with(state.<String>getProperty("connection"), next), UpdateFlags.UPDATE_ALL, false);
            return;
        }
        saved = new SofaRules.Neighbor(saved.facing(), next);
        blockEntity.world.blockEntityChanged(blockEntity.pos);
        neighborhood.publish(entry, saved);
        rebuild(state);
    }

    private void rebuild(ImmutableBlockState state) {
        if (display == null) return;
        if (generation != seats.version()) {
            cache.clear();
            shown = null;
            generation = seats.version();
        }
        Direction facing = resolveFacing(state);
        String connection = connection(state);
        String frame = facing.name() + "/" + connection;
        if (frame.equals(shown)) return;
        Item item = cache.computeIfAbsent(connection, value -> Item.byId(Key.of(models.asString() + "/" + value)));
        if (item == null || item.isEmpty()) {
            display.publish(Collections.singletonList(null));
            shown = null;
            return;
        }
        // ItemDisplayRenderer applies a built-in 180-degree rotation before rendering block models.
        float angle = -StoolBodyRules.facingYaw(facing);
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(angle));
        var appearance = new ItemDisplaySlots.Appearance(item, new Vector3f(1), rotation, (byte) 0, -1);
        display.publish(List.of(new ItemDisplaySlots.Draw(appearance, new Vector3f())));
        shown = frame;
    }

    @Override public boolean hasElement() { return display != null; }
    @Override public void gatherElements(Consumer<BlockEntityElement> consumer) {
        if (display != null) consumer.accept(display);
    }

    @Override public void saveCustomData(CompoundTag tag) {
        if (!stateManaged) SofaRules.save(tag, saved);
    }

    @Override public void loadCustomData(CompoundTag tag) {
        placedOrLoaded = true;
        if (!stateManaged) saved = SofaRules.load(tag);
    }

    @Override public void onLoad() {
        if (loaded) return;
        loaded = true;
        super.onLoad();
        if (display != null) display.activate();
        if (entry == null && blockEntity.world != null && blockEntity.isValid()) {
            neighborhood = SofaNeighborhood.attach(seats);
            if (neighborhood != null) {
                var registration = neighborhood.register(blockEntity.world, blockEntity.pos, view(blockEntity.blockState));
                entry = registration;
                // CE activates a chunk only AFTER all controllers have received onLoad.
                // CE cancels these owner-bound subscriptions on invalidation/preRemove. The
                // identity check also rejects an already dispatched notification after reload.
                var pos = blockEntity.pos;
                for (Direction side : SofaRules.HORIZONTAL) {
                    var target = pos.relative(side);
                    if ((pos.x() >> 4) != (target.x() >> 4) || (pos.z() >> 4) != (target.z() >> 4)) {
                        subscribeChunkLoad(target, () -> {
                            if (entry == registration) neighborhood.request(registration);
                        });
                    }
                }
                neighborhood.placed(registration);
            }
        }
        rebuild(blockEntity.blockState);
    }

    @Override public void preBlockStateChange(ImmutableBlockState state) {
        super.preBlockStateChange(state);
        if (entry == null) return;
        if (stateManaged) {
            var next = view(state);
            boolean rotated = next.facing() != entry.view.facing();
            neighborhood.publish(entry, next);
            if (rotated) neighborhood.request(entry);
        }
        rebuild(state);
    }

    // StoolController.onRemove also dispatches here before CE invalidates the entity.
    @Override public void onUnload() {
        if (!loaded) {
            // A freshly constructed display is active even if CE removes it before first load.
            if (display != null) display.deactivate();
            return;
        }
        loaded = false;
        placedOrLoaded = true;
        var old = entry;
        entry = null;
        try {
            if (old != null) neighborhood.unregister(old);
        } finally {
            neighborhood = null;
            try {
                if (display != null) display.deactivate();
            } finally {
                super.onUnload();
            }
        }
    }
}
