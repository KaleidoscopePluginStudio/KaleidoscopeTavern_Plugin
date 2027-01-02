package ict.minesunshineone.tavern.item;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.effect.EffectHud;
import net.kaleidoscope.lib.hud.BlockHudSnapshot;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Shared presentation only. Never retain viewers, controllers or item snapshots across HUD queries. */
public final class TavernHudSupport {
    private static final Map<String, Fluid> FLUIDS = knownFluids();
    private static final Map<String, Fluid> EXTRA_FLUIDS = new ConcurrentHashMap<>();

    private TavernHudSupport() { }

    /** Registers custom HUD display metadata (label and ARGB color) for a fluid ID. */
    public static AutoCloseable registerFluidDisplay(String fluidId, String label, int argbColor) {
        Objects.requireNonNull(fluidId, "fluidId");
        Objects.requireNonNull(label, "label");
        Fluid fluid = new Fluid(label, argbColor);
        EXTRA_FLUIDS.put(fluidId, fluid);
        return () -> EXTRA_FLUIDS.remove(fluidId, fluid);
    }

    public record Fluid(String label, int color) {
        public void bar(BlockHudSnapshot.Builder builder, int amount, int capacity) {
            builder.bar(label, (float) amount / capacity, color, amount + " / " + capacity + " mB");
        }
    }

    private static Map<String, Fluid> knownFluids() {
        Map<String, Fluid> fluids = new HashMap<>();
        fluids.put("minecraft:water", new Fluid(BlockHudSnapshot.tr("block.minecraft.water", "水"), 0xFF3F76E4));
        fluids.put("minecraft:lava", new Fluid(BlockHudSnapshot.tr("block.minecraft.lava", "熔岩"), 0xFFE05A2B));
        fluids.put("minecraft:milk", new Fluid(BlockHudSnapshot.tr("item.minecraft.milk_bucket", "奶"), 0xFFF4F4F0));
        addJuice(fluids, "grape_juice", 0xFF9B4FD6);
        addJuice(fluids, "ice_grape_juice", 0xFF5CA8E8);
        addJuice(fluids, "gold_grape_juice", 0xFFE8B838);
        addJuice(fluids, "green_grape_juice", 0xFF6CC452);
        addJuice(fluids, "sweet_berries_juice", 0xFFD43B4A);
        addJuice(fluids, "glow_berries_juice", 0xFFF2B63D);
        addJuice(fluids, "watermelon_juice", 0xFFE85A6A);
        return Map.copyOf(fluids);
    }

    private static void addJuice(Map<String, Fluid> fluids, String path, int color) {
        Key key = Key.of("kaleidoscope_tavern", path);
        fluids.put(key.asString(), blockFluid(key, color));
    }

    /** Pass an empty ID for an empty tank, even if the controller retains its last fluid. */
    public static Fluid fluid(String id, String emptyLabel, int fallbackColor) {
        if (id == null || id.isEmpty()) return new Fluid(emptyLabel, fallbackColor);
        Fluid extra = EXTRA_FLUIDS.get(id);
        if (extra != null) return extra;
        Fluid known = FLUIDS.get(id);
        if (known != null) return known;
        // Preserve the legacy empty namespace; CE normally treats a leading colon as minecraft.
        Key key = id.charAt(0) == ':' ? Key.of("", id.substring(1)) : Key.of(id);
        return blockFluid(key, fallbackColor);
    }

    private static Fluid blockFluid(Key key, int color) {
        String label = BlockHudSnapshot.tr("block." + key.namespace() + "." + key.value(), EffectHud.humanize(key.value()));
        return new Fluid(label, color);
    }

    public static boolean isChinese(Player player) {
        return BlockHudSnapshot.isChinese(player);
    }

    public static void items(BlockHudSnapshot.Builder builder, Player player, List<ItemStack> snapshot) {
        for (ItemStack item : snapshot) builder.item(player, item);
    }
}
