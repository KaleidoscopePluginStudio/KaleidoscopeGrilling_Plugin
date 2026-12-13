package ict.minesunshineone.grilling.block.entity;

import ict.minesunshineone.grilling.recipe.OilPressProcess;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.momirealms.craftengine.core.block.BlockStateVariantProvider;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.property.EnumProperty;
import net.momirealms.craftengine.core.block.property.IntegerProperty;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.block.property.StringProperty;
import net.momirealms.craftengine.core.registry.Holder;
import net.momirealms.craftengine.core.util.Direction;

/** Exercises the controller's real CE state transitions without a server or block entity. */
public final class OilPressContracts {
    private OilPressContracts() { }

    public static void run() throws Exception {
        var facing = EnumProperty.create("facing", Direction.class,
                List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST), Direction.NORTH);
        var phase = StringProperty.create("phase", List.of("empty", "cake_1", "cake_2", "cake_3", "cake_4",
                "press_1", "press_2", "press_3", "press_4"), "empty");
        var count = IntegerProperty.create("cake_count", 0, 4, 0);
        var stage = IntegerProperty.create("press_stage", 0, 4, 0);
        var folded = states(Map.of("facing", facing, "phase", phase));
        var legacy = states(Map.of("facing", facing, "cake_count", count, "press_stage", stage));
        check(folded.states().size() == 36 && legacy.states().size() == 100, "CE state counts");
        OilPressProcess process = new OilPressProcess();
        for (Direction direction : facing.possibleValues()) {
            var current = folded.getDefaultState().with(facing, direction);
            var custom = legacy.getDefaultState().with(facing, direction);
            for (int cakes = 0; cakes <= 4; cakes++) {
                for (int progress = 0; progress <= 16; progress++) {
                    process.progress = progress;
                    int step = (progress + 3) / 4;
                    String expected = cakes == 0 ? "empty" : cakes < 4 || step == 0 ? "cake_" + cakes : "press_" + step;
                    current = OilPressController.visualState(current, cakes, process);
                    custom = OilPressController.visualState(custom, cakes, process);
                    check(current.get(facing) == direction && custom.get(facing) == direction, "facing retained");
                    check(current.get(phase).equals(expected), "folded " + cakes + "/" + progress);
                    check(custom.get(count) == cakes && custom.get(stage) == step, "legacy dual fields");
                    check(process.progress == progress, "rendering cannot change progress");
                    check(current == OilPressController.visualState(current, cakes, process), "stable visual identity");
                }
            }
        }
        testProcess();
    }

    private static BlockStateVariantProvider states(Map<String, Property<?>> properties) throws Exception {
        // CE's state constructor is package-private; its factory only needs an owner for block lookups.
        var constructor = ImmutableBlockState.class.getDeclaredConstructor(Holder.Reference.class,
                BlockStateVariantProvider.class, Reference2ObjectArrayMap.class);
        constructor.setAccessible(true);
        return new BlockStateVariantProvider(null, (owner, provider, values) -> {
            try {
                return constructor.newInstance(owner, provider, values);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }, properties);
    }

    private static void testProcess() {
        OilPressProcess press = new OilPressProcess();
        UUID actor = UUID.randomUUID();
        check(!press.press(actor, 0, 4, 3) && !press.addProgress(1, 3), "partial batch rejected");
        check(press.press(actor, 0, 4, 4) && !press.press(actor, 9, 4, 4), "strike cooldown");
        for (int tick = 1; tick <= 6; tick++) {
            check(!press.advance(), "no premature completion");
            check(press.impacts(4).equals(tick == 6 ? List.of(actor) : List.of()), "impact timing");
        }
        check(press.progress == 4 && press.visualPhase(4).equals("press_1"), "first hit");
        check(press.press(actor, 10, 4, 4), "cooldown expires");
        press.unload();
        check(!press.needsTick() && press.progress == 4, "unload cancels strikes but retains progress");
        check(press.addProgress(12, 4) && press.progress == 16 && press.delay == 10, "automation completion");
        for (int tick = 1; tick <= 10; tick++) {
            check(press.advance() == (tick == 10) && press.visualPhase(4).equals("press_4"), "completion delay");
        }
        press.noContainer();
        check(press.waiting && press.progress == 15 && !press.needsTick() && press.visualPhase(4).equals("press_4"),
                "missing container holds final stage");
        check(!press.press(actor, 20, 1, 4) && !press.addProgress(1, 4), "waiting blocks automation and strikes");
        press.completed();
        check(!press.waiting && press.progress == 0 && press.delay == 0 && press.visualPhase(0).equals("empty"),
                "successful transfer resets press");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("Oil press: " + message);
    }
}
