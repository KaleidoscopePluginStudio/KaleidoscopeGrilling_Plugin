package ict.minesunshineone.grilling.recipe;

import java.util.*;
import java.util.function.BiPredicate;

/** The source reserves inventory slots in order; it does not backtrack overlapping selectors. */
public final class SkewerBookRules {
    private SkewerBookRules() { }
    public record Reservation(Map<Integer, Integer> amounts, List<Integer> slots, int missing) {
        public Reservation { amounts = Map.copyOf(amounts); slots = List.copyOf(slots); }
        public boolean complete() { return missing < 0; }
    }
    private static final int STORAGE_SLOTS = 36;

    public static Reservation reserve(List<Set<String>> ingredients, List<String> inventory, List<Integer> counts, int selected) {
        if (ingredients.isEmpty() || ingredients.size() > 3 || inventory.size() != counts.size() || inventory.isEmpty())
            throw new IllegalArgumentException("Invalid skewer recipe inventory");
        return reserve(ingredients.size(), inventory.size(), counts, selected,
                (ingredient, slot) -> ingredients.get(ingredient).contains(inventory.get(slot)));
    }
    public static Reservation reserve(int ingredientCount, int inventorySize, List<Integer> counts, int selected,
                                      BiPredicate<Integer, Integer> matcher) {
        if (ingredientCount < 1 || ingredientCount > 3 || inventorySize != counts.size() || inventorySize < 1)
            throw new IllegalArgumentException("Invalid skewer recipe inventory");
        int scanLimit = Math.min(inventorySize, STORAGE_SLOTS);
        Map<Integer, Integer> reserved = new LinkedHashMap<>();
        List<Integer> matchedSlots = new ArrayList<>(ingredientCount);
        for (int ingredient = 0; ingredient < ingredientCount; ingredient++) {
            boolean found = false;
            for (int slot = 0; slot < scanLimit; slot++) {
                if (slot == selected) continue;
                int taken = reserved.getOrDefault(slot, 0);
                if (counts.get(slot) > taken && matcher.test(ingredient, slot)) {
                    reserved.put(slot, taken + 1);
                    matchedSlots.add(slot);
                    found = true;
                    break;
                }
            }
            if (!found) return new Reservation(Map.of(), List.of(), ingredient);
        }
        return new Reservation(reserved, matchedSlots, -1);
    }
}
