package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.recipe.CookerySeasoningState;
import io.papermc.paper.persistence.PersistentDataContainerView;
import net.kaleidoscope.lib.effect.HotFoodRules;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/** Heat metadata is independent of food/seasoning data and ordinary custom item components. */
public final class HotFoodData {
    private static final NamespacedKey HEAT = new NamespacedKey("kaleidoscope_grilling", "hot_until");
    private static final long LEGACY_MILLIS = 100_000_000_000L;
    public record Merge(ItemStack target, ItemStack carried, int moved) { }
    private HotFoodData() { }
    public static Long expiry(ItemStack item) {
        return item == null || item.isEmpty() ? null : readExpiry(item.getPersistentDataContainer());
    }
    static boolean hasHeat(PersistentDataContainerView data) {
        return data.has(HEAT);
    }
    static Long readExpiry(PersistentDataContainerView data) {
        return data.has(HEAT, PersistentDataType.LONG) ? data.get(HEAT, PersistentDataType.LONG) : null;
    }
    public static boolean hot(ItemStack item, World world) {
        return hot(expiry(item), world.getGameTime(), System.currentTimeMillis());
    }
    private static boolean hot(Long until, long ticks, long millis) { return until != null && until > (until > LEGACY_MILLIS ? millis : ticks); }
    public static long remaining(ItemStack item, World world) {
        return remaining(expiry(item), world.getGameTime(), System.currentTimeMillis());
    }
    private static long remaining(Long until, long ticks, long millis) { return !hot(until, ticks, millis) ? 0 : until > LEGACY_MILLIS ? (until - millis) / 50 : until - ticks; }
    public static void heat(ItemStack item, long until) { item.editMeta(meta -> meta.getPersistentDataContainer().set(HEAT, PersistentDataType.LONG, CookerySeasoningState.bucketHeat(until))); }
    public static boolean clearExpired(ItemStack item, World world) {
        return item != null && !item.isEmpty() && clearExpired(item, world, item.getPersistentDataContainer());
    }
    static boolean clearExpired(ItemStack item, World world, PersistentDataContainerView data) {
        if (!data.has(HEAT)) return false;
        Long until = readExpiry(data);
        // Malformed legacy keys still need removal. Never retain a PDC view across editMeta.
        if (until != null && hot(until, world.getGameTime(), System.currentTimeMillis())) return false;
        item.editMeta(meta -> meta.getPersistentDataContainer().remove(HEAT));
        return true;
    }
    public static boolean sameForMerge(ItemStack target, ItemStack source, World world) {
        if (!comparable(target, source)) return false;
        return compatible(target, source, expiry(target), expiry(source), world.getGameTime(), System.currentTimeMillis());
    }
    static boolean comparable(ItemStack target, ItemStack source) {
        return target != null && source != null && !target.isEmpty() && !source.isEmpty() && target.getType() == source.getType();
    }
    private static boolean compatible(ItemStack target, ItemStack source, Long left, Long right, long ticks, long millis) {
        if (hot(left, ticks, millis) != hot(right, ticks, millis)) return false;
        ItemStack first = target.asOne(), second = source.asOne();
        SkewerData.stripMergeIgnored(first, HEAT);
        SkewerData.stripMergeIgnored(second, HEAT);
        return first.isSimilar(second);
    }
    public static Merge merge(ItemStack target, ItemStack carried, World world) {
        if (!comparable(target, carried)) return null;
        long now = world.getGameTime(), millis = System.currentTimeMillis();
        Long left = expiry(target), right = expiry(carried);
        if (!compatible(target, carried, left, right, now, millis)) return null;
        int moved = Math.min(target.getMaxStackSize() - target.getAmount(), carried.getAmount());
        if (moved <= 0) return new Merge(target.clone(), carried.clone(), 0);
        ItemStack result = target.clone(), remainder = carried.clone();
        if (hot(left, now, millis)) {
            long heat = HotFoodRules.averageHeat(remaining(left, now, millis), target.getAmount(), remaining(right, now, millis), moved);
            heat(result, Math.addExact(now, heat));
        }
        result.add(moved); remainder.subtract(moved); return new Merge(result, remainder, moved);
    }
}
