package ict.minesunshineone.tavern.item;
import ict.minesunshineone.tavern.TavernIds;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.kaleidoscope.lib.compat.DataComponentCompat;
import net.kaleidoscope.lib.compat.ItemCompat;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.proxy.minecraft.world.item.ItemStackTemplateProxy;
import net.momirealms.craftengine.proxy.minecraft.world.item.component.UseRemainderProxy;
import org.bukkit.inventory.ItemStack;

/**
 * Multi-version (1.21.1-26.3) data component helpers backed by CraftEngine's Item/DataComponentKeys API,
 * keeping Paper 1.21.4+ DataComponentTypes out of common bytecode.
 */
public final class TavernDataComponents {
    private TavernDataComponents() { }

    public static Object customDataExact(ItemStack stack) {
        Item wrapped = DataComponentCompat.wrap(stack);
        return wrapped == null ? null : wrapped.getExactComponent(DataComponentKeys.CUSTOM_DATA);
    }

    public static boolean hasConsumable(ItemStack stack) {
        return DataComponentCompat.hasConsumable(stack);
    }

    public static boolean hasEquippable(ItemStack stack) {
        return DataComponentCompat.hasEquippable(stack);
    }

    public static boolean hasUseRemainder(ItemStack stack) {
        return DataComponentCompat.hasUseRemainder(stack);
    }

