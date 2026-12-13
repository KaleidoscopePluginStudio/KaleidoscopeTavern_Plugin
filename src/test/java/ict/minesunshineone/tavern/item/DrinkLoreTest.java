package ict.minesunshineone.tavern.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import ict.minesunshineone.tavern.item.DrinkTooltipText.DrinkStyle;
import net.kaleidoscope.lib.effect.EffectProfiles.Effect;
import net.kaleidoscope.lib.effect.EffectTooltipText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import java.util.ArrayList;
import java.util.List;

/** Standalone, using only the plugin compile classpath. Does not bootstrap Bukkit or CraftEngine. */
public final class DrinkLoreTest {
    private static final Effect REGEN = new Effect("minecraft:regeneration", 540 * 20, 1, 1);
    private static final Effect SLOW = new Effect("minecraft:slowness", 600, 0, .15);
    private static final int RED = NamedTextColor.RED.value();

    public static void main(String[] args) throws Exception {
        ict.minesunshineone.tavern.block.entity.DrinkFacingTest.main(args);
        qualityAndCustomText();
        projection();
        nonAlcoholicAndCollection();
        effects();
        cocktails();
        limits();
        sneakPlaceableHint();
        System.out.println("DrinkLoreTest passed");
    }

    private static DrinkLore.Details describe(Effect effect) {
        var bonuses = effect.id().equals(SLOW.id()) || effect.id().equals("minecraft:speed")
                ? List.of(new EffectTooltipText.Bonus("attribute.name.movement_speed", .2, 1))
                : List.<EffectTooltipText.Bonus>of();
        return new DrinkLore.Details(effect.id().equals(SLOW.id()), effect.id().equals("minecraft:instant_health"), bonuses);
    }

    private static void qualityAndCustomText() {
        Component custom = Component.text("品质：私人珍藏");
        Component numeric = Component.text("发酵品质：3/6");
        Component styled = numeric.color(NamedTextColor.GREEN);
        var stored = DrinkData.qualityLore(List.of(custom, numeric, styled, DrinkData.qualityLine(3), numeric), 3, 4);
        check(stored.equals(List.of(custom, DrinkData.qualityLine(4), styled)), "replace exact markers in place");
        check(DrinkData.qualityLore(stored, 4, 4).equals(stored), "idempotent physical fallback");
        check(DrinkData.qualityLore(stored, 4, 0).equals(List.of(custom, styled)), "clear only owned quality");
        check(DrinkData.qualityLore(null, 0, 6).equals(List.of(DrinkData.qualityLine(6))), "first bottling");
        for (int i = 1; i <= 6; i++) {
            var grade = DrinkTooltipText.grade(i);
            check(grade.decoration(TextDecoration.ITALIC) == TextDecoration.State.FALSE, "non-italic grade");
            String json = DrinkLore.encode(List.of(grade)).getFirst().toString();
            check(json.contains("barrel.brew_level." + i) && json.contains(i + "/6"), "grade " + i);
            check(DrinkTooltipText.abvPercent(i) == 6 + 2 * (i - 1), "abv formula for level " + i);
        }
        check(BrewOrigin.fromTags("甲_2", 3).equals(new BrewOrigin("甲_2", 3)), "literal player name");
        check(BrewOrigin.fromTags("<red>bad\n", -1).equals(BrewOrigin.UNKNOWN), "unsafe name and invalid year");
        check(BrewOrigin.fromTags("A".repeat(33), "2").equals(BrewOrigin.UNKNOWN), "malformed tags");
        check(BrewOrigin.fromTags(1, 2).equals(new BrewOrigin("", 2)), "independently optional fields");
        check(DrinkTooltipText.sanitizeCollectionName("星夜初酿").equals("星夜初酿"), "valid collection name");
        check(DrinkTooltipText.sanitizeCollectionName("<red>bad").isEmpty(), "reject unsafe collection name");
    }

