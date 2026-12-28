package ict.minesunshineone.grilling.fluid.compat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.WaterFluid;
import net.momirealms.craftengine.libraries.bytebuddy.ByteBuddy;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.FieldAccessor;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.FixedValue;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.StubMethod;
import net.momirealms.craftengine.libraries.bytebuddy.implementation.bytecode.assign.Assigner;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Native source/flow class definitions; registry/state binding is a separate startup transaction. */
public final class NativeOilFluidTypes {
    private NativeOilFluidTypes() { }

    public static Map<String, Class<?>> loadPair(ClassLoader server) {
        if (unified()) {
            // Source and falling are properties of the same fluid since 26.4. Do not
            // override getSource(): it now returns a state rather than a fluid type.
            Class<?> oil = new ByteBuddy().subclass(WaterFluid.class)
                    .name("ict.minesunshineone.grilling.nativefluid.Oil")
                    .defineField("oilBucket", net.minecraft.resources.ResourceKey.class, Modifier.PUBLIC)
                    .defineField("oilBlockStates", Map.class, Modifier.PUBLIC)
                    .method(named("getBucket")).intercept(FieldAccessor.ofField("oilBucket"))
                    .method(named("canBeReplacedWith")).intercept(Advice.to(ReplaceState.class).wrap(StubMethod.INSTANCE))
                    .method(named("createLegacyBlock")).intercept(Advice.to(Legacy.class).wrap(StubMethod.INSTANCE))
                    .method(named("canConvertToSource")).intercept(FixedValue.value(false))
                    .method(named("entityInside").or(named("animateTick"))).intercept(StubMethod.INSTANCE)
                    .make().load(server, ClassLoadingStrategy.Default.WRAPPER).getLoaded();
            return Map.of("Oil", oil);
        }
        DynamicType.Unloaded<?> source = define("Source");
        DynamicType.Unloaded<?> flowing = define("Flowing");
        DynamicType.Loaded<?> loaded = source.include(flowing).load(server, ClassLoadingStrategy.Default.WRAPPER);
        Map<String, Class<?>> result = new HashMap<>();
        for (Class<?> type : loaded.getAllLoaded().values()) {
            result.put(type.getSimpleName(), type);
        }
        return Map.copyOf(result);
    }

    static boolean unified() {
        return net.momirealms.craftengine.core.util.VersionHelper.version >= 260400;
    }

    static Fluid createUnified(Class<?> type, net.minecraft.sounds.SoundEvent sound) throws ReflectiveOperationException {
        Class<?> properties = Class.forName("net.minecraft.world.level.material.Fluid$Properties");
        Object options = properties.getMethod("of").invoke(null);
        properties.getMethod("soundEvent", net.minecraft.sounds.SoundEvent.class).invoke(options, sound);
        properties.getMethod("drag", float.class).invoke(options, 0.8f);
        properties.getMethod("fallDistanceMultiplier", float.class).invoke(options, 0f);
        properties.getMethod("explosionResistance", float.class).invoke(options, 1f);
        properties.getMethod("pathfindable").invoke(options);
        return (Fluid) type.getConstructor(properties).newInstance(options);
    }

    public static final class ReplaceState {
        @Advice.OnMethodExit
        public static void exit(@Advice.This Object oil, @Advice.Argument(3) FluidState incoming,
                                @Advice.Argument(4) Object direction, @Advice.Return(readOnly = false) boolean result) {
            result = ((Enum<?>) direction).name().equals("DOWN") && incoming.getType() != oil;
        }
    }

    public static DynamicType.Unloaded<?> define(String base) {
        Class<?> parent = switch (base) {
            case "Source" -> WaterFluid.Source.class;
            case "Flowing" -> WaterFluid.Flowing.class;
            default -> throw new IllegalArgumentException("Unknown oil fluid variant " + base);
        };
        DynamicType.Builder<?> builder = new ByteBuddy().subclass(parent)
                .name("ict.minesunshineone.grilling.nativefluid.Oil" + base)
                .defineField("oilSource", Fluid.class, Modifier.PUBLIC)
                .defineField("oilFlowing", Fluid.class, Modifier.PUBLIC)
                .defineField("oilBucket", Item.class, Modifier.PUBLIC)
                .defineField("oilBlockStates", Map.class, Modifier.PUBLIC)
                .defineField("oilPickupSound", Optional.class, Modifier.PUBLIC)
                .method(named("getSource").and(takesArguments(0))).intercept(FieldAccessor.ofField("oilSource"))
                .method(named("getFlowing").and(takesArguments(0))).intercept(FieldAccessor.ofField("oilFlowing"))
                .method(named("getBucket")).intercept(FieldAccessor.ofField("oilBucket"))
                .method(named("isSame")).intercept(Advice.to(Same.class).wrap(StubMethod.INSTANCE))
                .method(named("canBeReplacedWith")).intercept(Advice.to(Replace.class).wrap(StubMethod.INSTANCE))
                .method(named("createLegacyBlock")).intercept(Advice.to(Legacy.class).wrap(StubMethod.INSTANCE))
                .method(named("canConvertToSource")).intercept(FixedValue.value(false))
                .method(named("entityInside").or(named("animateTick"))).intercept(StubMethod.INSTANCE)
                .method(named("getDripParticle")).intercept(FixedValue.nullValue())
                .method(named("getExplosionResistance")).intercept(FixedValue.value(1f))
                .method(named("getPickupSound")).intercept(Advice.to(Pickup.class).wrap(StubMethod.INSTANCE))
                .method(named("getTickDelay")).intercept(FixedValue.value(5))
                .method(named("getDropOff")).intercept(FixedValue.value(1))
                .method(named("getSlopeFindDistance")).intercept(FixedValue.value(4));
        return builder.make();
    }