    public static Map<String, Object> consumableMap(ItemStack stack) {
        if (!VersionHelper.isOrAbove1_21_2) {
            return null;
        }
        Object raw = DataComponentCompat.getJavaComponent(stack, DataComponentKeys.CONSUMABLE);
        if (!(raw instanceof Map<?, ?> map)) {
            return null;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() instanceof String key) {
                copy.put(key, entry.getValue());
            }
        }
        return copy;
    }

    public static void setConsumableMap(ItemStack stack, Map<String, Object> map) {
        if (!VersionHelper.isOrAbove1_21_2 || stack == null || stack.isEmpty() || map == null) {
            return;
        }
        Item wrapped = DataComponentCompat.wrap(stack);
        if (wrapped != null) {
            wrapped.setJavaComponent(DataComponentKeys.CONSUMABLE, map);
        }
    }

    public static String consumableAnimation(Map<String, Object> map) {
        if (map == null) {
            return null;
        }
        Object animation = map.get("animation");
        return animation instanceof String value ? value : "eat";
    }

    public static float consumableSeconds(Map<String, Object> map) {
        if (map == null) {
            return 1.6f;
        }
        Object value = map.get("consume_seconds");
        return value instanceof Number number ? number.floatValue() : 1.6f;
    }

    public static boolean consumableHasParticles(Map<String, Object> map) {
        if (map == null) {
            return true;
        }
        Object value = map.get("has_consume_particles");
        return !(value instanceof Boolean flag) || flag;
    }

    public static String consumableSound(Map<String, Object> map) {
        if (map == null) {
            return "minecraft:entity.generic.eat";
        }
        Object value = map.get("sound");
        if (value == null && VersionHelper.version >= 260400) return "minecraft:intentionally_empty";
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Map<?, ?> soundMap && soundMap.get("sound_id") instanceof String text) {
            return text;
        }
        return "minecraft:entity.generic.eat";
    }

    public static boolean consumableEffectsEmpty(Map<String, Object> map) {
        if (map == null) {
            return true;
        }
        Object value = map.get("on_consume_effects");
        return !(value instanceof List<?> list) || list.isEmpty();
    }

    public static boolean isDrinkConsumable(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (VersionHelper.isOrAbove1_21_2) {
            Map<String, Object> map = consumableMap(stack);
            return map != null && "drink".equals(consumableAnimation(map));
        }
        return DataComponentCompat.hasFood(stack);
    }

    public static boolean hasLegacyFoodConversion(ItemStack stack) {
        if (VersionHelper.isOrAbove1_21_2 || stack == null || stack.isEmpty()) {
            return false;
        }
        Object raw = DataComponentCompat.getJavaComponent(stack, DataComponentKeys.FOOD);
        return raw instanceof Map<?, ?> map && map.get("using_converts_to") instanceof Map<?, ?>;
    }

    public static ItemStack useRemainderItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        if (VersionHelper.isOrAbove1_21_2) {
            Item wrapped = DataComponentCompat.wrap(stack);
            if (wrapped == null) {
                return null;
            }
            Object exact = wrapped.getExactComponent(DataComponentKeys.USE_REMAINDER);
            if (exact == null) {
                return null;
            }
            boolean isOrAbove26_1 = VersionHelper.isOrAbove26_1;
            return resolveUseRemainderComponent(
                    exact,
                    true,
                    isOrAbove26_1,
                    UseRemainderHolder::convertInto,
                    isOrAbove26_1 ? TemplateHolder::isTemplate : null,
                    isOrAbove26_1 ? TemplateHolder::create : null,
                    ItemCompat::asBukkitCopy);
        }
        Object rawFood = DataComponentCompat.getJavaComponent(stack, DataComponentKeys.FOOD);
        if (rawFood instanceof Map<?, ?> food && food.get("using_converts_to") instanceof Map<?, ?> convert
                && convert.get("id") instanceof String targetId) {
            int count = convert.get("count") instanceof Number number ? Math.max(1, number.intValue()) : 1;
            return Items.create(targetId, count);
        }
        String id = Items.id(stack);
        if (!id.isEmpty() && !id.equals(TavernIds.MOLOTOV) && DrinkData.isDrink(id)) {
            var block = net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.byId(Key.of(id));
            var behavior = block == null ? null : block.defaultState().behavior().getFirst(ict.minesunshineone.tavern.block.behavior.DrinkBehavior.class);
            if (behavior != null) {
                return Items.create(behavior.bottled ? TavernIds.EMPTY_BOTTLE : TavernIds.EMPTY_GLASSWARE, 1);
            }
        }
        return null;
    }

    static ItemStack resolveUseRemainderComponent(
            Object exact,
            boolean isOrAbove1_21_2,
            boolean isOrAbove26_1,
            UnaryOperator<Object> convertIntoExtractor,
            Predicate<Object> templateChecker,
            UnaryOperator<Object> templateCreator,
            Function<Object, ItemStack> toBukkitCopy) {
        if (!isOrAbove1_21_2 || exact == null) {
            return null;
        }
        Object convertInto = convertIntoExtractor.apply(exact);
        if (convertInto == null) {
            return null;
        }
        if (convertInto instanceof ItemStack bukkit) {
            return bukkit.isEmpty() ? null : bukkit.clone();
        }
        Object nms = convertInto;
        if (isOrAbove26_1 && templateChecker != null && templateCreator != null && templateChecker.test(convertInto)) {
            nms = templateCreator.apply(convertInto);
            if (nms == null) {
                return null;
            }
            if (nms instanceof ItemStack bukkit) {
                return bukkit.isEmpty() ? null : bukkit.clone();
            }
        }
        ItemStack copy = toBukkitCopy.apply(nms);
        return copy == null || copy.isEmpty() ? null : copy;
    }

    private static final class UseRemainderHolder {
        private UseRemainderHolder() { }

        static Object convertInto(Object exact) {
            return UseRemainderProxy.INSTANCE.getConvertInto(exact);
        }
    }

    private static final class TemplateHolder {
        private TemplateHolder() { }

        static boolean isTemplate(Object value) {
            return ItemStackTemplateProxy.CLASS != null && ItemStackTemplateProxy.CLASS.isInstance(value);
        }

        static Object create(Object template) {
            return ItemStackTemplateProxy.INSTANCE.create(template);
        }
    }

    public static boolean copyExactComponent(ItemStack source, ItemStack target, Key key) {
        if (source == null || target == null || source.isEmpty() || target.isEmpty()) {
            return false;
        }
        Item from = DataComponentCompat.wrap(source);
        Item to = DataComponentCompat.wrap(target);
        if (from == null || to == null) {
            return false;
        }
        Object exact = from.getExactComponent(key);
        if (exact == null) {
            return false;
        }
        to.setExactComponent(key, exact);
        return true;
    }

    public static void setMaxStackSize(ItemStack stack, int size) {
        Item wrapped = DataComponentCompat.wrap(stack);
        if (wrapped != null) {
            wrapped.maxStackSize(size);
        }
    }

    public static void setFirstCustomModelColor(ItemStack stack, int rgb) {
        if (stack == null || stack.isEmpty() || !VersionHelper.isOrAbove1_21_4) {
            return;
        }
        Item wrapped = DataComponentCompat.wrap(stack);
        if (wrapped == null) {
            return;
        }
        Map<String, Object> next = new LinkedHashMap<>();
        Object existing = wrapped.getComponentAsJava(DataComponentKeys.CUSTOM_MODEL_DATA);
        List<Object> colors = new ArrayList<>();
        colors.add(rgb);
        if (existing instanceof Map<?, ?> map) {
            copyList(map, next, "floats");
            copyList(map, next, "flags");
            copyList(map, next, "strings");
            if (map.get("colors") instanceof List<?> oldColors && oldColors.size() > 1) {
                colors.addAll(oldColors.subList(1, oldColors.size()));
            }
        }
        next.put("colors", colors);
        wrapped.setJavaComponent(DataComponentKeys.CUSTOM_MODEL_DATA, next);
    }

    private static void copyList(Map<?, ?> source, Map<String, Object> target, String key) {
        if (source.get(key) instanceof List<?> list && !list.isEmpty()) {
            target.put(key, new ArrayList<>(list));
        }
    }

    public static net.kyori.adventure.text.Component effectiveName(ItemStack item) {
        if (item == null || item.isEmpty()) {
            return net.kyori.adventure.text.Component.empty();
        }
        Item wrapped = DataComponentCompat.wrap(item);
        if (wrapped != null) {
            Optional<com.google.gson.JsonElement> json = wrapped.hoverNameJson();
            if (json.isPresent()) {
                return net.kyori.adventure.text.serializer.gson.GsonComponentSerializer.gson().deserializeFromTree(json.get());
            }
        }
        return net.kyori.adventure.text.Component.translatable(item.translationKey());
    }

    public static List<org.bukkit.potion.PotionEffect> allPotionEffects(org.bukkit.inventory.meta.PotionMeta potion) {
        if (potion == null) {
            return List.of();
        }
        List<org.bukkit.potion.PotionEffect> effects = new ArrayList<>();
        org.bukkit.potion.PotionType base = potion.getBasePotionType();
        if (base != null) {
            effects.addAll(base.getPotionEffects());
        }
        if (potion.hasCustomEffects()) {
            effects.addAll(potion.getCustomEffects());
        }
        return effects;
    }

    public static int potionColorRgb(org.bukkit.inventory.meta.PotionMeta potion) {
        if (potion == null) {
            return 0x385DC6;
        }
        org.bukkit.Color custom = potion.getColor();
        if (custom != null) {
            return custom.asRGB();
        }
        List<org.bukkit.potion.PotionEffect> effects = allPotionEffects(potion);
        if (effects.isEmpty()) {
            return 0x385DC6;
        }
        long r = 0, g = 0, b = 0, weight = 0;
        for (org.bukkit.potion.PotionEffect effect : effects) {
            int rgb = effect.getType().getColor().asRGB();
            int w = effect.getAmplifier() + 1;
            r += ((rgb >> 16) & 0xFF) * w;
            g += ((rgb >> 8) & 0xFF) * w;
            b += (rgb & 0xFF) * w;
            weight += w;
        }
        if (weight <= 0) {
            return 0x385DC6;
        }
        return (((int) (r / weight)) << 16) | (((int) (g / weight)) << 8) | ((int) (b / weight));
    }

    public static void copyItemModel(ItemStack source, ItemStack target) {
        if (!VersionHelper.isOrAbove1_21_4 || source == null || target == null || source.isEmpty() || target.isEmpty()) {
            return;
        }
        Item from = DataComponentCompat.wrap(source);
        Item to = DataComponentCompat.wrap(target);
        if (from != null && to != null) {
            from.itemModel().ifPresent(to::itemModel);
        }
    }
}
