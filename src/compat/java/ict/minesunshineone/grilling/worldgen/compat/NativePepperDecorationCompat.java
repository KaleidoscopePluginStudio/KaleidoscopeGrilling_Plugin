package ict.minesunshineone.grilling.worldgen.compat;

import java.util.function.Consumer;
import net.kaleidoscope.lib.world.compat.NativeFeatureWeave;

/** Delegates pepper/fortress decoration stage hooks to kaleidoscope-lib's shared NativeFeatureWeave. */
public final class NativePepperDecorationCompat implements AutoCloseable {
    private final AutoCloseable handle;

    public NativePepperDecorationCompat(int stage, Consumer<Object[]> callback) {
        this.handle = NativeFeatureWeave.registerStageCallback(stage, callback);
    }

    @Override
    public void close() {
        try {
            this.handle.close();
        } catch (Exception error) {
            if (error instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Cannot close pepper decoration hook", error);
        }
    }
}
