package ict.minesunshineone.grilling.item;

import io.papermc.paper.persistence.PersistentDataContainerView;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.persistence.PersistentDataType;
import net.momirealms.craftengine.core.util.Key;

public final class SkewerItemContracts {
    private SkewerItemContracts() { }

    private static void verifyHeatRead(boolean typed) {
        var reads = new AtomicInteger();
        var data = (PersistentDataContainerView) Proxy.newProxyInstance(SkewerItemContracts.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainerView.class}, (self, method, args) -> {
                    if (!args[0].toString().equals("kaleidoscope_grilling:hot_until") || args[1] != PersistentDataType.LONG)
                        throw new AssertionError(method);
                    return switch (method.getName()) {
                        case "has" -> typed;
                        case "get" -> { reads.incrementAndGet(); yield 123L; }
                        default -> throw new AssertionError(method);
                    };
                });
        Long value = HotFoodData.readExpiry(data);
        if (typed ? !Long.valueOf(123L).equals(value) || reads.get() != 1 : value != null || reads.get() != 0)
            throw new AssertionError("typed heat lookup");
    }

    public static void run() {
        verifyHeatRead(true);
        verifyHeatRead(false);
        for (String namespace : List.of("minecraft", "test", "kaleidoscope_grilling")) {
            for (String value : List.of("raw_secret_skewer", "secret_skewer", "unfinished_skewer", "other_skewer",
                    "ordinary_skewer", "secret_skewer_stick", "dark_grilling", "mysterious_skewer", "air")) {
                Key key = Key.of(namespace, value);
                String id = key.asString();
                boolean animated = id.startsWith("kaleidoscope_grilling:")
                        && (id.endsWith("_skewer") || id.equals("kaleidoscope_grilling:dark_grilling"))
                        && !id.endsWith(":unfinished_skewer") && !id.endsWith(":secret_skewer_stick");
                boolean secret = id.equals("kaleidoscope_grilling:raw_secret_skewer")
                        || id.equals("kaleidoscope_grilling:secret_skewer");
                if (animated != SkewerData.intrinsic(key) || secret != SkewerData.secretKey(key)
                        || secret != SkewerData.secretId(id)) throw new AssertionError("Skewer ID mismatch: " + id);
            }
        }
    }
}
