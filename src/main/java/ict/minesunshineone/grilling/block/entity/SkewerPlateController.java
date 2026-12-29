package ict.minesunshineone.grilling.block.entity;

import net.kaleidoscope.lib.recipe.ItemPolicy;

import ict.minesunshineone.grilling.item.*;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SkewerPlateRules;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import ict.minesunshineone.grilling.item.GrillingItemComponents;
import net.kaleidoscope.lib.compat.GameRuleCompat;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class SkewerPlateController extends WorkstationController {
    private final ItemDisplaySlots display;
    private ItemStack template;
    private boolean dirty = true, suppressDrops;
    private long generation = -1;
    public SkewerPlateController(BlockEntity entity, KaleidoscopeGrillingPlugin plugin) {
        super(entity, plugin, "skewer_plate");
        this.display = ItemDisplaySlots.forContainer(plugin, entity.pos, SkewerPlateRules.CAPACITY);
    }
    private KaleidoscopeGrillingPlugin grilling() { return (KaleidoscopeGrillingPlugin) plugin; }
    private Location location() { return new Location((World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    @Override public void loadCustomDataFromItem(Item item) {
        ItemStack packed = SkewerPlateItemBehavior.prepared(blockEntity);
        if (packed == null) { var stack = (ItemStack) item.platformItem(); packed = SkewerPlateData.plate(stack) ? stack.asOne() : SkewerPlateData.create(List.of(stack.asOne()), grilling()); }
        if (packed == null) throw new IllegalStateException("Skewer plate item unavailable");
        inputs.clear(); inputs.addAll(SkewerPlateData.read(packed, grilling())); template = SkewerPlateData.template(packed); changed();
    }
    private boolean owned(){return sourceOwned()&&blockEntity.world.getBlockStateAtIfLoaded(blockEntity.pos)==blockEntity.blockState&&blockEntity.world.getBlockEntityAtIfLoaded(blockEntity.pos,false)==blockEntity;}
    @Override public void interact(Player player){interact(player,EquipmentSlot.HAND);}
    public boolean interact(Player player, EquipmentSlot hand) {
        if(delivering()||!owned()||!Bukkit.isOwnedByCurrentRegion(player)||player.getWorld()!=location().getWorld()||hand!=EquipmentSlot.HAND&&hand!=EquipmentSlot.OFF_HAND)return false;
        Location origin=location();ItemStack held = player.getInventory().getItem(hand).clone();var before=copyItems(inputs);ItemStack previous=template==null?null:template.clone();
        java.util.function.BooleanSupplier same=()->owned()&&before.equals(inputs)&&Objects.equals(previous,template);
        if (held.isEmpty()) {
            if (hand != EquipmentSlot.HAND) return false;
            boolean remove = before.size() <= 1;
            // Old saves may already contain empty plates. A permitted empty-hand click
            // clears them without awarding anything. Never remove a replacement block.
            if (remove) {
                if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.BREAK, origin)
                        || !same.getAsBoolean() || !Bukkit.isOwnedByCurrentRegion(player)) return true;
                BlockBreakEvent event = new BlockBreakEvent(origin.getBlock(), player);
                event.setDropItems(false);
                if (!event.callEvent() || !same.getAsBoolean() || !Bukkit.isOwnedByCurrentRegion(player)
                        || player.getWorld() != origin.getWorld()) return true;
            }
            ItemStack result = before.isEmpty() ? held : before.getLast();
            if (!replaceHand(player, hand, held, result, same, () -> {
                if (remove) return removeForPickup();
                inputs.removeLast();
                return true;
            })) return true;
            if(Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin, Sound.ENTITY_ITEM_FRAME_REMOVE_ITEM, .8f, 1); return true;
        }
        if (!ItemPolicy.placeable(held) || !SkewerPlateData.skewer(held, grilling())) return true;
        if (player.isSneaking() && hand != EquipmentSlot.HAND) return false;
        if (inputs.size() >= SkewerPlateRules.CAPACITY) return true;
        List<ItemStack> next = new ArrayList<>(inputs); next.add(held.asOne());
        ItemStack prepared = pack(next);
        if (prepared == null) return true;
        ItemStack nextTemplate=SkewerPlateData.template(prepared),added=held.asOne(),remaining=player.getGameMode()==GameMode.CREATIVE?held:held.asQuantity(held.getAmount()-1);
        if(!replaceHand(player,hand,held,remaining,same,()->{template=nextTemplate;inputs.add(added);return true;}))return true;
        if(Bukkit.isOwnedByCurrentRegion(player)&&player.getWorld()==origin.getWorld())origin.getWorld().playSound(origin, Sound.ENTITY_ITEM_FRAME_ADD_ITEM, .8f, 1); return true;
    }
    // Reject invalid additions before debiting the hand. On break, fall back to the individual skewers.
    private ItemStack pack(List<ItemStack> contents) {
        try {
            return template == null ? SkewerPlateData.create(contents, grilling()) : SkewerPlateData.write(template, contents, grilling());
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }
    private boolean removeForPickup() {
        var world = blockEntity.world;
        boolean previous = suppressDrops;
        suppressDrops = true;
        try {
            // The hand transaction rolls back if native removal is rejected. onRemove must
            // not also drop a packed plate containing the skewer being delivered.
            return LevelProxy.INSTANCE.removeBlock(world.world().minecraftWorld(), LocationUtils.toBlockPos(blockEntity.pos), false);
        } finally {
            suppressDrops = previous;
        }
    }
    @Override public boolean insert(ItemStack item) { return false; }
    @Override public boolean begin() { return false; }
    @Override protected void processChanged() { dirty = true; }
    @Override public void preBlockStateChange(net.momirealms.craftengine.core.block.ImmutableBlockState state) { dirty = true; }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(display); }
    @Override public void onLoad() {
        if (inputs.size() > SkewerPlateRules.CAPACITY || inputs.stream().anyMatch(item -> item.getAmount() != 1 || !SkewerPlateData.skewer(item, grilling()))) throw new IllegalArgumentException("Invalid plate inventory");
        display.activate(); dirty = true; render();
    }
    @Override public void onUnload() { display.deactivate(); }
    @Override public void tick() { if(delivering()||!dirty&&generation==grilling().contentGeneration())return;if(owned())render(); }
    private void render() {
        if ((!dirty && generation == grilling().contentGeneration()) || blockEntity.world == null) return;
        var facing = blockEntity.blockState.get(blockEntity.blockState.<Direction>getProperty("facing"), Direction.SOUTH);
        float yaw = switch (facing) { case WEST -> -90; case NORTH -> -180; case EAST -> -270; default -> 0; };
        Quaternionf root = new Quaternionf().rotateY((float) Math.toRadians(yaw));
        List<ItemDisplaySlots.Draw> frame = new ArrayList<>();
        var slots = SkewerPlateRules.slots(inputs.size());
        for (int index = 0; index < inputs.size(); index++) {
            var slot = slots[index];
            var translation = new Vector3f(slot[0] / 16 - .5f, slot[1] / 16 - .5f, slot[2] / 16 - .5f).rotate(root);
            var rotation = new Quaternionf(root).rotateY((float) Math.toRadians(slot[3])).rotateZ((float) Math.PI).rotateX((float) Math.PI / 2);
            var model = grilling().skewerVisuals().display(inputs.get(index));
            if (model != null) frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(model, new Vector3f(.8f), rotation, (byte) 8, -1), translation));
        }
        display.publish(frame); dirty = false; generation = grilling().contentGeneration();
    }
    public void suppressDrops(boolean value) { suppressDrops = value; }
    @Override public void onRemove() {
        display.deactivate();
        if (blockEntity.world != null && !suppressDrops && !inputs.isEmpty() && GameRuleCompat.blockDrops(location().getWorld())) {
            ItemStack packed = pack(inputs);
            if (packed != null) location().getWorld().dropItem(location().add(.5, .5, .5), packed);
            else for (ItemStack item : inputs) location().getWorld().dropItem(location().add(.5, .5, .5), item);
        }
        inputs.clear();
    }
    @Override protected void saveProcess(CompoundTag data) { if (template != null) data.putString("plate_template", Items.encodeBytes(template)); }
    @Override protected void loadProcess(CompoundTag data) {
        if (data.containsKey("plate_template")) {
            template = Items.decodeBytes(data.getString("plate_template"));
            if (!SkewerPlateData.plate(template) || template.getAmount() != 1) throw new IllegalArgumentException("Invalid plate template");
            GrillingItemComponents.unsetContainer(template);
        }
    }
}
