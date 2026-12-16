package ict.minesunshineone.tavern.recipe;
import ict.minesunshineone.tavern.TavernIds;

import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.kaleidoscope.lib.recipe.FluidContainers;
import net.kaleidoscope.lib.recipe.RecipeBook;
import net.kaleidoscope.lib.recipe.RecipeEntry;
import net.kaleidoscope.lib.recipe.RecipeHub;
import net.kaleidoscope.lib.recipe.StationRecipe;

/** Builds live RecipeHub stations for Tavern's barrel, pressing tub, shaker, and tap recipes. */
public final class TavernRecipeHub {
    private static final Map<String, String> EXTRA_FLUID_LABELS = new ConcurrentHashMap<>();

    private TavernRecipeHub() { }

    public static AutoCloseable registerFluidLabel(String fluidId, String label) {
        Objects.requireNonNull(fluidId, "fluidId");
        Objects.requireNonNull(label, "label");
        EXTRA_FLUID_LABELS.put(fluidId, label);
        RecipeHub.invalidateRecipes();
        return () -> {
            if (EXTRA_FLUID_LABELS.remove(fluidId, label)) RecipeHub.invalidateRecipes();
        };
    }

    public static void registerBaseStations(KaleidoscopeTavernPlugin plugin,
                                            List<RecipeHub.Station> stations) {
        var settings = plugin.brewingSettings();
        stations.add(RecipeHub.Station.of(
                "barrel",
                "酒桶酿造",
                "kaleidoscope_tavern:barrel",
                List.of(settings.barrel().capacityMb() + " mB 液体 + 0~4 格原料", "关盖发酵，共 1~" + settings.barrel().maxQuality() + " 阶品质"),
                RecipeHub.indexed(() -> plugin.barrelRecipes() == null ? null : plugin.barrelRecipes().all(),
                        () -> barrelEntries(plugin))
        ));
        stations.add(RecipeHub.Station.of(
                "pressing_tub",
                "压榨桶踩踏",
                "kaleidoscope_tavern:pressing_tub",
                List.of("放入果实后跳踩压榨", "满 1000 mB 用空桶取出"),
                RecipeHub.indexed(() -> plugin.pressingRecipes() == null ? null : plugin.pressingRecipes().all(),
                        () -> pressingEntries(plugin))
        ));
        stations.add(RecipeHub.Station.of(
                "shaker",
                "调酒器摇制",
                TavernIds.SHAKER,
                List.of("装入 " + (settings.shaker().minimumIngredients() == 3 ? "3" : settings.shaker().minimumIngredients() + "~3") + " 份对应色系原料", "长按右键摇制，节奏区间内松手出酒"),
                RecipeHub.indexed(() -> plugin.recipes() == null ? null : plugin.recipes().forStation("shaker"),
                        () -> shakerEntries(plugin))
        ));
        stations.add(RecipeHub.Station.of(
                "tap",
                "龙头采集",
                "kaleidoscope_tavern:tap",
                List.of("装在流体源方块侧面", "下方放置空瓶子后打开接取"),
                RecipeHub.indexed(() -> plugin.tapSources() == null ? null : plugin.tapSources().all(),
                        () -> tapEntries(plugin))
        ));
    }

    public static void registerBaseStations(KaleidoscopeTavernPlugin plugin,
                                            List<RecipeHub.Station> stations,
                                            Set<String> ignoredCraftingNamespaces) {
        registerBaseStations(plugin, stations);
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
            default -> {
                String label = EXTRA_FLUID_LABELS.get(fluid);
                if (label != null) yield label;
                for (var mapping : FluidContainers.shared()) {
                    if (mapping.fluid().equals(fluid)) yield mapping.label();
                }
                yield fluid;
            }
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
        BarrelFluids fluids = plugin.barrelFluids();
        if (registry == null || fluids == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        var batch = plugin.brewingSettings().barrel();
        for (BarrelRecipe recipe : registry.all()) {
            if (!plugin.allowsBrewing(recipe)) continue;
            var container = fluids.byFluid(recipe.fluid());
            if (container == null) continue;
            String icon = container.filled();
            String label = fluidLabel(recipe.fluid());
            RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id(), recipe.result(), 1)
                    .liquid(icon, label, batch.capacityMb())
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
            builder.note("液体需求: " + label + " " + batch.capacityMb() + " mB（" + batch.capacityMb() / 1000 + " 桶）");
            builder.note("品质上限 " + batch.maxQuality() + "；基础时间 " + formatDuration(unitTicks)
                    + " × 当前等级，每 " + batch.checkInterval() + " tick 检查一次");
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
        if (registry == null || fluids == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        for (PressingRecipes.Recipe recipe : registry.all()) {
            // Match the pressing tub's actual pickup contract; never advertise an empty bucket as juice.
            var bucket = fluids.empty("minecraft:bucket", recipe.fluid(), 1000);
            if (bucket == null || bucket.amount() != 1000 || !recipe.allowed(bucket)) continue;
            String icon = bucket.filled();
            String label = fluidLabel(recipe.fluid());
            String empty = bucket.empty();
            int needed = Math.max(1, (1000 + recipe.amount() - 1) / recipe.amount());
            List<String> choices = sortedList(recipe.ingredients());
            RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id(), icon, 1)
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
        var shaker = plugin.brewingSettings().shaker();
        for (StationRecipe recipe : book.forStation("shaker")) {
            if (recipe.ingredients().size() < shaker.minimumIngredients() || recipe.ingredients().size() > 3) continue;
            RecipeEntry.Builder builder = RecipeEntry.builder(recipe.id(), recipe.result(), recipe.count())
                    .carrier(TavernIds.EMPTY_GLASSWARE)
                    .note("装入 " + recipe.ingredients().size() + " 份对应原料（标准基酒品质 >= " + shaker.minimumQuality() + "/6）")
                    .note("对空气长按右键摇制，第 " + shaker.recipeStart() + "~" + (shaker.recipeEnd() - 1) + " tick 松手")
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
            if (!plugin.allowsBottling(source)) continue;
            String sourceIcon = tapSourceIcon(sourceId);
            String sourceLabel = tapSourceLabel(sourceId, source.kind());
            RecipeEntry.Builder builder = RecipeEntry.builder("tap:" + sourceId, source.item(), 1)
                    .input(new RecipeEntry.InputSlot(List.of(sourceIcon), 1, true, sourceLabel,
                            List.of("在源方块侧面安装龙头（不消耗源方块）")))
                    .carrier(TavernIds.EMPTY_BOTTLE)
                    .note("采集源: " + sourceLabel)
                    .note("在源方块侧面安装龙头，下方放置空瓶子后打开龙头即可接取")
                    .searchTerm(sourceId)
                    .searchTerm(sourceLabel);
            entries.add(builder.build());
        }
        return entries;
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
