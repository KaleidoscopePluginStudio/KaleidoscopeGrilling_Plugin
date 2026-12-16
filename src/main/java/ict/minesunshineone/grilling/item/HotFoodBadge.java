package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.api.SkewerCompatApi;
import net.kaleidoscope.cookery.api.KaleidoscopeCookeryAPI;
import net.kaleidoscope.cookery.recipe.ApplianceType;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.HotFoodBadgeModels;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.core.item.*;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.item.network.*;
import net.momirealms.craftengine.core.item.processor.NetworkItemProcessor;
import net.momirealms.craftengine.core.item.recipe.CookingRecipeCategory;
import net.momirealms.craftengine.core.item.recipe.CustomCookingRecipe;
import net.momirealms.craftengine.core.item.recipe.RecipeType;
import net.momirealms.craftengine.core.pack.workflow.PackWorkflowContext;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.proxy.minecraft.nbt.CompoundTagProxy;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.DoubleChestInventory;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipInputStream;

/** CE's copied network item is the only item changed; the real food and its model parameters stay intact. */
public final class HotFoodBadge implements NetworkItemProcessor,AutoCloseable {
    private static final Key ID=Key.of("kaleidoscope_grilling:hot_food_badge"),DATA=Key.minecraft("custom_data");
    private static final String HEAT="kaleidoscope_grilling:hot_until";
    private final KaleidoscopeGrillingPlugin plugin;
    private final ItemManager items;
    private final ConcurrentMap<UUID,HotFoodBadgeClock> viewers=new ConcurrentHashMap<>();
    private final AtomicBoolean reported=new AtomicBoolean();
    private final AutoCloseable pack;
    private volatile boolean closed;
    public HotFoodBadge(KaleidoscopeGrillingPlugin plugin){
        this.plugin=plugin;items=CraftEngine.instance().itemManager();var assets=new HashMap<String,byte[]>();
        var badgePaths = Set.of("assets/kaleidoscope_grilling/models/item/ported/hot_food_badge.json",
                "assets/kaleidoscope_grilling/textures/gui/hot_food_badge.png");
        try(var source=new ZipInputStream(Objects.requireNonNull(plugin.getResource("pack.zip")))){
            for (var entry = source.getNextEntry(); entry != null; entry = source.getNextEntry()) {
                if (!entry.getName().startsWith("resourcepack/")) continue;
                String name = entry.getName().substring("resourcepack/".length());
                if (!badgePaths.contains(name)) continue;
                byte[] value = source.readNBytes(1_048_577);
                if (value.length > 1_048_576) throw new IOException("Oversized badge asset");
                assets.put(name, value);
                if (assets.size() == badgePaths.size()) break;
            }
        }catch(IOException error){throw new UncheckedIOException(error);}
        // A slim JAR supplies no fallback. Check the merged output on every workflow run:
        // an external pack may be installed or replaced without restarting the server.
        // Never import a different client's complete item registry from CE's pack presets.
        Set<String> vanillaFoods = new HashSet<>();
        for (Material material : Material.values()) {
            if (!material.isLegacy() && material.isItem() && material.isEdible()) {
                vanillaFoods.add(material.getKey().getKey());
            }
        }
        items.registerGlobalNetworkItemProcessor(ID,200,this);
        try {
            java.util.function.Consumer<Object> packCallback = context -> {
                if (closed) {
                    return;
                }
                try {
                    var path = ((PackWorkflowContext) context).generatedPackPath();
                    if (plugin.getConfig().getBoolean("hot-food.resource-pack-badge", true)
                            && badgePaths.stream().allMatch(name -> assets.containsKey(name) || Files.isRegularFile(path.resolve(name)))) {
                        HotFoodBadgeModels.apply(path, vanillaFoods, cookedModels(), assets);
                    }
                    plugin.seasoningUse().prepareModels(path);
                    plugin.grillActions().prepareModels(path);
                } catch (IOException error) {
                    throw new UncheckedIOException(error);
                }
            };
            pack = (AutoCloseable) Class.forName("ict.minesunshineone.grilling.item.compat.NativeHotFoodPackCompat")
                    .getConstructor(java.util.function.Consumer.class)
                    .newInstance(packCallback);
        } catch (ReflectiveOperationException error) {
            items.unregisterGlobalNetworkItemProcessor(ID);
            throw new IllegalStateException("Cannot install NativeHotFoodPackCompat", error);
        } catch (RuntimeException | Error failure) {
            items.unregisterGlobalNetworkItemProcessor(ID);
            throw failure;
        }
    }

