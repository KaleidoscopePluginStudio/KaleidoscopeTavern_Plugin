package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.effect.EffectProfiles.Effect;
import net.kaleidoscope.lib.effect.EffectTooltipText;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/** Presentation only: the stored level, batch facts and consumption profiles supply all values. */
public final class DrinkTooltipText {
    public enum DrinkStyle {
        BARREL_WINE,
        VINEGAR,
        NON_ALCOHOLIC_BREW,
        FRESH_JUICE,
        SOFT_DRINK,
        COCKTAIL,
        NONE
    }

    private static final Map<Integer, Supplier<Component>> EXTRA_COLOR_NAMES = new ConcurrentHashMap<>();

    private DrinkTooltipText() { }

    public static AutoCloseable registerColorName(int rgb, Component name) {
        Objects.requireNonNull(name, "name");
        return registerColorName(rgb, () -> name);
    }

    public static AutoCloseable registerColorName(int rgb, Supplier<Component> nameSupplier) {
        Objects.requireNonNull(nameSupplier, "nameSupplier");
        EXTRA_COLOR_NAMES.put(rgb, nameSupplier);
        return () -> EXTRA_COLOR_NAMES.remove(rgb, nameSupplier);
    }

    private static Component plain(Component value) { return value.decoration(TextDecoration.ITALIC, false); }
    public static List<Component> effects(List<EffectTooltipText.Effect> effects) { return EffectTooltipText.effects(effects); }
    public static String duration(int ticks) { return EffectTooltipText.duration(ticks); }

    public static Component color(int rgb) {
        Supplier<Component> custom = EXTRA_COLOR_NAMES.get(rgb);
        Component name = custom != null ? custom.get() : null;
        if (name == null) {
            for (String entry : NamedTextColor.NAMES.keys()) {
                if (NamedTextColor.NAMES.value(entry).value() == rgb) {
                    name = Component.translatable("color.kaleidoscope_tavern." + entry);
                    break;
                }
            }
        }
        if (name == null) name = Component.text(String.format(Locale.ROOT, "#%06X", rgb));
        return plain(Component.translatable("color.kaleidoscope_tavern.prefix").color(NamedTextColor.GRAY)
                .append(name.color(TextColor.color(rgb))));
    }

