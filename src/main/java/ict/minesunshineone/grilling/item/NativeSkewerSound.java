package ict.minesunshineone.grilling.item;

import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import net.kaleidoscope.lib.compat.CompatLoader;
import org.bukkit.entity.Player;

/** Main facade delegating skewer sound hooks to NativeSkewerSoundCompat. */
public final class NativeSkewerSound implements AutoCloseable {
    public interface Handle extends AutoCloseable {
        BiFunction<Object, Object, Object> start(Player actor);

        void stop(UUID actor, BiFunction<Object, Object, Object> handler);
    }

    private final Handle delegate;

    public NativeSkewerSound(Consumer<Throwable> errors) {
        this.delegate = CompatLoader.create(
                "ict.minesunshineone.grilling.item.compat.NativeSkewerSoundCompat",
                Handle.class,
                Consumer.class,
                errors);
    }

    public BiFunction<Object, Object, Object> start(Player actor) {
        return this.delegate.start(actor);
    }

    public void stop(UUID actor, BiFunction<Object, Object, Object> handler) {
        this.delegate.stop(actor, handler);
    }

    @Override
    public void close() {
        try {
            this.delegate.close();
        } catch (Exception error) {
            throw new IllegalStateException("Cannot close NativeSkewerSoundCompat", error);
        }
    }
}
