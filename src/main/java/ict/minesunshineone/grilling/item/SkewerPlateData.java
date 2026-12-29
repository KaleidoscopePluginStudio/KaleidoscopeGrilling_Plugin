package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SkewerPlateRules;
import ict.minesunshineone.grilling.recipe.SkewerVisualRules;
import ict.minesunshineone.grilling.recipe.SkewerDataFood;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.item.PlacementTooltips;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class SkewerPlateData {
    public static final String ID = "kaleidoscope_grilling:skewer_plate";
    static final Key PLATE = Key.of(ID);
    private SkewerPlateData() { }
    public static boolean plate(ItemStack stack) { return PLATE.equals(Items.key(stack)); }
    public static boolean skewer(ItemStack stack, KaleidoscopeGrillingPlugin plugin) {
        return skewer(stack, Items.key(stack), plugin);
    }
    static boolean skewer(ItemStack stack, Key id, KaleidoscopeGrillingPlugin plugin) {
        return !PLATE.equals(id) && (SkewerData.intrinsic(id) || plugin.skewers().skewer(stack, id));
    }
    public static List<ItemStack> read(ItemStack plate, KaleidoscopeGrillingPlugin plugin) {
        if (!plate(plate) || plate.getAmount() != 1) throw new IllegalArgumentException("Expected one packed plate");
        var container = GrillingItemComponents.getContainer(plate);
        List<ItemStack> contents = container == null ? List.of() : container.stream().filter(item -> !item.isEmpty()).toList();
        if (plate.serializeAsBytes().length > 2_097_152) throw new IllegalArgumentException("Skewer plate data is too large");
        validate(contents, plugin);
        return contents.stream().map(ItemStack::asOne).toList();
    }
    private static void validate(List<ItemStack> values, KaleidoscopeGrillingPlugin plugin) {
        if (values.size() > SkewerPlateRules.CAPACITY) throw new IllegalArgumentException("Overfilled skewer plate");
        for (ItemStack item : values) {
            Key id = Items.key(item);
            if (item.getAmount() != 1 || !skewer(item, id, plugin)) throw new IllegalArgumentException("Invalid skewer plate contents");
            // A newly seeded plate must also be readable before CE changes the world.
            if (SkewerData.secretKey(id)) SkewerData.effective(item);
        }
    }
    public static int highest(List<ItemStack> values) {
        return SkewerPlateRules.highest(values.stream().map(item -> { var food = SkewerDataFood.food(item); return food == null ? Integer.MIN_VALUE : food.nutrition(); }).toList());
    }
    public static ItemStack create(List<ItemStack> values, KaleidoscopeGrillingPlugin plugin) {
        ItemStack base = Items.create(ID, 1); return base == null ? null : write(base, values, plugin);
    }
    public static ItemStack write(ItemStack base, List<ItemStack> values, KaleidoscopeGrillingPlugin plugin) {
        validate(values, plugin); List<Component> custom = customLore(base); ItemStack result = base.asOne();
        long generation=plugin.contentGeneration();
        values = values.stream().map(ItemStack::asOne).toList();
        for (var value : values) {
            if (SkewerData.intrinsic(Items.key(value))) SkewerData.upgradePlacementHint(value);
            plugin.skewerVisuals().refresh(value);
        }
        GrillingItemComponents.setContainer(result, values);
        int selected = highest(values); var food = selected < 0 ? null : SkewerDataFood.food(values.get(selected));
        var item = ItemStackUtils.wrap(result);
        GrillingItemComponents.setNutrition(item, food == null ? 1 : food.nutrition(), food == null ? 0 : food.saturation(),
                plugin.getConfig().getBoolean("skewers.allow-full-hunger", true));
        result = (ItemStack) item.platformItem();
        var previous=GrillingItemComponents.getCustomModelData(result);var data=plugin.skewerVisuals().plateData(values,generation);
        GrillingItemComponents.setCustomModelData(result,
                SkewerVisualRules.prefix(previous==null?List.of():previous.floats(),data.floats()),
                previous==null?List.of():previous.flags(),
                SkewerVisualRules.prefix(previous==null?List.of():previous.strings(),data.strings()),
                SkewerVisualRules.prefix(previous==null?List.of():previous.colors(),data.colors()));
        plugin.skewerVisuals().markPlate(result,data);
        List<Component> lore = new ArrayList<>();
        lore.add(Component.translatable("tooltip.kaleidoscope_grilling.skewer_plate.count", Component.text(values.size()), Component.text(SkewerPlateRules.CAPACITY)).color(NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.translatable("tooltip.kaleidoscope_grilling.skewer_plate.use").color(NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.translatable(PlacementTooltips.KEY_PLACEABLE).color(NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, true));
        for (ItemStack skewer : values) lore.add(Component.text("- ", NamedTextColor.DARK_GRAY).append(GrillingItemComponents.effectiveName(skewer)).decoration(TextDecoration.ITALIC, false));
        lore.addAll(custom);
        result.editMeta(meta -> meta.lore(lore));
        if (result.serializeAsBytes().length > 2_097_152) throw new IllegalArgumentException("Skewer plate data is too large");
        return result;
    }
    private static List<Component> customLore(ItemStack stack) {
        var lore = stack.getItemMeta().lore(); if (lore == null) return List.of();
        boolean generated = lore.size() >= 3
                && isTranslation(lore.get(0), "tooltip.kaleidoscope_grilling.skewer_plate.count")
                && isTranslation(lore.get(1), "tooltip.kaleidoscope_grilling.skewer_plate.use")
                && placementHint(lore.get(2));
        if (!generated) {
            List<Component> filtered = new ArrayList<>(lore);
            filtered.removeIf(SkewerPlateData::placementHint);
            return List.copyOf(filtered);
        }
        var container = GrillingItemComponents.getContainer(stack); int size = container == null ? 0 : (int) container.stream().filter(item -> !item.isEmpty()).count();
        return List.copyOf(lore.subList(Math.min(lore.size(), 3 + size), lore.size()));
    }
    private static boolean placementHint(Component line) {
        return isTranslation(line, PlacementTooltips.KEY_PLACEABLE)
                || isTranslation(line, PlacementTooltips.KEY_PLACEABLE_SNEAK)
                || isTranslation(line, "tooltip.kaleidoscope_grilling.skewer_plate.place");
    }
    private static boolean isTranslation(Component component, String key) {
        return component instanceof net.kyori.adventure.text.TranslatableComponent line && line.key().equals(key);
    }
    public static ItemStack template(ItemStack packed) {
        ItemStack result = packed.asOne(); List<Component> lore = customLore(result);
        result.editMeta(meta -> meta.lore(lore.isEmpty() ? null : lore)); GrillingItemComponents.unsetContainer(result); return result;
    }
}
