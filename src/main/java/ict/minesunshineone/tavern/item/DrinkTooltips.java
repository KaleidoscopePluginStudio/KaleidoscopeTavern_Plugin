package ict.minesunshineone.tavern.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import ict.minesunshineone.tavern.block.behavior.DrinkBehavior;
import ict.minesunshineone.tavern.effect.TavernEffects;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.kaleidoscope.lib.effect.EffectProfiles.Effect;
import net.kaleidoscope.lib.effect.EffectTooltipText.Bonus;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kyori.adventure.translation.Translatable;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.item.processor.NetworkItemProcessor;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Registry;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Read-only CE packet projection; CE backs up lore for the native client-to-server return path. */
public final class DrinkTooltips implements NetworkItemProcessor, Listener, AutoCloseable {
    private static final Key KEY = Key.of("kaleidoscope_tavern:drink_tooltips");
    private static final String SIGNATURE = "kaleidoscope_tavern:signature_cocktail";
    private static final String PDC = "PublicBukkitValues";
    private static final String QUALITY = DrinkData.QUALITY.toString();
    private static final String BREWER = DrinkData.BREWER.toString();
    private static final String YEAR = DrinkData.YEAR.toString();
    private static final List<String> VANILLA_BOTTLE_KEYS = List.of(
            "water_bottle", "potion_bottle", "honey_bottle", "dragon_breath_bottle", "xp_bottle");
    private record Definition(boolean bottled, List<DrinkLore> levels, List<Effect> levelFour) { }
    private record Cocktail(String raw, String ingredients) { }

    // Both caches are bounded and belong to a single reload generation. Never cache the item's custom lore.
    private static final class Snapshot {
        final Map<String, Definition> definitions;
        final Function<Effect, DrinkLore.Details> details;
        final Set<String> vanillaBottles;
        final Map<BrewOrigin, List<JsonElement>> origins = cache(128);
        final Map<Cocktail, DrinkLore> cocktails = cache(64);

        Snapshot(Map<String, Definition> definitions, Function<Effect, DrinkLore.Details> details, Set<String> vanillaBottles) {
            this.definitions = Map.copyOf(definitions);
            this.details = details;
            this.vanillaBottles = Set.copyOf(vanillaBottles);
        }

        private static <K, V> Map<K, V> cache(int limit) {
            return Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<K, V> eldest) { return size() > limit; }
            });
        }

        List<JsonElement> origin(BrewOrigin origin) {
            if (origin.equals(BrewOrigin.UNKNOWN)) return List.of();
            return origins.computeIfAbsent(origin, key -> DrinkLore.encode(DrinkTooltipText.origin(key)));
        }

        DrinkLore cocktail(String raw, String ingredients) {
            var key = new Cocktail(raw, raw == null ? ingredients : null);
            var cached = cocktails.get(key);
            if (cached != null) return cached;
            // Decode outside the cache lock. The same decoder and level-four fallback are used on consumption.
            var effects = CocktailData.effects(raw, ingredients, id -> {
                var ingredient = definitions.get(id);
                return ingredient == null ? List.of() : ingredient.levelFour;
            });
            var label = new DrinkLore(0, -1, effects, true, details);
            cocktails.put(key, label);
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
    private void rebuild() {
        try { rebuildSnapshot(); } catch (RuntimeException | LinkageError error) { report(error); }
    }

    private void rebuildSnapshot() {
        if (closed) return;
        var profiles = plugin.effectProfiles();
        var configured = new HashSet<>(plugin.getConfig().getStringList("bottled-drinks"));
        var ids = new LinkedHashSet<>(profiles.items());
        ids.addAll(plugin.cocktailIngredients().items());
        ids.addAll(configured);
        ids.add(SIGNATURE);
        var details = describeEffects(plugin.effects());
        var result = new HashMap<String, Definition>();
        for (String id : ids) {
            var block = CraftEngineBlocks.byId(Key.of(id));
            var behavior = block == null ? null : block.defaultState().behavior().getFirst(DrinkBehavior.class);
            boolean bottled = behavior == null ? configured.contains(id) : behavior.bottled;
            if (!bottled && !profiles.contains(id) && !id.equals(SIGNATURE)) continue;
            var ingredient = plugin.cocktailIngredients().get(id);
            int color = bottled && ingredient != null ? ingredient.color() : -1;
            var levels = new ArrayList<DrinkLore>();
            for (int quality = 0; quality <= (bottled ? 6 : 0); quality++) {
                List<Effect> profile = bottled && quality == 0 ? List.of() : profiles.effects(id, bottled ? quality : 1);
                levels.add(new DrinkLore(quality, color, profile, false, details));
            }
            result.put(id, new Definition(bottled, List.copyOf(levels), profiles.effects(id, 4)));
        }
        var vanillaBottles = new HashSet<String>();
        for (String key : VANILLA_BOTTLE_KEYS) {
            if (plugin.getConfig().getBoolean("vanilla-bottle-placement." + key, true)) {
                vanillaBottles.add(key);
            }
        }
        if (!closed) snapshot = new Snapshot(result, details, vanillaBottles);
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
            return new DrinkLore.Details(false, tavern.instant(effect.id()), List.copyOf(bonuses));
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
        String id = item.id().asString();
        try {
            if (!item.isCustomItem()) {
                if (!isVanillaBottleEnabled(view, id, item)) return false;
                var json = DrinkLore.appendSneakPlaceable(item.loreJson().orElseGet(JsonArray::new));
                if (json == null || closed || snapshot != view) return false;
                if (networkData != null) networkData.saveComponent(DataComponentKeys.LORE);
                context.setItem(item.copy().loreJson(json));
                return true;
            }
            var definition = view.definitions.get(id);
            boolean sneakPlaceable = item.getBehavior().orElse(null) instanceof DrinkItemBehavior drink && drink.isDrinkable();
            if (definition == null && !sneakPlaceable) return false;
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
                    if (id.equals(SIGNATURE)) {
                        if (definition.bottled && quality == 0) {
                            label = null;
                        } else {
                            String raw = (String) item.getTagAsJava(PDC, "kaleidoscope_tavern:cocktail_effects");
                            String old = raw == null ? (String) item.getTagAsJava(PDC, "kaleidoscope_tavern:cocktail_ingredients") : null;
                            label = (raw == null && old == null) ? null : view.cocktail(raw, old);
                        }
                    } else if (quality > 0) {
                        origin = view.origin(BrewOrigin.fromTags(item.getTagAsJava(PDC, BREWER), item.getTagAsJava(PDC, YEAR)));
                    }
                    if (label != null && !label.isEmpty()) {
                        json = label.project(current, origin);
                    }
                }
            }
            if (sneakPlaceable) {
                JsonArray withHint = DrinkLore.appendSneakPlaceable(json != null ? json : current);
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

    private static boolean isVanillaBottleEnabled(Snapshot view, String id, Item item) {
        if (view.vanillaBottles.isEmpty()) return false;
        if ("minecraft:potion".equals(id)) {
            boolean waterEnabled = view.vanillaBottles.contains("water_bottle");
            boolean potionEnabled = view.vanillaBottles.contains("potion_bottle");
            if (waterEnabled && potionEnabled) return true;
            if (!waterEnabled && !potionEnabled) return false;
            return isVanillaWaterBottle(item) ? waterEnabled : potionEnabled;
        }
        String block = VanillaBottleRules.block(id, false);
        return block != null && view.vanillaBottles.contains(block);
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
