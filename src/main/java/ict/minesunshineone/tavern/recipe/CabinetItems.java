package ict.minesunshineone.tavern.recipe;

import ict.minesunshineone.tavern.block.behavior.DrinkBehavior;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.kaleidoscope.lib.plugin.RetainingSectionParser;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.item.behavior.FurnitureItem;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ResourceException;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.inventory.ItemStack;

/**
 * Native bottle semantics plus source item/tag selectors, compiled once per CE reload.
 * Supports additive YAML extensions via {@code extend: <target_profile_id>} as well as
 * programmatic registration via {@link #registerExtension}.
 */
public final class CabinetItems extends RetainingSectionParser implements AutoCloseable {
    public enum Kind { NONE, NORMAL, IRREGULAR }

    private record Selector(Key id, boolean tag) {
        boolean matches(Item item) {
            return this.tag ? item.hasPluginTag(this.id) || item.hasVanillaTag(this.id) : item.id().equals(this.id);
        }
    }

    private record Profile(boolean bottlesOnly, boolean normalRequiresBlock, List<Selector> normal,
                           List<Selector> irregular, List<Selector> blocked, Map<Key, Key> displays) { }

    private record Extension(Key target, List<Selector> normal, List<Selector> irregular,
                             List<Selector> blocked, Map<Key, Key> displays) { }

    private final KaleidoscopeTavernPlugin plugin;
    private final LoadingStage stage = new LoadingStage("tavern cabinet items");
    private final Map<Key, Profile> pending = new LinkedHashMap<>();
    private final List<Extension> pendingExtensions = new ArrayList<>();
    private final List<Extension> registeredExtensions = new CopyOnWriteArrayList<>();
    private volatile Map<Key, Profile> baseProfiles = Map.of();
    private volatile List<Extension> yamlExtensions = List.of();
    private volatile Map<Key, Profile> profiles = Map.of();
    private volatile long version;
    private volatile boolean closed;
    private boolean failed;

    public CabinetItems(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
    }

    public long version() {
        return this.version;
    }

    public boolean active() {
        return !this.closed && this.plugin.isEnabled();
    }

    @Override
    public void close() {
        this.closed = true;
    }

    /**
     * Programmatically appends normal/irregular/blocked selectors and display overrides to an existing cabinet profile.
     */
    public AutoCloseable registerExtension(Key targetProfile, List<String> normal, List<String> irregular,
                                           List<String> blocked, Map<Key, Key> displays) {
        Objects.requireNonNull(targetProfile, "targetProfile");
        Extension ext = new Extension(
                targetProfile,
                selectors(normal == null ? List.of() : normal),
                selectors(irregular == null ? List.of() : irregular),
                selectors(blocked == null ? List.of() : blocked),
                displays == null ? Map.of() : Map.copyOf(displays));
        this.registeredExtensions.add(ext);
        rebuildMerged();
        return () -> {
            this.registeredExtensions.remove(ext);
            rebuildMerged();
        };
    }

    @Override
    public Key type() {
        return Key.of("kaleidoscope_tavern:cabinet_items");
    }

    @Override
    public String[] sectionId() {
        return new String[] { type().asString() };
    }

    @Override
    public LoadingStage loadingStage() {
        return this.stage;
    }

    @Override
    public List<LoadingStage> dependencies() {
        return List.of(LoadingStages.ITEM);
    }

    @Override
    public int count() {
        return this.pending.size();
    }

    @Override
    public void preProcess() {
        this.pending.clear();
        this.pendingExtensions.clear();
        clearIdToPath();
        this.failed = false;
    }

    @Override
    public void setErrorHandler(Consumer<ResourceException> handler) {
        super.setErrorHandler(error -> {
            this.failed = true;
            handler.accept(error);
        });
    }

    private static List<Selector> selectors(List<String> values) {
        return values.stream()
                .map(value -> new Selector(Key.of(value.startsWith("#") ? value.substring(1) : value), value.startsWith("#")))
                .toList();
    }

    @Override
    protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {
        Map<Key, Key> displays = new HashMap<>();
        ConfigSection section = data.getSection("display_items");
        if (section != null) {
            for (String item : section.keySet()) {
                displays.put(Key.of(item), section.getNonNullIdentifier(item));
            }
        }
        String extendTarget = data.getString("extend", "");
        if (!extendTarget.isEmpty()) {
            this.pendingExtensions.add(new Extension(
                    Key.of(extendTarget),
                    selectors(data.getStringList("normal")),
                    selectors(data.getStringList("irregular")),
                    selectors(data.getStringList("blocked")),
                    Map.copyOf(displays)));
            return;
        }
        this.pending.put(id, new Profile(
                data.getBoolean("bottles_only", false),
                data.getBoolean("normal_requires_block", true),
                selectors(data.getStringList("normal")),
                selectors(data.getStringList("irregular")),
                selectors(data.getStringList("blocked")),
                Map.copyOf(displays)));
    }

