package ict.minesunshineone.grilling.recipe;

import ict.minesunshineone.grilling.item.SkewerBookData;
import java.util.List;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.recipe.CustomShapelessRecipe;
import net.momirealms.craftengine.core.item.recipe.CustomShapelessTransformRecipe;
import net.momirealms.craftengine.core.item.recipe.Recipe;
import net.momirealms.craftengine.core.item.recipe.RecipeManager;
import net.momirealms.craftengine.core.item.recipe.input.RecipeInput;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/** CE 26.11 indexes shapeless transforms but its browser only dispatches ordinary shapeless pages. */
public final class TransformRecipeBrowser implements Listener, AutoCloseable {
    private static final List<Key> RECIPES = List.of(
            Key.of("kaleidoscope_grilling:clear_seasoning_empty"),
            Key.of("kaleidoscope_grilling:clear_seasoning_pending"),
            Key.of("kaleidoscope_grilling:clear_seasoning_special"),
            Key.of(SkewerBookData.RECIPE)
    );
    private final RecipeManager manager;

    public TransformRecipeBrowser(RecipeManager manager) {
        this.manager = manager;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void reload(CraftEngineReloadEvent event) {
        update(true);
    }

    @Override
    public void close() {
        update(false);
    }

    private void update(boolean install) {
        for (Key id : RECIPES) {
            if (!(manager.recipeById(id).orElse(null) instanceof CustomShapelessTransformRecipe source)) {
                continue;
            }
            // Keep CE's list identity (its recursive navigation guard), by-id, matching and native recipes intact.
            View view = install ? new View(source) : null;
            replace(manager.recipeByResult(source.result().item().id()), source, view);
            for (var ingredient : source.ingredientsInUse()) {
                for (var item : ingredient.items()) {
                    replace(manager.recipeByIngredient(item.key()), source, view);
                }
            }
        }
    }

    private static void replace(List<Recipe> index, CustomShapelessTransformRecipe source, View view) {
        for (int i = 0; i < index.size(); i++) {
            Recipe entry = index.get(i);
            if (view != null && entry == source) {
                index.set(i, view);
            } else if (view == null && entry instanceof View installed && installed.source == source) {
                index.set(i, source);
            }
        }
    }

    private static final class View extends CustomShapelessRecipe {
        private final CustomShapelessTransformRecipe source;

        View(CustomShapelessTransformRecipe source) {
            super(source.id(), source.showNotification(), source.result(), source.visualResult(), source.group(),
                    source.category(), source.ingredientsInUse(), source.functions(), source.hasCondition() ? source::canUse : null,
                    source.alwaysRebuildOutput(), source.ingredientCountSupport());
            this.source = source;
        }

        @Override public boolean requiresInput() { return source.requiresInput(); }
        @Override public Item assemble(RecipeInput input, ItemBuildContext context) { return source.assemble(input, context); }
        @Override public Item assembleVisual(RecipeInput input, ItemBuildContext context) { return source.assembleVisual(input, context); }
    }
}
