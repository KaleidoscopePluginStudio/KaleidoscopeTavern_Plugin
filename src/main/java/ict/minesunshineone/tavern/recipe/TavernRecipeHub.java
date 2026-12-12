package ict.minesunshineone.tavern.recipe;

import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.kaleidoscope.lib.recipe.RecipeBook;
import net.kaleidoscope.lib.recipe.RecipeEntry;
import net.kaleidoscope.lib.recipe.RecipeHub;
import net.kaleidoscope.lib.recipe.StationRecipe;
import net.momirealms.craftengine.core.item.recipe.CustomShapedRecipe;
import net.momirealms.craftengine.core.item.recipe.CustomShapelessRecipe;
import net.momirealms.craftengine.core.item.recipe.Ingredient;
import net.momirealms.craftengine.core.item.recipe.Recipe;
import net.momirealms.craftengine.core.item.recipe.RecipeType;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.UniqueKey;

/** Builds live RecipeHub stations for Tavern's barrel, pressing tub, shaker, tap, and crafting recipes. */
public final class TavernRecipeHub {
    private static final int BARREL_FLUID_MB = 4000;

    private TavernRecipeHub() { }

    public static void registerBaseStations(KaleidoscopeTavernPlugin plugin,
                                            List<RecipeHub.Station> stations,
                                            Set<String> craftingNamespaces) {
        stations.add(RecipeHub.Station.of(
                "barrel",
                "酒桶酿造",
                "kaleidoscope_tavern:barrel",
                List.of("4000 mB 液体 + 0~4 格原料", "关盖发酵，共 1~6 阶品质"),
                () -> barrelEntries(plugin)
        ));
        stations.add(RecipeHub.Station.of(
                "pressing_tub",
                "压榨桶踩踏",
                "kaleidoscope_tavern:pressing_tub",
                List.of("放入果实后跳踩压榨", "满 1000 mB 用空桶取出"),
                () -> pressingEntries(plugin)
        ));
        stations.add(RecipeHub.Station.of(
                "shaker",
                "调酒器摇制",
                "kaleidoscope_tavern:shaker",
                List.of("装入 3 份对应色系原料", "长按右键摇制，节奏区间内松手出酒"),
                () -> shakerEntries(plugin)
        ));
        stations.add(RecipeHub.Station.of(
                "tap",
                "龙头采集",
                "kaleidoscope_tavern:tap",
                List.of("装在流体源方块侧面", "下方放置空瓶子后打开接取"),
                () -> tapEntries(plugin)
        ));
        Set<String> owned = Set.copyOf(craftingNamespaces);
        stations.add(RecipeHub.Station.of(
                "crafting",
                "工作台合成",
                "minecraft:crafting_table",
                List.of("有序 / 无序工作台配方"),
                () -> craftingEntries(owned)
        ));
    }

    public static String fluidIcon(KaleidoscopeTavernPlugin plugin, String fluid) {
        BarrelFluids fluids = plugin.barrelFluids();
        if (fluids != null) {
            return fluids.iconForFluid(fluid);
        }
        return switch (fluid) {
            case "minecraft:water" -> "minecraft:water_bucket";
            case "minecraft:lava" -> "minecraft:lava_bucket";
            case "minecraft:milk" -> "minecraft:milk_bucket";
            default -> "minecraft:bucket";
        };
    }

    public static String fluidLabel(String fluid) {
        return switch (fluid) {
            case "minecraft:water" -> "水";
            case "minecraft:lava" -> "岩浆";
            case "minecraft:milk" -> "牛奶";
            case "kaleidoscope_tavern:grape_juice" -> "葡萄汁";
            case "kaleidoscope_tavern:green_grape_juice" -> "青葡萄汁";
            case "kaleidoscope_tavern:gold_grape_juice" -> "黄金葡萄汁";
            case "kaleidoscope_tavern:ice_grape_juice" -> "冰葡萄汁";
            case "kaleidoscope_tavern:sweet_berries_juice" -> "甜浆果汁";
            case "kaleidoscope_tavern:glow_berries_juice" -> "发光浆果汁";
            case "kaleidoscope_grilling:canola_oil" -> "菜籽油";
            case "kaleidoscope_grilling:secret_chili_oil" -> "秘制红油";
            case "kaleidoscope_grilling:premium_chili_oil" -> "特级红油";
            default -> fluid;
        };
    }

    public static String formatDuration(int ticks) {
        int seconds = Math.max(1, (ticks + 10) / 20);
        if (seconds < 60) {
            return seconds + " 秒";
        }
        int minutes = seconds / 60;
        int rem = seconds % 60;
        return rem == 0 ? minutes + " 分钟" : minutes + " 分 " + rem + " 秒";
    }

