package ict.minesunshineone.grilling.fluid.compat;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import net.kaleidoscope.lib.compat.NativeHookInstaller;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;

/** Shared lifecycle, bridge injection, path-state binding, and cleanup for versioned oil entity physics. */
abstract class NativeOilEntityPhysicsBase implements NativeOilPhysicsHandle {
    static final String ENTITY = Entity.class.getName();
    static final String ITEM = ItemEntity.class.getName();
    static final String LIVING = LivingEntity.class.getName();
    static final String FLOAT = FloatGoal.class.getName();
    static final String LIVING_BRIDGE = NativeOilLivingBridge.class.getName();

    protected final Class<?> bridge;
    protected final Class<?> itemBridge;
    protected final Class<?> livingBridge;
    protected final Class<?> motionBridge;
    private final Map<Object, Object> fluidTypes;
    private final NativeOilPathHook paths;
    private final NativeHookInstaller.InstalledHook hook;
    private final AtomicBoolean installed;
    private final AtomicBoolean active;
    private final AtomicBoolean failed;
    private final AtomicBoolean anyInOil;
    private final Set<UUID> inOil;
    private final MethodHandle forgetHandle;
    private final MethodHandle clearInOilHandle;
    private volatile boolean closed;

    protected NativeOilEntityPhysicsBase(
            String label,
            Map<Object, Object> fluidTypes,
            Class<?> entityBridgeClass,
            Class<?> itemBridgeClass,
            Class<?> motionBridgeClass,
            Record entityBound,
            Record itemBound,
            NativeOilCommon.LivingBound livingBound,
            Record motionBound,
            NativeOilCommon.TrackerBound storage,
            Set<String> targetNames,
            BiFunction<DynamicType.Builder<?>, String, DynamicType.Builder<?>> targetTransformer
    ) {
        this.fluidTypes = fluidTypes;
        try {
            ClassLoader serverLoader = Entity.class.getClassLoader();
            this.bridge = NativeHookInstaller.injectClass(serverLoader, entityBridgeClass);
            this.itemBridge = NativeHookInstaller.injectClass(serverLoader, itemBridgeClass);
            this.livingBridge = NativeHookInstaller.injectClass(serverLoader, NativeOilLivingBridge.class);
            this.motionBridge = NativeHookInstaller.injectClass(serverLoader, motionBridgeClass);
            MethodHandles.Lookup publicLookup = MethodHandles.publicLookup();
            this.forgetHandle = publicLookup.unreflect(this.bridge.getMethod("forget", UUID.class))
                    .asType(MethodType.methodType(void.class, UUID.class));
            this.clearInOilHandle = publicLookup.unreflect(this.bridge.getMethod("clearInOil"))
                    .asType(MethodType.methodType(void.class));
            this.installed = (AtomicBoolean) this.bridge.getField("installed").get(null);
            this.active = (AtomicBoolean) this.bridge.getField("active").get(null);
            this.failed = (AtomicBoolean) this.bridge.getField("failed").get(null);
            this.anyInOil = (AtomicBoolean) this.bridge.getField("anyInOil").get(null);
            @SuppressWarnings("unchecked")
            Set<UUID> trackedInOil = (Set<UUID>) this.bridge.getField("inOil").get(null);
            this.inOil = trackedInOil;
            if (!this.installed.compareAndSet(false, true)) {
                throw new IllegalStateException("Native oil entity hooks are already installed");
            }
            try {
                if (storage != null) {
                    NativeOilCommon.publish(NativeHookInstaller.injectClass(serverLoader, NativeOilTrackerBridge.class), storage);
                }
                NativeOilCommon.publish(this.bridge, entityBound);
                NativeOilCommon.publish(this.itemBridge, itemBound);
                NativeOilCommon.publish(this.livingBridge, livingBound);
                NativeOilCommon.publish(this.motionBridge, motionBound);
                for (Class<?> helper : List.of(this.itemBridge, this.livingBridge, this.motionBridge)) {
                    helper.getField("active").set(null, this.active);
                    helper.getField("failed").set(null, this.failed);
                    helper.getField("anyInOil").set(null, this.anyInOil);
                    helper.getField("inOil").set(null, this.inOil);
                }
                clearTrackedOil();
                this.failed.set(false);
                this.active.set(false);
            } catch (ReflectiveOperationException error) {
                this.installed.set(false);
                throw error;
            }
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind " + label + " native oil entity physics", error);
        }
        try {
            this.hook = NativeHookInstaller.retransform(
                    label + " native oil entity",
                    targetNames,
                    (builder, type, loader, module, domain) -> targetTransformer.apply(builder, type.getName()));
        } catch (RuntimeException | Error error) {
            this.active.set(false);
            this.installed.set(false);
            throw error;
        }
        this.paths = NativeOilPathHook.install(label);
    }

