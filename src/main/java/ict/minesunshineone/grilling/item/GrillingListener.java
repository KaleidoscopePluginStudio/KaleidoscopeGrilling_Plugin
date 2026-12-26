package ict.minesunshineone.grilling.item;

import net.kaleidoscope.lib.recipe.ItemPolicy;

import net.kaleidoscope.lib.recipe.CraftingPolicy;
import net.kaleidoscope.lib.recipe.GameplaySettings;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.api.SkewerCompatApi;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.util.PreparedPlayerOutput;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SkewerDataFood;
import org.bukkit.entity.Player;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class GrillingListener implements Listener {
    private static final Set<String> QUALITY_EFFECT_FOODS=Set.of("kaleidoscope_grilling:sichuan_pepper","kaleidoscope_grilling:roasted_sweet_potato",
            "kaleidoscope_grilling:cold_houttuynia","kaleidoscope_grilling:pepper_honey","kaleidoscope_grilling:red_sweet_potato_porridge","kaleidoscope_grilling:sour_spicy_noodles");
    private final KaleidoscopeGrillingPlugin plugin;
    private final IngredientConsumption ingredientConsumption;
    private final Set<UUID> settling = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public GrillingListener(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; ingredientConsumption=new IngredientConsumption(plugin); }

    // Paper emits no air-use event for an empty main hand. Handle the resulting
    // offhand event, but don't dismantle a second skewer on a main-hand click's fallback packet.
    static boolean mayHandleSneakDisassembly(EquipmentSlot hand, boolean block, boolean mainEmpty, boolean mainOwnsBlock) {
        if (block) return hand == (mainOwnsBlock ? EquipmentSlot.OFF_HAND : EquipmentSlot.HAND);
        return hand == EquipmentSlot.HAND || hand == EquipmentSlot.OFF_HAND && mainEmpty;
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void thread(PlayerInteractEvent event) {
        boolean block = event.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (event.getHand() == null || event.getAction() != Action.RIGHT_CLICK_AIR && !block
                || event.useItemInHand() == Event.Result.DENY) return;
        Player player = event.getPlayer();
        if(!plugin.isEnabled()||!org.bukkit.Bukkit.isOwnedByCurrentRegion(player)||player.getGameMode()==org.bukkit.GameMode.SPECTATOR)return;
        boolean sneaking = player.isSneaking();
        if (!sneaking && (block || event.getHand() != EquipmentSlot.HAND)) return;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        ItemStack off = player.getInventory().getItemInOffHand();
        if (off.isEmpty()) return;
        String offId = Items.id(off);
        if (!sneaking && !offId.equals("minecraft:stick") && !offId.equals(GrillingKeys.UNFINISHED_SKEWER)
                && !(SkewerData.secretId(offId) && !SkewerData.cooked(off, offId))) return;
        // Keep both snapshots before any provider or transaction callbacks, not on unrelated clicks.
        ItemStack ingredient = player.getInventory().getItemInMainHand().clone();
        ItemStack offhand = off.clone();
        if (sneaking) {
            var mainKey = block ? Items.key(ingredient) : null;
            boolean mainOwnsBlock = block && (SkewerPlateData.PLATE.equals(mainKey)
                    || SkewerPlateData.skewer(ingredient, mainKey, plugin));
            if (!mayHandleSneakDisassembly(event.getHand(), block, ingredient.isEmpty(), mainOwnsBlock)) return;
            if (block) {
                String main = mainKey.asString();
                if (event.useInteractedBlock() == Event.Result.DENY || main.equals("kaleidoscope_grilling:skewer_recipe_book")
                        || main.equals("kaleidoscopecookery:recipe_item_no_recipe") || main.equals("kaleidoscopecookery:recipe_item_has_recipe")) return;
            }
            if (offId.equals(GrillingKeys.UNFINISHED_SKEWER) || plugin.skewers().raw(offhand, offId)
                    || SkewerData.secretId(offId) && !SkewerData.cooked(offhand, offId)) {
                event.setCancelled(true);
                List<ItemStack> stored;
                try { stored=SkewerData.raw(offhand); }
                catch(IllegalArgumentException invalid){invalid(player);return;}
                if (!stored.isEmpty()) {
                    var rewards=new ArrayList<>(stored);rewards.add(new ItemStack(org.bukkit.Material.STICK));
                    if(PreparedPlayerOutput.replaceHand(player,EquipmentSlot.OFF_HAND,offhand,offhand.asQuantity(offhand.getAmount()-1),rewards,plugin,
                            ()->sameContent(activation,generation)&&player.isSneaking(),()->sameContent(activation,generation)&&player.isSneaking()))
                        player.getWorld().playSound(player.getLocation(), "kaleidoscope_grilling:skewer_disassemble", .8f, 1);
                }
            }
            return;
        }
        if (!plugin.skewers().canSkewer(ingredient, player)) return;
        List<ItemStack> ingredients;
        try { ingredients=new ArrayList<>(SkewerData.raw(offhand)); }
        catch(IllegalArgumentException invalid){event.setCancelled(true);invalid(player);return;}
        if (ingredients.size() >= 3) return;
        if (ingredients.stream().anyMatch(SkewerCompatApi::forbiddenIngredient)) {
            event.setCancelled(true);
            invalid(player);
            return;
        }
        ingredients.add(ingredient.asOne());
        var recipe = plugin.skewers().match(ingredients);
        // Match before filtering: a disabled exact recipe must not become a secret skewer.
        String recipeId = recipe == null ? null : recipe.raw();
        String resultId = recipe != null ? recipe.result() : ingredients.size() == 3
                ? GrillingKeys.RAW_SECRET_SKEWER : GrillingKeys.UNFINISHED_SKEWER;
        if (!CraftingPolicy.allowed(recipeId, resultId)) { event.setCancelled(true); return; }
        ItemStack result = Items.create(resultId, 1);
        if (result == null) return;
        try { if (recipe == null || recipe.threadingResult().isEmpty()) {SkewerData.threadingVariants(offhand,result,ingredients.size());SkewerData.write(result, ingredients, ingredients.size() == 3 && recipe == null ? player : null,plugin);} }
        catch(IllegalArgumentException invalid){event.setCancelled(true);invalid(player);return;}
        int kept = offhand.getAmount() - (offId.equals("minecraft:stick") && player.getGameMode() == org.bukkit.GameMode.CREATIVE ? 0 : 1);
        var rewards=kept>0?List.of(offhand.asQuantity(kept)):List.<ItemStack>of();
        var nextMain=player.getGameMode()==org.bukkit.GameMode.CREATIVE?ingredient:ingredient.asQuantity(ingredient.getAmount()-1);
        event.setCancelled(true);
        if(!PreparedPlayerOutput.replaceHands(player,ingredient,offhand,nextMain,result,rewards,plugin,
                () -> sameContent(activation, generation) && !player.isSneaking() && CraftingPolicy.allowed(recipeId, resultId),
                () -> sameContent(activation, generation) && !player.isSneaking() && CraftingPolicy.allowed(recipeId, resultId))) return;
        if(recipe!=null||ingredients.size()>=3)plugin.advancements().award(player,"looking_the_part");
        player.getWorld().playSound(player.getLocation(),"kaleidoscope_grilling:action_success",.7f,1);
        player.sendMessage("穿串 " + ingredients.size() + "/3");
        event.setCancelled(true);
    }

    private boolean sameContent(long activation,long generation){return plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();}
    private static void invalid(Player player){player.sendActionBar(net.kyori.adventure.text.Component.text("串中数据无效，已保留原物品"));}

    public void settle(Player player){settle((LivingEntity)player);}
    public void settle(LivingEntity player) {
        UUID id = player.getUniqueId();
        if (!player.hasActiveItem() || !settling.add(id)) return;
        try { player.completeUsingActiveItem(); }
        finally { settling.remove(id); }
    }

    public void foodEffects(LivingEntity actor, ItemStack food) {
        String id = Items.id(food);
        boolean enabled = plugin.features().enabled("food-effects") && GameplaySettings.foodEnabled(id);
        if (enabled) plugin.effectProfiles().applyEffects(actor, effects(
                net.momirealms.craftengine.bukkit.util.ItemStackUtils.wrap(food), plugin), plugin.effects());
        // Nested consumption also returns containers. Its effects belong to each ingredient's provider.
        if (SkewerData.secret(food)) for (ItemStack ingredient : SkewerData.effective(food))
            if (SkewerDataFood.edible(ingredient)) ingredientConsumption.consume(actor, ingredient);
        if (!enabled || !ItemPolicy.special(id)) return;
        if (id.equals("kaleidoscope_grilling:ordinary_skewer")) plugin.effects().cursedSkewer(actor);
        if (id.equals("kaleidoscope_grilling:grilled_golden_skewer")) plugin.effects().goldenSkewer(actor);
    }

    static List<net.kaleidoscope.lib.effect.EffectProfiles.Effect> effects(net.momirealms.craftengine.core.item.Item item,KaleidoscopeGrillingPlugin plugin){
        String id=item.id().asString();
        if (!plugin.features().enabled("food-effects") || !GameplaySettings.foodEnabled(id)) return List.of();
        var effects=plugin.effectProfiles().effects(id,1);
        if(QUALITY_EFFECT_FOODS.contains(id)&&plugin.getServer().getPluginManager().isPluginEnabled("KaleidoscopeCookeryPlugin")){
            var tag=item.getSparrowTag("kaleidoscopecookery:dish_quality");
            int quality=tag instanceof net.momirealms.craftengine.libraries.nbt.CompoundTag data?data.getInt("quality",4):4;
            var qualities=net.kaleidoscope.cookery.recipe.DishQuality.values();
            if(quality>=0&&quality<qualities.length){
                double ratio=qualities[quality].ratio();
                effects=effects.stream().map(effect->new net.kaleidoscope.lib.effect.EffectProfiles.Effect(
                        effect.id(),(int)Math.round(effect.ticks()*ratio),effect.amplifier(),effect.probability())).toList();
            }
        }
        return effects;
    }

    public static boolean isHot(ItemStack food, LivingEntity actor) {
        return HotFoodData.hot(food, actor.getWorld());
    }

    public static void setHeat(ItemStack item, long expiry) {
        HotFoodData.heat(item, expiry);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void grillDrops(BlockBreakEvent event) {
        var block = event.getBlock();
        var state = net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.getCustomBlockState(block);
        if (state == null || !state.owner().value().id().asString().equals(GrillingKeys.GRILL)) {
            return;
        }
        var grill = ict.minesunshineone.grilling.api.OilPressApi.controller(
                block.getLocation(), ict.minesunshineone.grilling.block.entity.GrillController.class);
        if (grill != null) {
            grill.suppressDrops(!event.isDropItems());
            net.kaleidoscope.lib.scheduler.SafeScheduler.runRegion(
                    this.plugin, block.getLocation(), () -> grill.suppressDrops(false));
        }
    }

}
