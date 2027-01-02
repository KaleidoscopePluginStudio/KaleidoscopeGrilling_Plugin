package ict.minesunshineone.grilling.block.entity.render;

import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.block.DisplayTickSampling;
import net.kaleidoscope.lib.compat.PacketTransport;
import net.kaleidoscope.lib.scheduler.ClientTickService;
import net.kaleidoscope.lib.util.ChunkIndexedRegistry;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;

/** Block owners publish lock-free chunk snapshots; each player emits particles and sound packets on their own region. */
public final class GrillAmbience implements AutoCloseable {
    // Source Ogg: 1,363,968 samples at 48 kHz; checked against the bundled asset.
    public static final long LOOP_NANOS = 28_416_000_000L;

    private record SourceEntry(BlockPos pos, Source source) { }

    private final KaleidoscopeGrillingPlugin plugin;
    private final GrillSoundPackets sounds = new GrillSoundPackets();
    private final ChunkIndexedRegistry<SourceEntry> sources = new ChunkIndexedRegistry<>();
    private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final AutoCloseable tickHandle;
    private final AutoCloseable unloadHandle;
    private volatile boolean closed;

    private static final class Source {
        final Object owner;
        final int id = VirtualSoundEmitter.nextEntityId();
        final Object spawn;
        final Object remove;
        volatile boolean occupied;

        Source(Object owner, BlockPos pos, boolean occupied) {
            this.owner = owner;
            this.occupied = occupied;
            this.spawn = VirtualSoundEmitter.spawnPacket(this.id, pos.x() + 0.5, pos.y() + 0.35, pos.z() + 0.5);
            this.remove = VirtualSoundEmitter.removePacket(this.id);
        }
    }

    private static final class Playback {
        long seen;
        long next;

        Playback(long seen, long next) {
            this.seen = seen;
            this.next = next;
        }
    }

    private final class Session {
        final Player player;
        final net.momirealms.craftengine.core.entity.player.Player client;
        final Map<Source, Playback> playing = new HashMap<>();
        long frame;

        Session(Player player) {
            this.player = player;
            this.client = BukkitAdaptor.adapt(player);
        }

        void play(Source source, long now) {
            Playback clip = this.playing.get(source);
            if (clip == null) {
                PacketTransport.sendAll(this.client, List.of(source.spawn, GrillAmbience.this.sounds.play(this.client, source.id)));
                this.playing.put(source, new Playback(this.frame, now + LOOP_NANOS));
            } else {
                // shortcut: vanilla sound packets have no looping flag; clip joins depend on client ticks and network timing.
                clip.seen = this.frame;
                if (now - clip.next >= 0) {
                    PacketTransport.send(this.client, GrillAmbience.this.sounds.play(this.client, source.id));
                    clip.next = now + LOOP_NANOS;
                }
            }
        }

        void finish() {
            for (Iterator<Map.Entry<Source, Playback>> iterator = this.playing.entrySet().iterator(); iterator.hasNext(); ) {
                Map.Entry<Source, Playback> entry = iterator.next();
                if (entry.getValue().seen != this.frame) {
                    PacketTransport.send(this.client, entry.getKey().remove);
                    iterator.remove();
                }
            }
        }

        synchronized void stop() {
            for (Source source : this.playing.keySet()) {
                PacketTransport.send(this.client, source.remove);
            }
            this.playing.clear();
        }
    }

    public GrillAmbience(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
        this.unloadHandle = this.sources.registerWorldUnloadCleanup(plugin);
        this.tickHandle = ClientTickService.register(
                plugin,
                () -> !this.closed && (!this.sources.isEmpty() || !this.sessions.isEmpty()),
                this::tickPlayer,
                this::onQuit
        );
    }

