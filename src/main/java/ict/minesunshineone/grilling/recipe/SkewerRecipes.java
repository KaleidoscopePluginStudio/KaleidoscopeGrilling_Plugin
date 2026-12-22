package ict.minesunshineone.grilling.recipe;

import ict.minesunshineone.grilling.GrillingKeys;
import net.kaleidoscope.lib.recipe.CraftingPolicy;

import net.kaleidoscope.lib.recipe.IngredientSelectors;
import net.kaleidoscope.lib.plugin.RetainingSectionParser;

import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.api.SkewerCompatApi;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.recipe.StationRecipe;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.ItemBuildContext;
import net.momirealms.craftengine.core.item.recipe.RecipeType;
import net.momirealms.craftengine.core.item.recipe.input.SingleItemInput;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.event.*;
import org.bukkit.inventory.RecipeChoice;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.core.item.Item;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.SmokingRecipe;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

public final class SkewerRecipes extends RetainingSectionParser implements Listener, net.kaleidoscope.lib.recipe.GameplayCatalog.Recipes {
    private final KaleidoscopeGrillingPlugin plugin;
    private final LoadingStage stage = new LoadingStage("grilling ordered skewers");
    private final List<SkewerRecipe> pending = new ArrayList<>();
    private record View(List<SkewerRecipe> authored, SkewerIndex index, Map<String, List<List<Key>>> display,
                        Map<Material, List<SmokingRecipe>> smoking, ConcurrentMap<String, List<ItemStack>> templates,
                        Set<String> reportedCycles) { }
    private volatile View view = new View(List.of(), new SkewerIndex(List.of()), Map.of(), Map.of(), new ConcurrentHashMap<>(), ConcurrentHashMap.newKeySet());
    private final ThreadLocal<Set<String>> building = ThreadLocal.withInitial(HashSet::new);

    public SkewerRecipes(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; Bukkit.getPluginManager().registerEvents(this, plugin); }
    @Override public Key type() { return Key.of("kaleidoscope_grilling:skewers"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM, LoadingStages.RECIPE); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {
        IngredientSelectors.identifier(id.asString());
        List<Set<String>> groups = data.getStringList("ingredients").stream().map(IngredientSelectors::parse).toList();
        String cooked = data.getString("cooked_result", ""), threaded = data.getString("threading_result", "");
        if (!cooked.isEmpty()) IngredientSelectors.identifier(cooked); if (!threaded.isEmpty()) IngredientSelectors.identifier(threaded);
        pending.add(new SkewerRecipe(id.asString(), cooked, threaded, groups));
    }
    @Override public void postProcess() {
        if (loadFailed()) { plugin.getLogger().warning("CE skewer reload failed; retaining previous threading recipes."); return; }
        view = compile(List.copyOf(pending), smokingIndex());
        SkewerBookRecipe.taggedRemainders();
    }
    private static View compile(List<SkewerRecipe> authored, Map<Material, List<SmokingRecipe>> smoking) {
        var tags = IngredientSelectors.ce();
        var index = new SkewerIndex(authored.stream()
                .filter(recipe -> tags.available(recipe.raw()) && tags.available(recipe.result())
                        && (recipe.cooked().isEmpty() || tags.available(recipe.cooked())))
                .map(recipe -> new SkewerRecipe(recipe.raw(), recipe.cooked(),
                recipe.threadingResult(), tags.resolve(recipe.ingredients()))).toList());
        Map<String, List<List<Key>>> display = new HashMap<>();
        for (SkewerRecipe recipe : index.recipes()) display.put(recipe.raw(), recipe.ingredients().stream()
                .map(group -> group.stream().sorted().map(Key::of).toList()).toList());
        return new View(authored, index, Map.copyOf(display), smoking, new ConcurrentHashMap<>(), ConcurrentHashMap.newKeySet());
    }
    private static Map<Material, List<SmokingRecipe>> smokingIndex() {
        List<SmokingRecipe> nativeSmoking = new ArrayList<>();
        Bukkit.recipeIterator().forEachRemaining(recipe -> { if (recipe instanceof SmokingRecipe smoker) nativeSmoking.add(smoker); });
        Map<Material, List<SmokingRecipe>> smoking = new EnumMap<>(Material.class);
        for (SmokingRecipe recipe : nativeSmoking) {
            var choice = recipe.getInputChoice(); Set<Material> types = new HashSet<>();
            if (choice instanceof RecipeChoice.MaterialChoice material) types.addAll(material.getChoices());
            else if (choice instanceof RecipeChoice.ExactChoice exact) for (ItemStack item : exact.getChoices()) types.add(item.getType());
            else types.addAll(List.of(Material.values()));
            for (Material type : types) smoking.computeIfAbsent(type, unused -> new ArrayList<>()).add(recipe);
        }
        smoking.replaceAll((type, recipes) -> List.copyOf(recipes));
        return Map.copyOf(smoking);
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void itemsReloaded(CraftEngineReloadEvent event) {
        View current = view;
        view = new View(current.authored, current.index, current.display, current.smoking, new ConcurrentHashMap<>(), ConcurrentHashMap.newKeySet());
    }
    @EventHandler(priority = EventPriority.MONITOR)
    public void nativeRecipesReloaded(ServerResourcesReloadedEvent event) {
        if (CraftEngine.instance().isReloading()) return;
        View current = view;
        try {
            view = compile(current.authored, smokingIndex());
        } catch (RuntimeException error) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "Could not refresh skewer tags; retaining previous recipes", error);
        }
    }
    public StationRecipe grillRecipe(String input) {
        return plugin.recipes().matchSingle("grill", input);
    }
    /** Only an absent station recipe may fall back to the skewer/tag result. */
    public boolean grillAllowed(String input) {
        if (!CraftingPolicy.restricted()) return true;
        if (!CraftingPolicy.allowedResult(null)) return false;
        StationRecipe recipe = grillRecipe(input);
        if (recipe != null) return CraftingPolicy.allowed(recipe.id(), recipe.result());
        if (plugin.recipes().blocked("grill", List.of(input))) return false;
        String inferred = cookedResult(input);
        return CraftingPolicy.allowedResult(inferred.isEmpty()
                ? GrillingKeys.MYSTERIOUS_SKEWER : inferred);
    }

