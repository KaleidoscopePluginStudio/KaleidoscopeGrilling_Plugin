package ict.minesunshineone.grilling.block.behavior;

import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.Property;

/** Local to one sapling growth attempt: never share CE properties or states across reloads. */
final class PepperLeafPalette {
    private static final int MAX_DISTANCE = 7;
    private final ImmutableBlockState base;
    private final Property<Integer> distance;
    private final Property<Boolean> pepper;
    private final ImmutableBlockState[] states = new ImmutableBlockState[MAX_DISTANCE * 2];

    PepperLeafPalette(ImmutableBlockState base) {
        this.base = base;
        distance = base.getProperty("distance");
        pepper = base.getProperty("has_pepper");
    }

    ImmutableBlockState get(int steps, boolean fruit) {
        if (steps < 1 || steps > MAX_DISTANCE) throw new IllegalArgumentException("Invalid leaf distance: " + steps);
        int index = (steps - 1) * 2 + (fruit ? 1 : 0);
        ImmutableBlockState state = states[index];
        if (state == null) {
            // Inherit persistent, waterlogged and any pack-specific defaults exactly as before.
            state = base.with(distance, steps).with(pepper, fruit);
            states[index] = state;
        }
        return state;
    }
}