    public static void bind(Object source, Object flowing, Object bucket, Object[] blocks) throws ReflectiveOperationException {
        Objects.requireNonNull(source);
        Objects.requireNonNull(flowing);
        Objects.requireNonNull(bucket);
        if (blocks == null || blocks.length != 16 || Arrays.stream(blocks).anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Oil requires all 16 native legacy block levels");
        }
        Class<?> type = source.getClass();
        Class<?> other = flowing.getClass();
        if (unified()) {
            if (source != flowing || !type.getName().equals("ict.minesunshineone.grilling.nativefluid.Oil")) {
                throw new IllegalArgumentException("Expected a unified native oil");
            }
        } else if (!type.getName().equals("ict.minesunshineone.grilling.nativefluid.OilSource")
                || !other.getName().equals("ict.minesunshineone.grilling.nativefluid.OilFlowing")
                || type.getClassLoader() != other.getClassLoader()) {
            throw new IllegalArgumentException("Expected one generated oil source/flow class pair");
        }
        for (Object block : blocks) {
            if (!(block instanceof BlockState)) {
                throw new IllegalArgumentException("Oil block table contains a non-native state");
            }
        }
        if (!(bucket instanceof Item)) {
            throw new IllegalArgumentException("Oil bucket must be a native item");
        }
        if (!(source instanceof Fluid sourceFluid) || !(flowing instanceof Fluid flowingFluid)) {
            throw new IllegalArgumentException("Invalid native fluid references");
        }
        Method legacy = FlowingFluid.class.getDeclaredMethod("getLegacyLevel", FluidState.class);
        legacy.setAccessible(true);
        Map<Object, Object> mapping = new IdentityHashMap<>();
        List<Fluid> variants = unified() ? List.of(sourceFluid) : List.of(sourceFluid, flowingFluid);
        for (Fluid fluid : variants) {
            for (FluidState state : fluid.getStateDefinition().getPossibleStates()) {
                int index = (int) legacy.invoke(null, state);
                if (index < 0 || index >= 16) {
                    throw new IllegalArgumentException("Invalid native oil level " + index);
                }
                mapping.put(state, blocks[index]);
            }
        }
        Map<Object, Object> immutable = Collections.unmodifiableMap(mapping);
        if (unified()) {
            type.getField("oilBucket").set(source, ((Item) bucket).builtInRegistryHolder().key());
            type.getField("oilBlockStates").set(source, immutable);
            return;
        }
        for (Fluid fluid : variants) {
            fluid.getClass().getField("oilSource").set(fluid, sourceFluid);
            fluid.getClass().getField("oilFlowing").set(fluid, flowingFluid);
            fluid.getClass().getField("oilBucket").set(fluid, bucket);
            fluid.getClass().getField("oilBlockStates").set(fluid, immutable);
        }
    }

    public static final class Pickup {
        @Advice.OnMethodExit
        public static void exit(
                @Advice.FieldValue("oilPickupSound") Optional<?> sound,
                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result
        ) {
            result = sound != null ? sound : Optional.of(SoundEvents.BUCKET_FILL);
        }
    }

    public static final class Same {
        @Advice.OnMethodExit
        public static void exit(
                @Advice.Argument(0) Object value,
                @Advice.FieldValue("oilSource") Object source,
                @Advice.FieldValue("oilFlowing") Object flowing,
                @Advice.Return(readOnly = false) boolean result
        ) {
            result = value == source || value == flowing;
        }
    }

    public static final class Replace {
        @Advice.OnMethodExit
        public static void exit(
                @Advice.Argument(3) Object value,
                @Advice.Argument(4) Object direction,
                @Advice.FieldValue("oilSource") Object source,
                @Advice.FieldValue("oilFlowing") Object flowing,
                @Advice.Return(readOnly = false) boolean result
        ) {
            result = ((Enum<?>) direction).name().equals("DOWN") && value != source && value != flowing;
        }
    }

    public static final class Legacy {
        @Advice.OnMethodExit
        public static void exit(
                @Advice.Argument(0) Object state,
                @Advice.FieldValue("oilBlockStates") Map<?, ?> blocks,
                @Advice.Return(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object result
        ) {
            if (blocks == null) {
                throw new IllegalStateException("Oil fluid block states are not bound");
            }
            result = blocks.get(state);
            if (result == null) {
                throw new IllegalStateException("Unbound native oil fluid state");
            }
        }
    }
}
