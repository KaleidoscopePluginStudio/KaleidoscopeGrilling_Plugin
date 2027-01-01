package ict.minesunshineone.grilling.block.entity.render;

import net.kaleidoscope.lib.compat.PacketTransport;
import net.kaleidoscope.lib.scheduler.ClientTickService;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import net.kaleidoscope.lib.block.DisplayTickSampling;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

/** Block owners publish lock-free chunk snapshots; each player emits particles and sound packets on their own region. */
public final class GrillAmbience implements AutoCloseable {
    // Source Ogg: 1,363,968 samples at 48 kHz; checked against the bundled asset.
    public static final long LOOP_NANOS = 28_416_000_000L;

    private static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(
                new Long2ObjectOpenHashMap<>(0),
                Integer.MAX_VALUE,
                Integer.MIN_VALUE,
                Integer.MAX_VALUE,
                Integer.MIN_VALUE
        );

        final Long2ObjectOpenHashMap<SourceEntry[]> chunks;
        final int minCx;
        final int maxCx;
        final int minCz;
        final int maxCz;

        Snapshot(Long2ObjectOpenHashMap<SourceEntry[]> chunks, int minCx, int maxCx, int minCz, int maxCz) {
            this.chunks = chunks;
            this.minCx = minCx;
            this.maxCx = maxCx;
            this.minCz = minCz;
            this.maxCz = maxCz;
        }
    }

    private record SourceEntry(BlockPos pos, Source source) { }

    private static final class WorldState {
        final Long2ObjectOpenHashMap<Map<BlockPos, Source>> mutable = new Long2ObjectOpenHashMap<>();
        volatile Snapshot snapshot = Snapshot.EMPTY;
        volatile boolean dirty;
    }

    private final KaleidoscopeGrillingPlugin plugin;
    private final GrillSoundPackets sounds = new GrillSoundPackets();
    private final ConcurrentMap<UUID, WorldState> worlds = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final AtomicInteger activeCount = new AtomicInteger();
    private final AutoCloseable tickHandle;
    private volatile boolean closed;

    private static final class Source {
        final Object owner;
        final int id = EntityUtils.ENTITY_COUNTER.incrementAndGet();
        final Object spawn;
        final Object remove;
        volatile boolean occupied;

        Source(Object owner, BlockPos pos, boolean occupied) {
            this.owner = owner;
            this.occupied = occupied;
            this.spawn = ClientboundAddEntityPacketProxy.INSTANCE.newInstance(
                    this.id, UUID.randomUUID(), pos.x() + 0.5, pos.y() + 0.35, pos.z() + 0.5,
                    0, 0, EntityTypesProxy.ITEM_DISPLAY, 0, Vec3Proxy.ZERO, 0);
            IntArrayList ids = new IntArrayList();
            ids.add(this.id);
            this.remove = ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids);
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
        this.tickHandle = ClientTickService.register(
                plugin,
                () -> !this.closed && (this.activeCount.get() > 0 || !this.sessions.isEmpty()),
                this::tickPlayer,
                this::onQuit
        );
    }

    private static long chunk(int x, int z) {
        return (x & 0xffffffffL) | ((long) z << 32);
    }

    public void update(UUID world, BlockPos pos, Object owner, boolean lit, boolean occupied) {
        if (this.closed) {
            return;
        }
        WorldState state = lit
                ? this.worlds.computeIfAbsent(world, ignored -> new WorldState())
                : this.worlds.get(world);
        if (state == null) {
            return;
        }
        long key = chunk(pos.x() >> 4, pos.z() >> 4);
        int delta = 0;
        boolean rebuild = false;
        synchronized (state) {
            if (this.closed) {
                return;
            }
            Map<BlockPos, Source> positions = state.mutable.get(key);
            if (lit) {
                if (positions == null) {
                    positions = new HashMap<>(2);
                    state.mutable.put(key, positions);
                }
                Source previous = positions.get(pos);
                if (previous == null) {
                    positions.put(pos, new Source(owner, pos, occupied));
                    delta = 1;
                    rebuild = true;
                } else if (previous.owner != owner) {
                    positions.put(pos, new Source(owner, pos, occupied));
                    rebuild = true;
                } else {
                    previous.occupied = occupied;
                }
            } else if (positions != null) {
                Source previous = positions.get(pos);
                if (previous != null && previous.owner == owner && positions.remove(pos, previous)) {
                    delta = -1;
                    rebuild = true;
                    if (positions.isEmpty()) {
                        state.mutable.remove(key);
                    }
                }
            }
            if (rebuild) {
                state.dirty = true;
            }
        }
        if (delta != 0) {
            this.activeCount.addAndGet(delta);
        }
        if (this.closed) {
            this.worlds.clear();
        }
    }

    private static Snapshot snapshot(WorldState state) {
        if (!state.dirty) {
            return state.snapshot;
        }
        synchronized (state) {
            if (state.dirty) {
                state.snapshot = buildSnapshot(state.mutable);
                state.dirty = false;
            }
            return state.snapshot;
        }
    }

    private static Snapshot buildSnapshot(Long2ObjectOpenHashMap<Map<BlockPos, Source>> mutable) {
        if (mutable.isEmpty()) {
            return Snapshot.EMPTY;
        }
        Long2ObjectOpenHashMap<SourceEntry[]> chunks = new Long2ObjectOpenHashMap<>(mutable.size());
        int minCx = Integer.MAX_VALUE;
        int maxCx = Integer.MIN_VALUE;
        int minCz = Integer.MAX_VALUE;
        int maxCz = Integer.MIN_VALUE;
        ObjectIterator<Long2ObjectMap.Entry<Map<BlockPos, Source>>> iterator = mutable.long2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Long2ObjectMap.Entry<Map<BlockPos, Source>> entry = iterator.next();
            long key = entry.getLongKey();
            Map<BlockPos, Source> map = entry.getValue();
            SourceEntry[] array = new SourceEntry[map.size()];
            int idx = 0;
            for (Map.Entry<BlockPos, Source> item : map.entrySet()) {
                array[idx++] = new SourceEntry(item.getKey(), item.getValue());
            }
            chunks.put(key, array);
            int cx = (int) key;
            int cz = (int) (key >>> 32);
            if (cx < minCx) {
                minCx = cx;
            }
            if (cx > maxCx) {
                maxCx = cx;
            }
            if (cz < minCz) {
                minCz = cz;
            }
            if (cz > maxCz) {
                maxCz = cz;
            }
        }
        return new Snapshot(chunks, minCx, maxCx, minCz, maxCz);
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
        WorldState state = this.worlds.get(player.getWorld().getUID());
        Snapshot snap = state == null ? Snapshot.EMPTY : snapshot(state);
        Session existing = this.sessions.get(playerId);
        if (existing != null && existing.player != player) {
            stopSession(playerId, existing);
            existing = null;
        }
        if (snap.chunks.isEmpty()) {
            if (existing != null) {
                stopSession(playerId, existing);
            }
            return;
        }
        Location point = player.getLocation();
        int x = point.getBlockX();
        int y = point.getBlockY();
        int z = point.getBlockZ();
        int cMinX = (x - 31) >> 4;
        int cMaxX = (x + 31) >> 4;
        int cMinZ = (z - 31) >> 4;
        int cMaxZ = (z + 31) >> 4;
        if (cMaxX < snap.minCx || cMinX > snap.maxCx || cMaxZ < snap.minCz || cMinZ > snap.maxCz) {
            if (existing != null) {
                stopSession(playerId, existing);
            }
            return;
        }
        int startX = Math.max(cMinX, snap.minCx);
        int endX = Math.min(cMaxX, snap.maxCx);
        int startZ = Math.max(cMinZ, snap.minCz);
        int endZ = Math.min(cMaxZ, snap.maxCz);
        boolean particles = plugin.features().enabled("grill-particles");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double px = point.getX();
        double py = point.getY();
        double pz = point.getZ();
        List<Source> audible = null;

        for (int cx = startX; cx <= endX; cx++) {
            for (int cz = startZ; cz <= endZ; cz++) {
                long key = chunk(cx, cz);
                SourceEntry[] entries = snap.chunks.get(key);
                if (entries == null || !player.isChunkSent(key)) {
                    continue;
                }
                for (SourceEntry entry : entries) {
                    BlockPos pos = entry.pos;
                    Source source = entry.source;
                    if (particles) emitParticles(player, pos, x, y, z, random);
                    if (source.occupied) {
                        double dx = pos.x() + 0.5 - px;
                        double dy = pos.y() + 0.35 - py;
                        double dz = pos.z() + 0.5 - pz;
                        if (dx * dx + dy * dy + dz * dz < 256) {
                            if (audible == null) {
                                audible = new ArrayList<>(2);
                            }
                            audible.add(source);
                        }
                    }
                }
            }
        }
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
        this.activeCount.set(0);
        try {
            this.tickHandle.close();
        } catch (Exception ignored) { }
        this.worlds.clear();
        this.sessions.values().forEach(Session::stop);
        this.sessions.clear();
    }
}
