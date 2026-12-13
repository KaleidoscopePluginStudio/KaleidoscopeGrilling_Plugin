package ict.minesunshineone.grilling.block.entity.render;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.kaleidoscope.lib.scheduler.ClientTickService;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Compatibility facade for callers compiled against the original dispatcher. */
@Deprecated
public final class PlayerTickDispatcher {
    private PlayerTickDispatcher() { }

    public static AutoCloseable register(Plugin plugin, BooleanSupplier hasWork, Consumer<Player> onTick,
                                         Consumer<Player> onQuit) {
        return ClientTickService.register(plugin, hasWork, onTick, onQuit);
    }
}
