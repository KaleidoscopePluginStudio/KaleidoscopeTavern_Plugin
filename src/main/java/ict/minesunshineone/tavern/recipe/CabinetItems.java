package ict.minesunshineone.tavern.recipe;

import java.util.HashSet;
import java.util.Set;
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
import net.kaleidoscope.lib.plugin.RetainingSectionParser;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.BlockItem;
import net.momirealms.craftengine.core.item.behavior.FurnitureItem;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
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

    // Compile literals once; tags remain dynamic so CE and native reloads are both visible.
    private record Rules(Set<Key> ids, Set<Key> tags) {
        boolean matches(Item item, Key id) {
            if (ids.contains(id)) return true;
            for (Key tag : tags) {
                if (item.hasPluginTag(tag) || item.hasVanillaTag(tag)) return true;
            }
            return false;
        }

        Rules plus(Rules extra) {
            if (extra.ids.isEmpty() && extra.tags.isEmpty()) return this;
            return new Rules(union(ids, extra.ids), union(tags, extra.tags));
        }

        private static Set<Key> union(Set<Key> left, Set<Key> right) {
            if (right.isEmpty()) return left;
            Set<Key> merged = new HashSet<>(left);
            merged.addAll(right);
            return Set.copyOf(merged);
        }
    }

    private record Profile(boolean bottlesOnly, boolean normalRequiresBlock, Rules normal,
                           Rules irregular, Rules blocked, Map<Key, Key> displays) { }

    private record Extension(Key target, Rules normal, Rules irregular, Rules blocked, Map<Key, Key> displays) { }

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
    }

    private static Rules selectors(List<String> values) {
        Set<Key> ids = new HashSet<>(), tags = new HashSet<>();
        for (String value : values) {
            if (value.startsWith("#")) tags.add(Key.of(value.substring(1)));
            else ids.add(Key.of(value));
        }
        return new Rules(Set.copyOf(ids), Set.copyOf(tags));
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
        if (!loadFailed()) {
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
            Rules normal = current.normal().plus(ext.normal());
            Rules irregular = current.irregular().plus(ext.irregular());
            Rules blocked = current.blocked().plus(ext.blocked());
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

    public Kind kind(Key profileId, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Kind.NONE;
        return classify(profileId, ItemStackUtils.wrap(stack));
    }

    public Kind classify(Key profileId, Item item) {
        Profile profile = this.profiles.get(profileId);
        if (profile == null || !active() || CraftEngine.instance().isReloading() || item == null || item.isEmpty()) {
            return Kind.NONE;
        }
        Key id = item.id();
        var behaviors = CraftEngine.instance().itemManager().getItemBehavior(id).orElse(null);
        var placed = behaviors == null ? null : behaviors.getFirst(BlockItem.class);
        var block = CraftEngineBlocks.byId(placed == null ? id : placed.block());
        var drink = block == null ? null : block.defaultState().behavior().getFirst(DrinkBehavior.class);
        if (profile.bottlesOnly && (drink == null || !drink.bottled)) {
            return Kind.NONE;
        }
        if (drink != null && drink.bottled && profile.blocked.matches(item, id)) {
            return Kind.NONE;
        }
        boolean blockLike = placed != null || block != null
                || (behaviors != null && behaviors.getFirst(FurnitureItem.class) != null)
                || ((ItemStack) item.platformItem()).getType().isBlock();
        if (blockLike && profile.irregular.matches(item, id)) {
            return Kind.IRREGULAR;
        }
        if ((drink != null && drink.bottled)
                || ((!profile.normalRequiresBlock || blockLike) && profile.normal.matches(item, id))) {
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
