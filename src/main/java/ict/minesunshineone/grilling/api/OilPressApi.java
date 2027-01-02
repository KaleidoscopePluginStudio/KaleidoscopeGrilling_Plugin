package ict.minesunshineone.grilling.api;

import ict.minesunshineone.grilling.block.entity.OilPressController;
import ict.minesunshineone.grilling.recipe.OilPressProcess;
import net.kaleidoscope.lib.block.BlockControllers;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import org.bukkit.Location;

/** Call from the location's Folia region; unloaded blocks are never loaded by the API. */
public final class OilPressApi {
    public enum InspectionResult { NOT_WAITING, WAITING, COMPLETED }
    private OilPressApi() { }
    public static int requiredProgress() { return OilPressProcess.REQUIRED; }
    public static boolean addProgress(Location location, int amount) {
        OilPressController press = controller(location, OilPressController.class); return press != null && press.addProgress(amount);
    }
    public static InspectionResult inspectForContainer(Location location){
        OilPressController press=controller(location,OilPressController.class);return press==null?InspectionResult.NOT_WAITING:press.inspectForContainer();
    }
    public static <T extends BlockEntityController> T controller(Location location, Class<T> type) {
        if (location == null || !location.isWorldLoaded()) return null;
        return BlockControllers.existing(location.getWorld(), BlockControllers.pos(location), type);
    }
}
