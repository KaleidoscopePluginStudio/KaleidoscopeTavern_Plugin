package ict.minesunshineone.tavern.item;

/** Optional batch facts, never a source of quality or effects. Empty/zero means not recorded. */
public record BrewOrigin(String brewer, int year) {
    public static final BrewOrigin UNKNOWN = new BrewOrigin("", 0);
    private static final long YEAR_TICKS = 365L * 24_000;

    public BrewOrigin {
        if (!validName(brewer)) brewer = "";
        if (year < 0) year = 0;
    }

    private static boolean validName(String value) {
        if (value == null || value.length() > 32) return false;
        for (int i = 0; i < value.length();) {
            int c = value.codePointAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-' && c != '.') return false;
            i += Character.charCount(c);
        }
        return true;
    }

    public BrewOrigin started(long fullTime) {
        long number = fullTime < 0 ? 0 : fullTime / YEAR_TICKS + 1;
        return new BrewOrigin(brewer, number > Integer.MAX_VALUE ? 0 : (int) number);
    }

    static BrewOrigin fromTags(Object brewer, Object year) {
        if (brewer == null && year == null) return UNKNOWN;
        return new BrewOrigin(brewer instanceof String name ? name : "", year instanceof Integer n ? n : 0);
    }
}
