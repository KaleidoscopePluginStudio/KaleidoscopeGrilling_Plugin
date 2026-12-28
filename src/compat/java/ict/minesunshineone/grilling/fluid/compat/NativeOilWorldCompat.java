package ict.minesunshineone.grilling.fluid.compat;

import ict.minesunshineone.grilling.fluid.NativeOilWorld;
import ict.minesunshineone.grilling.fluid.OilMotionSync;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kaleidoscope.lib.compat.EntityClassResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Version-adaptive native oil registry & physics coordinator (MC 1.21.1-26.4).
 * Selects native fluid properties (26.4+), EntityFluidInteraction$CurrentAccumulator (26.3), EntityFluidInteraction trackerByFluid (26.1-26.2),
 * or fluidHeight/fluidOnEyes (1.21.1-1.21.11) lazily at runtime.
 */
public final class NativeOilWorldCompat implements NativeOilWorld.Backend {
    private static final String PHYSICS_26_3 = "ict.minesunshineone.grilling.fluid.compat.NativeOilEntityPhysics26_3";
    private static final String PHYSICS_26_1 = "ict.minesunshineone.grilling.fluid.compat.NativeOilEntityPhysics26_1";

    private final Map<String, NativeOilRegistry.Pair> pairs;
    private volatile NativeOilPhysicsHandle physics;

    private NativeOilWorldCompat(Map<String, NativeOilRegistry.Pair> pairs) {
        if (!pairs.keySet().equals(Set.copyOf(NativeOilRegistry.IDS))
                || pairs.values().stream().anyMatch(pair -> pair == null || pair.source() == null || pair.flowing() == null)) {
            throw new IllegalArgumentException("All three native oil pairs are required");
        }
        this.pairs = Map.copyOf(pairs);
    }

    public static NativeOilWorldCompat register() {
        try {
            return new NativeOilWorldCompat(NativeOilRegistry.register(Fluid.class.getClassLoader()));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot register native world oils", error);
        }
    }

    public static List<String> ids() {
        return NativeOilRegistry.IDS;
    }

    public boolean hasId(String id) {
        return this.pairs.containsKey(id);
    }

    public AutoCloseable bindBlockStates(String id, Object bucketStack, Object[] states) throws ReflectiveOperationException {
        NativeOilRegistry.Pair pair = this.pairs.get(id);
        Object nativeItem = ((ItemStack) bucketStack).getItem();
        return new NativeOilBlockStates(pair, nativeItem, states);
    }

    public synchronized void installEntityPhysics() {
        if (this.physics != null) {
            throw new IllegalStateException("Native oil entity physics is already installed");
        }
        if (NativeOilFluidTypes.unified()) {
            this.physics = new NativeOilPhysics26_4(this.pairs);
        } else if (EntityClassResolver.resolveOptional("net.minecraft.world.entity.EntityFluidInteraction$CurrentAccumulator") != null) {
            try {
                Class<?> type = Class.forName(PHYSICS_26_3, true, NativeOilWorldCompat.class.getClassLoader());
                this.physics = (NativeOilPhysicsHandle) type.getConstructor(Map.class).newInstance(this.pairs);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot install MC 26.3 native oil entity physics", error);
            }
        } else if (EntityClassResolver.resolveOptional("net.minecraft.world.entity.EntityFluidInteraction") != null) {
            try {
                Class<?> type = Class.forName(PHYSICS_26_1, true, NativeOilWorldCompat.class.getClassLoader());
                this.physics = (NativeOilPhysicsHandle) type.getConstructor(Map.class).newInstance(this.pairs);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot install MC 26.1-26.2 native oil entity physics", error);
            }
        } else {
            this.physics = new NativeOilEntityPhysicsLegacy(this.pairs);
        }
    }

    public synchronized void bindPathStates(Collection<?> states) {
        if (this.physics != null) {
            this.physics.bindPathStates(states);
        }
    }

    public synchronized void enabled(boolean value) {
        if (this.physics != null) {
            this.physics.enabled(value);
        }
    }

    public synchronized boolean entityPhysicsReady() {
        return this.physics != null && this.physics.ready();
    }

    @Override
    public boolean pathfindingReady() {
        NativeOilPhysicsHandle handle = this.physics;
        return handle != null && handle.pathfindingReady();
    }

    /** A tracker hit alone can be just an edge overlap. Confirm the actual foot cell and surface. */
    @Override
    public OilMotionSync.Contact contact(Player player) {
        NativeOilPhysicsHandle handle = this.physics;
        if (handle == null || !Bukkit.isOwnedByCurrentRegion(player) || !handle.tracked(player.getUniqueId())) {
            return null;
        }
        LivingEntity actor = (LivingEntity) CraftEntityProxy.INSTANCE.getEntity(player);
        if (!actor.isAlive() || actor.isPassenger() || actor.isSpectator() || player.isFlying() || player.isGliding()
                || !actor.isAffectedByFluids() || actor.isInWater() || actor.isInLava()) {
            return null;
        }
        Level level = actor.level();
        BlockPos pos = actor.blockPosition();
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (!Bukkit.isOwnedByCurrentRegion(level.getWorld(), cx, cz) || !level.hasChunk(cx, cz)) {
            return null;
        }
        FluidState state = level.getFluidState(pos);
        for (NativeOilRegistry.Pair pair : this.pairs.values()) {
            if (state.getType() == pair.source() || state.getType() == pair.flowing()) {
                float height = state.getHeight(level, pos);
                if (!(height > 0 && height <= 1 && actor.getY() < pos.getY() + (double) height)
                        || actor.canStandOnFluid(state)) {
                    return null;
                }
                return new OilMotionSync.Contact(actor.getId(), pos.getX(), pos.getY(), pos.getZ(), height);
            }
        }
        return null;
    }

    public void forgetEntity(UUID id) {
        NativeOilPhysicsHandle handle = this.physics;
        if (handle != null) {
            handle.forget(id);
        }
    }

    public synchronized void closePhysics() {
        if (this.physics != null) {
            NativeOilPhysicsHandle handle = this.physics;
            this.physics = null;
            handle.close();
        }
    }
}