    static String sanitizeCollectionName(Object raw) {
        if (!(raw instanceof String value)) return "";
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 32) return "";
        for (int i = 0; i < trimmed.length();) {
            int c = trimmed.codePointAt(i);
            if (Character.isISOControl(c) || c == '<' || c == '>' || c == '\u00A7') return "";
            i += Character.charCount(c);
        }
        return trimmed;
    }

    static Component grade(int quality) {
        return grade(quality, "");
    }

    public static Component tier(int quality) {
        int clamped = Math.max(1, Math.min(6, quality));
        var label = Component.translatable("message.kaleidoscope_tavern.barrel.brew_level." + clamped);
        return switch (clamped) {
            case 1 -> label.fallback("难以下咽").color(NamedTextColor.DARK_GRAY);
            case 2 -> label.fallback("劣质").color(NamedTextColor.GRAY);
            case 3 -> label.fallback("普通").color(NamedTextColor.DARK_AQUA);
            case 4 -> label.fallback("优质").color(NamedTextColor.AQUA);
            case 5 -> label.fallback("精酿").color(NamedTextColor.RED);
            case 6 -> label.fallback("典藏").color(NamedTextColor.GOLD).decorate(TextDecoration.BOLD);
            default -> throw new IllegalArgumentException("Not a bottle grade: " + clamped);
        };
    }

    static Component grade(int quality, String collectionName) {
        int clamped = Math.max(1, Math.min(6, quality));
        // Let the existing language pack translate the tier, with readable defaults if it is missing.
        String cleanCollection = clamped == 6 ? sanitizeCollectionName(collectionName) : "";
        Component name = cleanCollection.isEmpty()
                ? tier(clamped)
                : Component.translatable("tooltip.kaleidoscope_tavern.label.collection_format",
                        Component.translatable("message.kaleidoscope_tavern.barrel.brew_level.6").fallback("典藏"),
                        Component.text(cleanCollection))
                        .fallback("%s·%s").color(NamedTextColor.GOLD).decorate(TextDecoration.BOLD);
        return plain(Component.translatable("tooltip.kaleidoscope_tavern.bottle_block.brew_level", name)
                .fallback("品质：%s").color(NamedTextColor.DARK_GRAY)
                .append(Component.text("  " + clamped + "/6", NamedTextColor.GRAY)));
    }

    private static Component field(String labelKey, String labelFallback, Component value) {
        return plain(Component.translatable(labelKey).fallback(labelFallback).color(NamedTextColor.DARK_GRAY)
                .append(value.color(NamedTextColor.GRAY)));
    }

    static int abvPercent(int quality) {
        int clamped = Math.max(1, Math.min(6, quality));
        return 6 + 2 * (clamped - 1);
    }

    static List<Component> cardFacts(DrinkStyle style, int quality) {
        if (style == null || style == DrinkStyle.NONE) return List.of();
        List<Component> rows = new ArrayList<>(3);
        switch (style) {
            case BARREL_WINE -> {
                rows.add(field("tooltip.kaleidoscope_tavern.label.process", "酿造工艺：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.process.barrel").fallback("果汁入桶发酵，六段陈化")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.aging", "桶陈：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.aging.oak_barrel").fallback("橡木桶")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.abv", "度数：",
                        Component.text(quality > 0 ? abvPercent(quality) + "%vol" : "—")));
            }
            case VINEGAR -> {
                rows.add(field("tooltip.kaleidoscope_tavern.label.process", "酿造工艺：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.process.vinegar").fallback("橡木桶发酵酿制")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.aging", "桶陈：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.aging.oak_barrel").fallback("橡木桶")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.abv", "度数：", Component.text("0%vol")));
            }
            case NON_ALCOHOLIC_BREW -> {
                rows.add(field("tooltip.kaleidoscope_tavern.label.process", "酿造工艺：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.process.infused").fallback("入桶浸泡调配")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.aging", "桶陈：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.aging.none").fallback("无")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.abv", "度数：", Component.text("0%vol")));
            }
            case FRESH_JUICE -> {
                rows.add(field("tooltip.kaleidoscope_tavern.label.process", "酿造工艺：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.process.fresh").fallback("鲜果采集压榨")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.aging", "桶陈：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.aging.none").fallback("无")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.abv", "度数：", Component.text("0%vol")));
            }
            case SOFT_DRINK -> {
                rows.add(field("tooltip.kaleidoscope_tavern.label.process", "酿造工艺：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.process.soft").fallback("调配饮品")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.aging", "桶陈：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.aging.none").fallback("无")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.abv", "度数：", Component.text("0%vol")));
            }
            case COCKTAIL -> {
                rows.add(field("tooltip.kaleidoscope_tavern.label.mix_process", "调制工艺：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.process.shaker").fallback("摇酒壶调制")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.aging", "桶陈：",
                        Component.translatable("tooltip.kaleidoscope_tavern.label.aging.none").fallback("无")));
                rows.add(field("tooltip.kaleidoscope_tavern.label.abv", "度数：", Component.text("10%vol")));
            }
            case NONE -> { }
        }
        return List.copyOf(rows);
    }

    static List<Component> origin(BrewOrigin origin) {
        return origin(origin, false);
    }

    static List<Component> origin(BrewOrigin origin, boolean cocktail) {
        BrewOrigin safe = origin == null ? BrewOrigin.UNKNOWN : origin;
        List<Component> rows = new ArrayList<>(2);
        Component yearValue = safe.year() > 0
                ? Component.translatable("tooltip.kaleidoscope_tavern.label.year_value",
                        Component.text(safe.year())).fallback("第 %s 年")
                : Component.text("—");
        rows.add(field("tooltip.kaleidoscope_tavern.label.year", "年份：", yearValue));
        Component makerValue = !safe.brewer().isEmpty() ? Component.text(safe.brewer()) : Component.text("—");
        if (cocktail) {
            rows.add(field("tooltip.kaleidoscope_tavern.label.bartender", "调酒师：", makerValue));
        } else {
            rows.add(field("tooltip.kaleidoscope_tavern.label.brewer", "酿造者：", makerValue));
        }
        return List.copyOf(rows);
    }

    static Component effect(Effect effect, boolean harmful, boolean instant) {
        Component row = plain(Component.text("  ", harmful ? NamedTextColor.RED : NamedTextColor.AQUA))
                .append(Component.translatable("effect." + effect.id().replace(':', '.')));
        if (effect.amplifier() > 0) {
            row = row.appendSpace().append(Component.translatable("potion.potency." + effect.amplifier())
                    .fallback(Integer.toString(effect.amplifier() + 1)));
        }
        if (!instant) {
            String time = effect.ticks() < 20 ? "<1 秒" : duration(effect.ticks());
            row = row.append(Component.text("  ·  " + time, NamedTextColor.GRAY));
        }
        if (effect.probability() < 1) {
            row = row.append(Component.text("  ·  " + chance(effect.probability()), NamedTextColor.YELLOW));
        }
        return row;
    }

    private static String chance(double probability) {
        if (probability < 0.0001) return "<0.01%";
        if (probability > 0.9999) return ">99.99%";
        return BigDecimal.valueOf(probability).movePointRight(2).setScale(2, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString() + "%";
    }

    static List<Component> effectSection(boolean hasHeader, List<Component> rows, List<Component> attributes) {
        if (rows.isEmpty()) return List.of();
        List<Component> section = new ArrayList<>();
        if (hasHeader) section.add(Component.empty());
        section.add(plain(Component.translatable("tooltip.kaleidoscope_tavern.label.effects")
                .fallback("饮用效果：").color(NamedTextColor.DARK_GRAY)));
        section.addAll(rows);
        section.addAll(attributes);
        return List.copyOf(section);
    }

    public static List<Component> merge(List<Component> current, List<Component> generated, int quality, List<Component> legacy) {
        return List.copyOf(merge(current == null ? List.of() : current, generated, List.of(),
                DrinkData.qualityMarkers(quality), legacy, Component::equals));
    }

    // Only remove complete, exact projections and known stored markers. Never classify user text by its prefix.
    static <T> List<T> merge(List<T> current, List<T> generated, List<T> previous, List<T> markers, List<T> legacy,
                             BiPredicate<T, T> same) {
        if (generated.isEmpty()) return current;
        if (current.isEmpty()) return generated;
        List<T> result = new ArrayList<>(generated);
        for (int i = 0; i < current.size();) {
            if (matches(current, i, generated, same)) i += generated.size();
            else if (matches(current, i, previous, same)) i += previous.size();
            else if (matches(current, i, legacy, same)) i += legacy.size();
            else {
                T line = current.get(i++);
                boolean owned = false;
                for (T marker : markers) if (same.test(marker, line)) { owned = true; break; }
                if (!owned) result.add(line);
            }
        }
        return result.size() == current.size() && matches(current, 0, result, same) ? current : List.copyOf(result);
    }

    private static <T> boolean matches(List<T> lines, int index, List<T> block, BiPredicate<T, T> same) {
        if (block.isEmpty() || index + block.size() > lines.size()) return false;
        for (int i = 0; i < block.size(); i++) if (!same.test(block.get(i), lines.get(index + i))) return false;
        return true;
    }
}