    public SkewerRecipe match(List<ItemStack> ingredients) {
        List<String> ids = new ArrayList<>(ingredients.size());
        for (ItemStack item : ingredients) ids.add(Items.id(item));
        return view.index.match(ids);
    }
    public boolean accepts(ItemStack item) {
        String id = Items.id(item);
        return view.index.accepts(id);
    }
    public boolean canSkewer(ItemStack stack) {
        return canSkewer(stack, null);
    }
    public boolean canSkewer(ItemStack stack, org.bukkit.entity.LivingEntity eater) {
        if (stack == null || stack.isEmpty()) return false;
        if (SkewerCompatApi.forbiddenIngredient(stack)) return false;
        String id = Items.id(stack);
        if (view.index.accepts(id)) return true;
        var decision = SkewerCompatApi.ingredientDecision(stack, eater);
        return decision == SkewerCompatApi.Decision.ALLOW || decision == SkewerCompatApi.Decision.PASS
                && plugin.getConfig().getStringList("skewer-ingredients").contains(id);
    }
    public boolean raw(String id) { return view.index.raw(id); }
    public boolean raw(ItemStack stack) {
        return raw(stack, Items.id(stack));
    }
    public boolean raw(ItemStack stack, String id) {
        return !stack.isEmpty() && (raw(id) || ItemStackUtils.wrap(stack).hasPluginTag(SkewerCompatApi.RAW_SKEWERS));
    }
    public boolean skewer(String id) { return view.index.skewer(id); }
    public boolean skewer(ItemStack stack) {
        return skewer(stack, Items.key(stack));
    }
    public boolean skewer(ItemStack stack, Key id) {
        if (stack.isEmpty()) return false;
        if (skewer(id.asString())) return true;
        Item item = ItemStackUtils.wrap(stack);
        return item.hasPluginTag(SkewerCompatApi.RAW_SKEWERS) || item.hasPluginTag(SkewerCompatApi.GRILLED_SKEWERS);
    }
    public String cookedResult(String id){
        var recipe=view.index.display(id);if(recipe!=null&&recipe.raw().equals(id)&&!recipe.cooked().isEmpty())return recipe.cooked();
        Key key=Key.of(id);if(!key.value().startsWith("raw_"))return "";
        Key inferred = key.withSameNamespace("grilled_" + key.value().substring(4));
        Item item = Item.byId(inferred);
        return item == null || item.isEmpty() ? "" : inferred.asString();
    }
    public List<Set<String>> ingredients(String id) { return view.index.ingredients(id); }
    public Collection<SkewerRecipe> recipes(){return view.index.recipes();}
    public List<ItemStack> display(String id) {
        View current = view; SkewerRecipe recipe = current.index.display(id);
        if (recipe == null) return List.of();
        List<ItemStack> cached = current.templates.get(recipe.raw());
        if (cached != null) return cached.stream().map(ItemStack::clone).toList();
        if (CraftEngine.instance().isReloading()) return List.of();
        Set<String> active = building.get();
        if (!active.add(recipe.raw())) {
            if (current.reportedCycles.add(recipe.raw())) plugin.getLogger().warning("Recursive default skewer display: " + recipe.raw());
            return List.of();
        }
        try {
            List<ItemStack> templates = new ArrayList<>();
            for (List<Key> choices : current.display.get(recipe.raw())) {
                ItemStack selected = null;
                for (Key key : choices) {
                    Item item = Item.byId(key);
                    if (item != null && !item.isEmpty()) { selected = ((ItemStack) item.count(1).platformItem()).clone(); break; }
                }
                if (selected == null) { current.templates.putIfAbsent(recipe.raw(), List.of()); return List.of(); }
                templates.add(selected);
            }
            cached = List.copyOf(templates);
            List<ItemStack> previous = current.templates.putIfAbsent(recipe.raw(), cached); if (previous != null) cached = previous;
            return cached.stream().map(ItemStack::clone).toList();
        } finally { active.remove(recipe.raw()); if (active.isEmpty()) building.remove(); }
    }
    public ItemStack smoke(ItemStack ingredient) {
        var input = new SingleItemInput(ItemStackUtils.getUniqueIdItem(ingredient.asOne()));
        var recipe = CraftEngine.instance().recipeManager().recipeByInput(RecipeType.SMOKING, input);
        if (recipe != null) {
            ItemStack result = (ItemStack) recipe.assemble(input, ItemBuildContext.empty()).platformItem();
            if (!CraftingPolicy.allowed(recipe.id().asString(), Items.id(result))) return ingredient.asOne();
            if (SkewerDataFood.edible(result)) return result.asOne();
        }
        for (SmokingRecipe nativeRecipe : view.smoking.getOrDefault(ingredient.getType(), List.of())) if (nativeRecipe.getInputChoice().test(ingredient)) {
            ItemStack result = nativeRecipe.getResult();
            if (!CraftingPolicy.allowed(nativeRecipe.getKey().toString(), Items.id(result))) return ingredient.asOne();
            if (SkewerDataFood.edible(result)) return result.asOne();
        }
        return ingredient.asOne();
    }
}
