package ict.minesunshineone.grilling.plugin;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.block.behavior.AdvancedRackBehavior;
import ict.minesunshineone.grilling.block.behavior.GrillBehavior;
import ict.minesunshineone.grilling.block.behavior.GrillingCropBehavior;
import ict.minesunshineone.grilling.block.behavior.GrillingShapes;
import ict.minesunshineone.grilling.block.behavior.NativeOilBlockBehavior;
import ict.minesunshineone.grilling.block.behavior.OilApplianceBehavior;
import ict.minesunshineone.grilling.block.behavior.OilPotBehavior;
import ict.minesunshineone.grilling.block.behavior.PepperLeavesBehavior;
import ict.minesunshineone.grilling.block.behavior.PepperLogBehavior;
import ict.minesunshineone.grilling.block.behavior.PepperSaplingBehavior;
import ict.minesunshineone.grilling.block.behavior.SeasoningBottleBehavior;
import ict.minesunshineone.grilling.block.behavior.SkewerBookBehavior;
import ict.minesunshineone.grilling.block.behavior.SkewerPlateBehavior;
import ict.minesunshineone.grilling.block.entity.BookSupportPhysics;
import ict.minesunshineone.grilling.block.entity.render.GrillAmbience;
import ict.minesunshineone.grilling.block.entity.render.NativeOilParticles;
import ict.minesunshineone.grilling.compat.CookeryIntegration;
import ict.minesunshineone.grilling.compat.CookeryVinegar;
import ict.minesunshineone.grilling.crop.GrassSeedDrops;
import ict.minesunshineone.grilling.crop.GrassSeedLoot;
import ict.minesunshineone.grilling.crop.NativeTreeCapture;
import ict.minesunshineone.grilling.crop.PlantNeighborhoods;
import ict.minesunshineone.grilling.effect.GrillingEffects;
import ict.minesunshineone.grilling.fluid.NativeOilWorld;
import ict.minesunshineone.grilling.item.AdvancedRackItemBehavior;
import ict.minesunshineone.grilling.item.AdvancedRackListener;
import ict.minesunshineone.grilling.item.AdvancedRackShortcuts;
import ict.minesunshineone.grilling.item.GrillActions;
import ict.minesunshineone.grilling.item.GrillingAdvancements;
import ict.minesunshineone.grilling.item.GrillingBlockHud;
import ict.minesunshineone.grilling.item.GrillingFoodTooltips;
import ict.minesunshineone.grilling.item.GrillingListener;
import ict.minesunshineone.grilling.item.HotFoodConsumption;
import ict.minesunshineone.grilling.item.HotFoodMaintenance;
import ict.minesunshineone.grilling.item.KnifeSources;
import ict.minesunshineone.grilling.item.NativeOilBucketBehavior;
import ict.minesunshineone.grilling.item.OilApplianceItemBehavior;
import ict.minesunshineone.grilling.item.OilApplianceListener;
import ict.minesunshineone.grilling.item.OilDispenser;
import ict.minesunshineone.grilling.item.OilPotListener;
import ict.minesunshineone.grilling.item.OilResidueBehavior;
import ict.minesunshineone.grilling.item.SeasoningItemBehavior;
import ict.minesunshineone.grilling.item.SeasoningListener;
import ict.minesunshineone.grilling.item.SeasoningUse;
import ict.minesunshineone.grilling.item.SkewerBookTooltips;
import ict.minesunshineone.grilling.item.SkewerBookUse;
import ict.minesunshineone.grilling.item.SkewerEating;
import ict.minesunshineone.grilling.item.SkewerPlateEating;
import ict.minesunshineone.grilling.item.SkewerPlateItemBehavior;
import ict.minesunshineone.grilling.item.SkewerPlateListener;
import ict.minesunshineone.grilling.item.SweetPotatoPowder;
import ict.minesunshineone.grilling.item.WeddingCandy;
import ict.minesunshineone.grilling.recipe.AdvancedRackItems;
import ict.minesunshineone.grilling.recipe.ColdHouttuyniaRecipe;
import ict.minesunshineone.grilling.recipe.GrillingRecipeHub;
import ict.minesunshineone.grilling.recipe.OilProfiles;
import ict.minesunshineone.grilling.recipe.SeasoningIngredients;
import ict.minesunshineone.grilling.recipe.SkewerBookRecipe;
import ict.minesunshineone.grilling.recipe.SkewerRecipes;
import ict.minesunshineone.grilling.recipe.SkewerVisuals;
import ict.minesunshineone.grilling.recipe.TransformRecipeBrowser;
import ict.minesunshineone.grilling.recipe.VatFluids;
import ict.minesunshineone.grilling.worldgen.FortressWartReplacement;
import ict.minesunshineone.grilling.worldgen.PepperWorldgen;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.function.Function;
import net.kaleidoscope.lib.consumption.ConsumptionService;
import net.kaleidoscope.lib.hud.BlockHudService;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kaleidoscope.lib.util.DeferredItemReturns;
import net.momirealms.craftengine.bukkit.item.behavior.FurnitureItemBehavior;
import net.momirealms.craftengine.core.block.behavior.BlockBehaviors;
import net.momirealms.craftengine.core.entity.furniture.behavior.FurnitureBehaviors;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.behavior.ItemBehaviors;
import net.momirealms.craftengine.core.loot.function.LootFunctions;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;

