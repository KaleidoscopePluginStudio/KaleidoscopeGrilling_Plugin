package ict.minesunshineone.grilling.fluid.compat;

import java.lang.invoke.MethodHandle;
import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicIntegerArray;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.material.Fluid;

/** MC 26.3+ server-loader bridge (0 inner classes) for EntityFluidInteraction oil tracking. */
public final class NativeOilEntityBridge26_3 {
    private static final int BUCKET_MASK = 255;
    private static final AtomicIntegerArray inOilBuckets = new AtomicIntegerArray(BUCKET_MASK + 1);
    private static final Object inOilStateLock = new Object();

    public static final AtomicBoolean installed = new AtomicBoolean();
    public static final AtomicBoolean active = new AtomicBoolean();
    public static final AtomicBoolean failed = new AtomicBoolean();
    public static final AtomicBoolean anyInOil = new AtomicBoolean();
    public static final Set<UUID> inOil = ConcurrentHashMap.newKeySet();
    public static volatile Map<Object, Object> types = Map.of();
    public static volatile Object[] tags = new Object[0];
    public static MethodHandle factory;
    public static MethodHandle height;
    public static MethodHandle fluidType;
    public static MethodHandle trackers;
    public static MethodHandle currents;
    private static final Map<Object, WeakReference<Object>> touched = new WeakHashMap<>();

    private NativeOilEntityBridge26_3() { }

    private static int bucket(UUID id) {
        int h = id.hashCode();
        return (h ^ (h >>> 16)) & BUCKET_MASK;
    }

    private static void markInOil(UUID id) {
        synchronized (inOilStateLock) {
            if (inOil.add(id)) {
                inOilBuckets.incrementAndGet(bucket(id));
                anyInOil.set(true);
            }
        }
    }

    private static void forgetIfPresent(Entity entity) {
        UUID id = entity.getUUID();
        if (inOilBuckets.get(bucket(id)) > 0 && inOil.contains(id)) {
            forget(id);
        }
    }

    public static void forget(UUID id) {
        if (id == null) {
            return;
        }
        synchronized (inOilStateLock) {
            if (inOil.remove(id)) {
                inOilBuckets.decrementAndGet(bucket(id));
                if (inOil.isEmpty()) {
                    anyInOil.set(false);
                }
            }
        }
    }

    public static void clearInOil() {
        NativeOilTrackerBridge.clear();
        synchronized (inOilStateLock) {
            inOil.clear();
            for (int i = 0; i < inOilBuckets.length(); i++) {
                inOilBuckets.set(i, 0);
            }
            anyInOil.set(false);
        }
    }

    public static Object accumulator(Object holder, Map<Object, Object> values) {
        if (!active.get()) {
            return null;
        }
        Object tag = types.get(holder);
        if (tag == null) {
            return null;
        }
        try {
            values = NativeOilTrackerBridge.writable(values);
            Object value = values.get(tag);
            if (value == null) {
                value = factory.invokeExact();
                values.put(tag, value);
            }
            return value;
        } catch (Throwable error) {
            disable(error);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    public static void after(Object actor, Object interaction) {
        if (!active.get()) {
            return;
        }
        try {
            Entity entity = (Entity) actor;
            List<?> trackerList = (List<?>) (Object) trackers.invokeExact(interaction);
            int trackerCount = trackerList.size();
            if (trackerCount == 0) {
                if (anyInOil.get()) {
                    forgetIfPresent(entity);
                }
                return;
            }
            Map<Object, Object> oilTypes = types;
            boolean inside = false;
            boolean hasOilTracker = false;
            for (int i = 0; i < trackerCount; i++) {
                Object tracker = trackerList.get(i);
                if (oilTypes.containsKey((Object) fluidType.invokeExact(tracker))) {
                    hasOilTracker = true;
                    if ((double) height.invokeExact(tracker) > 0) {
                        inside = true;
                        break;
                    }
                }
            }
            if (inside) {
                UUID uuid = entity.getUUID();
                if (!inOil.contains(uuid)) {
                    markInOil(uuid);
                }
            } else {
                if (anyInOil.get()) {
                    forgetIfPresent(entity);
                }
                if (!hasOilTracker) {
                    return;
                }
            }
            Map<?, ?> values = NativeOilTrackerBridge.read((Map<?, ?>) (Object) currents.invokeExact(interaction));
            if (!inside && values.isEmpty()) {
                return;
            }
            EntityFluidInteraction fluidInteraction = (EntityFluidInteraction) interaction;
            boolean tracked = false;
            boolean pushed = inside && entity.isPushedByFluid();
            Object[] oilTags = tags;
            for (int i = 0; i < oilTags.length; i++) {
                Object tag = oilTags[i];
                if (values.containsKey(tag)) {
                    tracked = true;
                    if (pushed) {
                        if (NativeOilTrackerBridge.apply != null) NativeOilTrackerBridge.apply.invokeExact(values.get(tag), actor, 0.014d);
                        else fluidInteraction.applyCurrentTo((TagKey<Fluid>) tag, entity, 0.014d);
                    }
                }
            }
            if (inside && !(entity.getVehicle() instanceof AbstractBoat)) {
                entity.fallDistance *= 0.5d;
            }
            if (tracked && NativeOilTrackerBridge.reset == null) {
                synchronized (touched) {
                    if (active.get()) {
                        WeakReference<Object> previous = touched.get(interaction);
                        if (previous == null || previous.get() != actor) {
                            touched.put(interaction, new WeakReference<>(actor));
                        }
                    }
                }
            }
        } catch (Throwable error) {
            disable(error);
        }
    }

    public static Map<Object, WeakReference<Object>> drain() {
        synchronized (touched) {
            Map<Object, WeakReference<Object>> result = new IdentityHashMap<>(touched);
            touched.clear();
            return result;
        }
    }

    private static void disable(Throwable error) {
        active.set(false);
        clearInOil();
        if (failed.compareAndSet(false, true)) {
            java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin")
                    .log(java.util.logging.Level.SEVERE, "Native oil entity physics stopped after a binding failure", error);
        }
    }
}
