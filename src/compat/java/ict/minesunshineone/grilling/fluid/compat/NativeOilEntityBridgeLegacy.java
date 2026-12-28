package ict.minesunshineone.grilling.fluid.compat;

import it.unimi.dsi.fastutil.objects.Object2DoubleArrayMap;
import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import java.lang.invoke.MethodHandle;
import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicIntegerArray;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;

/** MC 1.21.1-26.2 server-loader bridge (0 inner classes) for Entity.fluidHeight / fluidOnEyes oil tracking. */
public final class NativeOilEntityBridgeLegacy {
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
    public static MethodHandle fluidHeight;
    public static MethodHandle fluidOnEyes;
    // Leaf's native map discards every key except WATER and LAVA. Keep a per-contact
    // snapshot for oil queries only; never replace the server's map or tag oil as water.
    private static final Map<UUID, Object2DoubleMap<Object>> localHeights = new ConcurrentHashMap<>();
    private static final Set<UUID> localEyes = ConcurrentHashMap.newKeySet();
    public static boolean fallDistanceIsFloat;
    public static MethodHandle fallDistanceGetFloat;
    public static MethodHandle fallDistanceSetFloat;
    public static MethodHandle fallDistanceGetDouble;
    public static MethodHandle fallDistanceSetDouble;
    public static Class<?> boatClass;
    public static MethodHandle boatUnderWater;
    private static final Map<Object, WeakReference<Object>> touched = new WeakHashMap<>();

