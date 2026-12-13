package ict.minesunshineone.grilling.fluid.compat;

import java.lang.invoke.MethodHandle;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Server-loader bridge (injected with companion classes) for lock-free oil pathfinding cache tracking. */
public final class NativeOilPathBridge {
    public static final class CacheMeta {
        volatile Object epoch;
        volatile WeakReference<Level> world;
        volatile int chunkX;
        volatile int chunkZ;

        CacheMeta(Object epoch, WeakReference<Level> world, int chunkX, int chunkZ) {
            this.epoch = epoch;
            this.world = world;
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }
    }

    public static final class WeakKey extends WeakReference<Object> {
        final int hash;

        WeakKey(Object referent, ReferenceQueue<Object> queue) {
            super(referent, queue);
            this.hash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            Object target = get();
            if (target == null) {
                return false;
            }
            if (other instanceof WeakKey key) {
                return target == key.get();
            }
            if (other instanceof LookupKey key) {
                return target == key.target;
            }
            return false;
        }
    }

    public static final class LookupKey {
        Object target;
        int hash;

        LookupKey bind(Object target) {
            this.target = target;
            this.hash = System.identityHashCode(target);
            return this;
        }

        void clear() {
            this.target = null;
            this.hash = 0;
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

        @Override
        public boolean equals(Object other) {
            if (other instanceof WeakKey key) {
                return this.target == key.get();
            }
            if (other instanceof LookupKey key) {
                return this.target == key.target;
            }
            return false;
        }
    }

    public static volatile AtomicBoolean active = new AtomicBoolean();
    public static volatile AtomicBoolean failed = new AtomicBoolean();
    public static volatile Map<Object, Boolean> states = Map.of();
    public static MethodHandle entries;
    private static volatile Object enabledEpoch = new Object();
    private static final ConcurrentHashMap<WeakKey, CacheMeta> owners = new ConcurrentHashMap<>();
    private static final ReferenceQueue<Object> queue = new ReferenceQueue<>();
    private static final ThreadLocal<LookupKey> lookup = ThreadLocal.withInitial(LookupKey::new);

    private NativeOilPathBridge() { }

    public static boolean allows(boolean original, Object state) {
        return original || (active.get() && states.containsKey(state));
    }

    public static void invalidate() {
        enabledEpoch = new Object();
        expungeStale();
    }

    private static void expungeStale() {
        Reference<?> stale;
        while ((stale = queue.poll()) != null) {
            owners.remove(stale);
        }
    }

    private static CacheMeta findMeta(Object cache) {
        LookupKey key = lookup.get().bind(cache);
        try {
            return owners.get(key);
        } finally {
            key.clear();
        }
    }

    private static void removeMeta(Object cache) {
        LookupKey key = lookup.get().bind(cache);
        try {
            owners.remove(key);
        } finally {
            key.clear();
        }
    }

    public static void context(Object cache, Object actor) {
        if (cache == null) {
            return;
        }
        boolean isActive = active.get();
        if (!isActive && owners.isEmpty()) {
            return;
        }
        try {
            CacheMeta meta = findMeta(cache);
            if (!isActive) {
                if (meta != null) {
                    synchronized (meta) {
                        Arrays.fill((Object[]) (Object) entries.invokeExact(cache), null);
                    }
                    removeMeta(cache);
                    expungeStale();
                }
                return;
            }
            Entity entity = (Entity) actor;
            Level world = entity.level();
            int chunkX = entity.getBlockX() >> 4;
            int chunkZ = entity.getBlockZ() >> 4;
            Object epoch = enabledEpoch;
            if (meta == null) {
                expungeStale();
                CacheMeta fresh = new CacheMeta(epoch, new WeakReference<>(world), chunkX, chunkZ);
                CacheMeta existing = owners.putIfAbsent(new WeakKey(cache, queue), fresh);
                if (existing == null) {
                    synchronized (fresh) {
                        Arrays.fill((Object[]) (Object) entries.invokeExact(cache), null);
                    }
                    return;
                }
                meta = existing;
            }
            if (meta.epoch != epoch) {
                synchronized (meta) {
                    if (meta.epoch != epoch) {
                        Arrays.fill((Object[]) (Object) entries.invokeExact(cache), null);
                        meta.epoch = epoch;
                    }
                }
            }
            WeakReference<Level> currentWorld = meta.world;
            if (currentWorld == null || currentWorld.get() != world) {
                meta.world = new WeakReference<>(world);
            }
            meta.chunkX = chunkX;
            meta.chunkZ = chunkZ;
        } catch (Throwable error) {
            active.set(false);
            if (failed.compareAndSet(false, true)) {
                java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin")
                        .log(java.util.logging.Level.SEVERE, "Native oil path cache stopped after a binding failure", error);
            }
        }
    }

    public static Map<Object, Object[]> drain() {
        expungeStale();
        Map<Object, Object[]> result = new IdentityHashMap<>(owners.size());
        for (Map.Entry<WeakKey, CacheMeta> entry : owners.entrySet()) {
            Object cache = entry.getKey().get();
            if (cache != null) {
                CacheMeta meta = entry.getValue();
                result.put(cache, new Object[]{meta.epoch, meta.world, meta.chunkX, meta.chunkZ});
            }
        }
        owners.clear();
        return result;
    }
}
