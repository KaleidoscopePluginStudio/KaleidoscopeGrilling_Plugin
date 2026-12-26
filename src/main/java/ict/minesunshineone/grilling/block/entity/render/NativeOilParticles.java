package ict.minesunshineone.grilling.block.entity.render;

import net.kaleidoscope.lib.scheduler.ClientTickService;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongPredicate;
import java.util.random.RandomGenerator;
import net.kaleidoscope.lib.block.DisplayTickSampling;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.ChunkPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

/** Oil owners publish positions; each player samples lock-free Long2ObjectOpenHashMap snapshots (zero Long/SectionPos boxing). */
public final class NativeOilParticles implements AutoCloseable {
    private static final int[] DENSE_RANGES = {16, 32};

    private static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(
                new Long2ObjectOpenHashMap<>(0),
                new LongOpenHashSet(0),
                null,
                Integer.MAX_VALUE,
                Integer.MIN_VALUE,
                Integer.MAX_VALUE,
                Integer.MIN_VALUE
        );

        final Long2ObjectOpenHashMap<BlockPos[]> sections;
        final LongOpenHashSet chunks;
        final ObjectOpenHashSet<BlockPos> densePositions;
        final int minCx;
        final int maxCx;
        final int minCz;
        final int maxCz;

        Snapshot(
                Long2ObjectOpenHashMap<BlockPos[]> sections,
                LongOpenHashSet chunks,
                ObjectOpenHashSet<BlockPos> densePositions,
                int minCx,
                int maxCx,
                int minCz,
                int maxCz
        ) {
            this.sections = sections;
            this.chunks = chunks;
            this.densePositions = densePositions;
            this.minCx = minCx;
            this.maxCx = maxCx;
            this.minCz = minCz;
            this.maxCz = maxCz;
        }
    }

    private static final class WorldState {
        final Long2ObjectOpenHashMap<Map<BlockPos, Object>> mutable = new Long2ObjectOpenHashMap<>();
        volatile Snapshot snapshot = Snapshot.EMPTY;
        volatile boolean dirty;
    }

    private final KaleidoscopeGrillingPlugin plugin;
    private final ConcurrentMap<UUID, WorldState> worlds = new ConcurrentHashMap<>();
    private final AtomicInteger activeCount = new AtomicInteger();
    private final AutoCloseable tickHandle;
    private volatile boolean closed;

    public NativeOilParticles(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
        this.tickHandle = ClientTickService.register(
                plugin,
                () -> !this.closed && this.activeCount.get() > 0 && this.plugin.features().enabled("oil-particles")
                        && this.plugin.worldOilsReady(),
                this::tickPlayer,
                null
        );
    }

    private static long sectionKey(int sx, int sy, int sz) {
        return ((long) sx & 4194303L) << 42 | ((long) sy & 1048575L) | ((long) sz & 4194303L) << 20;
    }

    public void update(UUID world, BlockPos pos, Object owner, boolean visible) {
        if (this.closed) {
            return;
        }
        WorldState state = visible
                ? this.worlds.computeIfAbsent(world, ignored -> new WorldState())
                : this.worlds.get(world);
        if (state == null) {
            return;
        }
        long sKey = sectionKey(pos.x() >> 4, pos.y() >> 4, pos.z() >> 4);
        int delta = 0;
        synchronized (state) {
            if (this.closed) {
                return;
            }
            Map<BlockPos, Object> positions = state.mutable.get(sKey);
            if (visible) {
                if (positions == null) {
                    positions = new HashMap<>(4);
                    state.mutable.put(sKey, positions);
                }
                if (positions.put(pos, owner) == null) {
                    delta = 1;
                }
            } else if (positions != null) {
                if (positions.remove(pos, owner)) {
                    delta = -1;
                    if (positions.isEmpty()) {
                        state.mutable.remove(sKey);
                    }
                }
            }
            if (delta != 0) {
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

    private static Snapshot buildSnapshot(Long2ObjectOpenHashMap<Map<BlockPos, Object>> mutable) {
        if (mutable.isEmpty()) {
            return Snapshot.EMPTY;
        }
        Long2ObjectOpenHashMap<BlockPos[]> sections = new Long2ObjectOpenHashMap<>(mutable.size());
        LongOpenHashSet chunks = new LongOpenHashSet();
        int minCx = Integer.MAX_VALUE;
        int maxCx = Integer.MIN_VALUE;
        int minCz = Integer.MAX_VALUE;
        int maxCz = Integer.MIN_VALUE;
        int total = 0;
        ObjectIterator<Long2ObjectMap.Entry<Map<BlockPos, Object>>> iterator = mutable.long2ObjectEntrySet().fastIterator();
        while (iterator.hasNext()) {
            Long2ObjectMap.Entry<Map<BlockPos, Object>> entry = iterator.next();
            long sKey = entry.getLongKey();
            BlockPos[] array = entry.getValue().keySet().toArray(BlockPos[]::new);
            sections.put(sKey, array);
            total += array.length;
            int cx = (int) (sKey >> 42);
            int cz = (int) (sKey << 22 >> 42);
            chunks.add(ChunkPos.asLong(cx, cz));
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
        ObjectOpenHashSet<BlockPos> dense = null;
        if (total > 1334) {
            dense = new ObjectOpenHashSet<>(total);
            ObjectIterator<Long2ObjectMap.Entry<BlockPos[]>> snapIt = sections.long2ObjectEntrySet().fastIterator();
            while (snapIt.hasNext()) {
                for (BlockPos pos : snapIt.next().getValue()) {
                    dense.add(pos);
                }
            }
        }
        return new Snapshot(sections, chunks, dense, minCx, maxCx, minCz, maxCz);
    }

    record Burst(double x, double y, double z, boolean flame) { }

    private static Burst burst(BlockPos pos, RandomGenerator random) {
        return new Burst(
                pos.x() + 0.15 + random.nextDouble() * 0.7,
                pos.y() + 0.75 + random.nextDouble() * 0.2,
                pos.z() + 0.15 + random.nextDouble() * 0.7,
                random.nextBoolean()
        );
    }

    void visit(UUID world, int x, int y, int z, LongPredicate sent, RandomGenerator random, Consumer<Burst> emit) {
        if (this.closed) {
            return;
        }
        WorldState state = this.worlds.get(world);
        if (state == null) {
            return;
        }
        Snapshot snap = snapshot(state);
        if (snap.sections.isEmpty()) {
            return;
        }
        int cMinX = (x - 31) >> 4;
        int cMaxX = (x + 31) >> 4;
        int cMinZ = (z - 31) >> 4;
        int cMaxZ = (z + 31) >> 4;
        if (cMaxX < snap.minCx || cMinX > snap.maxCx || cMaxZ < snap.minCz || cMinZ > snap.maxCz) {
            return;
        }
        int startX = Math.max(cMinX, snap.minCx);
        int endX = Math.min(cMaxX, snap.maxCx);
        int startZ = Math.max(cMinZ, snap.minCz);
        int endZ = Math.min(cMaxZ, snap.maxCz);
        int minCy = (y - 31) >> 4;
        int maxCy = (y + 31) >> 4;

        List<BlockPos[]> nearby = null;
        int count = 0;
        for (int cx = startX; cx <= endX; cx++) {
            for (int cz = startZ; cz <= endZ; cz++) {
                long cKey = ChunkPos.asLong(cx, cz);
                if (!snap.chunks.contains(cKey) || !sent.test(cKey)) {
                    continue;
                }
                for (int cy = minCy; cy <= maxCy; cy++) {
                    BlockPos[] positions = snap.sections.get(sectionKey(cx, cy, cz));
                    if (positions != null) {
                        if (nearby == null) {
                            nearby = new ArrayList<>(4);
                        }
                        nearby.add(positions);
                        count += positions.length;
                    }
                }
            }
        }
        if (nearby == null) {
            return;
        }
        if (count <= 1334) {
            for (BlockPos[] positions : nearby) {
                for (BlockPos pos : positions) {
                    int visits = DisplayTickSampling.sample(pos.x() - x, pos.y() - y, pos.z() - z, 0.2, random);
                    for (int i = 0; i < visits && !this.closed; i++) {
                        emit.accept(burst(pos, random));
                    }
                    if (this.closed) {
                        return;
                    }
                }
            }
        } else {
            // Dense pools use vanilla's bounded 667 trials per radius rather than scanning every oil cell.
            ObjectOpenHashSet<BlockPos> dense = snap.densePositions;
            for (int range : DENSE_RANGES) {
                for (int i = 0; i < 667 && !this.closed; i++) {
                    if (random.nextInt(5) != 0) {
                        continue;
                    }
                    int px = x + random.nextInt(range) - random.nextInt(range);
                    int py = y + random.nextInt(range) - random.nextInt(range);
                    int pz = z + random.nextInt(range) - random.nextInt(range);
                    long cKey = ChunkPos.asLong(px >> 4, pz >> 4);
                    if (!snap.chunks.contains(cKey) || !sent.test(cKey)) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(px, py, pz);
                    if (dense != null && dense.contains(pos)) {
                        emit.accept(burst(pos, random));
                    }
                }
            }
        }
    }

    private void tickPlayer(Player player) {
        if (this.closed || this.activeCount.get() <= 0 || !this.plugin.isEnabled() || !this.plugin.features().enabled("oil-particles")
                || !this.plugin.worldOilsReady() || !Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        WorldState state = this.worlds.get(player.getWorld().getUID());
        if (state == null || snapshot(state).sections.isEmpty()) {
            return;
        }
        Location point = player.getLocation();
        visit(player.getWorld().getUID(), point.getBlockX(), point.getBlockY(), point.getBlockZ(),
                player::isChunkSent, ThreadLocalRandom.current(), burst -> {
                    player.spawnParticle(Particle.LAVA, burst.x, burst.y, burst.z, 0, 0, 0.05, 0, 1);
                    if (burst.flame) {
                        player.spawnParticle(Particle.FLAME, burst.x, burst.y, burst.z, 0, 0, 0.035, 0, 1);
                    }
                });
    }

    @Override
    public void close() {
        this.closed = true;
        this.activeCount.set(0);
        try {
            this.tickHandle.close();
        } catch (Exception ignored) { }
        this.worlds.clear();
    }
}
