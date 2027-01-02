package ict.minesunshineone.grilling.plugin;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.block.behavior.AdvancedRackBehavior;
import ict.minesunshineone.grilling.block.behavior.GrillBehavior;
import ict.minesunshineone.grilling.block.behavior.GrillingCropBehavior;
import ict.minesunshineone.grilling.block.behavior.OilPotBehavior;
import ict.minesunshineone.grilling.block.behavior.PepperSaplingBehavior;
import ict.minesunshineone.grilling.block.behavior.SeasoningBottleBehavior;
import ict.minesunshineone.grilling.block.behavior.SkewerPlateBehavior;
import ict.minesunshineone.grilling.api.GrillAutomationApi;
import ict.minesunshineone.grilling.block.entity.AdvancedRackController;
import ict.minesunshineone.grilling.block.entity.BookSupportPhysics;
import ict.minesunshineone.grilling.block.entity.GrillController;
import ict.minesunshineone.grilling.block.entity.OilPotController;
import ict.minesunshineone.grilling.block.entity.OilPressController;
import ict.minesunshineone.grilling.block.entity.VatController;
import ict.minesunshineone.grilling.block.entity.render.GrillAmbience;
import ict.minesunshineone.grilling.block.entity.render.NativeOilParticles;
import ict.minesunshineone.grilling.compat.CookeryIntegration;
import ict.minesunshineone.grilling.crop.GrassSeedDrops;
import ict.minesunshineone.grilling.crop.NativeTreeCapture;
import ict.minesunshineone.grilling.crop.PlantNeighborhoods;
import ict.minesunshineone.grilling.crop.PepperSoil;
import ict.minesunshineone.grilling.effect.GrillingEffects;
import ict.minesunshineone.grilling.fluid.NativeOilWorld;
import ict.minesunshineone.grilling.fluid.OilMotionSync;
import ict.minesunshineone.grilling.item.AdvancedRackShortcuts;
import ict.minesunshineone.grilling.item.GrillActions;
import ict.minesunshineone.grilling.item.GrillingAdvancements;
import ict.minesunshineone.grilling.item.HotFoodBadgeClock;
import ict.minesunshineone.grilling.item.HotFoodConsumption;
import ict.minesunshineone.grilling.item.HotFoodMaintenance;
import ict.minesunshineone.grilling.item.KnifeSources;
import ict.minesunshineone.grilling.item.MachineHud;
import ict.minesunshineone.grilling.item.SeasoningUse;
import ict.minesunshineone.grilling.item.SkewerBookTooltips;
import ict.minesunshineone.grilling.item.SkewerEating;
import ict.minesunshineone.grilling.item.SkewerPlateEating;
import ict.minesunshineone.grilling.item.SweetPotatoPowder;
import ict.minesunshineone.grilling.item.WeddingCandy;
import ict.minesunshineone.grilling.recipe.AdvancedRackItems;
import ict.minesunshineone.grilling.recipe.ClearSeasoningCrafting;
import ict.minesunshineone.grilling.recipe.OilProfiles;
import ict.minesunshineone.grilling.recipe.SeasoningIngredients;
import ict.minesunshineone.grilling.recipe.SkewerRecipes;
import ict.minesunshineone.grilling.recipe.SkewerVisuals;
import ict.minesunshineone.grilling.recipe.VatFluids;
import ict.minesunshineone.grilling.worldgen.FortressWartReplacement;
import ict.minesunshineone.grilling.worldgen.PepperWorldgen;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.BiConsumer;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.consumption.ConsumptionGuards;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.recipe.RecipeHub;
import net.kaleidoscope.lib.util.DeferredItemReturns;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.plugin.config.ConfigParser;
import net.momirealms.craftengine.core.plugin.config.template.argument.TemplateArgument;
import net.momirealms.craftengine.core.plugin.config.template.argument.TemplateArguments;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.PluginManager;

public final class KaleidoscopeGrillingPlugin extends AddonPlugin implements net.kaleidoscope.lib.recipe.GameplayCatalog.DisplayItems {
    @Override public java.util.Set<String> catalogDisplayItems() {
        return java.util.Set.of("kaleidoscope_grilling:skewer_plate_base");
    }

    private volatile GrillingParameters parameters = GrillingParameters.DEFAULTS;

    public GrillingParameters parameters() { return parameters; }