    /** Read the published recipe indexes once per pack, never construct player-dependent items. */
    private Set<String> cookedModels() {
        Set<String> ids = new HashSet<>(plugin.getConfig().getStringList("hot-food.extra-models"));
        ids.add(GrillingKeys.SECRET_SKEWER);
        ids.add(GrillingKeys.MYSTERIOUS_SKEWER);
        ids.add(GrillingKeys.DARK_GRILLING);
        plugin.recipes().forStation("grill").forEach(recipe -> ids.add(recipe.result()));
        plugin.skewers().recipes().forEach(recipe -> ids.add(recipe.cooked()));
        items.customItemIdsByTag(SkewerCompatApi.GRILLED_SKEWERS).forEach(key -> ids.add(key.key().asString()));
        var kitchen = KaleidoscopeCookeryAPI.foodRecipes();
        for (var appliance : List.of(ApplianceType.POT, ApplianceType.STOCKPOT)) {
            kitchen.exactRecipes(appliance).forEach(recipe -> ids.add(recipe.result().asString()));
            kitchen.flexRecipes(appliance).forEach(recipe -> ids.add(recipe.result().asString()));
            kitchen.accurateRecipes(appliance).forEach(recipe ->
                    recipe.results().forEach(output -> ids.add(output.key().asString())));
        }
        var recipes = CraftEngine.instance().recipeManager();
        for (var type : List.of(RecipeType.SMELTING, RecipeType.SMOKING, RecipeType.BLASTING)) {
            for (var recipe : recipes.recipesByType(type)) {
                if (recipe instanceof CustomCookingRecipe cooking && cooking.category() == CookingRecipeCategory.FOOD) {
                    ids.add(cooking.result().item().id().asString());
                }
            }
        }
        return ids;
    }

