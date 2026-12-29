package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.block.entity.SeasoningBottleController;
import net.kaleidoscope.lib.block.GuardedBlockItemBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;

public final class SeasoningItemBehavior extends GuardedBlockItemBehavior {
    public SeasoningItemBehavior(Key item, Key block) { super(item, block); }

    @Override public InteractionResult place(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        try {
            org.bukkit.inventory.ItemStack stack = (org.bukkit.inventory.ItemStack) context.getItem().platformItem();
            if (!SeasoningData.bottle(stack)) return InteractionResult.FAIL;
            SeasoningData.ingredients(stack);
        } catch (IllegalArgumentException invalid) {
            return InteractionResult.FAIL;
        }
        Direction facing = context.getHorizontalDirection().opposite();
        InteractionResult result = super.place(context);
        if (result == InteractionResult.SUCCESS) {
            var storage = context.getLevel().storageWorld();
            BlockEntity entity = storage == null ? null : storage.getBlockEntityAtIfLoaded(pos, false);
            SeasoningBottleController controller = entity == null ? null : entity.controller.get(SeasoningBottleController.class, 0);
            if (controller != null) {
                controller.setFacing(facing);
            }
        }
        return result;
    }
}
