package ict.minesunshineone.grilling.item;

import net.kaleidoscope.lib.recipe.ItemPolicy;

import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.*;
import net.momirealms.craftengine.core.util.*;
import net.momirealms.craftengine.core.world.World;
import net.momirealms.craftengine.core.world.context.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import java.util.*;

public final class SkewerPlateItemBehavior extends BlockItemBehavior {
    private record Seed(UUID world, long pos, ItemStack plate) { }
    private static final ThreadLocal<Seed> PLACING = new ThreadLocal<>();
    private final KaleidoscopeGrillingPlugin plugin;
    private final boolean packed;
    public SkewerPlateItemBehavior(KaleidoscopeGrillingPlugin plugin, boolean packed) { super(Key.of(SkewerPlateData.ID)); this.plugin = plugin; this.packed = packed; }
    public static ItemStack prepared(BlockEntity entity) {
        Seed seed = PLACING.get(); return seed != null && seed.pos == entity.pos.asLong() && seed.world.equals(entity.world.world().uuid()) ? seed.plate.asOne() : null;
    }
    @Override public InteractionResult use(World world, net.momirealms.craftengine.core.entity.player.Player user, InteractionHand hand) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        Player player = (Player) user.platformPlayer(); ItemStack held = player.getInventory().getItem(hand == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND);
        if (!ItemPolicy.consumable(held)) return InteractionResult.FAIL;
        if (!packed) {
            if(!player.hasActiveItem())plugin.skewerEating().hydrate(held);
            Boolean canAlwaysEat=GrillingItemComponents.canAlwaysEat(held);
            return user.isSecondaryUseActive()||canAlwaysEat==null||!canAlwaysEat&&player.getFoodLevel()>=20?InteractionResult.FAIL:InteractionResult.PASS;
        }
        if (user.isSecondaryUseActive() || SkewerPlateData.read(held, plugin).isEmpty()
                || !plugin.getConfig().getBoolean("skewers.allow-full-hunger", true) && player.getFoodLevel() >= 20) return InteractionResult.FAIL;
        player.startUsingItem(hand == InteractionHand.MAIN_HAND ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND); return InteractionResult.SUCCESS_AND_CANCEL;
    }
    @Override public InteractionResult useOnBlock(UseOnContext context) {
        if (!plugin.isEnabled()) return InteractionResult.FAIL;
        if (!context.isSecondaryUseActive()) {
            if (context.getPlayer() != null)
                return use(context.getLevel(), context.getPlayer(), context.getHand());
            return InteractionResult.PASS;
        }
        if (context.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        var pos = context.getClickedPos();
        var world = (org.bukkit.World) context.getLevel().platformWorld();
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(world, pos.x() >> 4, pos.z() >> 4)) return InteractionResult.FAIL;
        return place(new BlockPlaceContext(context));
    }

    @Override public InteractionResult place(BlockPlaceContext context) {
        if (!plugin.isEnabled() || !context.isSecondaryUseActive() || context.getClickedFace() != Direction.UP)
            return InteractionResult.FAIL;
        var pos = context.getAgainstPos(); var world = (org.bukkit.World) context.getLevel().platformWorld();
        org.bukkit.Location location = new org.bukkit.Location(world, pos.x(), pos.y(), pos.z());
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(location) || !world.isChunkLoaded(pos.x() >> 4, pos.z() >> 4))
            return InteractionResult.FAIL;
        org.bukkit.block.Block clicked = location.getBlock();
        net.momirealms.craftengine.core.block.ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(clicked);
        boolean table = plugin.cookeryTable(state);
        if (table && !plugin.getConfig().getBoolean("skewers.intercept-kitchen-table", true)) return InteractionResult.PASS;
        boolean surface = table || state != null && isTableOrCounterBlock(state);
        // Loose skewers may start a serving on a table, not create a plate on arbitrary terrain.
        if (!surface && (!packed || !supportsSkewerPlate(clicked, state))) return InteractionResult.PASS;
        ItemStack source = (ItemStack) context.getItem().platformItem();
        ItemStack plate;
        if (!ItemPolicy.placeable(source)) return InteractionResult.FAIL;
        if (packed) {
            if (!SkewerPlateData.plate(source)) return InteractionResult.FAIL;
            var contents = SkewerPlateData.read(source, plugin);
            if (contents.isEmpty()) return InteractionResult.PASS;
            plate = SkewerPlateData.write(source, contents, plugin);
        } else {
            if (!SkewerPlateData.skewer(source, plugin)) return InteractionResult.FAIL;
            plate = SkewerPlateData.create(List.of(source.asOne()), plugin);
        }
        if (plate == null) return InteractionResult.FAIL;
        Seed previous = PLACING.get(); PLACING.set(new Seed(context.getLevel().uuid(), context.getClickedPos().asLong(), plate));
        try { return super.place(context); } finally { if (previous == null) PLACING.remove(); else PLACING.set(previous); }
    }

    private static boolean supportsSkewerPlate(org.bukkit.block.Block block, net.momirealms.craftengine.core.block.ImmutableBlockState state) {
        if (state != null) {
            if (SkewerPlateData.ID.equals(state.owner().value().id().asString())) {
                return false;
            }
            if (block.getType() == org.bukkit.Material.BARRIER) {
                return false;
            }
            return hasFullTopCollision(block);
        }
        if (block.getBlockData().isFaceSturdy(org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockSupport.FULL)) {
            return true;
        }
        return hasFullTopCollision(block);
    }

    private static boolean hasFullTopCollision(org.bukkit.block.Block block) {
        for (org.bukkit.util.BoundingBox box : block.getCollisionShape().getBoundingBoxes()) {
            if (box.getMinX() <= 0.0 && box.getMaxX() >= 1.0
                    && box.getMinZ() <= 0.0 && box.getMaxZ() >= 1.0
                    && box.getMaxY() >= 1.0) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTableOrCounterBlock(net.momirealms.craftengine.core.block.ImmutableBlockState state) {
        String path = state.owner().value().id().value().toLowerCase(Locale.ROOT);
        for (String segment : path.split("[_./-]")) {
            if ("table".equals(segment) || "counter".equals(segment) || "cabinet".equals(segment)) {
                return true;
            }
        }
        return false;
    }
}
