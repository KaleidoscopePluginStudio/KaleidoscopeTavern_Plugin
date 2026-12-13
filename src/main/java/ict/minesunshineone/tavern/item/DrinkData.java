package ict.minesunshineone.tavern.item;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.List;
import java.util.ArrayList;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import ict.minesunshineone.tavern.block.behavior.DrinkBehavior;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.util.Key;

public final class DrinkData {
    static final NamespacedKey QUALITY = new NamespacedKey("kaleidoscope_tavern", "brew_level");
    static final NamespacedKey BREWER = new NamespacedKey("kaleidoscope_tavern", "brewer_name");
    static final NamespacedKey YEAR = new NamespacedKey("kaleidoscope_tavern", "brew_year");
    static final NamespacedKey COLLECTION_NAME = new NamespacedKey("kaleidoscope_tavern", "collection_name");
    private DrinkData() { }
    private static DrinkBehavior behavior(String id){
        var block=CraftEngineBlocks.byId(Key.of(id));
        return block==null?null:block.defaultState().behavior().getFirst(DrinkBehavior.class);
    }
    public static boolean isDrink(String id){return behavior(id)!=null;}
    public static boolean bottled(AddonPlugin plugin,String id) {
        var behavior=behavior(id);
        return behavior!=null?behavior.bottled:plugin.getConfig().getStringList("bottled-drinks").contains(id);
    }

    public static int quality(ItemStack item) {
        return Math.clamp(item.getPersistentDataContainer().getOrDefault(QUALITY, PersistentDataType.INTEGER, 0), 0, 6);
    }

    public static void quality(ItemStack item, int level) {
        // Ageing legacy outputs changes only quality, never the provenance of an existing item.
        bottle(item, level, null);
    }

    public static void bottle(ItemStack item, int level, BrewOrigin origin) {
        int value = Math.clamp(level, 0, 6);
        item.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            int previous = data.getOrDefault(QUALITY, PersistentDataType.INTEGER, 0);
            meta.lore(qualityLore(meta.lore(), previous, value));
            data.set(QUALITY, PersistentDataType.INTEGER, value);
            if (origin != null) {
                if (origin.brewer().isEmpty()) data.remove(BREWER);
                else data.set(BREWER, PersistentDataType.STRING, origin.brewer());
                if (origin.year() == 0) data.remove(YEAR);
                else data.set(YEAR, PersistentDataType.INTEGER, origin.year());
            }
        });
    }

    public static void origin(ItemStack item, BrewOrigin origin) {
        if (origin == null || origin.equals(BrewOrigin.UNKNOWN)) {
            return;
        }
        item.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            if (!origin.brewer().isEmpty()) {
                data.set(BREWER, PersistentDataType.STRING, origin.brewer());
            }
            if (origin.year() > 0) {
                data.set(YEAR, PersistentDataType.INTEGER, origin.year());
            }
        });
    }

    // Retain the old translatable fallback on the real item. The full label is a packet-only projection.
    static List<Component> qualityLore(List<Component> existing,int previous,int value) {
        var lore = existing == null ? new ArrayList<Component>() : new ArrayList<>(existing);
        var markers = new ArrayList<>(qualityMarkers(previous));
        if (value != previous) markers.addAll(qualityMarkers(value));
        int first = 0;
        while (first < lore.size() && !markers.contains(lore.get(first))) first++;
        lore.removeIf(markers::contains);
        if (value > 0 && lore.size() < 256) lore.add(first, qualityLine(value));
        return List.copyOf(lore);
    }

    static List<Component> qualityMarkers(int level) {
        if (level < 1 || level > 6) return List.of();
        Component numeric = Component.text("发酵品质：" + level + "/6");
        return List.of(qualityLine(level), numeric, numeric.decoration(TextDecoration.ITALIC, false));
    }
    static Component qualityLine(int value){
        return Component.translatable("tooltip.kaleidoscope_tavern.bottle_block.brew_level",
                Component.translatable("message.kaleidoscope_tavern.barrel.brew_level."+value))
                .color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC,false);
    }
}
