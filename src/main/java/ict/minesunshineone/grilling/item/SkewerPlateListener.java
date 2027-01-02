package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockAttemptPlaceEvent;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class SkewerPlateListener implements Listener {
    private final KaleidoscopeGrillingPlugin plugin;
    public SkewerPlateListener(KaleidoscopeGrillingPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void place(CustomBlockAttemptPlaceEvent event) {
        if (event.customBlock().id().asString().equals(SkewerPlateData.ID) && (!Bukkit.isOwnedByCurrentRegion(event.player()) || !Bukkit.isOwnedByCurrentRegion(event.location())
                || !BukkitCraftEngine.instance().antiGriefProvider().test(event.player(), Flag.PLACE, event.location()))) event.setCancelled(true);
    }
}
