package ict.minesunshineone.grilling.item;

import java.util.List;
import net.momirealms.craftengine.core.util.Key;

public final class SkewerItemContracts {
    private SkewerItemContracts() { }

    public static void run() {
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
