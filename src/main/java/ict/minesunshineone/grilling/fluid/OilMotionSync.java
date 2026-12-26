package ict.minesunshineone.grilling.fluid;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import net.kaleidoscope.lib.hud.ClientEnhancedHandshake;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

/** Owner-only oil contact leases. Input and movement stay on the normal player movement protocol. */
public final class OilMotionSync implements Listener, PluginMessageListener, AutoCloseable {
    private static final String OFFER = "oil_motion/offer/v1";
    private static final String ACK = ClientEnhancedHandshake.NAMESPACE + ":" + OFFER;
    private static final String STATE = "oil_motion/self/v1";
    private static final byte[] EMPTY = new byte[0];

    public record Contact(int entity, int x, int y, int z, float height) {
        byte[] encode() {
            return ByteBuffer.allocate(20).putInt(entity).putInt(x).putInt(y).putInt(z).putFloat(height).array();
        }
    }

    private static final class Session {
        final Player player;
        volatile ScheduledTask task;
        Contact last;
        int age;

        Session(Player player) {
            this.player = player;
        }
    }

    private final ClientEnhancedHandshake handshake = ClientEnhancedHandshake.instance();
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Plugin plugin;
    private final NativeOilWorld oils;
    private volatile boolean closed;

    public OilMotionSync(Plugin plugin, NativeOilWorld oils) {
        this.plugin = plugin;
        this.oils = oils;
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, ACK, this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        this.handshake.onEnhanced(plugin, this::offer);
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (this.handshake.isEnhanced(player)) {
                SafeScheduler.runEntity(plugin, player, () -> offer(player));
            }
        }
    }

    private void offer(Player player) {
        if (this.closed || !this.handshake.isEnhanced(player) || !player.isOnline()) return;
        UUID id = player.getUniqueId();
        boolean[] created = {false};
        this.sessions.compute(id, (key, previous) -> {
            if (this.closed) {
                return previous;
            }
            if (previous != null && previous.player == player) {
                return previous;
            }
            if (previous != null && previous.task != null) {
                previous.task.cancel();
            }
            created[0] = true;
            return new Session(player);
        });
        if (created[0] && !this.closed) {
            this.handshake.sendIfEnhanced(player, OFFER, EMPTY);
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] data) {
        if (this.closed || !ACK.equals(channel) || data == null || data.length != 0
                || !this.handshake.isEnhanced(player)) return;
        UUID id = player.getUniqueId();
        this.sessions.computeIfPresent(id, (key, session) -> {
            if (this.closed || session.player != player || session.task != null) {
                return session;
            }
            session.task = SafeScheduler.runEntityAtFixedRate(this.plugin, player, task -> {
                if (this.closed || this.sessions.get(id) != session || !this.handshake.isEnhanced(player) || !player.isOnline()) {
                    this.sessions.remove(id, session);
                    task.cancel();
                    return;
                }
                try {
                    update(session);
                } catch (RuntimeException | LinkageError failure) {
                    task.cancel();
                    this.sessions.remove(id, session);
                    this.plugin.getLogger().log(Level.WARNING, "Oil prediction stopped for " + id, failure);
                }
            }, () -> this.sessions.remove(id, session), 1, 1);
            return session;
        });
    }

    private void update(Session session) {
        Contact next = this.oils.contact(session.player);
        if (next == null && session.last == null) return;
        // Changes and exits immediately, otherwise refresh before the four-client-tick expiry.
        if (next != null && next.equals(session.last) && ++session.age < 2) return;
        session.last = next;
        session.age = 0;
        this.handshake.sendIfEnhanced(session.player, STATE, next == null ? EMPTY : next.encode());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void quit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Session session = this.sessions.get(player.getUniqueId());
        if (session != null && session.player == player && this.sessions.remove(player.getUniqueId(), session)
                && session.task != null) session.task.cancel();
    }

    @Override
    public void close() {
        this.closed = true;
        this.handshake.unregisterCallbacks(this.plugin);
        HandlerList.unregisterAll(this);
        this.plugin.getServer().getMessenger().unregisterIncomingPluginChannel(this.plugin, ACK, this);
        for (Session session : this.sessions.values()) {
            if (session.task != null) session.task.cancel();
        }
        this.sessions.clear();
    }
}
