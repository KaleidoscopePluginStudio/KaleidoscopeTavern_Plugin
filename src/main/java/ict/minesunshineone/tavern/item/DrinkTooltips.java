package ict.minesunshineone.tavern.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import ict.minesunshineone.tavern.block.behavior.DrinkBehavior;
import ict.minesunshineone.tavern.effect.TavernEffects;
import ict.minesunshineone.tavern.item.DrinkTooltipText.DrinkStyle;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.effect.EffectCategory;
import net.kaleidoscope.lib.effect.EffectProfiles.Effect;
import net.kaleidoscope.lib.effect.EffectService;
import net.kaleidoscope.lib.effect.EffectTooltipText.Bonus;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kyori.adventure.translation.Translatable;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineItems;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.item.processor.NetworkItemProcessor;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.gui.category.Category;
import net.momirealms.craftengine.core.plugin.gui.category.ItemBrowserManager;
import net.momirealms.craftengine.core.util.AdventureHelper;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Read-only CE packet projection; CE backs up lore for the native client-to-server return path. */
public final class DrinkTooltips implements NetworkItemProcessor, Listener, AutoCloseable {
    private static final Key KEY = Key.of("kaleidoscope_tavern:drink_tooltips");
    private static final String SIGNATURE = "kaleidoscope_tavern:signature_cocktail";
    private static final String MYSTERY = "kaleidoscope_tavern:mystery_cocktail";
    private static final String VINEGAR = "kaleidoscope_tavern:vinegar";
    private static final String TIPSY_EFFECT = "kaleidoscope_tavern:slightly_tipsy";
    private static final String PDC = "PublicBukkitValues";
    private static final String QUALITY = DrinkData.QUALITY.toString();
    private static final String BREWER = DrinkData.BREWER.toString();
    private static final String YEAR = DrinkData.YEAR.toString();
    private static final String COLLECTION_NAME = DrinkData.COLLECTION_NAME.toString();
    private static final String ALT_COLLECTION_NAME = "kaleidoscope:collection_name";
    private static final String UI_ICON_TAG = "kaleidoscope:ui_icon";
    private static final List<String> VANILLA_BOTTLE_KEYS = List.of(
            "water_bottle", "potion_bottle", "honey_bottle", "dragon_breath_bottle", "xp_bottle");
    private static final Key POTION_KEY = Key.of("minecraft:potion");
    private static final Key HONEY_BOTTLE_KEY = Key.of("minecraft:honey_bottle");
    private static final Key DRAGON_BREATH_KEY = Key.of("minecraft:dragon_breath");
    private static final Key XP_BOTTLE_KEY = Key.of("minecraft:experience_bottle");
    private record Definition(boolean bottled, boolean showEffects, DrinkStyle style, List<DrinkLore> levels, List<Effect> levelFour) { }
    private record Cocktail(String raw, String ingredients) { }
    private record OriginKey(BrewOrigin origin, boolean cocktail) { }
    private record CategoryIconNames(Set<JsonElement> json, Set<String> plain) { }

    // Both caches are bounded and belong to a single reload generation. Never cache the item's custom lore.
    private static final class Snapshot {
        private static final int ORIGIN_CACHE_LIMIT = 128;
        private static final int COCKTAIL_CACHE_LIMIT = 64;

        final Map<String, Definition> definitions;
        final Set<Key> relevantCustomIds;
        final Set<Key> placeableIds;
        final Map<Key, CategoryIconNames> categoryIconNames;
        final Function<Effect, DrinkLore.Details> details;
        final Set<Key> vanillaBottleKeys;
        final boolean waterBottleEnabled;
        final boolean potionBottleEnabled;
        final ConcurrentHashMap<OriginKey, List<JsonElement>> origins = new ConcurrentHashMap<>(32);
        final ConcurrentHashMap<Cocktail, DrinkLore> cocktails = new ConcurrentHashMap<>(32);

