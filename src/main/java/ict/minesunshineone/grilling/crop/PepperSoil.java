package ict.minesunshineone.grilling.crop;

import net.kaleidoscope.lib.plugin.SourceDataBootstrap;
import net.momirealms.craftengine.bukkit.util.BlockTags;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;

/** 1.21.1–1.21.3 lack automatic pack discovery. Their vanilla dirt tag is the upstream soil set. */
public final class PepperSoil {
    private static final boolean LEGACY = !SourceDataBootstrap.supportsDiscovery();
    private static final NamespacedKey SOIL = NamespacedKey.fromString(PepperTreePlan.SOIL_TAG);
    private static final String VANILLA = "minecraft:dirt";

    private PepperSoil() { }

    // Resolve only when binding definitions. An intentionally empty operator tag is not absent.
    public static String tagId() {
        return LEGACY && Bukkit.getTag(Tag.REGISTRY_BLOCKS, SOIL, Material.class) == null
                ? VANILLA : PepperTreePlan.SOIL_TAG;
    }

    public static Object nativeTag() {
        return BlockTags.getOrCreate(Key.of(tagId()));
    }
}
