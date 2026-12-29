package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.TavernIds;
import java.util.ArrayList;
import java.util.List;

/** Physical parts of the north-facing drink_models helpers in model pixels, excluding liquid,
 * flat garnish and straws. Keep the gaps between bottles open, including the wide layouts. */
final class DrinkModels {
    private DrinkModels() { }

    static List<double[][]> boxes(String id) {
        if (!id.startsWith(TavernIds.NAMESPACE + ":")) return null;
        return switch (id.substring(TavernIds.NAMESPACE.length() + 1)) {
            case "empty_glassware", "allium_garden", "brass_heart", "nether_special", "sculk_special",
                    "signature_cocktail", "mystery_cocktail" -> single(
                    square(4, 0, 1), square(1, 1, 4), square(2, 4, 5), square(6, 5, 9.55), square(7, 9.55, 10.3));
            case "bloody_mary", "grasshopper", "white_lady" -> single(
                    square(4, 0, 1), square(1, 1, 6), square(7, 6, 8.2), square(8, 8.2, 8.95));
            case "emerald", "godfather" -> single(square(6, 0, 8));
            case "mojito", "screwdriver" -> single(square(6, 0, 10));
            case "depth_charge" -> single(new double[]{4.75, 0, 4.5, 11.75, 5, 11.5},
                    new double[]{4.5, 5, 4.25, 12, 9, 11.75}, new double[]{1.75, 1, 7, 4.75, 2, 9},
                    new double[]{1.75, 2, 7, 2.75, 6.5, 9}, new double[]{1.75, 6.5, 7, 4.75, 7.5, 9});
            case "water_bottle", "potion_bottle", "honey_bottle", "dragon_breath_bottle" ->
                    single(square(6, 0, 6), square(4, 6, 7), square(5, 7, 9), square(3.5, 9, 10));
            case "xp_bottle" -> single(square(6.4, 0, 6.2), square(4.4, 6.2, 6.8), square(5.4, 6.8, 9.2), square(3.5, 9.2, 10));
            case "empty_bottle", "molotov" -> single(square(4, 0, 10), square(2, 10, 16));
            case "champagne" -> regular(square(4, 0, 10), square(2.2, 10, 16));
            case "ice_wine", "red_queen", "watermelon_juice", "whiskey", "wine" ->
                    regular(square(4, 0, 10), square(2, 10, 16));
            case "honey_wine", "polaris_sweet_white", "sauvignon_blanc_dry_white", "sherry" ->
                    regular(square(4, 0, 11), square(2, 11, 16));
            // The 4px body is turned 45 degrees around Y. Approximate the diamond by three strips.
            case "glowflower_brew", "luminous_bride" -> regular(new double[]{7, 0, 5.1875, 9, 11.1, 10.8125},
                    new double[]{5.1875, 0, 7, 7, 11.1, 9}, new double[]{9, 0, 7, 10.8125, 11.1, 9}, square(2, 11.1, 16));
            case "vinegar" -> regular(square(4, 0, 9), square(2, 9, 16));
            case "sweet_berry_wine" -> regular(square(6, 0, 10), square(4, 10, 11), square(2, 11, 15));
            case "madame_shexiang" -> regular(square(6, 0, 7), square(4, 7, 9), square(2, 9, 16));
            case "mother_snow" -> regular(square(6, 0, 6), square(4, 6, 8), square(3, 8, 14.5));
            case "vodka" -> regular(square(6, 0, 9), square(4, 9, 11), square(3.5, 11, 15));
            case "miners_star" -> regular(new double[]{4.5, 0, 6, 11.5, 9, 10}, square(3, 9, 15));
            case "rum" -> grid(4, 5, 11, 11, new double[]{4.5, 0, 6, 11.5, 9, 10}, square(3, 9, 14));
            case "plum_wine" -> grid(5, 5, 11, 11, square(4, 0, 7), square(2, 7, 12));
            case "riesling_dry_white" -> grid(4, 4, 11, 11, square(6, 0, 8), square(5, 8, 9), square(2, 9, 15));
            case "sakura_wine" -> grid(4, 4, 11, 12, square(4, 0, 10), square(2, 10, 16));
            case "brandy" -> wide(new double[][]{{3, 0, 6, 13, 5, 10}, {4, 5, 6, 12, 7, 10},
                    {5, 7, 6, 11, 8, 10}, {6, 8, 6.5, 10, 9, 9.5}, square(2.5, 9, 12)},
                    11, 10, 3, 6, true);
            case "carignan" -> wide(new double[][]{{4, 0, 6, 12, 2, 10},
                    {3, 2, 6, 13, 7, 10}, {4, 7, 6, 12, 8, 10}, {5.5, 8, 6, 10.5, 11, 10}},
                    10, 9, 2, 6, true);
            case "sunset_glow" -> wide(new double[][]{{4, 0, 6, 12, 8, 10}, {5, 8, 6, 11, 9, 10},
                    {5.5, 9, 6.5, 10.5, 10, 9.5}, square(3, 10, 13)},
                    11, 9, 3, 7, false);
            default -> null;
        };
    }

    private static double[] square(double width, double bottom, double top) {
        double min = 8 - width / 2;
        return new double[]{min, bottom, min, 16 - min, top, 16 - min};
    }

    private static List<double[][]> single(double[]... parts) { return List.<double[][]>of(parts); }

    private static List<double[][]> regular(double[]... parts) { return grid(4, 4, 12, 12, parts); }

    private static List<double[][]> grid(int left, int front, int backThree, int backFour, double[]... parts) {
        int right = 16 - left;
        return List.of(parts, at(parts, left, 8, right, 8), at(parts, left, backThree, right, backThree, 8, front),
                at(parts, left, backFour, right, backFour, left, front, right, front));
    }

    private static List<double[][]> wide(double[][] parts, int backTwo, int backX, int x, int z, boolean sideways) {
        var three = at(parts, 11, 5, backX, 11, x, z);
        if (sideways) {
            for (int i = 2 * parts.length; i < three.length; i++) {
                double[] b = three[i];
                three[i] = new double[]{x + b[2] - z, b[1], z + b[0] - x, x + b[5] - z, b[4], z + b[3] - x};
            }
        }
        return List.of(parts, at(parts, 10, 5, 6, backTwo), three);
    }

    private static double[][] at(double[][] parts, int... centers) {
        var result = new ArrayList<double[]>();
        for (int i = 0; i < centers.length; i += 2) {
            int x = centers[i] - 8, z = centers[i + 1] - 8;
            for (double[] b : parts) result.add(new double[]{x + b[0], b[1], z + b[2], x + b[3], b[4], z + b[5]});
        }
        return result.toArray(double[][]::new);
    }
}
