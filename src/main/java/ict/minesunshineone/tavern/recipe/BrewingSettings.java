package ict.minesunshineone.tavern.recipe;

import java.util.function.Function;

/** Immutable per-plugin settings. A filled barrel and an in-flight shake keep their own snapshot. */
public record BrewingSettings(Barrel barrel, Shaker shaker) {
    public static final BrewingSettings DEFAULT = new BrewingSettings(new Barrel(4000, 6, 97),
            new Shaker(4, 3, 19, 69, 89, 99, 111, 1.2));

    public record Barrel(int capacityMb, int maxQuality, int checkInterval) {
        public Barrel {
            if (capacityMb < 1000 || capacityMb > 64000 || capacityMb % 1000 != 0)
                throw new IllegalArgumentException("brewing.capacity-mb: expected whole buckets (1000..64000)");
            range("brewing.max-quality", maxQuality, 1, 6);
            range("brewing.check-interval-ticks", checkInterval, 1, 1200);
        }
    }

    public record Shaker(int minimumQuality, int minimumIngredients, int minimumTicks, int signatureStart,
                         int recipeStart, int recipeEnd, int autoRelease, double durationMultiplier) {
        public Shaker {
            range("shaker.minimum-quality", minimumQuality, 0, 6);
            range("shaker.minimum-ingredients", minimumIngredients, 1, 3);
            if (!(1 <= minimumTicks && minimumTicks < signatureStart && signatureStart < recipeStart
                    && recipeStart < recipeEnd && recipeEnd < autoRelease && autoRelease <= 1200))
                throw new IllegalArgumentException("shaker: expected 1 <= minimum < signature-start < recipe-start < recipe-end < auto-release <= 1200 ticks");
            if (!Double.isFinite(durationMultiplier) || durationMultiplier < 0.1 || durationMultiplier > 10)
                throw new IllegalArgumentException("shaker.signature-duration-multiplier: expected 0.1..10");
        }

        // Only replace the standard base-wine threshold. Potions and custom tiers keep their own rules.
        public int requiredQuality(int configured) {
            return configured == DEFAULT.shaker.minimumQuality ? minimumQuality : configured;
        }

        /** The font and enhanced overlay have fixed artwork. Map each timing window separately. */
        public int hudTick(int ticks) {
            Shaker art = DEFAULT.shaker;
            if (ticks <= 0) return 0;
            if (ticks < minimumTicks) return ticks * art.minimumTicks / minimumTicks;
            if (ticks < signatureStart) return map(ticks, minimumTicks, signatureStart, art.minimumTicks, art.signatureStart);
            if (ticks < recipeStart) return map(ticks, signatureStart, recipeStart, art.signatureStart, art.recipeStart);
            if (ticks < recipeEnd) return map(ticks, recipeStart, recipeEnd, art.recipeStart, art.recipeEnd);
            if (ticks < autoRelease) return map(ticks, recipeEnd, autoRelease, art.recipeEnd, art.autoRelease);
            return art.autoRelease;
        }

        private static int map(int tick, int start, int end, int left, int right) {
            return left + (tick - start) * (right - left) / (end - start);
        }
    }

    public static BrewingSettings read(Function<String, Object> get) {
        Barrel b = DEFAULT.barrel;
        Shaker s = DEFAULT.shaker;
        return new BrewingSettings(new Barrel(integer(get, "brewing.capacity-mb", b.capacityMb),
                integer(get, "brewing.max-quality", b.maxQuality),
                integer(get, "brewing.check-interval-ticks", b.checkInterval)),
                new Shaker(integer(get, "shaker.minimum-quality", s.minimumQuality),
                        integer(get, "shaker.minimum-ingredients", s.minimumIngredients),
                        integer(get, "shaker.minimum-ticks", s.minimumTicks),
                        integer(get, "shaker.signature-start-ticks", s.signatureStart),
                        integer(get, "shaker.recipe-start-ticks", s.recipeStart),
                        integer(get, "shaker.recipe-end-ticks", s.recipeEnd),
                        integer(get, "shaker.auto-release-ticks", s.autoRelease),
                        number(get, "shaker.signature-duration-multiplier", s.durationMultiplier)));
    }

    private static double number(Function<String, Object> get, String path, double fallback) {
        Object raw = get.apply(path);
        if (raw == null) return fallback;
        if (raw instanceof Number n && Double.isFinite(n.doubleValue())) return n.doubleValue();
        throw new IllegalArgumentException(path + ": expected a finite number");
    }

    private static int integer(Function<String, Object> get, String path, int fallback) {
        double value = number(get, path, fallback);
        if ((int) value != value) throw new IllegalArgumentException(path + ": expected an integer");
        return (int) value;
    }

    private static void range(String path, int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException(path + ": expected " + min + ".." + max);
    }
}
