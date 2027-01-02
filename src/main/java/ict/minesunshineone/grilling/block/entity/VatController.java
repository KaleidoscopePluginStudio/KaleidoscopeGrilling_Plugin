package ict.minesunshineone.grilling.block.entity;

import net.kaleidoscope.lib.block.LoadedControllers;
import ict.minesunshineone.grilling.item.*;
import ict.minesunshineone.grilling.recipe.*;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.*;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class VatController extends WorkstationController implements net.kaleidoscope.lib.fluid.FluidPort.Storage {
    private static final LoadedControllers<VatController> LOADED = new LoadedControllers<>();
    public static void wakeAll() { LOADED.onRegions(v -> v.ticker.wakeUp()); }
    public static void clearLoaded() { LOADED.clear(); }
    private final SleepingBlockEntityTicker<VatController> ticker =
            new SleepingBlockEntityTicker<>((level, pos, state, controller) -> controller.tick());
    private final VatTank tank = new VatTank();
    private final ItemDisplaySlots display;
    private ItemStack template;
    private String encodedTemplate;
    private int shownLevel = -1;
    private boolean dirty = true, suppressDrops, initialized;
    private long generation = Long.MIN_VALUE;
    private VatFluids.Container shownProfile;
    private record PotFill(ItemStack result,OilPotState state,String fluid,int available,int buckets,long activation,long generation){ }
    public VatController(BlockEntity entity, AddonPlugin plugin) {
        super(entity, plugin, "big_vat");
        this.display = ItemDisplaySlots.forContainer(plugin, entity.pos, 1);
    }
    private KaleidoscopeGrillingPlugin grilling() { return (KaleidoscopeGrillingPlugin) plugin; }
    public Location location() { return new Location((World) blockEntity.world.world().platformWorld(), blockEntity.pos.x(), blockEntity.pos.y(), blockEntity.pos.z()); }
    public boolean owned() { return !delivering() && sourceOwned(); }
    public String fluid() { return tank.fluid(); }
    public int amount() { return tank.amount(); }
    public int fill(String fluid, int amount, boolean simulate) { if (!owned() || template == null || !initialized) return 0; int result = tank.fill(fluid, amount, true); if (simulate || result==0) return result; changed(); return tank.fill(fluid,result,false); }
    public int drain(String fluid, int amount, boolean simulate) { if (!owned()) return 0; int result = tank.drain(fluid, amount, true); if (simulate || result==0) return result; changed(); return tank.drain(fluid,result,false); }
    @Override public int capacity() { return VatTank.CAPACITY; }
    @Override public boolean insertExact(String id, int volume, boolean simulate) {
        if (volume <= 0 || !owned() || !initialized || template == null || CraftEngine.instance().isReloading()
                || grilling().vatFluids().fluid(id) == null || tank.fill(id, volume, true) != volume) return false;
        if (!simulate) { tank.fill(id, volume, false); changed(); }
        return true;
    }
    @Override public boolean extractExact(String id, int volume, boolean simulate) {
        if (volume <= 0 || !owned() || CraftEngine.instance().isReloading() || tank.drain(id, volume, true) != volume) return false;
        if (!simulate) { tank.drain(id, volume, false); changed(); }
        return true;
    }
    public boolean insertExact(String fluid, int amount) { return insertExact(fluid, amount, false); }
    @Override public void interact(Player player) { interact(player, EquipmentSlot.HAND); }
    public void interact(Player player, EquipmentSlot hand) {
        if (!owned() || !Bukkit.isOwnedByCurrentRegion(player) || CraftEngine.instance().isReloading()) return;
        ItemStack held = player.getInventory().getItem(hand);
        VatFluids.Container current = grilling().vatFluids().fluid(tank.fluid());
        if (OilPotData.pot(held) && current != null && current.oil() != OilPotState.Type.FAT) {
            ItemStack before=held.clone();PotFill prepared;
            try { prepared=preparePot(before); } catch (IllegalArgumentException invalid) { reject(player); return; }
            if(prepared==null){reject(player);return;}
            if(replaceHand(player,hand,before,prepared.result(),()->potMatches(prepared),()->commitPot(prepared)))
                sound(player.getLocation().toBlockLocation().add(.5,.5,.5), SoundCategory.PLAYERS, current.lavaSound(), false,
                        .9f, .8f + .5f * prepared.state().points() / 64);
            return;
        }
        var filled = grilling().vatFluids().filled(Items.id(held));
        // The source oil-bucket branch precedes generic FluidUtil transfer.
        if (filled != null && filled.oil() != OilPotState.Type.FAT) {
            ItemStack empty = Items.create(filled.empty(), 1);
            if (empty == null || !transferFluid(player,hand,empty,filled,true)) { reject(player); return; }
            sound(location().add(.5,.5,.5),SoundCategory.BLOCKS,filled.lavaSound(),false,.9f,.8f+.5f*tank.amount()/VatTank.CAPACITY); return;
        }
        var empty = grilling().vatFluids().empty(Items.id(held), tank.fluid(), tank.amount());
        if (empty != null) {
            ItemStack output = Items.create(empty.filled(), 1);
            if (output != null) { if(transferFluid(player,hand,output,empty,false))fluidSound(player,empty.lavaSound(),true); return; }
        }
        if (filled != null) {
            ItemStack output = Items.create(filled.empty(), 1);
            if (output != null && transferFluid(player,hand,output,filled,true)) { fluidSound(player,filled.lavaSound(),false); return; }
        }
        player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.big_vat_status", Component.text(tank.amount() / 1000f), Component.text(8)));
    }
    private PotFill preparePot(ItemStack original){
        if(!owned()||!initialized||template==null||CraftEngine.instance().isReloading())return null;
        long activation=plugin.activation(),generation=plugin.contentGeneration();
        String fluid=tank.fluid();int available=tank.amount();var profile=grilling().vatFluids().fluid(fluid);
        if(profile==null||profile.oil()==OilPotState.Type.FAT)return null;
        var pot=OilPotData.read(original);int buckets=VatTank.oilPotBuckets(available,pot.points());
        if(buckets<=0||!pot.fill(profile.oil(),buckets*8))return null;
        var result=OilPotData.write(original,pot,grilling());return result==null?null:new PotFill(result,pot,fluid,available,buckets,activation,generation);
    }
    private boolean potMatches(PotFill plan){return sourceOwned()&&initialized&&template!=null&&!CraftEngine.instance().isReloading()&&plugin.activation()==plan.activation()&&plugin.contentGeneration()==plan.generation()&&tank.fluid().equals(plan.fluid())&&tank.amount()==plan.available();}
    private boolean commitPot(PotFill plan){if(!potMatches(plan))return false;return tank.drain(plan.fluid(),plan.buckets()*1000,false)==plan.buckets()*1000;}
    private boolean transferFluid(Player player, EquipmentSlot hand, ItemStack output, VatFluids.Container mapping, boolean fill) {
        String fluid = mapping.fluid();
        int amount = mapping.amount();
        if(!owned()||!initialized||template==null||amount<=0)return false;
        String beforeFluid=tank.fluid();int before=tank.amount();
        java.util.function.BooleanSupplier valid=()->initialized&&template!=null&&tank.fluid().equals(beforeFluid)&&tank.amount()==before
                && !CraftEngine.instance().isReloading()
                && mapping.equals(fill ? grilling().vatFluids().filled(mapping.filled())
                        : grilling().vatFluids().empty(mapping.empty(), fluid, before))
                && (fill ? tank.fill(fluid, amount, true) : tank.drain(fluid, amount, true)) == amount;
        Runnable commit=()->{if(fill)tank.fill(fluid,amount,false);else tank.drain(fluid,amount,false);};
        if(player.getGameMode()==GameMode.CREATIVE)return claim(player,List.of(),valid,commit);
        var held=player.getInventory().getItem(hand).clone();
        // NeoForge transforms an unstacked container in the hand that initiated the transfer.
        if(held.getAmount()==1)return replaceHand(player,hand,held,output,valid,()->{commit.run();return true;});
        return exchange(player,hand,output,valid,commit);
    }
    private static void fluidSound(Player player,boolean lava,boolean fill){
        sound(player.getLocation().add(0,.5,0),SoundCategory.BLOCKS,lava,fill,1,1);
    }
    private static void sound(Location at,SoundCategory category,boolean lava,boolean fill,float volume,float pitch){
        at.getWorld().playSound(at,fill ? lava ? Sound.ITEM_BUCKET_FILL_LAVA : Sound.ITEM_BUCKET_FILL
                : lava ? Sound.ITEM_BUCKET_EMPTY_LAVA : Sound.ITEM_BUCKET_EMPTY,category,volume,pitch);
    }
    private static void reject(Player player) { player.sendActionBar(Component.translatable("message.kaleidoscope_grilling.big_vat_reject")); }
    @Override public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(this.ticker);
    }
    @Override public boolean begin() { return false; }
    @Override public boolean insert(ItemStack item) { return false; }
    @Override protected void processChanged() { dirty = true; ticker.wakeUp(); }
    @Override public boolean hasElement() { return true; }
    @Override public void gatherElements(java.util.function.Consumer<BlockEntityElement> consumer) { consumer.accept(display); }
    @Override public void onLoad() {
        initialized = initialized || !OilApplianceItemBehavior.placing(blockEntity);
        if (initialized && template == null) template = Items.create(VatData.ID, 1);
        LOADED.add(this, plugin);
        display.activate(); dirty = true; ticker.wakeUp(); tick();
    }
    @Override public void onUnload() { LOADED.remove(this); display.deactivate(); }
    @Override
    public void tick() {
        long currentGen = this.plugin.contentGeneration();
        if (!this.dirty && this.generation == currentGen && (!this.initialized || this.template != null)) {
            this.ticker.sleep();
            return;
        }
        if (!owned()) {
            return;
        }
        if (this.initialized && this.template == null) {
            this.template = Items.create(VatData.ID, 1);
            if (this.template != null) {
                changed();
            }
        }
        VatFluids.Container profile = grilling().vatFluids().fluid(this.tank.fluid());
        int level = tank.level();
        if (this.generation == currentGen && profile == this.shownProfile && level == shownLevel) {
            this.dirty = false;
            if (!this.initialized || this.template != null) {
                this.ticker.sleep();
            }
            return;
        }
        this.generation = currentGen;
        this.shownProfile = profile;
        shownLevel = level;
        this.dirty = false;
        ItemStack surface = profile == null || this.tank.amount() == 0 ? null : Items.create(profile.surface(), 1);
        this.display.publish(surface == null
                ? List.of()
                : List.of(new ItemDisplaySlots.Draw(
                        new ItemDisplaySlots.Appearance(
                                ItemStackUtils.wrap(surface),
                                new Vector3f(1),
                                new Quaternionf(),
                                (byte) 0,
                                profile.glowing() ? 0xF000F0 : -1
                        ),
                        new Vector3f(0, this.tank.height() - .5f, 0)
                )));
        if (!this.dirty && (!this.initialized || this.template != null)) {
            this.ticker.sleep();
        }
    }
    @Override public void loadCustomDataFromItem(Item item) {
        ItemStack stack = (ItemStack) item.platformItem(); VatTank saved = VatData.read(stack.asOne());
        template = stack.asOne(); encodedTemplate = null; tank.restore(saved.fluid(), saved.amount()); initialized = true; changed();
    }
    public void suppressDrops(boolean value) { suppressDrops = value; }
    @Override public void onRemove() {
        LOADED.remove(this);
        display.deactivate();
        if (initialized && !suppressDrops && blockEntity.world != null && net.kaleidoscope.lib.compat.GameRuleCompat.blockDrops(location().getWorld())) {
            ItemStack vat = VatData.write(template, tank);
            if (vat == null) throw new IllegalStateException("Vat definition unavailable; cannot preserve fluid");
            location().getWorld().dropItem(location().add(.5, .5, .5), vat);
        }
        tank.restore("", 0); initialized = false;
    }
    @Override protected void saveProcess(CompoundTag data) {
        data.putString("fluid", tank.fluid()); data.putInt("fluid_amount", tank.amount());
        if (template != null) {
            if (encodedTemplate == null) encodedTemplate = Items.encodeBytes(template);
            data.putString("vat_template", encodedTemplate);
        }
    }
    @Override protected void loadProcess(CompoundTag data) {
        boolean legacy = !data.containsKey("fluid_amount"); String fluid = data.getString("fluid", "");
        tank.restore(legacy ? VatData.legacyFluid(fluid) : fluid, legacy ? Math.clamp(data.getInt("buckets", 0), 0, 8) * 1000 : data.getInt("fluid_amount", 0));
        encodedTemplate = data.getString("vat_template", null);
        if (encodedTemplate != null) { template = Items.decodeBytes(encodedTemplate); VatData.read(template); }
        initialized = true; dirty = true; ticker.wakeUp();
    }
}
