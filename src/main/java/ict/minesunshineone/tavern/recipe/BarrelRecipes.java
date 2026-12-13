package ict.minesunshineone.tavern.recipe;

import java.util.*;
import java.util.function.Function;
import net.kaleidoscope.lib.recipe.FluidRecipeIndex;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.recipe.IngredientSelectors;
import net.kaleidoscope.lib.recipe.ItemRecipeCatalog;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public final class BarrelRecipes extends ItemRecipeCatalog<BarrelRecipe, BarrelRecipes.Index> {
    record Index(Map<String, BarrelRecipe> byId, FluidRecipeIndex<BarrelRecipe> byInput) {
        Index(Map<String, BarrelRecipe> recipes) {
            this(Collections.unmodifiableMap(recipes),
                    new FluidRecipeIndex<>(recipes.values(), BarrelRecipe::fluid, recipe -> recipe.ingredients().size()));
        }
    }

    public BarrelRecipes(AddonPlugin plugin) {
        super(plugin, "kaleidoscope_tavern:barrel_recipes", "tavern barrel recipes", new Index(Map.of()));
    }

    @Override
    protected BarrelRecipe read(Key id, ConfigSection section) {
        var ingredients = section.getStringList("ingredients").stream().map(IngredientSelectors::parse).toList();
        var carriers = IngredientSelectors.alternatives(section.getStringList("carriers"));
        if (carriers.isEmpty()) throw new IllegalArgumentException("Barrel carrier selector is required: " + id);
        return new BarrelRecipe(id.asString(), section.getNonNullIdentifier("fluid").asString(), ingredients, carriers,
                section.getNonNullIdentifier("result").asString(), section.getInt("unit_time", 2400));
    }

    @Override
    protected Index compile(Map<Key, BarrelRecipe> source, IngredientSelectors selectors) {
        Map<String, BarrelRecipe> result = new LinkedHashMap<>();
        for (BarrelRecipe recipe : source.values()) result.put(recipe.id(), resolve(recipe, selectors));
        return new Index(result);
    }

    static BarrelRecipe resolve(BarrelRecipe source,Function<String,List<String>> tags) {
        return resolve(source,new IngredientSelectors(tags));
    }
    private static BarrelRecipe resolve(BarrelRecipe source,IngredientSelectors selectors) {
        return new BarrelRecipe(source.id(),source.fluid(),selectors.resolve(source.ingredients()),selectors.resolve(source.carriers()),source.result(),source.unitTime());
    }

    public BarrelRecipe match(String fluid, List<String> ingredients) {
        for (var recipe : index().byInput().candidates(fluid, ingredients.size())) {
            if (recipe.matches(fluid, ingredients)) return recipe;
        }
        return null;
    }

    public BarrelRecipe get(String id) { return index().byId().get(id); }
    public Collection<BarrelRecipe> all() { return index().byId().values(); }
}