    protected abstract void clearBridgeFields() throws ReflectiveOperationException;

    protected abstract void cleanupEntityEntry(Object key, Object actor) throws Throwable;

    @Override
    public synchronized void bindPathStates(Collection<?> values) {
        if (this.closed) {
            throw new IllegalStateException("Oil physics is closed");
        }
        if (this.paths == null) return;
        Map<Object, Boolean> states = new IdentityHashMap<>(48);
        try {
            for (Object value : values) {
                if (!(value instanceof BlockState blockState)
                        || !this.fluidTypes.containsKey(blockState.getFluidState().getType().builtInRegistryHolder())
                        || states.put(blockState, true) != null) {
                    throw new IllegalArgumentException("Invalid or duplicate native oil path state");
                }
            }
            if (states.size() != 48) {
                throw new IllegalArgumentException("All 48 oil path states are required");
            }
            this.paths.bind(Collections.unmodifiableMap(states));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot bind oil path states", error);
        }
    }

    @Override
    public synchronized void enabled(boolean value) {
        boolean next = value && !this.closed && !this.failed.get();
        this.active.set(next);
        if (this.paths != null) this.paths.enabled(next);
        if (!next) {
            clearTrackedOil();
        }
    }

    @Override
    public boolean ready() {
        return this.active.get() && !this.closed && !this.failed.get();
    }

    @Override
    public boolean pathfindingReady() {
        return ready() && this.paths != null && this.paths.ready();
    }

    @Override
    public boolean tracked(UUID id) {
        return ready() && this.anyInOil.get() && this.inOil.contains(id);
    }

    @Override
    public void forget(UUID id) {
        if (id == null) {
            return;
        }
        try {
            this.forgetHandle.invokeExact(id);
        } catch (Throwable error) {
            if (error instanceof Error fatal) {
                throw fatal;
            }
            if (this.inOil.remove(id) && this.inOil.isEmpty()) {
                this.anyInOil.set(false);
            }
        }
    }

    private void clearTrackedOil() {
        try {
            this.clearInOilHandle.invokeExact();
        } catch (Throwable error) {
            if (error instanceof Error fatal) {
                throw fatal;
            }
            this.inOil.clear();
            this.anyInOil.set(false);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;
        this.active.set(false);
        clearTrackedOil();
        RuntimeException failure = null;
        try {
            if (this.paths != null) this.paths.close();
        } catch (RuntimeException error) {
            failure = new IllegalStateException("Cannot clear native oil path physics", error);
        }
        try {
            clearBridgeFields();
            Map<Object, WeakReference<Object>> touched = (Map<Object, WeakReference<Object>>) this.bridge.getMethod("drain").invoke(null);
            for (Map.Entry<Object, WeakReference<Object>> entry : touched.entrySet()) {
                try {
                    Object actor = entry.getValue().get();
                    if (actor == null) {
                        continue;
                    }
                    org.bukkit.entity.Entity entity = ((Entity) actor).getBukkitEntity();
                    Object key = entry.getKey();
                    Runnable clear = () -> {
                        try {
                            cleanupEntityEntry(key, actor);
                        } catch (Throwable error) {
                            throw new IllegalStateException("Cannot remove native oil entity state", error);
                        }
                    };
                    NativeOilCommon.runEntityCleanup(entity, clear);
                } catch (Throwable error) {
                    if (failure == null) {
                        failure = new IllegalStateException("Cannot clear native oil entity physics", error);
                    } else {
                        failure.addSuppressed(error);
                    }
                }
            }
        } catch (Throwable error) {
            if (failure == null) {
                failure = new IllegalStateException("Cannot clear native oil entity physics", error);
            } else {
                failure.addSuppressed(error);
            }
        } finally {
            try {
                this.hook.close();
            } finally {
                this.installed.set(false);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }
}
