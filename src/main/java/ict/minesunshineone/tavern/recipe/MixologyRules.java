package ict.minesunshineone.tavern.recipe;

import net.kaleidoscope.lib.effect.EffectProfiles.Effect;
import java.util.*;

/** The original release windows and CocktailEffectHelper's seconds-based merge. */
public final class MixologyRules {
    public enum Result { NONE, MYSTERY, SIGNATURE, RECIPE }
    private MixologyRules() { }
    public static Result result(int ticks) {
        return result(ticks, BrewingSettings.DEFAULT.shaker());
    }
    public static Result result(int ticks, BrewingSettings.Shaker rules) {
        if (ticks < rules.minimumTicks()) return Result.NONE;
        if (ticks < rules.signatureStart()) return Result.MYSTERY;
        if (ticks < rules.recipeStart()) return Result.SIGNATURE;
        if (ticks < rules.recipeEnd()) return Result.RECIPE;
        return Result.MYSTERY;
    }
    public static List<Effect> merge(List<Effect> ingredients) {
        return merge(ingredients, BrewingSettings.DEFAULT.shaker().durationMultiplier());
    }
    public static List<Effect> merge(List<Effect> ingredients, double multiplier) {
        if (!Double.isFinite(multiplier) || multiplier < 0.1 || multiplier > 10)
            throw new IllegalArgumentException("Invalid signature duration multiplier");
        Map<String, List<Effect>> grouped = new LinkedHashMap<>();
        for (Effect effect : ingredients) grouped.computeIfAbsent(effect.id(), ignored -> new ArrayList<>()).add(effect);
        List<Effect> result = new ArrayList<>();
        for (var group : grouped.entrySet()) {
            long seconds = 0;
            int amplifier = 0;
            double probability = 0;
            for (Effect effect : group.getValue()) {
                seconds = Math.addExact(seconds, effect.ticks() / 20);
                amplifier = Math.max(amplifier, effect.amplifier());
                probability = Math.max(probability, effect.probability());
            }
            // Preserve original float rounding at the default; cap before converting to ticks.
            long scaled = (long) (multiplier == 1.2 ? seconds * 1.2f : seconds * multiplier);
            int ticks = scaled > Integer.MAX_VALUE / 20 ? Integer.MAX_VALUE : Math.max(1, (int) scaled * 20);
            result.add(new Effect(group.getKey(), ticks, amplifier, probability));
        }
        return List.copyOf(result);
    }
    public static int mixColors(List<Integer> colors) {
        if (colors.isEmpty()) return 0xffffff;
        long red = 0, green = 0, blue = 0;
        for (int color : colors) { red += color >> 16 & 255; green += color >> 8 & 255; blue += color & 255; }
        return (int) (red / colors.size()) << 16 | (int) (green / colors.size()) << 8 | (int) (blue / colors.size());
    }
}
