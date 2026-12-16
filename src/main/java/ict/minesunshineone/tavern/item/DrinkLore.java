package ict.minesunshineone.tavern.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import ict.minesunshineone.tavern.item.DrinkTooltipText.DrinkStyle;
import net.kaleidoscope.lib.effect.EffectProfiles.Effect;
import net.kaleidoscope.lib.effect.EffectTooltipText;
import net.kaleidoscope.lib.item.PlacementTooltips;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Pre-encoded CE label. The packet path splices rows without decoding or reformatting any custom lore. */
final class DrinkLore {
    private static final GsonComponentSerializer JSON = GsonComponentSerializer.gson();
    private static final int LIMIT = 256;
    private static final JsonElement SNEAK_PLACEABLE = JSON.serializeToTree(
            Component.translatable(PlacementTooltips.KEY_PLACEABLE_SNEAK)
                    .color(NamedTextColor.DARK_GRAY)
                    .decoration(TextDecoration.ITALIC, true));
    record Details(boolean harmful, boolean instant, List<EffectTooltipText.Bonus> bonuses) { }

    private final List<JsonElement> label, previous, markers, legacy;
    private final int headerSize;
    private final int quality;

    DrinkLore(int quality, int color, List<Effect> profile, boolean signature, Function<Effect, Details> lookup) {
        this(quality, color, signature ? DrinkStyle.COCKTAIL : (quality > 0 || color >= 0 ? DrinkStyle.BARREL_WINE : DrinkStyle.NONE),
                profile, signature, lookup);
    }

    DrinkLore(int quality, int color, DrinkStyle style, List<Effect> profile, boolean signature, Function<Effect, Details> lookup) {
        this.quality = quality;
        var rows = new ArrayList<Component>();
        var old = new ArrayList<Component>();
        if (quality > 0) rows.add(DrinkTooltipText.grade(quality));
        if (color >= 0) {
            Component tint = DrinkTooltipText.color(color);
            rows.add(tint.color(NamedTextColor.DARK_GRAY));
            old.add(tint);
        }
        if (quality > 0) old.add(DrinkData.qualityLine(quality));
        int oldHeader = old.size();
        rows.addAll(DrinkTooltipText.cardFacts(style, quality));
        headerSize = rows.size();

        var effects = new ArrayList<Component>();
        var guaranteed = new ArrayList<EffectTooltipText.Effect>();
        var oldCocktail = new ArrayList<Component>();
        for (Effect effect : profile) {
            if (effect.probability() <= 0 || !net.kaleidoscope.lib.recipe.GameplaySettings.effectAllowed(effect.id())
                    || !net.kaleidoscope.lib.effect.EffectService.instance().effectEnabled(effect.id())) continue;
            Details details = lookup.apply(effect);
            effects.add(DrinkTooltipText.effect(effect, details.harmful(), details.instant()));
            // A chance effect must not contribute an unconditional attribute bonus.
            if (effect.probability() < 1) continue;
            guaranteed.add(new EffectTooltipText.Effect(effect.id(), effect.ticks(), effect.amplifier(),
                    details.harmful(), details.bonuses()));
            if (signature) {
                oldCocktail.add(Component.translatable("effect." + effect.id().replace(':', '.')).color(NamedTextColor.GRAY)
                        .append(Component.text(" " + (effect.amplifier() + 1) + " · " + DrinkTooltipText.duration(effect.ticks()))));
            }
        }
        // The library renders one line per effect, followed by the vanilla attribute section.
        var vanilla = DrinkTooltipText.effects(guaranteed);
        rows.addAll(DrinkTooltipText.effectSection(headerSize > 0, effects, vanilla.subList(guaranteed.size(), vanilla.size())));
        if (!vanilla.isEmpty() && oldHeader > 0) old.add(Component.text(" "));
        old.addAll(vanilla);
        label = encode(rows);
        previous = encode(old);
        legacy = encode(oldCocktail);
        markers = encode(DrinkData.qualityMarkers(quality));
    }