    private static List<RecipeEntry> barrelEntries(KaleidoscopeTavernPlugin plugin) {
        BarrelRecipes registry = plugin.barrelRecipes();
        if (registry == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        for (BarrelRecipe recipe : registry.all()) {
            String icon = fluidIcon(plugin, recipe.fluid());
            String label = fluidLabel(recipe.fluid());
            RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id(), recipe.result(), 1)
                    .liquid(icon, label, BARREL_FLUID_MB)
                    .carriers(sortedList(recipe.carriers()))
                    .searchTerm(recipe.fluid())
                    .searchTerm(label);
            for (Set<String> group : recipe.ingredients()) {
                List<String> choices = sortedList(group);
                if (!choices.isEmpty()) {
                    builder.input(choices, 1);
                }
            }
            int unitTicks = recipe.unitTime();
            builder.note("液体需求: " + label + " " + BARREL_FLUID_MB + " mB（4 桶）");
            builder.note("发酵耗时: 单阶 " + formatDuration(unitTicks) + "（1~6 阶品质，满阶 " + formatDuration(unitTicks * 6) + "）");
            if (recipe.ingredients().isEmpty()) {
                builder.note("纯液体发酵：无需放入固体原料，满桶关盖酿造，固定产出 16 瓶");
            } else {
                builder.note("每格最多放 16 件原料；出酒瓶数等于最少一格的原料数量");
            }
            builder.note("使用龙头接酒时才消耗容器");
            entries.add(builder.build());
        }
        return entries;
    }

    private static List<RecipeEntry> pressingEntries(KaleidoscopeTavernPlugin plugin) {
        PressingRecipes registry = plugin.pressingRecipes();
        BarrelFluids fluids = plugin.barrelFluids();
        if (registry == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        int index = 0;
        for (PressingRecipes.Recipe recipe : registry.all()) {
            index++;
            String icon = fluidIcon(plugin, recipe.fluid());
            String label = fluidLabel(recipe.fluid());
            String empty = fluids != null ? fluids.emptyForFluid(recipe.fluid()) : "minecraft:bucket";
            int needed = Math.max(1, (1000 + recipe.amount() - 1) / recipe.amount());
            List<String> choices = sortedList(recipe.ingredients());
            RecipeEntry.Builder builder = RecipeEntry.builder("pressing_tub:" + index + ":" + recipe.fluid(), icon, 1)
                    .liquid(icon, label, recipe.amount())
                    .carrier(empty)
                    .note("单次踩踏产出: " + label + " " + recipe.amount() + " mB")
                    .note("累计满 1000 mB（约 " + needed + " 份原料）后用空桶右键取出")
                    .searchTerm(recipe.fluid())
                    .searchTerm(label);
            if (!choices.isEmpty()) {
                builder.input(choices, 1);
            }
            entries.add(builder.build());
        }
        return entries;
    }

    private static List<RecipeEntry> shakerEntries(KaleidoscopeTavernPlugin plugin) {
        RecipeBook book = plugin.recipes();
        if (book == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        for (StationRecipe recipe : book.all()) {
            if (!"shaker".equals(recipe.station())) {
                continue;
            }
            RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id(), recipe.result(), recipe.count())
                    .carrier("kaleidoscope_tavern:empty_glassware")
                    .note("需放置雪克杯装入 3 份对应色系原料（瓶装酒需发酵品质 >= 4/6）")
                    .note("空手拿起后对空气长按右键摇制，约 " + formatDuration(recipe.ticks()) + " 内命中节奏区间松手")
                    .note("右键已放置的空酒杯倒出；偏离节奏或未命中配方将产出神秘 / 招牌特调");
            int added = 0;
            for (Set<String> group : recipe.ingredients()) {
                if (added >= RecipeEntry.MAX_INPUTS) {
                    break;
                }
                List<String> choices = sortedList(group);
                if (!choices.isEmpty()) {
                    builder.input(choices, 1);
                    added++;
                }
            }
            entries.add(builder.build());
        }
        return entries;
    }

    private static List<RecipeEntry> tapEntries(KaleidoscopeTavernPlugin plugin) {
        TapSources registry = plugin.tapSources();
        if (registry == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        for (Map.Entry<String, TapSources.Source> pair : registry.all().entrySet()) {
            String sourceId = pair.getKey();
            TapSources.Source source = pair.getValue();
            String sourceIcon = tapSourceIcon(sourceId);
            String sourceLabel = tapSourceLabel(sourceId, source.kind());
            RecipeEntry.Builder builder = RecipeEntry.builder("tap:" + sourceId, source.item(), 1)
                    .input(new RecipeEntry.InputSlot(List.of(sourceIcon), 1, true, sourceLabel,
                            List.of("在源方块侧面安装龙头（不消耗源方块）")))
                    .carrier("kaleidoscope_tavern:empty_bottle")
                    .note("采集源: " + sourceLabel)
                    .note("在源方块侧面安装龙头，下方放置空瓶子后打开龙头即可接取")
                    .searchTerm(sourceId)
                    .searchTerm(sourceLabel);
            entries.add(builder.build());
        }
        return entries;
    }

    private static List<RecipeEntry> craftingEntries(Set<String> namespaces) {
        CraftEngine ce = CraftEngine.instance();
        if (ce == null || ce.recipeManager() == null) {
            return List.of();
        }
        List<Recipe> all = new ArrayList<>(ce.recipeManager().recipesByType(RecipeType.CRAFTING));
        all.sort(Comparator.comparing(recipe -> recipe.id().asString()));
        List<RecipeEntry> entries = new ArrayList<>();
        for (Recipe raw : all) {
            if (!namespaces.contains(raw.id().namespace())) {
                continue;
            }
            if (raw instanceof CustomShapedRecipe shaped) {
                RecipeEntry entry = fromShaped(shaped);
                if (entry != null) {
                    entries.add(entry);
                }
            } else if (raw instanceof CustomShapelessRecipe shapeless) {
                RecipeEntry entry = fromShapeless(shapeless);
                if (entry != null) {
                    entries.add(entry);
                }
            }
        }
        return entries;
    }

    private static RecipeEntry fromShaped(CustomShapedRecipe recipe) {
        if (recipe.result() == null || recipe.result().item() == null) {
            return null;
        }
        String resultId = recipe.result().item().id().asString();
        int count = Math.clamp(recipe.result().count(), 1, 64);
        RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id().asString(), resultId, count)
                .note("工作台有序合成");
        CustomShapedRecipe.Pattern pat = recipe.pattern();
        String[] rows = pat.pattern();
        Map<Character, Ingredient> map = pat.ingredients();
        // Preserve compact grid coordinates in notes while aggregating inputs up to 9 slots.
        Map<Character, Integer> legendIndex = new LinkedHashMap<>();
        int nextSlot = 1;
        for (String row : rows) {
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.length(); c++) {
                char symbol = row.charAt(c);
                if (symbol == ' ') {
                    continue;
                }
                Ingredient ingredient = map.get(symbol);
                if (ingredient == null) {
                    continue;
                }
                List<String> choices = ingredientChoices(ingredient);
                if (choices.isEmpty()) {
                    continue;
                }
                if (nextSlot <= RecipeEntry.MAX_INPUTS) {
                    builder.input(choices, Math.clamp(ingredient.count(), 1, 64));
                }
                legendIndex.putIfAbsent(symbol, nextSlot);
                nextSlot++;
            }
        }
        if (rows.length > 0) {
            StringBuilder layout = new StringBuilder("摆法: ");
            for (int r = 0; r < rows.length; r++) {
                if (r > 0) {
                    layout.append(" / ");
                }
                String row = rows[r];
                for (int c = 0; c < row.length(); c++) {
                    char ch = row.charAt(c);
                    layout.append(ch == ' ' ? '·' : ch);
                }
            }
            builder.note(layout.toString());
        }
        return builder.build();
    }