    private static void projection() {
        var label = new DrinkLore(6, RED, DrinkStyle.BARREL_WINE, List.of(REGEN), false, DrinkLoreTest::describe);
        var custom = JsonParser.parseString("{\"text\":\"酿造者：自定义\",\"font\":\"minecraft:uniform\",\"bold\":true}");
        var current = new JsonArray();
        current.add(custom);
        current.add("发酵品质：6/6");
        current.addAll(json(List.of(DrinkData.qualityLine(6), Component.text("题字"))));
        var before = current.deepCopy();
        var origin = DrinkLore.encode(DrinkTooltipText.origin(new BrewOrigin("Brewer_1", 2), false));
        check(label.project(json(List.of(DrinkData.qualityLine(6))), origin).equals(label.project(new JsonArray(), origin)),
                "stored marker fast path matches a clean projection");
        var rendered = label.project(current, origin);
        check(current.equals(before), "projection does not mutate original lore");
        check(rendered.get(rendered.size() - 2).equals(custom) && rendered.get(rendered.size() - 1).toString().contains("题字"), "preserve custom JSON and order");
        String text = rendered.toString();
        check(count(text, "barrel.brew_level.6") == 1 && !text.contains("发酵品质"), "one grade only");
        check(text.contains("color.kaleidoscope_tavern.red") && text.contains("label.year_value") && text.contains("Brewer_1"), "colour and provenance");
        check(text.contains("label.process.barrel") && text.contains("label.aging.oak_barrel") && text.contains("16%vol"), "wine archive card facts");
        check(text.indexOf("label.process.barrel") < text.indexOf("label.effects"), "facts before effects");
        check(text.contains("典藏") && text.contains("gold"), "translated grade with coloured fallback");
        check(label.project(rendered, origin) == null, "already projected");
        var expanded = rendered.deepCopy();
        expanded.get(0).getAsJsonObject().addProperty("type", "translatable");
        expanded.set(7, JsonParser.parseString("{\"type\":\"text\",\"text\":\"\"}"));
        check(label.project(expanded, origin) == null, "equivalent native text representation");
        var typed = json(List.of(DrinkData.qualityLine(6)));
        typed.get(0).getAsJsonObject().getAsJsonArray("with").get(0).getAsJsonObject().addProperty("type", "translatable");
        typed.add(JsonParser.parseString("{\"text\":\"发酵品质：6/6\"}"));
        typed.add(JsonParser.parseString("{\"text\":\"发酵品质：6/6\",\"bold\":true}"));
        var styled = label.project(typed, origin);
        check(count(styled.toString(), "barrel.brew_level.6") == 1 && count(styled.toString(), "发酵品质") == 1
                && styled.get(styled.size() - 1).equals(typed.get(2)), "preserve styled user line beside native markers");
        var duplicate = rendered.deepCopy();
        duplicate.addAll(rendered);
        check(count(label.project(duplicate, origin).toString(), "barrel.brew_level.6") == 1, "duplicate projected block");

        var previous = new ArrayList<>(List.of(DrinkTooltipText.color(RED), DrinkData.qualityLine(6), Component.text(" ")));
        previous.addAll(DrinkTooltipText.effects(List.of(new EffectTooltipText.Effect(REGEN.id(), REGEN.ticks(), 1, false, List.of()))));
        var unknownOrigin = DrinkLore.encode(DrinkTooltipText.origin(BrewOrigin.UNKNOWN, false));
        var old = label.project(json(previous), unknownOrigin).toString();
        check(count(old, "effect.minecraft.regeneration") == 1 && count(old, "color.kaleidoscope_tavern.red") == 1, "old projected tooltip");
        check(old.contains("label.year") && old.contains("label.brewer") && old.contains("—"), "unknown origin placeholders");

        var unknown = new DrinkLore(0, RED, DrinkStyle.BARREL_WINE, List.of(), false, DrinkLoreTest::describe);
        var noLevel = unknown.project(new JsonArray(), unknownOrigin).toString();
        check(!noLevel.contains("brew_level") && !noLevel.contains("label.effects") && noLevel.contains("—"), "ungraded bottle archive card");
    }

    private static void nonAlcoholicAndCollection() {
        var fresh = new DrinkLore(0, -1, DrinkStyle.FRESH_JUICE, List.of(), false, DrinkLoreTest::describe);
        var unknownOrigin = DrinkLore.encode(DrinkTooltipText.origin(BrewOrigin.UNKNOWN, false));
        String freshText = fresh.project(new JsonArray(), unknownOrigin).toString();
        check(freshText.contains("label.process.fresh") && freshText.contains("label.aging.none") && freshText.contains("0%vol"),
                "fresh juice card");

        var vinegar = new DrinkLore(3, -1, DrinkStyle.VINEGAR, List.of(), false, DrinkLoreTest::describe);
        String vinegarText = vinegar.project(new JsonArray(), unknownOrigin).toString();
        check(vinegarText.contains("label.process.vinegar") && vinegarText.contains("label.aging.oak_barrel") && vinegarText.contains("0%vol"),
                "vinegar card");

        var collector = new DrinkLore(6, RED, DrinkStyle.BARREL_WINE, List.of(REGEN), false, DrinkLoreTest::describe);
        var origin = DrinkLore.encode(DrinkTooltipText.origin(new BrewOrigin("Steve", 3), false));
        var withName = collector.project(new JsonArray(), origin, "月光典藏");
        String withNameText = withName.toString();
        check(withNameText.contains("label.collection_format") && withNameText.contains("月光典藏") && withNameText.contains("gold"),
                "tier 6 collector name");
        check(collector.project(withName, origin, "月光典藏") == null, "idempotent collector name");
    }