    private final TemplateBindings templates = new TemplateBindings();
    private WeddingCandy weddingCandy;
    private GrillingAdvancements advancements;
    private BookSupportPhysics bookSupport;
    private GrillingEffects effects;
    private KnifeSources knifeSources;
    private GrassSeedDrops grassSeedDrops;
    private FortressWartReplacement fortressWart;
    private NativeOilWorld worldOils;
    private NativeOilParticles oilParticles;
    private SkewerRecipes skewers;
    private SkewerEating skewerEating;
    private volatile SkewerBookTooltips bookTooltips;
    private GrillAmbience grillAmbience;
    private SkewerVisuals skewerVisuals;
    private SeasoningIngredients seasonings;
    private OilProfiles oils;
    private VatFluids vatFluids;
    private CookeryIntegration cookery;
    private HotFoodConsumption hotFood;
    private SeasoningUse seasoningUse;
    private GrillActions grillActions;
    private DeferredItemReturns foodReturns;
    private volatile HotFoodMaintenance hotFoodStorage;
    private PepperWorldgen pepperWorldgen;
    private PlantNeighborhoods plantNeighborhoods;
    private NativeTreeCapture.Guard treeCaptures;
    private SkewerPlateEating plateEating;
    private SweetPotatoPowder sweetPotatoPowder;
    private AdvancedRackItems rackItems;
    private AdvancedRackShortcuts rackShortcuts;

    public WeddingCandy weddingCandy() { return this.weddingCandy; }

    public GrillingAdvancements advancements() { return this.advancements; }

    public BookSupportPhysics bookSupport() { return this.bookSupport; }

    public KnifeSources knifeSources() { return this.knifeSources; }

    public boolean worldOilsReady() { return this.worldOils != null && this.worldOils.ready(); }

    public boolean worldOilsRecovering() { return this.worldOils != null && this.worldOils.recovering(); }

    public NativeOilParticles oilParticles() { return this.oilParticles; }

    public SkewerBookTooltips bookTooltips() { return this.bookTooltips; }

    public HotFoodBadgeClock itemClock(net.momirealms.craftengine.core.entity.player.Player player) {
        return this.hotFoodStorage == null ? null : this.hotFoodStorage.itemClock(player);
    }

    public SkewerEating skewerEating() { return this.skewerEating; }

    public GrillAmbience grillAmbience() { return this.grillAmbience; }

    public SkewerVisuals skewerVisuals() { return this.skewerVisuals; }

    public VatFluids vatFluids() { return this.vatFluids; }

    public SeasoningUse seasoningUse() { return this.seasoningUse; }

    public GrillActions grillActions() { return this.grillActions; }

    public DeferredItemReturns foodReturns() { return this.foodReturns; }

    public PlantNeighborhoods plantNeighborhoods() { return this.plantNeighborhoods; }

    public NativeTreeCapture.Guard treeCaptures() { return this.treeCaptures; }

    public AdvancedRackItems rackItems() { return this.rackItems; }

    public AdvancedRackShortcuts rackShortcuts() { return this.rackShortcuts; }

    public boolean cookeryTable(ImmutableBlockState state) { return this.cookery != null && this.cookery.table(state); }

    public CookeryIntegration cookery() { return this.cookery; }

    public OilProfiles oils() { return this.oils; }

    public SeasoningIngredients seasonings() { return this.seasonings; }

    public SkewerRecipes skewers() { return this.skewers; }

    @Override
    public GrillingEffects effects() { return this.effects; }

    public MachineHud machineHud() {
        return this.hotFoodStorage == null ? null : this.hotFoodStorage.machineHud();
    }

    NativeOilWorld worldOils() { return this.worldOils; }

    void setWeddingCandy(WeddingCandy value) { this.weddingCandy = value; }

    void setAdvancements(GrillingAdvancements value) { this.advancements = value; }

    void setBookSupport(BookSupportPhysics value) { this.bookSupport = value; }

    void setEffects(GrillingEffects value) { this.effects = value; }

    void setKnifeSources(KnifeSources value) { this.knifeSources = value; }

    void setGrassSeedDrops(GrassSeedDrops value) { this.grassSeedDrops = value; }

    void setFortressWart(FortressWartReplacement value) { this.fortressWart = value; }

    void setOilParticles(NativeOilParticles value) { this.oilParticles = value; }

    void setSkewers(SkewerRecipes value) { this.skewers = value; }

    void setSkewerEating(SkewerEating value) { this.skewerEating = value; }

    void setBookTooltips(SkewerBookTooltips value) { this.bookTooltips = value; }

    void setGrillAmbience(GrillAmbience value) { this.grillAmbience = value; }

    void setSkewerVisuals(SkewerVisuals value) { this.skewerVisuals = value; }

    void setSeasonings(SeasoningIngredients value) { this.seasonings = value; }

    void setOils(OilProfiles value) { this.oils = value; }

    void setVatFluids(VatFluids value) { this.vatFluids = value; }

    void setCookery(CookeryIntegration value) { this.cookery = value; }

    void setHotFood(HotFoodConsumption value) { this.hotFood = value; }