    private static RecipeEntry fromShapeless(CustomShapelessRecipe recipe) {
        if (recipe.result() == null || recipe.result().item() == null) {
            return null;
        }
        String resultId = recipe.result().item().id().asString();
        int count = Math.clamp(recipe.result().count(), 1, 64);
        RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id().asString(), resultId, count)
                .note("工作台无序合成");
        int added = 0;
        for (Ingredient ingredient : recipe.ingredientsInUse()) {
            if (added >= RecipeEntry.MAX_INPUTS) {
                break;
            }
            List<String> choices = ingredientChoices(ingredient);
            if (!choices.isEmpty()) {
                builder.input(choices, Math.clamp(ingredient.count(), 1, 64));
                added++;
            }
        }
        return builder.build();
    }

    private static List<String> ingredientChoices(Ingredient ingredient) {
        List<String> choices = new ArrayList<>();
        for (UniqueKey key : ingredient.items()) {
            if (key != null && key.key() != null) {
                String id = key.key().asString();
                if (!id.isBlank() && !id.equals("minecraft:air")) {
                    choices.add(id);
                }
            }
        }
        return choices;
    }

    private static String tapSourceIcon(String sourceId) {
        return switch (sourceId) {
            case "minecraft:water_cauldron", "kaleidoscope_tavern:waterlogged" -> "minecraft:water_bucket";
            case "minecraft:lava_cauldron" -> "minecraft:lava_bucket";
            case "minecraft:dragon_wall_head" -> "minecraft:dragon_head";
            default -> sourceId;
        };
    }

    private static String tapSourceLabel(String sourceId, TapRules.Kind kind) {
        return switch (sourceId) {
            case "minecraft:water_cauldron" -> "装水炼药锅";
            case "kaleidoscope_tavern:waterlogged" -> "任意含水方块";
            case "minecraft:lava_cauldron" -> "装岩浆炼药锅";
            case "minecraft:bee_nest" -> "满蜜蜂巢（蜜满 5 级）";
            case "minecraft:beehive" -> "满蜜蜂箱（蜜满 5 级）";
            case "minecraft:dragon_head" -> "龙首";
            case "minecraft:dragon_wall_head" -> "墙上的龙首";
            case "minecraft:melon" -> "西瓜方块";
            default -> kind.name().toLowerCase(Locale.ROOT);
        };
    }

    public static List<String> sortedList(Set<String> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<String> list = new ArrayList<>(items);
        list.sort(String::compareTo);
        return list;
    }
}
