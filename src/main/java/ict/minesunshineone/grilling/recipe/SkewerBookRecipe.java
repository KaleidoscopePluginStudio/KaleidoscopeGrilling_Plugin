package ict.minesunshineone.grilling.recipe;

import net.kaleidoscope.lib.recipe.IngredientSelectors;
import ict.minesunshineone.grilling.api.SkewerCompatApi;
import ict.minesunshineone.grilling.item.SkewerBookData;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.setting.ItemSettings;
import net.momirealms.craftengine.core.item.recipe.predicate.DataComponentPredicate;
import net.momirealms.craftengine.core.item.recipe.predicate.DataComponentPredicates;
import net.momirealms.craftengine.core.item.recipe.remainder.CraftRemainder;
import net.momirealms.craftengine.core.item.recipe.remainder.CraftRemainders;
import net.momirealms.craftengine.core.item.recipe.transform.ItemTransformDataProcessors;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;

/** CE owns crafting, shift-click and cancellation; the source skewer is an unchanged craft remainder. */
public final class SkewerBookRecipe {
    private static final Map<ItemSettings, RecordedRemainder> WRAPPED = Collections.synchronizedMap(new IdentityHashMap<>());

    private SkewerBookRecipe() { }

    public static void register(KaleidoscopeGrillingPlugin plugin) {
        DataComponentPredicates.register(Key.of("kaleidoscope_grilling:recordable_skewer"), section -> predicate(plugin, false));
        DataComponentPredicates.register(Key.of("kaleidoscope_grilling:blank_recipe"), section -> predicate(plugin, true));
        ItemTransformDataProcessors.register(Key.of("kaleidoscope_grilling:record_skewer"), section -> (source, base, output) -> {
            if (!plugin.isEnabled()) {
                output.count(0);
                return;
            }
            try {
                SkewerBookData.record(ItemStackUtils.getBukkitStack(output), ItemStackUtils.getBukkitStack(source), plugin);
            } catch (IllegalArgumentException invalid) {
                output.count(0);
            }
        });
        CraftRemainders.register(Key.of("kaleidoscope_grilling:recorded_skewer"), section -> (recipe, item) ->
                recipe.asString().equals(SkewerBookData.RECIPE) ? item.copyWithCount(1) : null);
    }

    public static void taggedRemainders() {
        var manager = CraftEngine.instance().itemManager();
        var current = Collections.newSetFromMap(new IdentityHashMap<ItemSettings, Boolean>());
        for (Key id : IngredientSelectors.members(SkewerCompatApi.RAW_SKEWERS).ids()) {
            var definition = manager.getItemDefinitionOrNull(id);
            if (definition != null) current.add(definition.settings());
        }
        synchronized (WRAPPED) {
            // CE can replace definitions on every reload. Release superseded settings now, not at shutdown.
            WRAPPED.entrySet().removeIf(entry -> {
                if (current.contains(entry.getKey())) return false;
                restore(entry.getKey(), entry.getValue());
                return true;
            });
            for (ItemSettings settings : current) {
                CraftRemainder previous = settings.craftRemainder();
                if (!(previous instanceof RecordedRemainder)) {
                    RecordedRemainder wrapped = new RecordedRemainder(previous);
                    settings.craftRemainder(wrapped);
                    WRAPPED.put(settings, wrapped);
                }
            }
        }
    }

    private static void restore(ItemSettings settings, RecordedRemainder wrapped) {
        if (settings.craftRemainder() == wrapped) settings.craftRemainder(wrapped.fallback());
    }

    public static void restoreRemainders() {
        synchronized (WRAPPED) {
            WRAPPED.forEach(SkewerBookRecipe::restore);
            WRAPPED.clear();
        }
    }

    public static Object nativeRemainder(KaleidoscopeGrillingPlugin plugin, Object nativeStack) {
        if (!plugin.isEnabled()
                || plugin.getServer().getPluginManager().getPlugin(plugin.getName()) != plugin
                || CraftEngine.instance().isReloading()) {
            return null;
        }
        Item item = CraftEngine.instance().itemManager().wrap(nativeStack);
        if (item.isEmpty() || item.getDefinitionOrNull() != null || !item.hasPluginTag(SkewerCompatApi.RAW_SKEWERS)) {
            return null;
        }
        try {
            return SkewerBookData.recordable(ItemStackUtils.getBukkitStack(item), plugin)
                    ? item.copyWithCount(1).minecraftItem()
                    : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private record RecordedRemainder(CraftRemainder fallback) implements CraftRemainder {
        @Override
        public Item remainder(Key recipe, Item item) {
            if (recipe.asString().equals(SkewerBookData.RECIPE)) {
                return item.copyWithCount(1);
            }
            return this.fallback == null ? null : this.fallback.remainder(recipe, item);
        }
    }

    private static DataComponentPredicate predicate(KaleidoscopeGrillingPlugin plugin, boolean blank) {
        return new DataComponentPredicate() {
            @Override
            public void apply(Item item) { }

            @Override
            public boolean test(Item item) {
                if (!plugin.isEnabled()) {
                    return false;
                }
                try {
                    var stack = ItemStackUtils.getBukkitStack(item);
                    return blank ? SkewerBookData.blank(stack) : SkewerBookData.recordable(stack, plugin);
                } catch (IllegalArgumentException invalid) {
                    return false;
                }
            }
        };
    }
}