    void setSeasoningUse(SeasoningUse value) { this.seasoningUse = value; }

    void setGrillActions(GrillActions value) { this.grillActions = value; }

    void setFoodReturns(DeferredItemReturns value) { this.foodReturns = value; }

    void setHotFoodStorage(HotFoodMaintenance value) { this.hotFoodStorage = value; }

    void setPepperWorldgen(PepperWorldgen value) { this.pepperWorldgen = value; }

    void setPlantNeighborhoods(PlantNeighborhoods value) { this.plantNeighborhoods = value; }

    void setTreeCaptures(NativeTreeCapture.Guard value) { this.treeCaptures = value; }

    void setPlateEating(SkewerPlateEating value) { this.plateEating = value; }

    void setSweetPotatoPowder(SweetPotatoPowder value) { this.sweetPotatoPowder = value; }

    void setRackItems(AdvancedRackItems value) { this.rackItems = value; }

    void setRackShortcuts(AdvancedRackShortcuts value) { this.rackShortcuts = value; }

    <T extends AutoCloseable> T manageResource(T resource) { return manage(resource); }

    void registerShapeCleanup(Runnable restore) { registerShapeRestore(restore); }

    @Override
    protected java.util.List<String> requiredBlockPaths() {
        return java.util.List.of("grill", "oil_press", "big_vat", "advanced_rack", "skewer_plate");
    }

    @Override
    protected int requiredLibApiLevel() { return 18; }

    @Override
    protected int bstatsPluginId() { return 36044; }

    @Override
    protected net.kaleidoscope.lib.plugin.KaleidoscopeUpdateChecker.ReleaseTarget updateCheckTarget() {
        return new net.kaleidoscope.lib.plugin.KaleidoscopeUpdateChecker.ReleaseTarget(
                "森罗物语 · 烟火",
                "KaleidoscopePluginStudio/KaleidoscopeGrilling_Plugin",
                "https://www.minebbs.com/resources/kaleidoscope-grilling.19362/");
    }

    void registerParser(ConfigParser parser) { registerManagedParser(parser); }

    void registerFoodConsumption(BiConsumer<LivingEntity, ItemStack> nonPlayer, BiConsumer<LivingEntity, ItemStack> effectsHandler) {
        registerConsumption(nonPlayer, effectsHandler);
    }

    void registerHub(String title, String icon, List<String> description, List<RecipeHub.Station> stations) {
        registerRecipeHub(title, icon, description, stations);
    }

    ItemStack handleItemFinishReplacement(LivingEntity actor, ItemStack stack) {
        if (!isEnabled() || this.sweetPotatoPowder == null || this.seasoningUse == null || this.plateEating == null) {
            return null;
        }
        ItemStack result = this.sweetPotatoPowder.finish(actor, stack);
        if (result == null) {
            result = this.seasoningUse.finish(actor, stack);
        }
        return result == null ? this.plateEating.finish(actor, stack) : result;
    }

    private static void ensurePepperTypesRegistered() {
        try {
            Class<?> compat = Class.forName("ict.minesunshineone.grilling.worldgen.compat.NativePepperTypes");
            Method register = compat.getMethod("register");
            register.invoke(null);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot register native pepper worldgen types", error);
        }
    }

    @Override
    protected boolean executeCommand(CommandSender sender, String label, String[] args) {
        if (GrillingCommands.execute(this, sender, label, args)) {
            return true;
        }
        boolean result = super.executeCommand(sender, label, args);
        if (args.length == 0) {
            sender.sendMessage("/" + label + " hud <on|off>");
        }
        return result;
    }

    @Override
    protected List<String> completeCommand(CommandSender sender, String[] args) {
        return GrillingCommands.complete(super.completeCommand(sender, args), args);
    }

    @Override
    protected void additionalStatus(CommandSender sender) {
        sender.sendMessage("麻木已接状态/时长/图标；原版客户端的24像素准星环移尚未还原，按部分支持统计");
        if (this.worldOils != null) {
            sender.sendMessage("油液原生状态就绪=" + this.worldOils.ready()
                    + ", 推动/运动/坠落/物品浮力/呼吸/游泳状态就绪=" + this.worldOils.entityPhysicsReady()
                    + ", 油液寻路就绪=" + this.worldOils.pathfindingReady()
                    + "；增强端协商后支持脚下油液下潜、上浮与移动预测");
        }
        if (this.pepperWorldgen != null) {
            sender.sendMessage("花椒森林生成配置=" + this.pepperWorldgen.profileCount()
                    + ", 原生植被阶段就绪=" + this.pepperWorldgen.generationReady());
        }
    }

    // CE has no unregister and may create or evaluate arguments after the plugin JAR closes.
    private static final class TemplateBindings {
        private PluginManager plugins;