    private NativeOilEntityBridgeLegacy() { }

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
            if (fluidOnEyes == null) {
                localHeights.remove(id);
                localEyes.remove(id);
            }
            if (inOil.remove(id)) {
                inOilBuckets.decrementAndGet(bucket(id));
                if (inOil.isEmpty()) {
                    anyInOil.set(false);
                }
            }
        }
    }

    public static void clearInOil() {
        synchronized (inOilStateLock) {
            localHeights.clear();
            localEyes.clear();
            inOil.clear();
            for (int i = 0; i < inOilBuckets.length(); i++) {
                inOilBuckets.set(i, 0);
            }
            anyInOil.set(false);
        }
    }

    @SuppressWarnings("unchecked")
    static Object2DoubleMap<Object> heights(Object actor) throws Throwable {
        if (fluidOnEyes == null) {
            var snapshot = localHeights.get(((Entity) actor).getUUID());
            if (snapshot != null) return snapshot;
        }
        return (Object2DoubleMap<Object>) (Object) fluidHeight.invokeExact(actor);
    }

    @SuppressWarnings("unchecked")
    static boolean oilEyes(Object actor) throws Throwable {
        if (fluidOnEyes == null) return localEyes.contains(((Entity) actor).getUUID());
        Set<Object> eyes = (Set<Object>) (Object) fluidOnEyes.invokeExact(actor);
        for (Object tag : tags) {
            if (eyes.contains(tag)) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public static void afterFluidPushing(Object actor) {
        if (!active.get()) {
            return;
        }
        try {
            Entity entity = (Entity) actor;
            Object[] oilTags = tags;
            if (oilTags.length == 0) {
                return;
            }
            if (boatClass != null && boatClass.isInstance(entity.getVehicle())) {
                if (anyInOil.get()) {
                    forgetIfPresent(entity);
                }
                return;
            }
            Level level = entity.level();
            AABB area = entity.getBoundingBox().deflate(0.001d);
            int x0 = (int) Math.floor(area.minX);
            int y0 = (int) Math.floor(area.minY);
            int z0 = (int) Math.floor(area.minZ);
            int x1 = (int) Math.ceil(area.maxX) - 1;
            int y1 = (int) Math.ceil(area.maxY) - 1;
            int z1 = (int) Math.ceil(area.maxZ) - 1;
            org.bukkit.World world = level.getWorld();
            for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
                for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                    if (!level.hasChunk(cx, cz) || !Bukkit.isOwnedByCurrentRegion(world, cx, cz)) {
                        if (anyInOil.get()) forgetIfPresent(entity);
                        return;
                    }
                }
            }
            int count = oilTags.length;
            double[] maxHeights = null;
            double[] pushX = null;
            double[] pushY = null;
            double[] pushZ = null;
            int[] pushCounts = null;
            boolean pushed = false;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        pos.set(x, y, z);
                        FluidState state = level.getFluidState(pos);
                        if (state.isEmpty()) {
                            continue;
                        }
                        Object tag = types.get(state.getType().builtInRegistryHolder());
                        if (tag == null) {
                            continue;
                        }
                        double top = y + (double) state.getHeight(level, pos);
                        if (top <= area.minY) {
                            continue;
                        }
                        int index = indexOf(oilTags, tag);
                        if (index < 0) {
                            continue;
                        }
                        if (maxHeights == null) {
                            maxHeights = new double[count];
                            pushed = entity.isPushedByFluid();
                            if (pushed) {
                                pushX = new double[count];
                                pushY = new double[count];
                                pushZ = new double[count];
                                pushCounts = new int[count];
                            }
                        }
                        double depth = top - area.minY;
                        if (depth > maxHeights[index]) {
                            maxHeights[index] = depth;
                        }
                        if (pushed) {
                            Vec3 flow = state.getFlow(level, pos);
                            if (maxHeights[index] < 0.4d) {
                                flow = flow.scale(maxHeights[index]);
                            }
                            pushX[index] += flow.x;
                            pushY[index] += flow.y;
                            pushZ[index] += flow.z;
                            pushCounts[index]++;
                        }
                    }
                }
            }
            if (maxHeights == null) {
                if (anyInOil.get()) {
                    forgetIfPresent(entity);
                }
                return;
            }
            Object2DoubleMap<Object> heights = (Object2DoubleMap<Object>) (Object) fluidHeight.invokeExact(actor);
            if (fluidOnEyes == null) {
                var snapshot = localHeights.computeIfAbsent(entity.getUUID(), id -> new Object2DoubleArrayMap<>(count + 2));
                snapshot.clear();
                snapshot.putAll(heights);
                heights = snapshot;
            }
            for (int i = 0; i < count; i++) {
                if (maxHeights[i] > 0.0d) {
                    heights.put(oilTags[i], maxHeights[i]);
                    if (pushed && pushCounts[i] > 0) {
                        Vec3 flow = new Vec3(pushX[i], pushY[i], pushZ[i]);
                        if (flow.length() > 0.0d) {
                            flow = flow.scale(1.0d / pushCounts[i]);
                            if (!(entity instanceof Player)) {
                                flow = flow.normalize();
                            }
                            Vec3 delta = entity.getDeltaMovement();
                            flow = flow.scale(0.014d);
                            if (Math.abs(delta.x) < 0.003d && Math.abs(delta.z) < 0.003d && flow.length() < 0.0045000000000000005d) {
                                flow = flow.normalize().scale(0.0045000000000000005d);
                            }
                            entity.setDeltaMovement(delta.add(flow));
                        }
                    }
                }
            }
            UUID uuid = entity.getUUID();
            if (!inOil.contains(uuid)) {
                markInOil(uuid);
            }
            if (fallDistanceIsFloat) {
                float current = (float) fallDistanceGetFloat.invokeExact(actor);
                fallDistanceSetFloat.invokeExact(actor, current * 0.5f);
            } else {
                double current = (double) fallDistanceGetDouble.invokeExact(actor);
                fallDistanceSetDouble.invokeExact(actor, current * 0.5d);
            }
            if (fluidOnEyes != null) remember(actor);
        } catch (Throwable error) {
            disable(error);
        }
    }

    @SuppressWarnings("unchecked")
    public static void afterFluidOnEyes(Object actor) {
        if (!active.get() || !anyInOil.get()) {
            return;
        }
        Entity entity = (Entity) actor;
        if (!inOil.contains(entity.getUUID())) {
            return;
        }
        try {
            if (fluidOnEyes == null) localEyes.remove(entity.getUUID());
            double eyeY = entity.getEyeY() - 0.1111111119389534d;
            Entity mount = entity.getVehicle();
            if (mount != null && boatClass != null && boatClass.isInstance(mount)
                    && !(boolean) boatUnderWater.invokeExact((Object) mount)) {
                AABB area = mount.getBoundingBox();
                if (area.minY <= eyeY && area.maxY >= eyeY) {
                    return;
                }
            }
            Level level = entity.level();
            int x = entity.getBlockX();
            int y = (int) Math.floor(eyeY);
            int z = entity.getBlockZ();
            if (!level.hasChunk(x >> 4, z >> 4) || !Bukkit.isOwnedByCurrentRegion(level.getWorld(), x >> 4, z >> 4)) {
                return;
            }
            BlockPos pos = new BlockPos(x, y, z);
            FluidState state = level.getFluidState(pos);
            if (state.isEmpty()) {
                return;
            }
            Object tag = types.get(state.getType().builtInRegistryHolder());
            if (tag != null && y + (double) state.getHeight(level, pos) > eyeY) {
                if (fluidOnEyes == null) {
                    localEyes.add(entity.getUUID());
                    return;
                }
                Set<Object> eyes = (Set<Object>) (Object) fluidOnEyes.invokeExact(actor);
                eyes.add(tag);
                remember(actor);
            }
        } catch (Throwable error) {
            disable(error);
        }
    }

    private static int indexOf(Object[] array, Object target) {
        for (int i = 0; i < array.length; i++) {
            if (array[i] == target) {
                return i;
            }
        }
        return -1;
    }

    private static void remember(Object actor) {
        synchronized (touched) {
            if (active.get()) {
                WeakReference<Object> previous = touched.get(actor);
                if (previous == null || previous.get() != actor) {
                    touched.put(actor, new WeakReference<>(actor));
                }
            }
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