        Snapshot(Map<String, Definition> definitions, Set<Key> relevantCustomIds, Set<Key> placeableIds,
                 Map<Key, CategoryIconNames> categoryIconNames,
                 Function<Effect, DrinkLore.Details> details,
                 Set<Key> vanillaBottleKeys, boolean waterBottleEnabled, boolean potionBottleEnabled) {
            this.definitions = Map.copyOf(definitions);
            this.relevantCustomIds = Set.copyOf(relevantCustomIds);
            this.placeableIds = Set.copyOf(placeableIds);
            this.categoryIconNames = Map.copyOf(categoryIconNames);
            this.details = details;
            this.vanillaBottleKeys = Set.copyOf(vanillaBottleKeys);
            this.waterBottleEnabled = waterBottleEnabled;
            this.potionBottleEnabled = potionBottleEnabled;
        }

        List<JsonElement> origin(BrewOrigin origin, boolean cocktail) {
            OriginKey key = new OriginKey(origin == null ? BrewOrigin.UNKNOWN : origin, cocktail);
            List<JsonElement> cached = origins.get(key);
            if (cached != null) return cached;
            List<JsonElement> encoded = DrinkLore.encode(DrinkTooltipText.origin(key.origin(), key.cocktail()));
            if (origins.size() < ORIGIN_CACHE_LIMIT) {
                List<JsonElement> existing = origins.putIfAbsent(key, encoded);
                if (existing != null) return existing;
            }
            return encoded;
        }

        DrinkLore cocktail(String raw, String ingredients) {
            var key = new Cocktail(raw, raw == null ? ingredients : null);
            var cached = cocktails.get(key);
            if (cached != null) return cached;
            // Decode outside any lock. The same decoder and level-four fallback are used on consumption.
            var effects = CocktailData.effects(raw, ingredients, id -> {
                var ingredient = definitions.get(id);
                return ingredient == null ? List.of() : ingredient.levelFour;
            });
            var label = new DrinkLore(0, -1, DrinkStyle.COCKTAIL, effects, true, details);
            if (cocktails.size() < COCKTAIL_CACHE_LIMIT) {
                var existing = cocktails.putIfAbsent(key, label);
                if (existing != null) return existing;
            }
            return label;
        }
    }

    private final KaleidoscopeTavernPlugin plugin;
    private final AtomicBoolean reported = new AtomicBoolean();
    private volatile Snapshot snapshot;
    private volatile boolean closed;

    public DrinkTooltips(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
        CraftEngine.instance().itemManager().registerGlobalNetworkItemProcessor(KEY, 200, this);
        rebuild();
    }
    @EventHandler public void reloaded(CraftEngineReloadEvent event) { rebuild(); refresh(plugin); }
    public void reloadConfig() { rebuild(); refresh(plugin); }
    private void rebuild() {
        try { rebuildSnapshot(); } catch (RuntimeException | LinkageError error) { report(error); }
    }

