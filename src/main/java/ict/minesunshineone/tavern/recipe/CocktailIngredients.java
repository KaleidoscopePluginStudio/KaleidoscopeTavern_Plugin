package ict.minesunshineone.tavern.recipe;

import java.util.*;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.recipe.IngredientSelectors;
import net.kaleidoscope.lib.recipe.ItemRecipeCatalog;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;

public final class CocktailIngredients extends ItemRecipeCatalog<CocktailIngredients.Definition, Map<String, CocktailIngredients.Ingredient>> {
    public record Ingredient(int color, String container, int minimumQuality) { }
    record Definition(Set<String> selectors, Ingredient ingredient, boolean metadataOnly, boolean colorDefined) {
        Definition {
            selectors = Set.copyOf(selectors);
            if (selectors.isEmpty()) throw new IllegalArgumentException("Empty cocktail ingredient selectors");
        }

        int priority() {
            if (metadataOnly) return 3;
            for (String selector : selectors) {
                if (selector.startsWith("#")) return ingredient.color() >= 0 ? 0 : 1;
            }
            return 2;
        }
    }

    public CocktailIngredients(AddonPlugin plugin) {
        super(plugin, "kaleidoscope_tavern:cocktail_ingredients", "tavern cocktail ingredients", Map.of());
    }

    @Override
    protected Definition read(Key id, ConfigSection data) {
        int color = data.getInt("color", -1), minimum = data.getInt("minimum_quality", 0);
        if (color < -1 || color > 0xffffff || minimum < 0 || minimum > 6) throw new IllegalArgumentException("Invalid cocktail color or minimum quality");
        String container = data.getString("container", "");
        if (!container.isEmpty()) IngredientSelectors.identifier(container);
        Set<String> selectors = IngredientSelectors.alternatives(data.getStringList("ingredients", List.of(id.asString())));
        return new Definition(selectors, new Ingredient(color, container, minimum),
                data.getBoolean("metadata_only", false), data.containsKey("color"));
    }

    @Override
    protected Map<String, Ingredient> compile(Map<Key, Definition> source, IngredientSelectors selectors) {
        // Preserve lexical ID ordering within each precedence tier without re-scanning tags in a comparator.
        record Rule(String id, Definition definition, int priority) { }
        List<Rule> rules = new ArrayList<>(source.size());
        source.forEach((id, definition) -> rules.add(new Rule(id.asString(), definition, definition.priority())));
        rules.sort(Comparator.comparingInt(Rule::priority).thenComparing(Rule::id));
        Map<String, Ingredient> result = new HashMap<>();
        for (Rule rule : rules) {
            Definition definition = rule.definition();
            Ingredient value = definition.ingredient();
            for (String id : selectors.resolve(definition.selectors())) {
                if (definition.metadataOnly()) {
                    Ingredient previous = result.get(id);
                    if (previous != null) {
                        int color = definition.colorDefined() ? value.color() : previous.color();
                        result.put(id, new Ingredient(color, value.container(), value.minimumQuality()));
                    }
                } else if (rule.priority() == 2) {
                    result.put(id, value);
                } else {
                    result.putIfAbsent(id, value);
                }
            }
        }
        return Map.copyOf(result);
    }

    public Ingredient get(String item) { return index().get(item); }
    public Set<String> items() { return index().keySet(); }
}
