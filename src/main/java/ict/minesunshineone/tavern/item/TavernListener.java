package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.item.Items;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;
import org.bukkit.inventory.ItemStack;

public final class TavernListener {
    private final KaleidoscopeTavernPlugin plugin;

    public TavernListener(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }

    public void consume(LivingEntity player, ItemStack item) {
        String id = Items.id(item);
        if(player instanceof Player actor&&(plugin.isTrackedConsumableNamespace(id)||DrinkData.isDrink(id))){
            boolean creative=actor.getGameMode()==GameMode.CREATIVE;
            // Creative never triggers vanilla USE_REMAINDER / using_converts_to; on 1.21.1, custom CE containers
            // cannot live in vanilla food.using_converts_to so survival also receives them here.
            if(creative||(!VersionHelper.isOrAbove1_21_2&&!TavernDataComponents.hasLegacyFoodConversion(item))){
                ItemStack remainder=TavernDataComponents.useRemainderItem(item);
                if(TavernDataComponents.isDrinkConsumable(item)&&remainder!=null)plugin.foodReturns().defer(actor,remainder);
            }
        }
        if (!plugin.effectProfiles().contains(id) && !CocktailData.signature(item)) return;
        if (!plugin.effectProfiles().foodEffectsEnabled(id)) return;
        boolean bottled = DrinkData.bottled(plugin,id);
        int quality = bottled ? DrinkData.quality(item) : 1;
        if (bottled && quality < 1) return;
        if (CocktailData.signature(item)) plugin.effectProfiles().applyEffects(player, CocktailData.effects(plugin, item), plugin.effects());
        else plugin.effectProfiles().apply(player, id, quality, plugin.effects());
    }
}