        void register() {
            register("pepper_soil", (node, arguments) -> pepperSoil());
            register("tavern_enabled", tavernValue(true, false));
            // AIR makes the kitchen's conditional parser skip this recipe without stopping other recipes.
            register("tavern_vinegar", tavernValue(
                    "kaleidoscope_tavern:vinegar|kaleidoscope_grilling:vinegar_ingredient", "minecraft:air"));
        }

        private TemplateArgument tavernValue(Object enabled, Object disabled) {
            return (node, arguments) -> tavernEnabled() ? enabled : disabled;
        }

        private static void register(String name, TemplateArgument argument) {
            // Pre-create both lambdas during load, not on CE's first parse.
            TemplateArguments.register(Key.of(GrillingKeys.PREFIX + name), section -> argument);
        }

        // Unbinding waits for any in-flight lookup before the classloader can close.
        synchronized void bind(PluginManager plugins) {
            this.plugins = plugins;
        }

        private synchronized String pepperSoil() {
            return this.plugins == null ? "minecraft:dirt" : PepperSoil.tagId();
        }

        private synchronized boolean tavernEnabled() {
            return this.plugins != null && this.plugins.isPluginEnabled("KaleidoscopeTavernPlugin");
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        ensurePepperTypesRegistered();
        this.templates.register();
        ConsumptionGuards.register(namespace(), getName());
        ClearSeasoningCrafting.register(this);
        GrillingMigrations.runOnLoad(this);
        if (!getServer().getWorlds().isEmpty()) {
            throw new IllegalStateException("Native oil registration requires a cold server start before worlds load");
        }
        this.worldOils = manage(NativeOilWorld.register());
    }

    @Override
    protected boolean useManagedContentInstaller() { return true; }

    @Override
    public String namespace() { return GrillingKeys.NAMESPACE; }

    @Override
    public String commandName() { return "kg"; }

    @Override
    protected void registerCommands() {
        GrillingCommands.register(this);
    }

    @Override
    public WorkstationController createController(BlockEntity entity, String station) {
        return switch (station) {
            case "grill" -> new GrillController(entity, this);
            case "oil_press" -> new OilPressController(entity, this);
            case "big_vat" -> new VatController(entity, this);
            default -> new WorkstationController(entity, this, station);
        };
    }

    @Override
    public void reloadConfig() {
        boolean wasEnabled = features().enabled("fortress-wart-replacement");
        super.reloadConfig();
        var previous = parameters;
        parameters = previous.reload(getConfig(), getLogger());
        if (effects != null && previous.protectReviveCooldown() != parameters.protectReviveCooldown()) {
            effects.reloadCooldownPolicy();
        }
        if (!wasEnabled && this.fortressWart != null) this.fortressWart.resumePending();
    }

    @Override
    public void onEnable() {
        super.onEnable();
        if (!isEnabled()) return;
        GrillingBehaviorRegistrar.registerAll(this);
        manage(vatFluids.shareOils());
        net.kaleidoscope.lib.plugin.IntegrationStatus.register(this, "共享油桶", vatFluids::sharingStatus);
        manage(net.kaleidoscope.lib.block.ClientShapes.instance().register(this,
                GrillingCropBehavior.class, OilPotBehavior.class, PepperSaplingBehavior.class,
                SkewerPlateBehavior.class, GrillBehavior.class, AdvancedRackBehavior.class, SeasoningBottleBehavior.class));
        for (String crop : List.of("canola_crop", "houttuynia_crop", "onion_crop", "sweet_potato_crop")) {
            net.kaleidoscope.lib.block.CropRegistry.register(this, namespace() + ":" + crop,
                    GrillingCropBehavior::growthAge, 7, GrillingCropBehavior::resetAfterSickle);
            registerBlockShape(namespace() + ":" + crop, state -> {
                int age = GrillingCropBehavior.growthAge(state);
                return age < 0 ? new double[0][] : new double[][]{{0, 0, 0, 16, (age + 1) * 2, 16}};
            }, false);
        }
        manage(new OilMotionSync(this, this.worldOils));
        this.templates.bind(getServer().getPluginManager());
        getServer().getPluginManager().registerEvents(new org.bukkit.event.Listener() {
            @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
            public void onReload(net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent event) {
                AdvancedRackController.wakeAll();
                VatController.wakeAll();
                GrillController.wakeAll();
            }
        }, this);
    }

    @Override
    public void onDisable() {
        this.templates.bind(null);
        try {
            super.onDisable();
        } finally {
            try {
                GrillAutomationApi.clearTracking();
            } finally {
                OilPotController.clearPlacements();
                AdvancedRackController.clearLoaded();
                VatController.clearLoaded();
                GrillController.clearLoaded();
            }
        }
    }
}
