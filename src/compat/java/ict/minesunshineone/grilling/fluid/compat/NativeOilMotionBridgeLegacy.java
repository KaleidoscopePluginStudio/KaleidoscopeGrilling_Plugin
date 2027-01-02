package ict.minesunshineone.grilling.fluid.compat;

import it.unimi.dsi.fastutil.objects.Object2DoubleMap;
import it.unimi.dsi.fastutil.objects.Object2DoubleMaps;
import java.lang.invoke.MethodHandle;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;

/** MC 1.21.1-26.2 server-loader bridge (0 inner classes) for oil swimming, travel, jump, and FloatGoal. */
public final class NativeOilMotionBridgeLegacy {
    private static final Vec3 RISE = new Vec3(0.0d, (double) 0.04f, 0.0d);

    public static volatile AtomicBoolean active = new AtomicBoolean();
    public static volatile AtomicBoolean failed = new AtomicBoolean();
    public static volatile AtomicBoolean anyInOil = new AtomicBoolean();
    public static volatile Set<UUID> inOil = Set.of();
    public static volatile Map<Object, Object> types = Map.of();
    public static volatile Set<Object> oils = Set.of();
    public static MethodHandle nativeJump;

    private NativeOilMotionBridgeLegacy() { }

    private static boolean tracked(Object actor) {
        return anyInOil.get() && inOil.contains(((Entity) actor).getUUID());
    }

    private static double depth(Object2DoubleMap<Object> heights) {
        double result = 0.0d;
        for (Object tag : oils) {
            double value = heights.getDouble(tag);
            if (value > result) {
                result = value;
            }
        }
        return result;
    }

    private static double depth(Object actor) throws Throwable {
        return depth(NativeOilEntityBridgeLegacy.heights(actor));
    }

    private static double maximum(Object2DoubleMap<Object> heights) {
        double result = 0.0d;
        for (Object2DoubleMap.Entry<Object> entry : Object2DoubleMaps.fastIterable(heights)) {
            double value = entry.getDoubleValue();
            if (value > result) {
                result = value;
            }
        }
        return result;
    }

    private static boolean eligible(LivingEntity actor, FluidState state, Object2DoubleMap<Object> heights) throws Throwable {
        Object tag = types.get(state.getType().builtInRegistryHolder());
        if (tag == null || !actor.isAffectedByFluids() || actor.canStandOnFluid(state)) {
            return false;
        }
        Object2DoubleMap<Object> map = heights != null ? heights : NativeOilEntityBridgeLegacy.heights(actor);
        return map.getDouble(tag) > 0.0d;
    }

    public static boolean should(boolean original, Object actor, Object state) {
        if (original || !active.get() || !tracked(actor)) {
            return original;
        }
        try {
            return eligible((LivingEntity) actor, (FluidState) state, null);
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static boolean water(boolean original, Object actor) {
        if (original || !active.get() || !tracked(actor)) {
            return original;
        }
        try {
            Object2DoubleMap<Object> heights = NativeOilEntityBridgeLegacy.heights(actor);
            if (!(depth(heights) > 0.0d)) {
                return false;
            }
            LivingEntity living = (LivingEntity) actor;
            Level level = living.level();
            int x = living.getBlockX();
            int z = living.getBlockZ();
            if (!level.hasChunk(x >> 4, z >> 4) || !Bukkit.isOwnedByCurrentRegion(level.getWorld(), x >> 4, z >> 4)) {
                return false;
            }
            return eligible(living, level.getFluidState(living.blockPosition()), heights);
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static boolean jumpWater(boolean original, Object actor) {
        if (original || !active.get() || !tracked(actor)) {
            return original;
        }
        try {
            return depth(actor) > 0.0d;
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static boolean swimEye(boolean original, Object actor) {
        if (original || !active.get() || !tracked(actor)) {
            return original;
        }
        try {
            return NativeOilEntityBridgeLegacy.oilEyes(actor);
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static boolean swimFoot(boolean original, Object state, Object actor) {
        if (!active.get() || !tracked(actor)) {
            return original;
        }
        try {
            if (original) {
                return !NativeOilEntityBridgeLegacy.oilEyes(actor)
                        || !(actor instanceof LivingEntity living) || !living.isSensitiveToWater();
            }
            return types.containsKey(((FluidState) state).getType().builtInRegistryHolder());
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static double jumpHeight(double original, Object actor) {
        if (!active.get() || !tracked(actor)) {
            return original;
        }
        try {
            Object2DoubleMap<Object> heights = NativeOilEntityBridgeLegacy.heights(actor);
            return depth(heights) > 0.0d ? maximum(heights) : original;
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static boolean shallow(boolean original, Object actor) {
        if (!active.get() || !tracked(actor)) {
            return original;
        }
        try {
            Object2DoubleMap<Object> heights = NativeOilEntityBridgeLegacy.heights(actor);
            return depth(heights) > 0.0d ? maximum(heights) <= ((Entity) actor).getFluidJumpThreshold() : original;
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    public static void jump(Object actor, Object tag) throws Throwable {
        if (active.get() && tracked(actor)) {
            try {
                if (depth(actor) > 0.0d) {
                    Entity entity = (Entity) actor;
                    entity.setDeltaMovement(entity.getDeltaMovement().add(RISE));
                    return;
                }
            } catch (Throwable error) {
                stop(error);
            }
        }
        nativeJump.invokeExact(actor, tag);
    }

    public static boolean goal(boolean original, Object actor) {
        if (original || !active.get() || !tracked(actor)) {
            return original;
        }
        try {
            return depth(actor) > ((Entity) actor).getFluidJumpThreshold();
        } catch (Throwable error) {
            stop(error);
            return original;
        }
    }

    private static void stop(Throwable error) {
        active.set(false);
        if (failed.compareAndSet(false, true)) {
            java.util.logging.Logger.getLogger("KaleidoscopeGrillingPlugin")
                    .log(java.util.logging.Level.SEVERE, "Native oil movement stopped after a binding failure", error);
        }
    }
}