    private void rebuildSnapshot() {
        if (closed) return;
        var profiles = plugin.effectProfiles();
        var configured = new HashSet<>(plugin.getConfig().getStringList("bottled-drinks"));
        var barrelResults = new HashSet<String>();
        if (plugin.barrelRecipes() != null) {
            for (var recipe : plugin.barrelRecipes().all()) {
                barrelResults.add(recipe.result());
            }
        }
        var shakerResults = new HashSet<String>();
        shakerResults.add(SIGNATURE);
        shakerResults.add(MYSTERY);
        if (plugin.recipes() != null) {
            for (var recipe : plugin.recipes().all()) {
                if ("shaker".equals(recipe.station())) {
                    shakerResults.add(recipe.result());
                }
            }
        }
        var ids = new LinkedHashSet<>(profiles.items());
        ids.addAll(plugin.cocktailIngredients().items());
        ids.addAll(configured);
        ids.addAll(barrelResults);
        ids.addAll(shakerResults);
        var details = describeEffects(plugin.effects());
        var result = new HashMap<String, Definition>();
        for (String id : ids) {
            var block = CraftEngineBlocks.byId(Key.of(id));
            var behavior = block == null ? null : block.defaultState().behavior().getFirst(DrinkBehavior.class);
            boolean bottled = behavior == null ? configured.contains(id) : behavior.bottled;
            boolean cocktail = !bottled && shakerResults.contains(id);
            var ingredient = plugin.cocktailIngredients().get(id);
            if (!bottled && !cocktail && !profiles.contains(id) && ingredient == null) continue;
            DrinkStyle style = resolveStyle(id, bottled, cocktail, barrelResults.contains(id), ingredient != null, profiles);
            int color = bottled && ingredient != null ? ingredient.color() : -1;
            boolean showEffects = profiles.foodEffectsEnabled(id);
            var levels = new ArrayList<DrinkLore>();
            for (int quality = 0; quality <= (bottled ? 6 : 0); quality++) {
                List<Effect> profile = !showEffects || (bottled && quality == 0) ? List.of() : profiles.effects(id, bottled ? quality : 1);
                levels.add(new DrinkLore(quality, color, style, profile, false, details));
            }
            result.put(id, new Definition(bottled, showEffects, style, List.copyOf(levels), profiles.effects(id, 4)));
        }
        var placeableIds = new HashSet<Key>();
        for (var customItem : CraftEngineItems.loadedItems().values()) {
            var behavior = customItem.behavior();
            if (behavior != null) {
                DrinkItemBehavior drink = behavior.getFirst(DrinkItemBehavior.class);
                if (drink != null && drink.isDrinkable()) {
                    placeableIds.add(customItem.id());
                }
            }
        }
        var relevantCustomIds = new HashSet<Key>(placeableIds);
        for (String id : result.keySet()) {
            relevantCustomIds.add(Key.of(id));
        }
        var vanillaBottleKeys = new HashSet<Key>();
        boolean waterEnabled = plugin.getConfig().getBoolean("vanilla-bottle-placement.water_bottle", true);
        boolean potionEnabled = plugin.getConfig().getBoolean("vanilla-bottle-placement.potion_bottle", true);
        if (waterEnabled || potionEnabled) vanillaBottleKeys.add(POTION_KEY);
        if (plugin.getConfig().getBoolean("vanilla-bottle-placement.honey_bottle", true)) vanillaBottleKeys.add(HONEY_BOTTLE_KEY);
        if (plugin.getConfig().getBoolean("vanilla-bottle-placement.dragon_breath_bottle", true)) vanillaBottleKeys.add(DRAGON_BREATH_KEY);
        if (plugin.getConfig().getBoolean("vanilla-bottle-placement.xp_bottle", true)) vanillaBottleKeys.add(XP_BOTTLE_KEY);
        var categoryIconNames = collectCategoryIconNames(relevantCustomIds);
        if (!closed) snapshot = new Snapshot(result, relevantCustomIds, placeableIds, categoryIconNames, details,
                vanillaBottleKeys, waterEnabled, potionEnabled);
    }