    public void update(UUID worldId, BlockPos pos, Object owner, boolean lit, boolean occupied) {
        if (this.closed) {
            return;
        }
        long posKey = BlockPos.asLong(pos.x(), pos.y(), pos.z());
        World world = Bukkit.getWorld(worldId);
        if (lit) {
            if (world == null) {
                return;
            }
            synchronized (this.sources) {
                if (this.closed) {
                    return;
                }
                SourceEntry previous = this.sources.get(world, posKey);
                if (previous != null && previous.source.owner == owner) {
                    previous.source.occupied = occupied;
                    return;
                }
                this.sources.put(world, posKey, pos.x() >> 4, pos.z() >> 4,
                        new SourceEntry(pos, new Source(owner, pos, occupied)));
            }
        } else {
            synchronized (this.sources) {
                if (world == null) {
                    this.sources.removeWorld(worldId);
                    return;
                }
                SourceEntry previous = this.sources.get(world, posKey);
                if (previous != null && previous.source.owner == owner) {
                    this.sources.remove(worldId, posKey);
                }
            }
        }
    }

    private void stopSession(UUID playerId, Session existing) {
        synchronized (existing) {
            existing.stop();
        }
        this.sessions.remove(playerId, existing);
    }

    private void tickPlayer(Player player) {
        if (this.closed || !this.plugin.isEnabled() || !Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        UUID playerId = player.getUniqueId();
        Session existing = this.sessions.get(playerId);
        if (existing != null && existing.player != player) {
            stopSession(playerId, existing);
            existing = null;
        }
        if (this.sources.isEmpty(player.getWorld())) {
            if (existing != null) {
                stopSession(playerId, existing);
            }
            return;
        }
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        int x = (int) Math.floor(px);
        int y = (int) Math.floor(py);
        int z = (int) Math.floor(pz);
        boolean particles = plugin.features().enabled("grill-particles");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        @SuppressWarnings("unchecked")
        List<Source>[] audibleHolder = new List[1];

        this.sources.forEachInChunkRange(player, 2, entry -> {
            BlockPos pos = entry.pos;
            Source source = entry.source;
            if (particles) {
                emitParticles(player, pos, x, y, z, random);
            }
            if (source.occupied) {
                double dx = pos.x() + 0.5 - px;
                double dy = pos.y() + 0.35 - py;
                double dz = pos.z() + 0.5 - pz;
                if (dx * dx + dy * dy + dz * dz < 256) {
                    List<Source> list = audibleHolder[0];
                    if (list == null) {
                        list = new ArrayList<>(2);
                        audibleHolder[0] = list;
                    }
                    list.add(source);
                }
            }
        });
        List<Source> audible = audibleHolder[0];
        if (audible == null) {
            if (existing != null) {
                stopSession(playerId, existing);
            }
            return;
        }
        Session session = existing != null ? existing
                : this.sessions.compute(playerId, (id, old) -> old != null && old.player == player ? old : new Session(player));
        synchronized (session) {
            if (this.closed) {
                session.stop();
                this.sessions.remove(playerId, session);
                return;
            }
            session.frame++;
            long now = System.nanoTime();
            for (Source source : audible) {
                session.play(source, now);
            }
            session.finish();
        }
    }

    private static void emitParticles(Player player, BlockPos pos, int x, int y, int z, ThreadLocalRandom random) {
        int count = DisplayTickSampling.sample(pos.x() - x, pos.y() - y, pos.z() - z, random);
        for (int i = 0; i < count; i++) {
            if (random.nextInt(3) == 0) {
                player.spawnParticle(Particle.SMOKE,
                        pos.x() + 0.25 + random.nextDouble() * 0.5, pos.y() + 0.22,
                        pos.z() + 0.25 + random.nextDouble() * 0.5, 0, 0, 0.02, 0, 1);
            }
            if (random.nextInt(8) == 0) {
                player.spawnParticle(Particle.FLAME,
                        pos.x() + 0.3 + random.nextDouble() * 0.4, pos.y() + 0.18,
                        pos.z() + 0.3 + random.nextDouble() * 0.4, 0, 0, 0.01, 0, 1);
            }
        }
    }

    private void onQuit(Player player) {
        this.sessions.computeIfPresent(player.getUniqueId(), (key, session) -> session.player == player ? null : session);
    }

    @Override
    public void close() {
        this.closed = true;
        try {
            this.tickHandle.close();
        } catch (Exception ignored) { }
        try {
            this.unloadHandle.close();
        } catch (Exception ignored) { }
        this.sources.clear();
        this.sessions.values().forEach(Session::stop);
        this.sessions.clear();
    }
}
