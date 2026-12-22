package ict.minesunshineone.grilling.item;

import net.momirealms.craftengine.bukkit.item.behavior.BlockItemBehavior;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.BlockPlaceContext;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import java.util.UUID;

public final class AdvancedRackItemBehavior extends BlockItemBehavior {
    private record Seed(UUID world, long pos) { }
    private static final ThreadLocal<Seed> PLACING = new ThreadLocal<>();
    private final ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin plugin;
    public AdvancedRackItemBehavior(ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin plugin){super(Key.of(AdvancedRackData.ID));this.plugin=plugin;}
    public static boolean placing(BlockEntity entity) {
        Seed seed = PLACING.get();
        return seed != null && entity != null && entity.world != null && entity.world.world() != null
                && seed.world.equals(entity.world.world().uuid()) && seed.pos == entity.pos.asLong();
    }
    @Override public InteractionResult place(BlockPlaceContext context) {
        var pos=context.getClickedPos();var world=(org.bukkit.World)context.getLevel().platformWorld();
        if(!Bukkit.isOwnedByCurrentRegion(new Location(world,pos.x(),pos.y(),pos.z()))||context.getPlayer()!=null&&!Bukkit.isOwnedByCurrentRegion((org.bukkit.entity.Player)context.getPlayer().platformPlayer()))return InteractionResult.FAIL;
        try{AdvancedRackData.read(((ItemStack)context.getItem().platformItem()).asOne());}catch(IllegalArgumentException invalid){return InteractionResult.FAIL;}
        Seed previous=PLACING.get();PLACING.set(new Seed(context.getLevel().uuid(),pos.asLong()));
        InteractionResult result;
        try{result=super.place(context);}finally{if(previous==null)PLACING.remove();else PLACING.set(previous);}
        if(result.success()&&context.getPlayer()!=null&&world.isChunkLoaded(pos.x()>>4,pos.z()>>4)&&Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4)){
            var state=net.momirealms.craftengine.bukkit.api.CraftEngineBlocks.getCustomBlockState(world.getBlockAt(pos.x(),pos.y(),pos.z()));
            if(state!=null&&state.owner().value().id().asString().equals(AdvancedRackData.ID))plugin.advancements().award((org.bukkit.entity.Player)context.getPlayer().platformPlayer(),"neat_and_orderly");
        }
        return result;
    }
}
