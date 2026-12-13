package ict.minesunshineone.grilling.block.behavior;

import ict.minesunshineone.grilling.crop.PepperTreePlan;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.momirealms.craftengine.core.block.BlockStateVariantProvider;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.BooleanProperty;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.registry.Holder;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/** Standalone offline contract against CE 26.11, without a Bukkit server. */
public final class PepperLeafContracts {
    private static BlockStateVariantProvider definition() throws ReflectiveOperationException {
        // CE's state factory constructor is package-private. No registry or platform calls are needed.
        var ctor = ImmutableBlockState.class.getDeclaredConstructor(Holder.Reference.class,
                BlockStateVariantProvider.class, Reference2ObjectArrayMap.class);
        ctor.setAccessible(true);
        return new BlockStateVariantProvider(null, (owner, provider, properties) -> {
            try {
                return ctor.newInstance(owner, provider, properties);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }, Map.of("distance", IntegerProperty.create("distance", 1, 7, 7),
                "persistent", BooleanProperty.create("persistent", false),
                "waterlogged", BooleanProperty.create("waterlogged", false),
                "has_pepper", BooleanProperty.create("has_pepper", false)));
    }

    private static ImmutableBlockState original(ImmutableBlockState base, int distance, boolean fruit) {
        return base.with(base.<Integer>getProperty("distance"), distance)
                .with(base.<Boolean>getProperty("has_pepper"), fruit);
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        var provider = definition();
        if (provider.states().size() != 56) throw new AssertionError("leaf domain");
        for (var base : provider.states()) {
            var palette = new PepperLeafPalette(base);
            for (int d = 1; d <= 7; d++) {
                for (boolean fruit : new boolean[]{false, true}) {
                    var expected = original(base, d, fruit);
                    if (palette.get(d, fruit) != expected || palette.get(d, fruit) != expected)
                        throw new AssertionError("leaf state changed");
                }
            }
        }
        var base = definition().getDefaultState(); // new property identities after a reload
        var slots = PepperLeafPalette.class.getDeclaredField("states");
        slots.setAccessible(true);
        var random = new Random(2611);
        int leaves = 0, resolutions = 0;
        for (int i = 0; i < 1000; i++) {
            var plan = PepperTreePlan.create(random::nextInt, random::nextFloat, y -> true,
                    pos -> true, true);
            var palette = new PepperLeafPalette(base);
            for (var cell : plan) {
                if (cell.log()) continue;
                leaves++;
                if (palette.get(cell.distance(), cell.pepper()) != original(base, cell.distance(), cell.pepper()))
                    throw new AssertionError("stale or incorrect leaf state");
            }
            long filled = Arrays.stream((ImmutableBlockState[]) slots.get(palette)).filter(Objects::nonNull).count();
            if (filled == 0 || filled > 4) throw new AssertionError("unexpected palette size: " + filled);
            resolutions += (int) filled;
        }
        System.out.printf("PepperLeafContracts: 56 x 14 transitions; 1000 plans, %d leaves, %d palette entries%n",
                leaves, resolutions);
    }
}