    // Vanilla codecs may expand plain strings and add a component type. Match only those encoding
    // differences, descending no deeper than our own row. Extra styles, siblings and events are user data.
    static boolean same(JsonElement expected, JsonElement actual) {
        if (expected.equals(actual)) return true;
        if (actual == null) return false;
        if (expected.isJsonArray() && actual.isJsonArray()) {
            var a = expected.getAsJsonArray();
            var b = actual.getAsJsonArray();
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!same(a.get(i), b.get(i))) return false;
            return true;
        }
        if (!actual.isJsonObject()) return false;
        var object = actual.getAsJsonObject();
        int fields = object.size();
        if (object.has("type")) {
            var type = object.get("type");
            String kind = object.has("translate") ? "translatable" : "text";
            if (!type.isJsonPrimitive() || !kind.equals(type.getAsString())) return false;
            fields--;
        }
        if (expected.isJsonPrimitive()) return fields == 1 && expected.equals(object.get("text"));
        if (!expected.isJsonObject() || fields != expected.getAsJsonObject().size()) return false;
        for (var entry : expected.getAsJsonObject().entrySet()) {
            if (!same(entry.getValue(), object.get(entry.getKey()))) return false;
        }
        return true;
    }

    static List<JsonElement> encode(List<Component> lines) {
        return lines.stream().map(JSON::serializeToTree).toList();
    }

    boolean isEmpty() { return label.isEmpty(); }

    JsonArray project(JsonArray current, List<JsonElement> origin) {
        return project(current, origin, "");
    }

    /** Null means no packet change, including when the complete result would not fit. */
    JsonArray project(JsonArray current, List<JsonElement> origin, String collectionName) {
        if (isEmpty() || current.size() > LIMIT || label.size() + origin.size() > LIMIT) return null;
        String cleanCollection = quality == 6 ? DrinkTooltipText.sanitizeCollectionName(collectionName) : "";
        JsonElement customGrade = cleanCollection.isEmpty() ? null : JSON.serializeToTree(DrinkTooltipText.grade(6, cleanCollection));
        // Normal bottles only store the fallback quality line. Do not allocate merge buffers for them.
        if (current.isEmpty() || (current.size() == 1 && !markers.isEmpty() && same(markers.getFirst(), current.get(0)))) {
            var json = new JsonArray(label.size() + origin.size());
            for (int i = 0; i < headerSize; i++) json.add(i == 0 && customGrade != null ? customGrade : label.get(i));
            origin.forEach(json::add);
            for (int i = headerSize; i < label.size(); i++) json.add(label.get(i));
            return json;
        }
        List<JsonElement> generated = label;
        if (!origin.isEmpty() || customGrade != null) {
            generated = new ArrayList<>(label);
            if (customGrade != null && !generated.isEmpty()) {
                generated.set(0, customGrade);
            }
            if (!origin.isEmpty()) {
                generated.addAll(headerSize, origin);
            }
        }
        List<JsonElement> original = current.asList();
        var result = DrinkTooltipText.merge(original, generated, previous, markers, legacy, DrinkLore::same);
        if (result.size() > LIMIT || result == original) return null;
        var json = new JsonArray(result.size());
        result.forEach(json::add);
        return json;
    }

    /** Appends the unified sneak-placeable hint once when absent and within the lore line limit. */
    static JsonArray appendSneakPlaceable(JsonArray current) {
        if (current.size() >= LIMIT) return null;
        for (int i = 0; i < current.size(); i++) {
            JsonElement line = current.get(i);
            if (same(SNEAK_PLACEABLE, line) || containsTranslation(line, PlacementTooltips.KEY_PLACEABLE_SNEAK)) {
                return null;
            }
        }
        var json = new JsonArray(current.size() + 1);
        for (int i = 0; i < current.size(); i++) json.add(current.get(i));
        json.add(SNEAK_PLACEABLE);
        return json;
    }

    static boolean containsTranslation(JsonElement element, String key) {
        if (element == null) return false;
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            JsonElement translate = object.get("translate");
            if (translate != null && translate.isJsonPrimitive() && key.equals(translate.getAsString())) {
                return true;
            }
            if (containsTranslation(object.get("extra"), key)) return true;
            return containsTranslation(object.get("with"), key);
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (int i = 0; i < array.size(); i++) {
                if (containsTranslation(array.get(i), key)) return true;
            }
        }
        return false;
    }
}