    private static Map<Key, CategoryIconNames> collectCategoryIconNames(Set<Key> relevantCustomIds) {
        if (relevantCustomIds.isEmpty()) return Map.of();
        try {
            ItemBrowserManager browser = CraftEngine.instance().itemBrowserManager();
            if (browser == null) return Map.of();
            var visited = new HashSet<Key>();
            var queue = new ArrayDeque<Category>(browser.categories());
            var jsonMap = new HashMap<Key, Set<JsonElement>>();
            var plainMap = new HashMap<Key, Set<String>>();
            while (!queue.isEmpty()) {
                Category category = queue.poll();
                if (category == null || !visited.add(category.id())) continue;
                Key icon = category.icon();
                if (icon != null && relevantCustomIds.contains(icon)) {
                    String rawName = category.displayName();
                    if (rawName != null && !rawName.isBlank()) {
                        JsonElement nameJson = AdventureHelper.componentToJsonElement(
                                AdventureHelper.miniMessage().deserialize(rawName, ItemBuildContext.empty()));
                        jsonMap.computeIfAbsent(icon, k -> new HashSet<>()).add(nameJson);
                        String plain = extractPlainText(nameJson);
                        if (!plain.isEmpty()) {
                            plainMap.computeIfAbsent(icon, k -> new HashSet<>()).add(plain);
                        }
                    }
                }
                List<String> members = category.members();
                if (members != null) {
                    for (String member : members) {
                        if (member != null && !member.isEmpty() && member.charAt(0) == '#') {
                            try {
                                browser.byId(Key.of(member.substring(1))).ifPresent(queue::add);
                            } catch (RuntimeException ignored) { }
                        }
                    }
                }
            }
            var result = new HashMap<Key, CategoryIconNames>(jsonMap.size());
            for (var entry : jsonMap.entrySet()) {
                Set<String> plains = plainMap.get(entry.getKey());
                result.put(entry.getKey(), new CategoryIconNames(Set.copyOf(entry.getValue()), plains == null ? Set.of() : Set.copyOf(plains)));
            }
            return result;
        } catch (RuntimeException | LinkageError unavailable) {
            return Map.of();
        }
    }

    private static boolean isUiIcon(Snapshot view, Key itemKey, Item item) {
        if (item.getTagAsJava(PDC, UI_ICON_TAG) != null) return true;
        CategoryIconNames categoryNames = view.categoryIconNames.get(itemKey);
        if (categoryNames == null || categoryNames.json.isEmpty()) return false;
        if (item.getTagAsJava(PDC, QUALITY) != null
                || item.getTagAsJava(PDC, BREWER) != null
                || item.getTagAsJava(PDC, YEAR) != null) {
            return false;
        }
        Optional<JsonElement> customName = item.customNameJson();
        if (customName.isEmpty()) return false;
        JsonElement actual = customName.get();
        for (JsonElement expected : categoryNames.json) {
            if (DrinkLore.same(expected, actual)) {
                return true;
            }
        }
        if (!categoryNames.plain.isEmpty()) {
            String actualPlain = extractPlainText(actual);
            if (!actualPlain.isEmpty() && categoryNames.plain.contains(actualPlain)) {
                return true;
            }
        }
        return false;
    }

    private static String extractPlainText(JsonElement element) {
        if (element == null) return "";
        if (element.isJsonPrimitive()) return element.getAsString();
        StringBuilder out = new StringBuilder();
        appendPlainText(element, out);
        return out.toString();
    }

    private static void appendPlainText(JsonElement element, StringBuilder out) {
        if (element == null) return;
        if (element.isJsonPrimitive()) {
            out.append(element.getAsString());
        } else if (element.isJsonObject()) {
            var obj = element.getAsJsonObject();
            if (obj.has("text") && obj.get("text").isJsonPrimitive()) {
                out.append(obj.get("text").getAsString());
            }
            if (obj.has("extra")) {
                appendPlainText(obj.get("extra"), out);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                appendPlainText(child, out);
            }
        }
    }

    private static DrinkStyle resolveStyle(String id, boolean bottled, boolean cocktail, boolean inBarrel,
                                           boolean isCocktailIngredient, net.kaleidoscope.lib.effect.EffectProfiles profiles) {
        if (cocktail) {
            return DrinkStyle.COCKTAIL;
        }
        if (bottled) {
            if (VINEGAR.equals(id)) {
                return DrinkStyle.VINEGAR;
            }
            if (!inBarrel) {
                return DrinkStyle.FRESH_JUICE;
            }
            boolean alcoholic = hasTipsy(profiles.effects(id, 1)) || hasTipsy(profiles.effects(id, 4));
            return alcoholic ? DrinkStyle.BARREL_WINE : DrinkStyle.NON_ALCOHOLIC_BREW;
        }
        if (isCocktailIngredient) {
            return DrinkStyle.SOFT_DRINK;
        }
        return DrinkStyle.NONE;
    }

