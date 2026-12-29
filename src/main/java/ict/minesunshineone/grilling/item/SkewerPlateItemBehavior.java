package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import net.kaleidoscope.lib.block.GuardedBlockItemBehavior;
import net.kaleidoscope.lib.recipe.ItemPolicy;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.util.*;

public final class SkewerPlateItemBehavior extends GuardedBlockItemBehavior {
    private record Seed(UUID world, long pos, ItemStack plate) { }
    private static final ThreadLocal<Seed> PLACING = new ThreadLocal<>();
    private final KaleidoscopeGrillingPlugin plugin;
    private final boolean packed;
    public SkewerPlateItemBehavior(KaleidoscopeGrillingPlugin plugin, Key item, boolean packed) {
        super(item, SkewerPlateData.PLATE);
        this.plugin = plugin;
        this.packed = packed;
    }
    public static ItemStack prepared(BlockEntity entity) {
        Seed seed = PLACING.get(); return seed != null && seed.pos == entity.pos.asLong() && seed.world.equals(entity.world.world().uuid()) ? seed.plate.asOne() : null;
    }
    @Override public InteractionResult use(World world, net.momirealms.craftengine.core.entity.player.Player user, InteractionHand hand) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        Player player = (Player) user.platformPlayer();
        EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        ItemStack held = player.getInventory().getItem(slot);
        // Sneak-use in air is reserved for offhand disassembly, not placement.
        if (user.isSecondaryUseActive() || !ItemPolicy.consumable(held)) return InteractionResult.FAIL;
        if (!packed) {
            if (!player.hasActiveItem()) plugin.skewerEating().hydrate(held);
            Boolean always = GrillingItemComponents.canAlwaysEat(held);
            return always == null || !always && player.getFoodLevel() >= 20 ? InteractionResult.FAIL : InteractionResult.PASS;
        }
        if (!plugin.getConfig().getBoolean("skewers.allow-full-hunger", true) && player.getFoodLevel() >= 20)
            return InteractionResult.FAIL;
        try {
            if (SkewerPlateData.read(held, plugin).isEmpty()) return InteractionResult.FAIL;
        } catch (IllegalArgumentException invalid) {
            return InteractionResult.FAIL;
        }
        player.startUsingItem(slot);
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    @Override public InteractionResult place(BlockPlaceContext context) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        if (!plugin.getConfig().getBoolean("skewers.intercept-kitchen-table", true)) {
            var pos = context.getAgainstPos();
            var world = (org.bukkit.World) context.getLevel().platformWorld();
            if (!net.kaleidoscope.lib.block.BlockControllers.owned(world, pos)) return InteractionResult.FAIL;
            if (plugin.cookeryTable(CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(), pos.y(), pos.z()))))
                return InteractionResult.PASS;
        }
        ItemStack source = (ItemStack) context.getItem().platformItem();
        ItemStack plate;
        try {
            if (packed) {
                var contents = SkewerPlateData.read(source, plugin);
                if (contents.isEmpty()) return InteractionResult.FAIL;
                plate = SkewerPlateData.write(source, contents, plugin);
            } else {
                if (!SkewerPlateData.skewer(source, plugin)) return InteractionResult.FAIL;
                plate = SkewerPlateData.create(List.of(source.asOne()), plugin);
            }
        } catch (IllegalArgumentException invalid) {
            return InteractionResult.FAIL;
        }
        if (plate == null) return InteractionResult.FAIL;
        Seed previous = PLACING.get(); PLACING.set(new Seed(context.getLevel().uuid(), context.getClickedPos().asLong(), plate));
        try {
            return super.place(context);
        } finally {
            if (previous == null) PLACING.remove(); else PLACING.set(previous);
        }
    }
}
