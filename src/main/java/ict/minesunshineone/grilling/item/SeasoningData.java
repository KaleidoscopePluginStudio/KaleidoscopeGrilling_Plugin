package ict.minesunshineone.grilling.item;

import net.kaleidoscope.lib.recipe.CraftingPolicy;

import ict.minesunshineone.grilling.GrillingKeys;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.item.PlacementTooltips;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SeasoningRules;
import ict.minesunshineone.grilling.recipe.SkewerVisualRules;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.component.DataComponentKeys;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import net.kaleidoscope.lib.recipe.GameplaySettings;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.*;

public final class SeasoningData {
    private static final NamespacedKey INGREDIENTS = new NamespacedKey("kaleidoscope_grilling", "seasoning");
    private static final NamespacedKey USES = new NamespacedKey("kaleidoscope_grilling", "seasoning_uses");
    private static final NamespacedKey VARIANT = new NamespacedKey("kaleidoscope_grilling", "seasoning_variant");
    private static final NamespacedKey LORE = new NamespacedKey("kaleidoscope_grilling", "seasoning_lore");
    private static final Key EMPTY = Key.of(GrillingKeys.EMPTY_SEASONING_BOTTLE);
    static final Key PENDING = Key.of(GrillingKeys.PENDING_SEASONING);
    private static final Key SPECIAL = Key.of(GrillingKeys.SPECIAL_SEASONING);
    private static final Set<Key> BOTTLES = Set.of(EMPTY, PENDING, SPECIAL);
    private SeasoningData() { }

    public static List<String> ingredients(ItemStack item) {
        String value = item.getPersistentDataContainer().getOrDefault(INGREDIENTS, PersistentDataType.STRING, "");
        if (value.isEmpty()) return List.of();
        if (value.length() > 4096) throw new IllegalArgumentException("Seasoning data is too large");
        List<String> result = List.of(value.split(",", -1));
        validate(result); return result;
    }

    public static void ingredients(ItemStack item, List<String> values) {
        validate(values);
        item.editMeta(meta -> meta.getPersistentDataContainer().set(INGREDIENTS, PersistentDataType.STRING, String.join(",", values)));
    }

    private static void validate(List<String> ingredients) {
        if (ingredients.size() > SeasoningRules.CAPACITY || ingredients.stream().anyMatch(id -> id == null || NamespacedKey.fromString(id) == null)) throw new IllegalArgumentException("Invalid seasoning ingredients");
    }
    public static boolean bottle(ItemStack item) { return BOTTLES.contains(Items.key(item)); }
    public static boolean hasData(ItemStack item) { return item.getPersistentDataContainer().has(INGREDIENTS); }
    public static boolean finished(ItemStack item) { return Items.key(item).equals(SPECIAL); }
    public static int used(ItemStack item) { return Math.clamp(item.getPersistentDataContainer().getOrDefault(USES, PersistentDataType.INTEGER, 0), 0, SeasoningRules.MAX_USES); }
    public static int variant(ItemStack item) { return Math.clamp(item.getPersistentDataContainer().getOrDefault(VARIANT, PersistentDataType.INTEGER, 0), 0, 7); }
    public static ItemStack append(ItemStack bottle, String ingredient, KaleidoscopeGrillingPlugin plugin) {
        Key id = Items.key(bottle);
        if (!BOTTLES.contains(id) || bottle.getAmount() != 1 || id.equals(SPECIAL)
                || !plugin.seasonings().accepts(ingredient)) return null;
        if (!canMix()) return null;
        List<String> values = new ArrayList<>(ingredients(bottle));
        if (values.size() >= SeasoningRules.CAPACITY) return null;
        values.add(ingredient);
        ItemStack result=bottle.asOne();ingredients(result,values);
        if (id.equals(EMPTY) && plugin.seasonings().hasBase(values)) {
            return makePending(result, plugin);
        }
        refresh(result, plugin); return result;
    }
    public static boolean canMix() {
        return CraftingPolicy.allowedResult(GrillingKeys.PENDING_SEASONING)
                && CraftingPolicy.allowedResult(GrillingKeys.SPECIAL_SEASONING);
    }