    @Override public void apply(ItemBuildContext context){if(context instanceof NetworkItemBuildContext network)applyNetworkItem(network,null);}
    public HotFoodBadgeClock clock(net.momirealms.craftengine.core.entity.player.Player player){if(closed||player==null)return null;var clock=viewers.get(player.uuid());return clock!=null&&clock.active&&clock.actor==player.platformPlayer()?clock:null;}
    @Override
    public boolean applyNetworkItem(NetworkItemBuildContext context, NetworkItemData data) {
        if (this.closed || context.player() == null) {
            return false;
        }
        try {
            HotFoodBadgeClock viewer = this.viewers.get(context.player().uuid());
            if (viewer == null || !viewer.active || viewer.actor != context.player().platformPlayer()) {
                return false;
            }
            Item item = context.item();
            if (!item.hasComponent(DataComponentKeys.CUSTOM_DATA)) {
                return false;
            }
            Object pbv = item.getMinecraftTag("PublicBukkitValues");
            if (pbv == null || !CompoundTagProxy.CLASS.isInstance(pbv)) {
                return false;
            }
            Object heatTag = CompoundTagProxy.INSTANCE.get(pbv, HEAT);
            Object markerTag = CompoundTagProxy.INSTANCE.get(pbv, HotFoodBadgeModels.MARKER);
            if (heatTag == null && markerTag == null) {
                return false;
            }
            Object until = heatTag != null ? item.getTagAsJava("PublicBukkitValues", HEAT) : null;
            boolean hot = until instanceof Long value && viewer.observe(value);
            Object marker = markerTag != null ? item.getTagAsJava("PublicBukkitValues", HotFoodBadgeModels.MARKER) : null;
            if ((hot && marker instanceof Byte value && value == 1) || (!hot && marker == null)) {
                return false;
            }
            if (!viewer.active || this.viewers.get(context.player().uuid()) != viewer) {
                return false;
            }
            if (data != null) {
                data.saveComponentPatch(DATA);
            }
            Item copy = item.copy();
            if (hot) {
                copy.setTag((byte) 1, "PublicBukkitValues", HotFoodBadgeModels.MARKER);
            } else {
                copy.removeTag("PublicBukkitValues", HotFoodBadgeModels.MARKER);
            }
            context.setItem(copy);
            return true;
        } catch (RuntimeException | LinkageError error) {
            report(error);
            return false;
        }
    }
    public void tick(Player player){
        if(closed)return;UUID id=player.getUniqueId(),world=player.getWorld().getUID();long ticks=player.getWorld().getGameTime(),millis=System.currentTimeMillis();
        HotFoodBadgeClock clock=viewers.get(id);
        if(clock==null||!clock.active||clock.actor!=player||!clock.world.equals(world)){
            synchronized(viewers){
                if(closed)return;
                HotFoodBadgeClock existing=viewers.get(id);
                if(existing!=null&&existing.active&&existing.actor==player&&existing.world.equals(world)){
                    clock=existing;
                }else{
                    if(existing!=null)existing.active=false;
                    clock=new HotFoodBadgeClock(player,world,ticks,millis);
                    viewers.put(id,clock);
                }
            }
        }
        clock.publish(ticks,millis);
        boolean full=clock.due(),frames=clock.frameDue();if(!full&&!frames||!canRefresh(player))return;
        clock.framesRefreshed();if(full)clock.refreshed();
        try{if(full)player.updateInventory();else if(!plugin.bookTooltips().refreshAnimatedSlots(player))clock.retryFrames();}
        catch(RuntimeException error){if(full)clock.retry();else clock.retryFrames();report(error);}
    }
    static boolean canRefresh(Player player){
        var top=player.getOpenInventory().getTopInventory();var location=top.getLocation();if(location!=null&&(location.getWorld()!=player.getWorld()||!Bukkit.isOwnedByCurrentRegion(location)))return false;
        if(top instanceof DoubleChestInventory pair)for(var side:List.of(pair.getLeftSide(),pair.getRightSide())){var point=side.getLocation();if(point!=null&&(point.getWorld()!=player.getWorld()||!Bukkit.isOwnedByCurrentRegion(point)))return false;}
        if(top.getHolder(false) instanceof org.bukkit.entity.Entity holder&&!Bukkit.isOwnedByCurrentRegion(holder))return false;
        return true;
    }
    public void forget(Player player){var clock=viewers.get(player.getUniqueId());if(clock!=null&&clock.actor==player&&viewers.remove(player.getUniqueId(),clock))clock.active=false;}
    private void report(Throwable error){if(reported.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Item window projection failed; original items are retained",error);}
    @Override public void close(){
        List<HotFoodBadgeClock> retiring;synchronized(viewers){if(closed)return;closed=true;retiring=List.copyOf(viewers.values());retiring.forEach(clock->clock.active=false);viewers.clear();}items.unregisterGlobalNetworkItemProcessor(ID);
        try {
            this.pack.close();
        } catch (Exception error) {
            throw new IllegalStateException("Cannot close NativeHotFoodPackCompat", error);
        } finally {
            for (HotFoodBadgeClock clock : retiring) {
                if (clock.actor instanceof Player player) {
                    Runnable refresh = () -> {
                        if (player.isValid() && Bukkit.isOwnedByCurrentRegion(player) && canRefresh(player)) {
                            player.updateInventory();
                        }
                    };
                    SafeScheduler.runEntityOrNow(org.bukkit.Bukkit.getPluginManager().getPlugin("CraftEngine"), player, refresh);
                }
            }
        }
    }
}