    private static boolean hasTipsy(List<Effect> effects) {
        for (Effect effect : effects) {
            if (TIPSY_EFFECT.equals(effect.id())) {
                return true;
            }
        }
        return false;
    }

    /** Snapshot vanilla attributes once, including the amplifier range accepted by stored potion cocktails. */
    private static Function<Effect, DrinkLore.Details> describeEffects(TavernEffects tavern) {
        var vanilla = new HashMap<String, List<DrinkLore.Details>>();
        for (var type : Registry.EFFECT) {
            if (!type.getKey().getNamespace().equals("minecraft")) continue;
            var attributes = type.getEffectAttributes();
            boolean harmful = type.getCategory().name().equals("HARMFUL");
            boolean instant = type.isInstant();
            var levels = new ArrayList<DrinkLore.Details>();
            for (int amplifier = 0; amplifier < (attributes.isEmpty() ? 1 : 256); amplifier++) {
                var bonuses = new ArrayList<Bonus>();
                for (var entry : attributes.entrySet()) {
                    var attribute = entry.getKey();
                    bonuses.add(new Bonus(((Translatable) attribute).translationKey(),
                            type.getAttributeModifierAmount(attribute, amplifier), entry.getValue().getOperation().ordinal()));
                }
                levels.add(new DrinkLore.Details(harmful, instant, List.copyOf(bonuses)));
            }
            vanilla.put(type.getKey().toString(), List.copyOf(levels));
        }
        return effect -> {
            var levels = vanilla.get(effect.id());
            if (levels != null) return levels.get(levels.size() == 1 ? 0 : effect.amplifier());
            var bonuses = new ArrayList<Bonus>();
            TavernEffects.addTooltipBonuses(effect.id(), effect.amplifier(), bonuses);
            var def = EffectService.instance().definition(effect.id());
            boolean harmful = def != null && def.category() == EffectCategory.HARMFUL;
            boolean instant = tavern.instant(effect.id()) || (def != null && def.instant());
            return new DrinkLore.Details(harmful, instant, List.copyOf(bonuses));
        };
    }

