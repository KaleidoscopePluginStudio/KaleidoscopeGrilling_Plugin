package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.block.entity.AdvancedRackController;
import ict.minesunshineone.grilling.block.entity.GrillController;
import ict.minesunshineone.grilling.block.entity.OilPotController;
import ict.minesunshineone.grilling.block.entity.OilPressController;
import ict.minesunshineone.grilling.block.entity.SeasoningBottleController;
import ict.minesunshineone.grilling.block.entity.SkewerPlateController;
import ict.minesunshineone.grilling.block.entity.VatController;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/** Consolidated MONITOR BlockBreakEvent drop-suppression dispatcher and single-pass inventory hydration. */
public final class GrillingLifecycleListener implements Listener {
    private static final String OIL_PRESS = "kaleidoscope_grilling:oil_press";
    private static final String SEASONING_BOTTLE = "kaleidoscope_grilling:seasoning_bottle";

    private final KaleidoscopeGrillingPlugin plugin;

    public GrillingLifecycleListener(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
    }

    public void hydrateAll(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item == null || item.isEmpty()) {
                continue;
            }
            Key key = Items.key(item);
            String id = key.asString();
            if (OilPotData.FILLED.equals(id) || OilPotData.EMPTY.equals(id)
                    || OilPotData.FALLBACK.equals(id) || OilPotData.FALLBACK_EMPTY.equals(id)) {
                if (OilPotData.typed(item) || OilPotData.FALLBACK.equals(id) || OilPotData.FALLBACK_EMPTY.equals(id)) {
                    try {
                        ItemStack result = OilPotData.write(item, OilPotData.read(item), this.plugin);
                        if (result != null && !result.equals(item)) {
                            inventory.setItem(slot, result);
                        }
                    } catch (IllegalArgumentException invalid) {
                        this.plugin.getLogger().warning("Invalid oil pot data retained in slot " + slot + " for " + player.getUniqueId());
                    }
                }
                continue;
            }
            if (SeasoningData.bottle(item)) {
                try {
                    SeasoningData.refresh(item, this.plugin);
                    inventory.setItem(slot, item);
                } catch (IllegalArgumentException invalid) {
                    this.plugin.getLogger().warning("Invalid seasoning bottle retained in slot " + slot + " for " + player.getUniqueId());
                }
                continue;
            }
            if (SkewerPlateData.PLATE.equals(key)) {
                try {
                    ItemStack updated = SkewerPlateData.write(item, SkewerPlateData.read(item, this.plugin), this.plugin);
                    if (updated != null && !updated.equals(item)) {
                        inventory.setItem(slot, updated);
                    }
                } catch (IllegalArgumentException invalid) {
                    this.plugin.getLogger().warning("Invalid packed plate retained for " + player.getUniqueId());
                }
                continue;
            }
            if (SkewerData.intrinsic(key) && SkewerData.upgradePlacementHint(item)) {
                inventory.setItem(slot, item);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        SafeScheduler.runEntity(this.plugin, player, () -> hydrateAll(player));
    }

    @EventHandler
    public void onReload(CraftEngineReloadEvent event) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            SafeScheduler.runEntity(this.plugin, player, () -> hydrateAll(player));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(block);
        if (state == null) {
            return;
        }
        String id = state.owner().value().id().asString();
        boolean suppress = !event.isDropItems() || event.getPlayer().getGameMode() == GameMode.CREATIVE;
        switch (id) {
            case GrillingKeys.GRILL -> {
                GrillController grill = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), GrillController.class);
                if (grill != null) {
                    grill.suppressDrops(!event.isDropItems());
                    SafeScheduler.runRegion(this.plugin, block.getLocation(), () -> grill.suppressDrops(false));
                }
            }
            case VatData.ID -> {
                VatController vat = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), VatController.class);
                if (vat != null) {
                    // The portable vat is produced by its controller, outside the normal CE loot table.
                    // Apply the same native tool check before that controller can return a filled item.
                    vat.suppressDrops(suppress || !BlockStateUtils.isCorrectTool(
                            state, ItemStackUtils.wrap(event.getPlayer().getInventory().getItemInMainHand())));
                    Location location = block.getLocation();
                    SafeScheduler.runRegion(this.plugin, location, () -> vat.suppressDrops(false));
                }
            }
            case OIL_PRESS -> {
                OilPressController press = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), OilPressController.class);
                if (press != null) {
                    press.suppressDrops(suppress);
                    SafeScheduler.runRegion(this.plugin, block.getLocation(), () -> press.suppressDrops(false));
                }
            }
            case OilPotData.FALLBACK -> {
                OilPotController pot = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), OilPotController.class);
                if (pot != null) {
                    pot.suppressDrops(suppress);
                    SafeScheduler.runRegion(this.plugin, block.getLocation(), () -> pot.suppressDrops(false));
                }
            }
            case SEASONING_BOTTLE -> {
                SeasoningBottleController bottle = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), SeasoningBottleController.class);
                if (bottle != null) {
                    bottle.suppressDrops(suppress);
                    SafeScheduler.runRegion(this.plugin, block.getLocation(), () -> bottle.suppressDrops(false));
                }
            }
            case SkewerPlateData.ID -> {
                SkewerPlateController plate = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), SkewerPlateController.class);
                if (plate != null) {
                    plate.suppressDrops(suppress);
                    SafeScheduler.runRegion(this.plugin, block.getLocation(), () -> plate.suppressDrops(false));
                }
            }
            case AdvancedRackData.ID -> {
                AdvancedRackController rack = BlockControllers.existing(
                        block.getWorld(), new BlockPos(block.getX(), block.getY(), block.getZ()), AdvancedRackController.class);
                if (rack != null) {
                    rack.suppressDrops(suppress);
                    SafeScheduler.runRegion(this.plugin, block.getLocation(), () -> rack.suppressDrops(false));
                }
            }
            default -> { }
        }
    }
}