/** Domain-grouped registration of CraftEngine behaviors, parsers, listeners, and runtime services. */
final class GrillingBehaviorRegistrar {
    private GrillingBehaviorRegistrar() { }

    static void registerAll(KaleidoscopeGrillingPlugin plugin) {
        registerWorldgenAndOils(plugin);
        registerAppliancesAndBlocks(plugin);
        registerRecipesAndFood(plugin);
        registerIntegrations(plugin);
    }

    private static void registerWorldgenAndOils(KaleidoscopeGrillingPlugin plugin) {
        PluginManager pm = plugin.getServer().getPluginManager();
        NativeOilWorld worldOils = plugin.worldOils();
        worldOils.installEntityPhysics(plugin.getClass().getClassLoader());
        pm.registerEvents(worldOils, plugin);

        var grassSeeds = plugin.features().bind("grass-seed-drops");
        GrassSeedDrops grassSeedDrops = plugin.manageResource(new GrassSeedDrops(grassSeeds));
        plugin.setGrassSeedDrops(grassSeedDrops);
        pm.registerEvents(grassSeedDrops, plugin);
        pm.registerEvents(new CookeryVinegar(plugin), plugin);

        SweetPotatoPowder powder = new SweetPotatoPowder(plugin);
        plugin.setSweetPotatoPowder(powder);
        pm.registerEvents(powder, plugin);

        KnifeSources knifeSources = plugin.manageResource(new KnifeSources(plugin));
        plugin.setKnifeSources(knifeSources);
        plugin.registerParser(knifeSources);

        FortressWartReplacement fortressWart = plugin.manageResource(new FortressWartReplacement(plugin));
        plugin.setFortressWart(fortressWart);
        plugin.registerParser(fortressWart);

        plugin.setOilParticles(plugin.manageResource(new NativeOilParticles(plugin)));
        pm.registerEvents(new OilDispenser(plugin), plugin);

        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "world_oil"), (block, section) -> {
            Key bucket = section.getNonNullIdentifier("bucket");
            return new NativeOilBlockBehavior(block, () -> Item.byId(bucket), plugin);
        });
        ItemBehaviors.register(Key.of(GrillingKeys.PREFIX + "world_oil_bucket"), (pack, path, id, section) ->
                new NativeOilBucketBehavior(section.getNonNullIdentifier("block"), plugin::worldOilsReady, worldOils));
        ItemBehaviors.register(Key.of(GrillingKeys.PREFIX + "oil_residue"), (pack, path, id, section) ->
                new OilResidueBehavior(() -> plugin.isEnabled() && !CraftEngine.instance().isReloading()));

        PepperWorldgen pepperWorldgen = plugin.manageResource(new PepperWorldgen(plugin, fortressWart::decoration));
        plugin.setPepperWorldgen(pepperWorldgen);
        plugin.registerParser(pepperWorldgen);
        pm.registerEvents(pepperWorldgen, plugin);
        pepperWorldgen.install();
        net.kaleidoscope.lib.plugin.IntegrationStatus.register(plugin, "花椒树", () ->
                (pepperWorldgen.generationReady() ? "植被阶段已启用" : "植被阶段未就绪")
                        + "，土壤 #" + ict.minesunshineone.grilling.crop.PepperSoil.tagId());

        plugin.setPlantNeighborhoods(plugin.manageResource(new PlantNeighborhoods(plugin)));
        BookSupportPhysics bookSupport = plugin.manageResource(new BookSupportPhysics(plugin));
        plugin.setBookSupport(bookSupport);
        pm.registerEvents(bookSupport, plugin);

        NativeTreeCapture.Guard treeCaptures = plugin.manageResource(new NativeTreeCapture.Guard(plugin));
        plugin.setTreeCaptures(treeCaptures);
        pm.registerEvents(treeCaptures, plugin);

        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "crop"), (block, section) -> new GrillingCropBehavior(block, section, plugin));
        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "pepper_sapling"), (block, section) -> new PepperSaplingBehavior(block, section, plugin));
        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "pepper_log"), (block, section) -> new PepperLogBehavior(block));
        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "pepper_leaves"), (block, section) -> new PepperLeavesBehavior(block, plugin));
        LootFunctions.register(Key.of(GrillingKeys.PREFIX + "grass_seed"),
                section -> new GrassSeedLoot(section.getFloat("chance", 0.125f), grassSeeds));
    }

    private static void registerAppliancesAndBlocks(KaleidoscopeGrillingPlugin plugin) {
        PluginManager pm = plugin.getServer().getPluginManager();

        GrillingEffects effects = plugin.manageResource(new GrillingEffects(plugin));
        plugin.setEffects(effects);
        effects.start();

        GrillingAdvancements advancements = plugin.manageResource(new GrillingAdvancements(plugin));
        plugin.setAdvancements(advancements);
        pm.registerEvents(advancements, plugin);
        plugin.registerParser(advancements);

        WeddingCandy weddingCandy = plugin.manageResource(new WeddingCandy(plugin));
        plugin.setWeddingCandy(weddingCandy);
        plugin.registerParser(weddingCandy);

        AdvancedRackShortcuts rackShortcuts = plugin.manageResource(new AdvancedRackShortcuts(plugin));
        plugin.setRackShortcuts(rackShortcuts);
        pm.registerEvents(rackShortcuts, plugin);

        AdvancedRackItems rackItems = new AdvancedRackItems(plugin);
        plugin.setRackItems(rackItems);
        plugin.registerParser(rackItems);

        BlockBehaviors.register(Key.of(GrillingKeys.ADVANCED_RACK), (block, section) -> new AdvancedRackBehavior(block, plugin));
        ItemBehaviors.register(Key.of(GrillingKeys.ADVANCED_RACK), (pack, path, id, section) -> new AdvancedRackItemBehavior(plugin));

        plugin.setGrillAmbience(plugin.manageResource(new GrillAmbience(plugin)));
        BlockBehaviors.register(Key.of(GrillingKeys.GRILL), (block, section) -> new GrillBehavior(block, plugin, section));

        GrillingShapes grillingShapes = plugin.manageResource(new GrillingShapes());
        pm.registerEvents(grillingShapes, plugin);
        plugin.registerShapeCleanup(grillingShapes::close);
        plugin.registerShapeCleanup(plugin.worldOils()::unload);
        pm.registerEvents(new AdvancedRackListener(plugin), plugin);

        ItemBehaviors.register(Key.of(GrillingKeys.PREFIX + "skewer_book"), (pack, path, id, section) ->
                new SkewerBookUse(plugin, FurnitureItemBehavior.FACTORY.create(pack, path, id, section)));
        FurnitureBehaviors.register(Key.of(GrillingKeys.PREFIX + "skewer_book"),
                (definition, section) -> new SkewerBookBehavior(definition, plugin));

        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "oil_appliance"), (block, section) ->
                new OilApplianceBehavior(block, plugin, section.getNonEmptyString("station")));
        ItemBehaviors.register(Key.of(GrillingKeys.PREFIX + "oil_appliance"), (pack, path, id, section) ->
                new OilApplianceItemBehavior(section.getNonNullIdentifier("block"), plugin));
        pm.registerEvents(new OilApplianceListener(plugin), plugin);

        BlockBehaviors.register(Key.of(GrillingKeys.OIL_POT), (block, section) -> new OilPotBehavior(block, plugin));
        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "skewer_plate"), (block, section) -> new SkewerPlateBehavior(block, plugin));
        ItemBehaviors.register(Key.of(GrillingKeys.PREFIX + "skewer_plate"), (pack, path, id, section) ->
                new SkewerPlateItemBehavior(plugin, section.getBoolean("packed", true)));
        BlockBehaviors.register(Key.of(GrillingKeys.PREFIX + "seasoning_bottle"), (block, section) -> new SeasoningBottleBehavior(block, plugin));
        ItemBehaviors.register(Key.of(GrillingKeys.PREFIX + "seasoning_bottle"), (pack, path, id, section) ->
                new SeasoningItemBehavior(section.getNonNullIdentifier("block"), section.getBoolean("pending", false)));
    }

    private static void registerRecipesAndFood(KaleidoscopeGrillingPlugin plugin) {
        PluginManager pm = plugin.getServer().getPluginManager();

        SkewerRecipes skewers = new SkewerRecipes(plugin);
        plugin.setSkewers(skewers);
        SkewerVisuals skewerVisuals = new SkewerVisuals(plugin);
        plugin.setSkewerVisuals(skewerVisuals);
        plugin.registerParser(skewerVisuals);

        plugin.manageResource(new ColdHouttuyniaRecipe(plugin));
        SkewerBookRecipe.register(plugin);
        plugin.manageResource(SkewerBookRecipe::restoreRemainders);
        pm.registerEvents(plugin.manageResource(new TransformRecipeBrowser(CraftEngine.instance().recipeManager())), plugin);

        SeasoningIngredients seasonings = new SeasoningIngredients(plugin);
        plugin.setSeasonings(seasonings);
        OilProfiles oils = new OilProfiles(plugin);
        plugin.setOils(oils);
        VatFluids vatFluids = new VatFluids(plugin);
        plugin.setVatFluids(vatFluids);
        plugin.registerParser(vatFluids);
        plugin.registerParser(skewers);
        plugin.registerParser(seasonings);
        plugin.registerParser(oils);

        SeasoningListener seasoningListener = new SeasoningListener(plugin);
        pm.registerEvents(seasoningListener, plugin);
        OilPotListener oilListener = new OilPotListener(plugin);
        pm.registerEvents(oilListener, plugin);
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            SafeScheduler.runEntity(plugin, player, () -> oilListener.hydrate(player));
            SafeScheduler.runEntity(plugin, player, () -> seasoningListener.hydrate(player));
        }

        plugin.setFoodReturns(plugin.manageResource(new DeferredItemReturns(plugin, plugin.getDataFolder().toPath().resolve("pending-food-containers-v1.tsv"))));
        GrillingListener listener = new GrillingListener(plugin);
        pm.registerEvents(listener, plugin);

        SkewerEating skewerEating = plugin.manageResource(new SkewerEating(plugin, listener));
        plugin.setSkewerEating(skewerEating);
        pm.registerEvents(skewerEating, plugin);
        plugin.registerParser(skewerEating);

        SkewerBookTooltips bookTooltips = plugin.manageResource(new SkewerBookTooltips(plugin));
        plugin.setBookTooltips(bookTooltips);
        plugin.registerParser(bookTooltips);
        plugin.manageResource(new GrillingFoodTooltips(plugin));

        plugin.setSeasoningUse(plugin.manageResource(new SeasoningUse(plugin)));
        HotFoodConsumption hotFood = plugin.manageResource(new HotFoodConsumption(plugin, listener::foodEffects));
        plugin.setHotFood(hotFood);
        plugin.registerFoodConsumption(hotFood::nonPlayerFinished, listener::foodEffects);

        plugin.setPlateEating(new SkewerPlateEating(plugin, hotFood));
        ConsumptionService.instance().registerReplacement(plugin, plugin::handleItemFinishReplacement);
        hotFood.install();

        plugin.setGrillActions(plugin.manageResource(new GrillActions(plugin)));
        HotFoodMaintenance hotFoodStorage = plugin.manageResource(new HotFoodMaintenance(plugin));
        plugin.setHotFoodStorage(hotFoodStorage);
        hotFoodStorage.install();

        BlockHudService.instance().register(plugin, GrillingBlockHud.PRIORITY, new GrillingBlockHud(plugin));
        plugin.manageResource(installBookRemainders(stack -> SkewerBookRecipe.nativeRemainder(plugin, stack)));

        SkewerPlateListener plateListener = new SkewerPlateListener(plugin);
        pm.registerEvents(plateListener, plugin);
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            SafeScheduler.runEntity(plugin, player, () -> plateListener.hydrate(player));
        }
    }

    private static void registerIntegrations(KaleidoscopeGrillingPlugin plugin) {
        if (plugin.getServer().getPluginManager().isPluginEnabled("KaleidoscopeCookeryPlugin")) {
            CookeryIntegration cookery = plugin.manageResource(new CookeryIntegration(plugin));
            plugin.setCookery(cookery);
            cookery.activate();
        }
        plugin.registerHub(
                "烟火烧烤",
                GrillingKeys.GRILL,
                List.of("有序穿串、烧烤架烤制、榨油机压榨、调料瓶调配与大油缸换装"),
                GrillingRecipeHub.stations(plugin)
        );
        if (!plugin.effects().cursedSkewerSupported()) {
            plugin.getLogger().warning("Grilling server datapack is missing; ordinary_skewer consumption is blocked until the supplied datapack is installed and the server restarted.");
        }
    }

    private static AutoCloseable installBookRemainders(Function<Object, Object> handler) {
        try {
            Class<?> compat = Class.forName("ict.minesunshineone.grilling.recipe.compat.NativeSkewerBookRemainderCompat");
            Constructor<?> ctor = compat.getConstructor(Function.class);
            return (AutoCloseable) ctor.newInstance(handler);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot install NativeSkewerBookRemainderCompat", error);
        }
    }
}