    @Override
    public void postProcess() {
        if (!this.failed) {
            this.baseProfiles = Map.copyOf(this.pending);
            this.yamlExtensions = List.copyOf(this.pendingExtensions);
            rebuildMerged();
        } else {
            this.plugin.getLogger().warning("Cabinet rules reload failed; keeping previous item rules.");
        }
    }

    private synchronized void rebuildMerged() {
        if (this.baseProfiles.isEmpty()) {
            this.profiles = Map.of();
            this.version++;
            return;
        }
        List<Extension> allExtensions = new ArrayList<>(this.yamlExtensions.size() + this.registeredExtensions.size());
        allExtensions.addAll(this.yamlExtensions);
        allExtensions.addAll(this.registeredExtensions);
        if (allExtensions.isEmpty()) {
            this.profiles = this.baseProfiles;
            this.version++;
            return;
        }
        Map<Key, Profile> merged = new LinkedHashMap<>(this.baseProfiles);
        for (Extension ext : allExtensions) {
            Profile current = merged.get(ext.target());
            if (current == null) {
                continue;
            }
            List<Selector> normal = concat(current.normal(), ext.normal());
            List<Selector> irregular = concat(current.irregular(), ext.irregular());
            List<Selector> blocked = concat(current.blocked(), ext.blocked());
            Map<Key, Key> displays = current.displays();
            if (!ext.displays().isEmpty()) {
                Map<Key, Key> combined = new HashMap<>(displays);
                combined.putAll(ext.displays());
                displays = Map.copyOf(combined);
            }
            merged.put(ext.target(), new Profile(current.bottlesOnly(), current.normalRequiresBlock(), normal, irregular, blocked, displays));
        }
        this.profiles = Map.copyOf(merged);
        this.version++;
    }

    private static List<Selector> concat(List<Selector> base, List<Selector> extra) {
        if (extra.isEmpty()) {
            return base;
        }
        List<Selector> combined = new ArrayList<>(base.size() + extra.size());
        combined.addAll(base);
        combined.addAll(extra);
        return List.copyOf(combined);
    }

    public Kind kind(Key profileId, ItemStack stack) {
        Profile profile = this.profiles.get(profileId);
        if (profile == null || !active() || CraftEngine.instance().isReloading() || stack == null || stack.isEmpty()) {
            return Kind.NONE;
        }
        Item item = ItemStackUtils.wrap(stack);
        var behaviors = item.getBehavior().orElse(null);
        var placed = behaviors == null ? null : behaviors.getFirst(BlockItem.class);
        var block = CraftEngineBlocks.byId(placed == null ? item.id() : placed.block());
        var drink = block == null ? null : block.defaultState().behavior().getFirst(DrinkBehavior.class);
        if (profile.bottlesOnly && (drink == null || !drink.bottled)) {
            return Kind.NONE;
        }
        if (drink != null && drink.bottled && profile.blocked.stream().anyMatch(rule -> rule.matches(item))) {
            return Kind.NONE;
        }
        boolean blockLike = stack.getType().isBlock() || placed != null || block != null
                || (behaviors != null && behaviors.getFirst(FurnitureItem.class) != null);
        if (blockLike && profile.irregular.stream().anyMatch(rule -> rule.matches(item))) {
            return Kind.IRREGULAR;
        }
        if ((drink != null && drink.bottled)
                || ((!profile.normalRequiresBlock || blockLike) && profile.normal.stream().anyMatch(rule -> rule.matches(item)))) {
            return Kind.NORMAL;
        }
        return Kind.NONE;
    }

    public Key display(Key profile, Key item) {
        Profile value = this.profiles.get(profile);
        return value == null ? null : value.displays.get(item);
    }

    public boolean bottle(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = ItemStackUtils.wrap(stack);
        var behavior = item.getBehavior().orElse(null);
        var placed = behavior == null ? null : behavior.getFirst(BlockItem.class);
        var block = CraftEngineBlocks.byId(placed == null ? item.id() : placed.block());
        var drink = block == null ? null : block.defaultState().behavior().getFirst(DrinkBehavior.class);
        return drink != null && drink.bottled;
    }
}
