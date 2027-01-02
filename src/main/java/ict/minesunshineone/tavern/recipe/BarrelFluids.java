package ict.minesunshineone.tavern.recipe;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.plugin.RetainingSectionParser;
import net.kaleidoscope.lib.recipe.AvailableIngredients;
import net.kaleidoscope.lib.recipe.FluidContainers;
import net.kaleidoscope.lib.recipe.RecipeHub;
import net.momirealms.craftengine.core.pack.CachedConfigSection;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;

/** Local CE mappings take precedence over live, optional providers. Never rewrite an operator's pack. */
public final class BarrelFluids extends RetainingSectionParser {
    private static final int CAPACITY = 4000;
    public record Container(String fluid, String filled, String empty, int amount) implements FluidContainers.Container {
        public Container { if (amount < 1 || amount > CAPACITY) throw new IllegalArgumentException("Fluid container amount must be 1..4000 mB"); }
    }
    private record View(List<FluidContainers.Mapping> shared, FluidContainers<Container> index, int imported, int unavailable) { }

    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern fluid containers");
    private final List<Container> pending = new ArrayList<>();
    private final Set<String> disabled = new HashSet<>();
    private List<Container> accepted = List.of();
    private Set<String> excluded = Set.of();
    private List<Container> local = List.of();
    private volatile View active;
    private FluidContainers.Provider storage;

    public synchronized AutoCloseable shareStorage() {
        if (storage == null) storage = FluidContainers.registerStorage(plugin);
        publishStorage();
        return storage;
    }

    private void publishStorage() {
        if (storage == null) return;
        storage.replace(local.stream().filter(c -> c.fluid.startsWith("kaleidoscope_tavern:"))
                .map(c -> new FluidContainers.Mapping(c.fluid, c.filled, c.empty, c.amount,
                        switch (c.fluid) {
                            case "kaleidoscope_tavern:grape_juice" -> "葡萄汁";
                            case "kaleidoscope_tavern:ice_grape_juice" -> "冰葡萄汁";
                            case "kaleidoscope_tavern:gold_grape_juice" -> "金葡萄汁";
                            case "kaleidoscope_tavern:green_grape_juice" -> "青葡萄汁";
                            case "kaleidoscope_tavern:sweet_berries_juice" -> "甜浆果汁";
                            case "kaleidoscope_tavern:glow_berries_juice" -> "发光浆果汁";
                            default -> c.fluid;
                        }, switch (c.fluid) {
                            case "kaleidoscope_tavern:ice_grape_juice" -> 0xBDA0E8;
                            case "kaleidoscope_tavern:gold_grape_juice" -> 0xE7B949;
                            case "kaleidoscope_tavern:green_grape_juice" -> 0xA4C44E;
                            case "kaleidoscope_tavern:sweet_berries_juice" -> 0xB42F49;
                            case "kaleidoscope_tavern:glow_berries_juice" -> 0xFF9A2D;
                            default -> 0x833C91;
                        })).toList());
    }

    public BarrelFluids(AddonPlugin plugin) { this.plugin = plugin; }
    @Override public Key type() { return Key.of("kaleidoscope_tavern:barrel_fluids"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); }
    @Override public void clearConfigs() { super.clearConfigs(); disabled.clear(); }

    @Override public void addConfig(CachedConfigSection section) {
        // The parent removes literal opt-outs before CE parses the section. Don't reimport those IDs.
        section.config().values().forEach((id, raw) -> {
            if (raw instanceof Map<?, ?> data && Boolean.FALSE.equals(data.get("enable"))) {
                disabled.add(Key.withDefaultNamespace(id, section.pack().namespace()).asString());
            }
        });
        super.addConfig(section);
    }

    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {
        Container value = new Container(data.getNonNullIdentifier("fluid").asString(), id.asString(),
                data.getNonNullIdentifier("empty").asString(), data.getInt("amount", 1000));
        if (legacyDefault(value)) {
            idToPath.remove(id);
            return;
        }
        pending.add(value);
    }

    // Old managed files may still be present alongside .new files, even with orphaned CE items.
    // Only these exact stock tuples moved to their provider, not arbitrary mappings in that namespace.
    static boolean legacyDefault(Container value) {
        return value.amount == 1000 && value.empty.equals("minecraft:bucket") && value.filled.equals(value.fluid + "_bucket")
                && switch (value.fluid) {
                    case "kaleidoscope_grilling:canola_oil", "kaleidoscope_grilling:secret_chili_oil",
                            "kaleidoscope_grilling:premium_chili_oil" -> true;
                    default -> false;
                };
    }

    @Override public void postProcess() {
        if (loadFailed()) plugin.getLogger().warning("CE barrel fluid reload failed; retaining previous containers.");
        publish(AvailableIngredients.ce(ignored -> List.of()));
    }

    synchronized void publish(AvailableIngredients items) {
        if (!loadFailed()) {
            accepted = List.copyOf(pending);
            var reserved = new HashSet<>(disabled);
            for (Container value : accepted) reserved.add(value.filled);
            excluded = Set.copyOf(reserved);
        }
        // Missing items disable only that entry, not the other containers. Retry on every CE reload.
        local = accepted.stream().filter(value -> value.available(items)).toList();
        publishStorage();
        active = merge(FluidContainers.shared());
        RecipeHub.invalidateRecipes();
    }

    private View merge(List<FluidContainers.Mapping> shared) {
        var merged = new ArrayList<>(local);
        for (var value : shared) {
            if (value.amount() <= CAPACITY && !excluded.contains(value.filled())) {
                merged.add(new Container(value.fluid(), value.filled(), value.empty(), value.amount()));
            }
        }
        return new View(shared, new FluidContainers<>(merged), merged.size() - local.size(), accepted.size() - local.size());
    }

    // CE parser order is unspecified. Rebuild only when a provider publishes or closes, never per tick.
    private View view() {
        View current = active;
        if (current != null && current.shared == FluidContainers.shared()) return current;
        synchronized (this) {
            var shared = FluidContainers.shared();
            if (active == null || active.shared != shared) active = merge(shared);
            return active;
        }
    }

    public String sharingStatus() {
        View current = view();
        return "可用 " + current.index.all().size() + "，其中共享 " + current.imported + "，缺失物品停用 " + current.unavailable;
    }
    public Container filled(String item) { return view().index.filled(item); }
    public Container empty(String item, String fluid, int amount) { return view().index.empty(item, fluid, amount); }
    public boolean container(String item) { return view().index.container(item); }
    public List<Container> all() { return view().index.all(); }
    public Container byFluid(String fluid) { return view().index.byFluid(fluid); }
    public String iconForFluid(String fluid) {
        Container match = byFluid(fluid);
        if (match != null) return match.filled();
        return switch (fluid) {
            case "minecraft:water" -> "minecraft:water_bucket";
            case "minecraft:lava" -> "minecraft:lava_bucket";
            case "minecraft:milk" -> "minecraft:milk_bucket";
            default -> "minecraft:bucket";
        };
    }
    public String emptyForFluid(String fluid) {
        Container match = byFluid(fluid);
        return match != null ? match.empty() : "minecraft:bucket";
    }
}