    @Override public boolean shouldSkip(ItemPacketSource source) { return source.canSkipLore; }
    @Override public void apply(ItemBuildContext context) {
        if (context instanceof NetworkItemBuildContext network) applyNetworkItem(network, null);
    }
    @Override public boolean applyNetworkItem(NetworkItemBuildContext context, NetworkItemData networkData) {
        var view = snapshot;
        if (closed || view == null || shouldSkip(context.source())) return false;
        var item = context.item();
        Key itemKey = item.id();
        try {
            if (!item.isCustomItem()) {
                if (!isVanillaBottleEnabled(view, itemKey, item)) return false;
                var json = DrinkLore.appendPlaceable(item.loreJson().orElseGet(JsonArray::new));
                if (json == null || closed || snapshot != view) return false;
                if (networkData != null) networkData.saveComponent(DataComponentKeys.LORE);
                context.setItem(item.copy().loreJson(json));
                return true;
            }
            if (!view.relevantCustomIds.contains(itemKey)) return false;
            if (isUiIcon(view, itemKey, item)) return false;
            String id = itemKey.asString();
            var definition = view.definitions.get(id);
            boolean placeable = view.placeableIds.contains(itemKey);
            if (definition == null && !placeable) return false;
            JsonArray current = item.loreJson().orElseGet(JsonArray::new);
            JsonArray json = null;
            if (definition != null) {
                int quality = 0;
                boolean validQuality = true;
                if (definition.bottled) {
                    Object stored = item.getTagAsJava(PDC, QUALITY);
                    if (stored != null) {
                        if (!(stored instanceof Integer n) || n < 0 || n > 6) {
                            validQuality = false;
                        } else {
                            quality = n;
                        }
                    }
                }
                if (validQuality) {
                    DrinkLore label = definition.levels.get(quality);
                    List<JsonElement> origin = List.of();
                    String collectionName = "";
                    if (definition.showEffects && id.equals(SIGNATURE)) {
                        if (definition.bottled && quality == 0) {
                            label = null;
                        } else {
                            String raw = (String) item.getTagAsJava(PDC, "kaleidoscope_tavern:cocktail_effects");
                            String old = raw == null ? (String) item.getTagAsJava(PDC, "kaleidoscope_tavern:cocktail_ingredients") : null;
                            label = (raw == null && old == null) ? definition.levels.getFirst() : view.cocktail(raw, old);
                        }
                    }
                    if (definition.style != DrinkStyle.NONE) {
                        BrewOrigin brewOrigin = BrewOrigin.fromTags(item.getTagAsJava(PDC, BREWER), item.getTagAsJava(PDC, YEAR));
                        origin = view.origin(brewOrigin, definition.style == DrinkStyle.COCKTAIL);
                    }
                    if (quality == 6) {
                        Object rawCollection = item.getTagAsJava(PDC, COLLECTION_NAME);
                        if (rawCollection == null) {
                            rawCollection = item.getTagAsJava(PDC, ALT_COLLECTION_NAME);
                        }
                        collectionName = DrinkTooltipText.sanitizeCollectionName(rawCollection);
                    }
                    if (label != null && !label.isEmpty()) {
                        json = label.project(current, origin, collectionName);
                    }
                }
            }
            if (placeable) {
                JsonArray withHint = DrinkLore.appendPlaceable(json != null ? json : current);
                if (withHint != null) {
                    json = withHint;
                }
            }
            if (json == null || closed || snapshot != view) return false;
            if (networkData != null) networkData.saveComponent(DataComponentKeys.LORE);
            context.setItem(item.copy().loreJson(json));
            return true;
        } catch (RuntimeException | LinkageError error) { report(error); return false; }
    }

    private static boolean isVanillaBottleEnabled(Snapshot view, Key itemKey, Item item) {
        if (view.vanillaBottleKeys.isEmpty() || !view.vanillaBottleKeys.contains(itemKey)) return false;
        if (POTION_KEY.equals(itemKey)) {
            if (view.waterBottleEnabled && view.potionBottleEnabled) return true;
            return isVanillaWaterBottle(item) ? view.waterBottleEnabled : view.potionBottleEnabled;
        }
        return true;
    }

    private static boolean isVanillaWaterBottle(Item item) {
        Object contents = item.getComponentAsJava(DataComponentKeys.POTION_CONTENTS);
        if (contents == null) return true;
        Object potion = contents instanceof Map<?, ?> map ? map.get("potion") : contents;
        if (potion == null) return true;
        String name = potion.toString();
        return "minecraft:water".equals(name) || "water".equals(name);
    }
    private void report(Throwable error) {
        if (reported.compareAndSet(false, true)) plugin.getLogger().log(java.util.logging.Level.WARNING,
                "Cannot project a drink tooltip; original item/previous definitions retained", error);
    }
    private void refresh(org.bukkit.plugin.Plugin owner) {
        if (owner == null || !owner.isEnabled()) return;
        for (var player : Bukkit.getOnlinePlayers()) SafeScheduler.runEntity(owner, player, () -> {
            if (owner.isEnabled() && Bukkit.getPlayer(player.getUniqueId()) == player) player.updateInventory();
        });
    }
    @Override public void close() {
        closed = true;
        snapshot = null;
        try {
            CraftEngine.instance().itemManager().unregisterGlobalNetworkItemProcessor(KEY);
            refresh(Bukkit.getPluginManager().getPlugin("CraftEngine"));
        } catch (RuntimeException | LinkageError error) { report(error); }
    }
}
