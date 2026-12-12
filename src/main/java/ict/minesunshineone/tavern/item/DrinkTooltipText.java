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
import java.util.function.BiPredicate;

/** Presentation only: the stored level, batch facts and consumption profiles supply all values. */
public final class DrinkTooltipText {
    private DrinkTooltipText() { }

    private static Component plain(Component value) { return value.decoration(TextDecoration.ITALIC, false); }
    public static List<Component> effects(List<EffectTooltipText.Effect> effects) { return EffectTooltipText.effects(effects); }
    public static String duration(int ticks) { return EffectTooltipText.duration(ticks); }

    public static Component color(int rgb) {
        Component name = null;
        for (String entry : NamedTextColor.NAMES.keys()) {
            if (NamedTextColor.NAMES.value(entry).value() == rgb) {
                name = Component.translatable("color.kaleidoscope_tavern." + entry);
                break;
            }
        }
        if (name == null) name = Component.text(String.format(Locale.ROOT, "#%06X", rgb));
        return plain(Component.translatable("color.kaleidoscope_tavern.prefix").color(NamedTextColor.GRAY)
                .append(name.color(TextColor.color(rgb))));
    }

    static Component grade(int quality) {
        // Let the existing language pack translate the tier, with readable defaults if it is missing.
        var tier = Component.translatable("message.kaleidoscope_tavern.barrel.brew_level." + quality);
        Component name = switch (quality) {
            case 1 -> tier.fallback("难以下咽").color(NamedTextColor.DARK_GRAY);
            case 2 -> tier.fallback("劣质").color(NamedTextColor.GRAY);
            case 3 -> tier.fallback("普通").color(NamedTextColor.DARK_AQUA);
            case 4 -> tier.fallback("优质").color(NamedTextColor.AQUA);
            case 5 -> tier.fallback("精酿").color(NamedTextColor.RED);
            case 6 -> tier.fallback("典藏").color(NamedTextColor.GOLD).decorate(TextDecoration.BOLD);
            default -> throw new IllegalArgumentException("Not a bottle grade: " + quality);
        };
        return plain(Component.translatable("tooltip.kaleidoscope_tavern.bottle_block.brew_level", name)
                .fallback("品质：%s").color(NamedTextColor.DARK_GRAY)
                .append(Component.text("  " + quality + "/6", NamedTextColor.GRAY)));
    }

    private static Component field(String label, String value) {
        return plain(Component.text(label, NamedTextColor.DARK_GRAY).append(Component.text(value, NamedTextColor.GRAY)));
    }

    static List<Component> origin(BrewOrigin origin) {
        if (origin.equals(BrewOrigin.UNKNOWN)) return List.of();
        List<Component> rows = new ArrayList<>(3);
        rows.add(field("酿造工艺：", "酒桶发酵"));
        if (origin.year() > 0) rows.add(field("年份：", "游戏第 " + origin.year() + " 年"));
        if (!origin.brewer().isEmpty()) rows.add(field("酿造者：", origin.brewer()));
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
        section.add(plain(Component.text("饮用效果：", NamedTextColor.DARK_GRAY)));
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
