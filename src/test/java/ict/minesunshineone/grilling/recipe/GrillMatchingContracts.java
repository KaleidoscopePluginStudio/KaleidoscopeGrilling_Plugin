package ict.minesunshineone.grilling.recipe;

import ict.minesunshineone.grilling.item.SkewerItemContracts;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Executors;
import net.kaleidoscope.lib.recipe.StationRecipe;

/** Direct JVM entry point; no server, registry, or plugin instance required. */
public final class GrillMatchingContracts {
    private GrillMatchingContracts() { }

    public static void main(String[] args) throws Exception {
        run();
        System.out.println("GrillMatchingContracts: ALL PASSED");
    }

    public static void run() throws Exception {
        compareWithStationMatching();
        snapshotIsolation();
        seasoningEffects();
        SkewerItemContracts.run();
    }

    private static StationRecipe recipe(String id, Set<String> choices) {
        return new StationRecipe(id, "grill", List.of(choices), "test:" + id, 1, 20, "", "");
    }

    private static void compareWithStationMatching() {
        var random = new Random(257);
        for (int round = 0; round < 100; round++) {
            var recipes = new ArrayList<StationRecipe>();
            recipes.add(new StationRecipe("multi", "grill", List.of(Set.of("a"), Set.of("a")), "other", 1, 20, "", ""));
            for (int i = 0; i < 40; i++) {
                var choices = new HashSet<String>();
                int size = 1 + random.nextInt(8);
                for (int j = 0; j < size; j++) choices.add("test:" + random.nextInt(24));
                recipes.add(recipe("r" + i, choices));
            }
            var index = StationRecipe.singleInputIndex(recipes);
            // Independent baseline: RecipeBook's stable specificity sort and StationRecipe.matches.
            recipes.sort(Comparator.comparingInt(r -> r.ingredients().stream().mapToInt(Set::size).sum()));
            for (int i = -1; i <= 24; i++) {
                String id = i < 0 ? "a" : "test:" + i;
                var input = List.of(id);
                var expected = recipes.stream().filter(r -> r.matches(input)).findFirst().orElse(null);
                check(index.get(id) == expected, "station mismatch on " + id);
            }
        }
    }

    private static void snapshotIsolation() throws Exception {
        var broad = recipe("broad", Set.of("a", "b"));
        var first = recipe("first", Set.of("a"));
        var second = recipe("second", Set.of("a"));
        var source = List.of(broad, first, second);
        var counted = new AbstractList<StationRecipe>() {
            int reads;
            @Override public StationRecipe get(int i) { reads++; return source.get(i); }
            @Override public int size() { return source.size(); }
        };
        var index = StationRecipe.singleInputIndex(counted);
        check(index.get("a") == first, "narrower group, then first tie wins");
        int initial = counted.reads;
        for (int i = 0; i < 1000; i++) {
            check(index.get("b") == broad && index.get("missing") == null, "hit/miss");
        }
        check(initial > 0 && counted.reads == initial, "warm hit/miss rescanned recipes");
        var next = StationRecipe.singleInputIndex(List.of(second, first));
        check(next.get("a") == second && next.get("b") == null, "replacement and removal");
        check(StationRecipe.singleInputIndex(List.of()).get("a") == null, "empty reload");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var oldReader = pool.submit(() -> {
                for (int i = 0; i < 5000; i++) check(index.get("a") == first, "old reader");
            });
            var newReader = pool.submit(() -> {
                for (int i = 0; i < 5000; i++) check(next.get("a") == second, "new reader");
            });
            oldReader.get();
            newReader.get();
        }
    }

    private static void seasoningEffects() {
        var kinds = new HashMap<String, SeasoningIngredients.Ingredient>();
        for (String kind : List.of("speed", "strength", "duration", "totem", "vitality", "numbness", "none")) {
            kinds.put("test:" + kind, new SeasoningIngredients.Ingredient(kind, false, List.of(1, 2)));
        }
        var mixed = List.of("test:speed", "test:strength", "test:totem", "test:vitality", "test:duration",
                "test:speed", "test:none", "removed");
        check(SeasoningIngredients.Effects.count(mixed, kinds).equals(
                new SeasoningIngredients.Effects(1, 2, 1, 1, 1, 0)), "duplicate, neutral and removed ingredients");
        var full = new ArrayList<>(Collections.nCopies(4, "test:numbness"));
        full.addAll(Collections.nCopies(4, "test:duration"));
        var effects = SeasoningIngredients.Effects.count(full, kinds);
        check(effects.numbness() == 4 && SeasoningRules.multiplier(effects.duration()) == 4, "effect thresholds");
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }
}
