package ict.minesunshineone.grilling.fluid.compat;

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.block.state.BlockState;

/** 26.4 tracks each holder directly and applies drag, currents and fall distance from Fluid.Properties. */
final class NativeOilPhysics26_4 implements NativeOilPhysicsHandle {
    private final Set<Object> oils = Collections.newSetFromMap(new IdentityHashMap<>());
    private final NativeOilPathHook paths;
    private volatile boolean active;
    private boolean bound;

    NativeOilPhysics26_4(Map<String, NativeOilRegistry.Pair> pairs) {
        for (var pair : pairs.values()) {
            if (pair.source() != pair.flowing() || !oils.add(pair.source())) {
                throw new IllegalArgumentException("Invalid unified fluid registration");
            }
        }
        paths = NativeOilPathHook.install("MC 26.4");
    }

    @Override public void bindPathStates(Collection<?> values) {
        Map<Object, Boolean> states = new IdentityHashMap<>();
        for (Object value : values) {
            if (!(value instanceof BlockState state) || !oils.contains(state.getFluidState().getType())
                    || states.put(state, true) != null) throw new IllegalArgumentException("Invalid oil state");
        }
        if (states.size() != 48) throw new IllegalArgumentException("Expected all 48 oil levels");
        try {
            if (paths != null) paths.bind(Collections.unmodifiableMap(states));
            bound = true;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind oil path states", error);
        }
    }

    @Override public void enabled(boolean value) {
        active = value && bound;
        if (paths != null) paths.enabled(active);
    }
    @Override public boolean ready() { return active; }
    @Override public boolean pathfindingReady() { return active && paths != null && paths.ready(); }
    // No parallel UUID cache: contact() checks the loaded foot cell and exact surface height.
    @Override public boolean tracked(UUID id) { return active; }
    @Override public void forget(UUID id) { }
    @Override public void close() {
        active = false;
        bound = false;
        if (paths != null) paths.close();
    }
}
