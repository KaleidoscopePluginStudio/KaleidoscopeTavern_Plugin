package ict.minesunshineone.tavern.block.entity;

import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipInputStream;
import net.momirealms.craftengine.core.block.BlockStateVariantProvider;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.BooleanProperty;
import net.momirealms.craftengine.core.block.property.EnumProperty;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.registry.Holder;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.yaml.snakeyaml.Yaml;

/** Real CE state transitions and workstation payloads without a live world. */
public final class DrinkFacingTest {
    private static final List<Direction> DIRECTIONS = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
    private static final BooleanProperty WATER = BooleanProperty.create("waterlogged", false);
    private static final EnumProperty<Direction> FACING = EnumProperty.create("facing", Direction.class, DIRECTIONS, Direction.NORTH);

    public static void main(String[] args) throws Exception {
        var compact = variants(Map.of("waterlogged", WATER));
        var legacy = variants(Map.of("waterlogged", WATER, "facing", FACING));
        check(compact.states().size() == 2 && legacy.states().size() == 8, "CE state count");
        var count = IntegerProperty.create("count", 1, 4, 1);
        var grouped = variants(Map.of("waterlogged", WATER, "facing", FACING, "count", count));
        for (Direction direction : DIRECTIONS) {
            check(DrinkFacing.placement(direction.opposite(), "") == direction, "placement opposite");
            check(DrinkFacing.placement(direction.opposite(), "up") == direction, "invalid item override");
            check(DrinkFacing.placement(direction.opposite(), "WEST") == Direction.WEST, "item override");
            check(DrinkFacing.yaw(direction) == DIRECTIONS.indexOf(direction) * 90, "model rotation");
            for (var state : compact.states()) {
                boolean wet = state.get(WATER);
                var original = new DrinkFacing();
                var group = grouped.getDefaultState().with(FACING, direction).with(WATER, wet);
                for (int size = 1; size <= 4; size++) {
                    check(original.resolve(group.with(count, size)) == direction, "legacy group count change");
                }
                original.set(direction);
                check(DrinkFacing.orient(state, direction) == state, "no new compact state");
                var data = new CompoundTag();
                data.putBoolean("drink_pending_delivery", false);
                original.save(state, data);
                check(!data.getBoolean("drink_pending_delivery", true), "delivery flag retained");
                check(direction.name().toLowerCase(Locale.ROOT).equals(data.getString("drink_facing")), "wire value");
                var restored = new DrinkFacing();
                restored.load(state, data);
                check(restored.resolve(state.with(WATER, !wet)) == direction, "fluid toggle after restore");
                var old = restored.replacement(state, legacy.getDefaultState());
                check(old.get(FACING) == direction && old.get(WATER) == wet, "compact to directional");
                var oldData = new CompoundTag();
                restored.save(old, oldData);
                check(!oldData.containsKey("drink_facing"), "no extra tag for directional packs");
                restored.set(direction.opposite());
                check(restored.resolve(old) == direction, "legacy state wins over stale entity");
                check(restored.replacement(old, compact.getDefaultState()) == state, "directional to compact water");
                check(restored.replacement(old, legacy.getDefaultState()) == old, "directional to directional");
                restored.load(state, data);
                check(restored.resolve(state) == direction && restored.replacement(state, compact.getDefaultState()) == state,
                        "rollback snapshot and compact replacement");
            }
        }
        for (int kind = 0; kind < 3; kind++) {
            var damaged = new CompoundTag();
            if (kind == 1) damaged.putString("drink_facing", "up");
            if (kind == 2) damaged.putInt("drink_facing", 2);
            var drink = new DrinkFacing();
            var state = compact.getDefaultState();
            drink.load(state, damaged);
            check(drink.resolve(state) == null && drink.replacement(state, legacy.getDefaultState()) == null, "no guessed facing");
            var saved = new CompoundTag();
            drink.save(state, saved);
            check(saved.equals(damaged), "unrecognized input retained");
        }
        bundledDrinks();
        System.out.println("DrinkFacingTest passed");
    }

    private static BlockStateVariantProvider variants(Map<String, Property<?>> properties) throws Exception {
        // CE's state constructor is package-private; let its actual provider enumerate and link the states.
        var constructor = ImmutableBlockState.class.getDeclaredConstructor(Holder.Reference.class,
                BlockStateVariantProvider.class, Reference2ObjectArrayMap.class);
        constructor.setAccessible(true);
        return new BlockStateVariantProvider(null, (owner, provider, values) -> {
            try { return constructor.newInstance(owner, provider, values); }
            catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        }, properties);
    }

    private static void bundledDrinks() throws IOException {
        try (var zip = new ZipInputStream(DrinkFacingTest.class.getResourceAsStream("/pack.zip"))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!entry.getName().equals("configuration/appliance/drinks.yml")) continue;
                Map<String, Map<String, Map<String, Object>>> root = new Yaml().load(zip);
                var blocks = root.get("blocks");
                check(blocks.size() == 47, "47 drinks");
                for (var block : blocks.values()) {
                    var states = (Map<?, ?>) block.get("states");
                    check(Map.of("waterlogged", Map.of("type", "boolean", "default", false)).equals(states.get("properties")), "water only");
                }
                return;
            }
        }
        throw new AssertionError("Missing bundled drinks.yml");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
