package ict.minesunshineone.grilling.item;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.kaleidoscope.lib.compat.CompatLoader;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Re-send only projected slots through vanilla's synchronizer/state counter, without inventory writes. */
public final class NativeRecipeMenu {
    public interface Compat {
        void verify();

        boolean refreshPlayer(Player viewer, Predicate<ItemStack> animated, BooleanSupplier active);

        boolean refreshMenu(Object rawMenu, Predicate<ItemStack> animated, BooleanSupplier current);
    }

    private static final String COMPAT_CLASS = "ict.minesunshineone.grilling.item.compat.NativeRecipeMenuCompat";
    private static volatile Compat compat;

    private NativeRecipeMenu() { }

    private static Compat compat() {
        Compat instance = compat;
        if (instance == null) {
            instance = CompatLoader.create(COMPAT_CLASS, Compat.class);
            compat = instance;
        }
        return instance;
    }

    static void verify() {
        compat().verify();
    }

    static boolean refresh(Player viewer, Predicate<ItemStack> animated, BooleanSupplier active) {
        return compat().refreshPlayer(viewer, animated, active);
    }

    static boolean refresh(Object rawMenu, Predicate<ItemStack> animated, BooleanSupplier current) {
        return compat().refreshMenu(rawMenu, animated, current);
    }
}
