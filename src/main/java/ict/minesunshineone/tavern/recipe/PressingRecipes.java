package ict.minesunshineone.tavern.recipe;

import java.util.*;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.recipe.IngredientSelectors;
import net.kaleidoscope.lib.recipe.ItemRecipeCatalog;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public final class PressingRecipes extends ItemRecipeCatalog<PressingRecipes.Recipe, PressingRecipes.Index> {
    public record Recipe(Set<String> ingredients, String fluid, int amount) {
        public Recipe {
            ingredients = Set.copyOf(ingredients);
            if (ingredients.isEmpty() || amount < 1 || amount > 1000) throw new IllegalArgumentException("Invalid pressing tub recipe");
        }
    }

    record Index(List<Recipe> all, Map<String, Recipe> byInput) { }

    public PressingRecipes(AddonPlugin plugin) {
        super(plugin, "kaleidoscope_tavern:pressing_recipes", "tavern pressing tub recipes", new Index(List.of(), Map.of()));
    }

    @Override
    protected Recipe read(Key id, ConfigSection data) {
        return new Recipe(IngredientSelectors.alternatives(data.getStringList("ingredients")),
                data.getNonNullIdentifier("fluid").asString(), data.getInt("amount", 125));
    }

    @Override
    protected Index compile(Map<Key, Recipe> source, IngredientSelectors selectors) {
        List<Recipe> all = new ArrayList<>();
        Map<String, Recipe> byInput = new HashMap<>();
        for (Recipe recipe : source.values()) {
            var choices = selectors.resolve(recipe.ingredients());
            if (choices.isEmpty()) continue;
            Recipe resolved = new Recipe(choices, recipe.fluid(), recipe.amount());
            all.add(resolved);
            // Overlapping tags use the first recipe in CE source order, as before.
            for (String item : choices) byInput.putIfAbsent(item, resolved);
        }
        return new Index(List.copyOf(all), Map.copyOf(byInput));
    }

    public Recipe match(String ingredient) { return ingredient == null ? null : index().byInput().get(ingredient); }
    public List<Recipe> all() { return index().all(); }
}
