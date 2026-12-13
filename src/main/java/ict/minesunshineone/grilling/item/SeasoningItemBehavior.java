package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.block.entity.SeasoningBottleController;
import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import net.momirealms.craftengine.core.world.context.UseOnContext;

public final class SeasoningItemBehavior extends BlockItemBehavior {
    private final boolean pending;
    public SeasoningItemBehavior(Key block, boolean pending) { super(block); this.pending = pending; }
    @Override public InteractionResult useOnBlock(UseOnContext context) { return pending && !context.isSecondaryUseActive() ? InteractionResult.PASS : super.useOnBlock(context); }
    @Override public InteractionResult place(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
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