    private static void effects() {
        var label = new DrinkLore(6, -1, DrinkStyle.BARREL_WINE, List.of(REGEN, SLOW, new Effect("minecraft:blindness", 200, 0, 0),
                new Effect("minecraft:instant_health", 1200, 0, 1)), false, DrinkLoreTest::describe);
        var text = label.project(new JsonArray(), List.of()).toString();
        check(text.contains("9:00") && text.contains("potion.potency.1"), "real duration and amplifier");
        check(text.contains("effect.minecraft.slowness") && text.contains("15%") && text.contains("0:30"), "probability and duration");
        check(!text.contains("blindness") && !text.contains("attribute.modifier"), "skip impossible effects and conditional bonuses");
        check(text.contains("instant_health") && !text.contains("1:00"), "instant effect has no duration");
        var speed = new DrinkLore(0, -1, DrinkStyle.NONE, List.of(new Effect("minecraft:speed", 600, 0, 1)), false, DrinkLoreTest::describe);
        check(speed.project(new JsonArray(), List.of()).toString().contains("attribute.modifier.plus.1"), "guaranteed bonus");
    }

    private static void cocktails() {
        String raw = CocktailData.encode(List.of(REGEN, SLOW));
        var effects = CocktailData.effects(raw, "minecraft:unused", id -> { throw new AssertionError("snapshot wins"); });
        check(effects.equals(List.of(REGEN, SLOW)), "preserve stored cocktail effects");
        check(CocktailData.effects(null, "minecraft:old", id -> List.of(REGEN)).equals(List.of(REGEN)), "legacy lookup");
        var label = new DrinkLore(0, -1, DrinkStyle.COCKTAIL, effects, true, DrinkLoreTest::describe);
        var cocktailOrigin = DrinkLore.encode(DrinkTooltipText.origin(new BrewOrigin("Alex", 4), true));
        var old = Component.translatable("effect.minecraft.regeneration").color(NamedTextColor.GRAY).append(Component.text(" 2 · 9:00"));
        var projected = label.project(json(List.of(Component.text("签名"), old)), cocktailOrigin);
        var text = projected.toString();
        check(count(text, "effect.minecraft.regeneration") == 1 && text.contains("签名") && text.contains("15%"), "legacy cocktail rows");
        check(!text.contains("brew_level") && text.contains("label.mix_process") && text.contains("label.aging.none")
                && text.contains("10%vol") && text.contains("label.bartender") && text.contains("Alex"), "cocktail archive card");
        check(label.project(projected, cocktailOrigin) == null, "idempotent cocktail");
    }

    private static void limits() {
        var label = new DrinkLore(4, -1, DrinkStyle.NONE, List.of(), false, DrinkLoreTest::describe);
        var full = new JsonArray();
        for (int i = 0; i < 255; i++) full.add("custom");
        check(label.project(full, List.of()).size() == 256, "fits exactly");
        full.add("last");
        check(label.project(full, List.of()) == null && full.size() == 256, "never truncate custom lore");
        full.add("oversized");
        check(label.project(full, List.of()) == null, "reject oversized lore");
    }

    private static void sneakPlaceableHint() {
        var added = DrinkLore.appendSneakPlaceable(new JsonArray());
        check(added != null && added.size() == 1 && added.toString().contains("tooltip.kaleidoscopecookery.placeable_sneak"),
                "append sneak placeable to empty lore");
        check(DrinkLore.appendSneakPlaceable(added) == null, "do not duplicate sneak placeable");
        var wrapped = new JsonArray();
        wrapped.add(JsonParser.parseString("{\"text\":\"\",\"extra\":[{\"translate\":\"tooltip.kaleidoscopecookery.placeable_sneak\",\"color\":\"dark_gray\",\"italic\":true}]}"));
        check(DrinkLore.appendSneakPlaceable(wrapped) == null, "detect wrapped MiniMessage sneak placeable");
        var label = new DrinkLore(4, RED, DrinkStyle.BARREL_WINE, List.of(REGEN), false, DrinkLoreTest::describe);
        var projected = label.project(wrapped, List.of());
        check(projected != null && count(projected.toString(), "tooltip.kaleidoscopecookery.placeable_sneak") == 1,
                "preserve YAML sneak placeable after drink projection");
        check(DrinkLore.appendSneakPlaceable(projected) == null, "do not duplicate after drink projection");
    }

    private static JsonArray json(List<Component> lines) {
        var array = new JsonArray();
        for (JsonElement line : DrinkLore.encode(lines)) array.add(line);
        return array;
    }
    private static int count(String value, String part) { return (value.length() - value.replace(part, "").length()) / part.length(); }
    private static void check(boolean ok, String context) { if (!ok) throw new AssertionError(context); }
}
