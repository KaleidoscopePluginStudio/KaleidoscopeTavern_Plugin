package ict.minesunshineone.tavern.recipe;

import java.util.*;
import java.util.function.Function;
import net.kaleidoscope.lib.recipe.FluidRecipeIndex;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.recipe.IngredientSelectors;
import net.kaleidoscope.lib.recipe.ItemRecipeCatalog;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public final class BarrelRecipes extends ItemRecipeCatalog<BarrelRecipe, BarrelRecipes.Index> implements net.kaleidoscope.lib.recipe.GameplayCatalog.Recipes {
    record Index(Map<String, BarrelRecipe> byId, List<BarrelRecipe> active,
                 FluidRecipeIndex<BarrelRecipe> byInput, FluidRecipeIndex<BarrelRecipe> unavailable) {
        Index(Map<String, BarrelRecipe> recipes, List<BarrelRecipe> active, List<BarrelRecipe> unavailable) {
            this(Map.copyOf(recipes), List.copyOf(active),
                    new FluidRecipeIndex<>(active, BarrelRecipe::fluid, recipe -> recipe.ingredients().size()),
                    new FluidRecipeIndex<>(unavailable, BarrelRecipe::fluid, recipe -> recipe.ingredients().size()));
        }
    }

    public BarrelRecipes(AddonPlugin plugin) {
        super(plugin, "kaleidoscope_tavern:barrel_recipes", "tavern barrel recipes", new Index(Map.of(), List.of(), List.of()));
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
        List<BarrelRecipe> active = new ArrayList<>();
        List<BarrelRecipe> unavailable = new ArrayList<>();
        for (BarrelRecipe recipe : source.values()) {
            // Keep the old ID for already ageing barrels, but never start a new batch with absent inputs.
            var resolved = resolve(recipe, selectors);
            result.put(recipe.id(), resolved);
            if (selectors.available(recipe.result()) && !resolved.carriers().isEmpty()
                    && resolved.ingredients().stream().noneMatch(Set::isEmpty)) active.add(resolved);
            else unavailable.add(resolved);
        }
        return new Index(result, active, unavailable);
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

    /** Missing outputs or carriers are not a failed brew. Leave the sealed inputs intact. */
    public boolean unavailable(String fluid, List<String> ingredients) {
        for (var recipe : index().unavailable().candidates(fluid, ingredients.size())) {
            if (recipe.matches(fluid, ingredients)) return true;
        }
        return false;
    }

    public BarrelRecipe get(String id) { return index().byId().get(id); }
    public Collection<BarrelRecipe> all() { return index().active(); }
}