    public static ItemStack pending(ItemStack bottle, KaleidoscopeGrillingPlugin plugin) {
        if (!Items.key(bottle).equals(EMPTY) || bottle.getAmount() != 1 || !plugin.seasonings().hasBase(ingredients(bottle))) return null;
        return makePending(bottle, plugin);
    }
    private static ItemStack makePending(ItemStack bottle, KaleidoscopeGrillingPlugin plugin) {
        if (!CraftingPolicy.allowedResult(GrillingKeys.PENDING_SEASONING)) return null;
        ItemStack result = changeType(bottle, GrillingKeys.PENDING_SEASONING); if (result != null) refresh(result, plugin); return result;
    }
    private static ItemStack changeType(ItemStack original,String id){
        ItemStack defaults=Items.create(id,1);if(defaults==null)return null;List<Component> custom=customLore(original);var next=ItemStackUtils.wrap(original.asOne()).customId(Key.of(id));var base=ItemStackUtils.wrap(defaults);
        next.removeComponent("minecraft:damage");next.removeComponent("minecraft:max_damage");
        GrillingItemComponents.copyModel(base, next);
        for (Key key : List.of(DataComponentKeys.ITEM_NAME, DataComponentKeys.MAX_STACK_SIZE, DataComponentKeys.FOOD,
                DataComponentKeys.MAX_DAMAGE, DataComponentKeys.DAMAGE)) {
            GrillingItemComponents.copyComponent(base, next, key);
        }
        if (VersionHelper.isOrAbove1_21_2) {
            GrillingItemComponents.copyComponent(base, next, DataComponentKeys.CONSUMABLE);
            GrillingItemComponents.copyComponent(base, next, DataComponentKeys.USE_REMAINDER);
        }
        ItemStack result=(ItemStack)next.platformItem();result.editMeta(meta->{meta.lore(custom.isEmpty()?null:custom);meta.getPersistentDataContainer().remove(LORE);});return result;
    }
    public static ItemStack finish(ItemStack pending, KaleidoscopeGrillingPlugin plugin) {
        if (!Items.key(pending).equals(PENDING) || pending.getAmount() != 1) throw new IllegalArgumentException("Only one pending seasoning bottle can be shaken");
        List<String> values = ingredients(pending);
        ItemStack result = changeType(pending, GrillingKeys.SPECIAL_SEASONING);
        if (result == null) return null;
        ingredients(result, values);
        result.editMeta(meta -> { meta.getPersistentDataContainer().set(USES, PersistentDataType.INTEGER, 0);
            meta.getPersistentDataContainer().set(VARIANT, PersistentDataType.INTEGER, java.util.concurrent.ThreadLocalRandom.current().nextInt(8)); });
        refresh(result, plugin); return result;
    }
    public static ItemStack afterUse(ItemStack held, int affected, KaleidoscopeGrillingPlugin plugin) {
        if (!finished(held)||held.getAmount()!=1) throw new IllegalArgumentException("Only one finished seasoning has usage charges");
        int used = SeasoningRules.usedAfter(used(held), affected);
        if (used == SeasoningRules.MAX_USES)return emptied(held,plugin);
        ItemStack result = held.asOne();
        result.editMeta(meta -> meta.getPersistentDataContainer().set(USES, PersistentDataType.INTEGER, used));
        refresh(result, plugin); return result;
    }
    public static boolean clearable(ItemStack item) {
        Key id = Items.key(item);
        if (!BOTTLES.contains(id) || item.getAmount() != 1) return false;
        var values = ingredients(item); // Validate malformed data even for pending and finished bottles.
        return !id.equals(EMPTY) || !values.isEmpty();
    }
    public static ItemStack clear(ItemStack original, KaleidoscopeGrillingPlugin plugin) { return clearable(original) ? emptied(original, plugin) : null; }
    private static ItemStack emptied(ItemStack original, KaleidoscopeGrillingPlugin plugin) {
        ItemStack empty = changeType(original, GrillingKeys.EMPTY_SEASONING_BOTTLE); if (empty == null) return null;
        empty.editMeta(meta->{var tags=meta.getPersistentDataContainer();tags.remove(INGREDIENTS);tags.remove(USES);tags.remove(VARIANT);});refresh(empty,plugin);return empty;
    }
    public static void refresh(ItemStack item, KaleidoscopeGrillingPlugin plugin) {
        Key bottleId = Items.key(item);
        if (!BOTTLES.contains(bottleId)) return;
        boolean finished = bottleId.equals(SPECIAL);
        int used = used(item);
        List<Component> custom=customLore(item);
        List<String> ingredients = ingredients(item);
        List<Integer> colors = new ArrayList<>();
        for (String id : ingredients) colors.addAll(plugin.seasonings().colors(id));
        while (colors.size() < 16) colors.add(0xffffff);
        var wrapped = ItemStackUtils.wrap(item);
        var previous=GrillingItemComponents.getCustomModelData(item);
        List<Float> floats=SkewerVisualRules.prefix(previous==null?List.of():previous.floats(),List.of((float)ingredients.size(),(float)variant(item),(float)SeasoningRules.remainingLayers(used)));
        List<Integer> modelColors=SkewerVisualRules.prefix(previous==null?List.of():previous.colors(),colors);
        if (finished) { wrapped.setJavaComponent("minecraft:max_damage", SeasoningRules.MAX_USES); wrapped.setJavaComponent("minecraft:damage", used); }
        ItemStack display=(ItemStack)wrapped.platformItem();item.setItemMeta(display.getItemMeta());
        GrillingItemComponents.setCustomModelData(item,floats,previous==null?List.of():previous.flags(),previous==null?List.of():previous.strings(),modelColors);
        List<Component> generated = new ArrayList<>();
        boolean isPending = bottleId.equals(PENDING);
        if (finished) {
            generated.add(Component.text("剩余调味次数：" + (SeasoningRules.MAX_USES - used) + "/16", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        } else {
            generated.add(Component.text("调料：" + ingredients.size() + "/8", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            if (!ingredients.isEmpty()) {
                boolean complete = ingredients.containsAll(plugin.seasonings().bases());
                generated.add(Component.text(complete ? "拿起后持续右键4秒摇匀" : "需要青椒粉、花椒和洋葱粉三种基料",
                        complete ? NamedTextColor.YELLOW : NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
            }
        }
        for (String id : ingredients) {
            ItemStack ingredient = Items.create(id, 1);
            generated.add(Component.text("- ", NamedTextColor.DARK_GRAY)
                    .append(ingredient == null ? Component.text(id) : GrillingItemComponents.effectiveName(ingredient))
                    .decoration(TextDecoration.ITALIC, false));
        }
        String placeKey = isPending ? PlacementTooltips.KEY_PLACEABLE_SNEAK : PlacementTooltips.KEY_PLACEABLE;
        generated.add(Component.translatable(placeKey).color(NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, true));
        List<Component> combined = new ArrayList<>(generated);
        combined.addAll(custom);
        item.editMeta(meta -> meta.lore(combined));
        String marker = String.join("\n", item.getItemMeta().lore().subList(0, generated.size()).stream().map(GsonComponentSerializer.gson()::serialize).toList());
        GrillingItemComponents.editPdc(item, tags -> tags.set(LORE, PersistentDataType.STRING, marker));
    }

    private static boolean isDefaultSeasoningHint(Component line) {
        if (!(line instanceof TranslatableComponent translated)) {
            return false;
        }
        String key = translated.key();
        return key.equals("tooltip.kaleidoscope_grilling.seasoning.place_and_shake")
                || key.equals(PlacementTooltips.KEY_PLACEABLE)
                || key.equals(PlacementTooltips.KEY_PLACEABLE_SNEAK);
    }

    private static List<Component> customLore(ItemStack item){
        var lore=item.getItemMeta().lore();if(lore==null)return List.of();var remaining=new ArrayList<>(lore);String marker=item.getPersistentDataContainer().get(LORE,PersistentDataType.STRING);
        if(marker!=null){
            if(marker.length()>262144)return remaining;var owned=marker.split("\n",-1);if(owned.length>16)return remaining;
            var encoded=new ArrayList<>(remaining.stream().map(GsonComponentSerializer.gson()::serialize).toList());for(String line:owned){int index=encoded.indexOf(line);if(index>=0){encoded.remove(index);remaining.remove(index);}}return remaining;
        }
        remaining.removeIf(SeasoningData::isDefaultSeasoningHint);
        if(remaining.isEmpty()||!(remaining.getFirst() instanceof TextComponent first)||!NamedTextColor.GRAY.equals(first.color())||first.decoration(TextDecoration.ITALIC)!=TextDecoration.State.FALSE)return remaining;
        int header,count;String text=first.content();
        if(text.matches("调料：[0-8]/8")){header=2;count=Character.digit(text.charAt(3),10);if(remaining.size()<2||!(remaining.get(1) instanceof TextComponent second)||!Set.of("拿起后持续右键4秒摇匀","需要青椒粉、花椒和洋葱粉三种基料").contains(second.content()))return remaining;}
        else if(text.matches("剩余调味次数：(1[0-6]|[0-9])/16")){header=1;count=ingredients(item).size();}
        else return remaining;
        if(remaining.size()<header+count)return remaining;
        for(int index=header;index<header+count;index++)if(!(remaining.get(index) instanceof TextComponent line)||!line.content().equals("- ")||!NamedTextColor.DARK_GRAY.equals(line.color())||line.decoration(TextDecoration.ITALIC)!=TextDecoration.State.FALSE)return remaining;
        return List.copyOf(remaining.subList(header+count,remaining.size()));
    }

    public static void apply(LivingEntity player, ItemStack food, KaleidoscopeGrillingPlugin plugin) {
        var effects = plugin.seasonings().effects(ingredients(food));
        int multiplier = SeasoningRules.multiplier(effects.duration());
        var settings = plugin.parameters();
        int duration = settings.effectTicks() * multiplier;
        apply(player, effects.speed(), PotionEffectType.SPEED, duration);
        apply(player, effects.strength(), PotionEffectType.STRENGTH, duration);
        long totem = effects.totem();
        if (totem > 0 && GameplaySettings.effectAllowed("kaleidoscope_grilling:heavy_metal")) {
            if(plugin.effects().has(player.getUniqueId(), "kaleidoscope_grilling:heavy_metal_poisoning"))plugin.advancements().award(player,"metal_tolerance_failed");
            else plugin.effects().apply(player, "kaleidoscope_grilling:heavy_metal", duration, SeasoningRules.amplifier(totem));
        }
        long dragon = effects.vitality();
        if (dragon > 0 && GameplaySettings.effectAllowed("kaleidoscope_grilling:dragon_blood")) plugin.effects().apply(player, "kaleidoscope_grilling:dragon_blood", duration, SeasoningRules.amplifier(dragon));
        if (effects.numbness() >= settings.numbThreshold() && GameplaySettings.effectAllowed("kaleidoscope_grilling:numb"))
            plugin.effects().apply(player, "kaleidoscope_grilling:numb", settings.numbTicks() * multiplier, 0);
    }

    private static void apply(LivingEntity player, long count, PotionEffectType type, int duration) {
        if (count > 0 && GameplaySettings.effectAllowed(type.getKey().asString())) player.addPotionEffect(new PotionEffect(type, duration, SeasoningRules.amplifier(count)));
    }
}
