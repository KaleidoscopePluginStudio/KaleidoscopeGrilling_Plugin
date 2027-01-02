package ict.minesunshineone.grilling.block.entity;

import net.kaleidoscope.lib.block.LoadedControllers;
import static ict.minesunshineone.grilling.api.GrillAutomationApi.Status.*;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.api.GrillAutomationApi;
import ict.minesunshineone.grilling.api.SkewerCompatApi;
import ict.minesunshineone.grilling.block.behavior.GrillBehavior;
import ict.minesunshineone.grilling.block.entity.render.GrillContents;
import ict.minesunshineone.grilling.item.GrillingItemComponents;
import ict.minesunshineone.grilling.item.GrillingListener;
import ict.minesunshineone.grilling.item.OilPotData;
import ict.minesunshineone.grilling.item.SeasoningData;
import ict.minesunshineone.grilling.item.SkewerData;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.kaleidoscope.lib.block.WorkstationController;
import net.kaleidoscope.lib.compat.GameRuleCompat;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.recipe.CraftingPolicy;
import net.kaleidoscope.lib.recipe.StationRecipe;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.bukkit.world.BukkitContainer;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.UpdateFlags;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.entity.render.element.BlockEntityElement;
import net.momirealms.craftengine.core.block.entity.tick.BlockEntityTicker;
import net.momirealms.craftengine.core.block.entity.tick.SleepingBlockEntityTicker;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.Container;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.WorldlyContainer;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.inventory.CraftInventoryProxy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class GrillController extends WorkstationController {
    private static final LoadedControllers<GrillController> LOADED = new LoadedControllers<>();
    public static void wakeAll() { LOADED.onRegions(g -> g.ticker.wakeUp()); }
    public static void clearLoaded() { LOADED.clear(); }

    private final SleepingBlockEntityTicker<GrillController> ticker =
            new SleepingBlockEntityTicker<>((level, pos, state, controller) -> controller.tick());

    @Override
    public <C extends BlockEntityController> BlockEntityTicker<C> createBlockEntityTicker(CEWorld world, ImmutableBlockState state) {
        return createTickerHelper(this.ticker);
    }
    private static final int[] ALL_SLOTS = {0, 1, 2};
    private static final int[] NO_SLOTS = {};

    public enum Operation { INSERT, OIL, FLIP, SEASON, EXTRACT, IGNITE, EXTINGUISH }

    public record HudData(int count, int phase, int ticks, int flips, boolean seasoned) { }

    private final GrillProcess process = new GrillProcess();
    private boolean legacyLit;
    private boolean restoreLegacy;
    private boolean refreshState = true;
    private boolean seasoned;
    private boolean failed;
    private boolean automating;
    private final GrillAutomationLease automation = new GrillAutomationLease();
    private Location automationAt;
    private int heatTicks;
    private List<String> spices = List.of();
    private final GrillContents contents;
    private final Object container;
    private final Inventory containerInventory;
    private boolean visualCookedChecked;
    private boolean renderDirty = true;
    private boolean suppressDrops;
    private int slots;
    private UUID ambienceWorld;
    private boolean ambienceLit;
    private boolean ambienceOccupied;

    public GrillController(BlockEntity entity, AddonPlugin plugin) {
        super(entity, plugin, "grill");
        this.contents = new GrillContents((KaleidoscopeGrillingPlugin) plugin, entity.pos);
        this.container = CraftEngine.instance().platform().createContainer(new Skewers());
        this.containerInventory = CraftInventoryProxy.INSTANCE.newInstance(this.container);
    }

    public HudData hudData() {
        return owned()
                ? new HudData(this.inputs.size(), this.process.phase, this.process.age, this.process.flips, this.seasoned)
                : null;
    }

    private boolean isIdleForWork() {
        return !this.automating && !delivering() && this.pending == null && this.outputs.isEmpty();
    }

    private boolean containerReady() {
        return isIdleForWork()
                && owned()
                && sourceOwned()
                && !CraftEngine.instance().isReloading()
                && this.blockEntity.world.getBlockEntityAtIfLoaded(this.blockEntity.pos, false) == this.blockEntity;
    }

    public Object container() {
        if (!containerReady()) {
            return null;
        }
        reconcileContainerReferences();
        return this.container;
    }

    public Inventory containerInventory() {
        return containerReady() ? this.containerInventory : null;
    }

    private void reconcileContainerReferences() {
        int before = this.slots;
        int index = 0;
        for (int slot = 0; slot < 3; slot++) {
            if ((before & (1 << slot)) != 0) {
                if (this.inputs.get(index).isEmpty()) {
                    this.inputs.remove(index);
                    this.slots &= ~(1 << slot);
                } else {
                    index++;
                }
            }
        }
        if (this.inputs.isEmpty()
                && (this.process.phase != 0 || this.seasoned || this.failed || this.heatTicks != 0 || !this.spices.isEmpty())) {
            reset();
            changed();
            return;
        }
        if (before != this.slots) {
            changed();
        }
    }

    private boolean canAcceptContainerInput(int slot, ItemStack value) {
        return slot >= 0 && slot < 3
                && containerReady()
                && lit()
                && this.process.phase == 0
                && !this.seasoned
                && !this.failed
                && value != null
                && !value.isEmpty()
                && automationRaw(grilling(), value);
    }

    private ItemStack containerItem(int slot) {
        int index = GrillSlots.index(this.slots, slot);
        return index < 0 ? ItemStack.empty() : this.inputs.get(index);
    }

    private void containerSet(int slot, ItemStack item, boolean dirty) {
        int index = GrillSlots.index(this.slots, slot);
        if (item.isEmpty()) {
            if (index >= 0) {
                this.inputs.remove(index);
                this.slots &= ~(1 << slot);
                if (this.inputs.isEmpty()) {
                    reset();
                }
            }
        } else if (index >= 0) {
            this.inputs.set(index, item);
        } else {
            this.inputs.add(Integer.bitCount(this.slots & ((1 << slot) - 1)), item);
            this.slots |= 1 << slot;
        }
        if (dirty) {
            changed();
        }
    }

    private final class Skewers implements BukkitContainer, WorldlyContainer, InventoryHolder {
        private boolean valid(int slot) {
            return slot >= 0 && slot < 3 && containerReady();
        }

        @Override
        public int containerSize() {
            return 3;
        }

        @Override
        public boolean isEmpty() {
            if (!containerReady()) {
                return true;
            }
            reconcileContainerReferences();
            return GrillController.this.inputs.isEmpty();
        }

        @Override
        public Item getItem(int slot) {
            if (!valid(slot)) {
                return Item.empty();
            }
            reconcileContainerReferences();
            ItemStack value = containerItem(slot);
            return value.isEmpty() ? Item.empty() : ItemStackUtils.wrap(value);
        }

        @Override
        public Item removeItem(int slot, int amount) {
            if (!valid(slot) || amount < 1 || GrillController.this.process.phase != 0 || GrillController.this.seasoned) {
                return Item.empty();
            }
            reconcileContainerReferences();
            ItemStack before = containerItem(slot);
            if (before.isEmpty()) {
                return Item.empty();
            }
            int count = Math.min(amount, before.getAmount());
            ItemStack output = before.asQuantity(count);
            containerSet(slot, before.asQuantity(before.getAmount() - count), true);
            return ItemStackUtils.wrap(output);
        }

        @Override
        public Item removeItemNoUpdate(int slot) {
            if (!valid(slot) || GrillController.this.process.phase != 0 || GrillController.this.seasoned) {
                return Item.empty();
            }
            reconcileContainerReferences();
            ItemStack output = containerItem(slot);
            containerSet(slot, ItemStack.empty(), false);
            return output.isEmpty() ? Item.empty() : ItemStackUtils.wrap(output);
        }

        @Override
        public void setItem(int slot, Item item) {
            if (!valid(slot)) {
                return;
            }
            reconcileContainerReferences();
            ItemStack value = item == null || item.isEmpty() ? ItemStack.empty() : (ItemStack) item.platformItem();
            if (value.isEmpty()) {
                containerSet(slot, ItemStack.empty(), true);
                return;
            }
            if (!canAcceptContainerInput(slot, value)) {
                return;
            }
            containerSet(slot, value.asOne(), true);
        }

        @Override
        public int maxStackSize() {
            return 1;
        }

        @Override
        public void setChanged() {
            if (containerReady()) {
                reconcileContainerReferences();
                changed();
            }
        }

        @Override
        public boolean stillValid(net.momirealms.craftengine.core.entity.player.Player player) {
            if (!containerReady() || player == null) {
                return false;
            }
            Player actor = (Player) player.platformPlayer();
            return Bukkit.isOwnedByCurrentRegion(actor)
                    && actor.isValid()
                    && actor.getWorld() == location().getWorld()
                    && actor.getLocation().distanceSquared(location()) <= 64;
        }

        @Override
        public void clearContent() {
            if (containerReady()) {
                GrillController.this.inputs.clear();
                reset();
                changed();
            }
        }

        @Override
        public List<Item> contents() {
            return List.of(getItem(0), getItem(1), getItem(2));
        }

        @Override
        public void setMaxStackSize(int size) { }

        @Override
        public WorldPosition position() {
            return GrillController.this.blockEntity.world == null
                    ? null
                    : new WorldPosition(GrillController.this.blockEntity.world.world(), GrillController.this.blockEntity.pos);
        }

        @Override
        public int[] getSlotsForFace(Direction face) {
            return containerReady() && lit() && GrillController.this.process.phase == 0
                    && !GrillController.this.seasoned && !GrillController.this.failed
                    ? ALL_SLOTS : NO_SLOTS;
        }

        @Override
        public boolean canPlaceItem(int slot, Item item) {
            if (item == null || item.isEmpty()) {
                return false;
            }
            return canAcceptContainerInput(slot, (ItemStack) item.platformItem());
        }

        // CE 26.11 passes the native destination; 26.12 passes a CE container.
        public boolean canTakeItem(Container into, int slot, Item item) {
            return false;
        }

        public boolean canTakeItem(Object into, int slot, Item item) {
            return false;
        }

        @Override
        public boolean canPlaceItemThroughFace(int slot, Item item, Direction face) {
            return canPlaceItem(slot, item);
        }

        @Override
        public boolean canTakeItemThroughFace(int slot, Item item, Direction face) {
            return false;
        }

        @Override
        public void onOpen(HumanEntity player) { }

        @Override
        public void onClose(HumanEntity player) { }

        @Override
        public List<HumanEntity> getViewers() {
            return List.of();
        }

        @Override
        public InventoryHolder getOwner() {
            return this;
        }

        @Override
        public Inventory getInventory() {
            return GrillController.this.containerInventory;
        }
    }

    private Location location() {
        return new Location(
                (World) this.blockEntity.world.world().platformWorld(),
                this.blockEntity.pos.x() + 0.5,
                this.blockEntity.pos.y() + 0.5,
                this.blockEntity.pos.z() + 0.5
        );
    }

    private boolean owned() {
        return this.plugin.isEnabled()
                && this.blockEntity.world != null
                && Bukkit.isOwnedByCurrentRegion(
                        (World) this.blockEntity.world.world().platformWorld(),
                        this.blockEntity.pos.x() >> 4,
                        this.blockEntity.pos.z() >> 4)
                && this.blockEntity.isValid();
    }

    private boolean lit() {
        var property = this.blockEntity.blockState.<Boolean>getProperty("lit");
        return property == null ? this.legacyLit : this.blockEntity.blockState.get(property);
    }

    public boolean burning() {
        if (!owned()) {
            return false;
        }
        syncState();
        return lit();
    }

    public boolean burningReadOnly() {
        return owned() && lit();
    }

    public void suppressDrops(boolean value) {
        this.suppressDrops = value;
    }

    private boolean setState(ImmutableBlockState state) {
        if (!owned()) {
            return false;
        }
        if (state == this.blockEntity.blockState) {
            return true;
        }
        this.blockEntity.world.world().setBlockState(
                this.blockEntity.pos.x(),
                this.blockEntity.pos.y(),
                this.blockEntity.pos.z(),
                state,
                UpdateFlags.UPDATE_ALL
        );
        if (!this.blockEntity.isValid() || this.blockEntity.world.getBlockStateAtIfLoaded(this.blockEntity.pos) != state) {
            return false;
        }
        this.blockEntity.setBlockState(state);
        changed();
        return true;
    }

    private void syncState() {
        if ((!this.refreshState && !this.restoreLegacy) || !owned()) {
            return;
        }
        ImmutableBlockState state = this.blockEntity.blockState;
        var legs = state.<Boolean>getProperty("legged");
        if (legs != null) {
            state = state.with(legs, GrillBehavior.legged(this.blockEntity.world.world().minecraftWorld(), this.blockEntity.pos));
        }
        var fire = state.<Boolean>getProperty("lit");
        if (fire != null && this.restoreLegacy) {
            state = state.with(fire, this.legacyLit);
        }
        if (setState(state)) {
            this.refreshState = false;
            this.restoreLegacy = false;
        }
    }

    private boolean setLit(boolean value) {
        syncState();
        if (!owned()) {
            return false;
        }
        var fire = this.blockEntity.blockState.<Boolean>getProperty("lit");
        if (fire == null) {
            this.legacyLit = value;
            changed();
            return true;
        }
        return setState(this.blockEntity.blockState.with(fire, value));
    }

    private void sound(String id, float volume, float pitch) {
        if (owned()) {
            Location at = location();
            at.getWorld().playSound(at, id, volume, pitch);
        }
    }

    public void extinguish(boolean forceUnlock) {
        if (this.automating || delivering()) {
            return;
        }
        syncState();
        if (!owned() || !lit()) {
            return;
        }
        if (forceUnlock) {
            automationForceUnlock();
        }
        if (setLit(false)) {
            float pitch = 2.6f + (ThreadLocalRandom.current().nextFloat() - ThreadLocalRandom.current().nextFloat()) * 0.8f;
            sound("minecraft:block.fire.extinguish", 0.5f, pitch);
        }
    }

    @Override
    public boolean hasElement() {
        return true;
    }

    @Override
    public void gatherElements(Consumer<BlockEntityElement> consumer) {
        consumer.accept(this.contents.display);
    }

    @Override
    protected void processChanged() {
        this.renderDirty = true;
        this.contents.invalidate();
        this.ticker.wakeUp();
    }

    @Override
    public void preBlockStateChange(ImmutableBlockState state) {
        this.renderDirty = true;
        this.contents.invalidate();
        this.ticker.wakeUp();
    }

    @Override
    public void onLoad() {
        LOADED.add(this, plugin);
        this.refreshState = true;
        this.visualCookedChecked = false;
        this.renderDirty = true;
        this.ticker.wakeUp();
        this.contents.load();
        if (this.automation.owner != null) {
            trackAutomation();
        }
    }

    @Override
    public void onUnload() {
        LOADED.remove(this);
        untrackAutomation();
        clearAmbience();
        this.contents.unload();
    }

    private void clearAmbience() {
        if (this.ambienceWorld != null) {
            ((KaleidoscopeGrillingPlugin) this.plugin).grillAmbience()
                    .update(this.ambienceWorld, this.blockEntity.pos, this, false, false);
            this.ambienceWorld = null;
        }
    }

    private void updateAmbience() {
        boolean fire = lit();
        boolean occupied = !this.inputs.isEmpty();
        if (this.ambienceWorld == null || fire != this.ambienceLit || occupied != this.ambienceOccupied) {
            this.ambienceWorld = ((World) this.blockEntity.world.world().platformWorld()).getUID();
            this.ambienceLit = fire;
            this.ambienceOccupied = occupied;
            ((KaleidoscopeGrillingPlugin) this.plugin).grillAmbience()
                    .update(this.ambienceWorld, this.blockEntity.pos, this, fire, occupied);
        }
    }

    @Override
    public boolean insert(ItemStack item) {
        int next = insertionSlots(item, null);
        if (next < 0) {
            return false;
        }
        int index = GrillSlots.index(next, Integer.numberOfTrailingZeros(next ^ this.slots));
        this.inputs.add(index, item.asOne());
        this.slots = next;
        changed();
        return true;
    }

    private int insertionSlots(ItemStack item, String acceptedId) {
        if (!isIdleForWork() || item == null || item.isEmpty()
                || this.process.phase != 0 || this.seasoned || this.failed || this.inputs.size() >= 3) return -1;
        if (acceptedId == null) {
            acceptedId = Items.id(item);
            if (!acceptsRaw((KaleidoscopeGrillingPlugin) this.plugin, item, acceptedId)) return -1;
        }
        return validRaw(item, acceptedId) ? GrillSlots.insert(this.slots) : -1;
    }

    private static boolean acceptsRaw(KaleidoscopeGrillingPlugin plugin, ItemStack item, String id) {
        return (plugin.recipes().accepts("grill", id) || plugin.skewers().raw(item, id))
                && plugin.skewers().grillAllowed(id);
    }

    private KaleidoscopeGrillingPlugin grilling() { return (KaleidoscopeGrillingPlugin) this.plugin; }

    private boolean batchAllowed() {
        if (!CraftingPolicy.restricted()) return true;
        if (this.process.phase == 3 && !CraftingPolicy.allowedResult(GrillingKeys.DARK_GRILLING)) return false;
        for (ItemStack input : this.inputs) {
            if (!grilling().skewers().grillAllowed(Items.id(input))) return false;
        }
        return true;
    }

    private static boolean validRaw(ItemStack item, String id) {
        if (!SkewerData.secretId(id)) {
            return true;
        }
        try {
            return !SkewerData.cooked(item, id) && SkewerData.raw(item).size() == 3;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public static boolean automationRaw(KaleidoscopeGrillingPlugin plugin, ItemStack item) {
        if (item == null || item.isEmpty()) return false;
        String id = Items.id(item);
        return acceptsRaw(plugin, item, id) && validRaw(item, id);
    }

    private boolean automationReady() {
        return isIdleForWork() && owned() && sourceOwned() && !CraftEngine.instance().isReloading();
    }

    private long automationTime() {
        return location().getWorld().getGameTime();
    }

    private void trackAutomation() {
        this.automationAt = location();
        GrillAutomationApi.trackLoadedLease(this, this.automationAt, this.plugin);
    }

    private void untrackAutomation() {
        if (this.automationAt != null) {
            GrillAutomationApi.untrackExpiredLease(this, this.automationAt);
            this.automationAt = null;
        }
    }

    private void expireAutomation() {
        if (this.automation.expire(automationTime())) {
            untrackAutomation();
            changed();
        }
    }

    public GrillAutomationApi.Snapshot automationSnapshot() {
        if (!automationReady()) {
            return null;
        }
        expireAutomation();
        return new GrillAutomationApi.Snapshot(
                lit(),
                this.process.phase,
                this.process.flips,
                this.inputs.size(),
                this.process.cooldown,
                this.seasoned,
                this.failed,
                this.automation.owner
        );
    }

    public boolean automationAcquire(UUID owner) {
        if (!automationReady() || !this.automation.acquire(owner, automationTime())) {
            return false;
        }
        trackAutomation();
        changed();
        return true;
    }

    public boolean automationHeartbeat(UUID owner) {
        if (!automationReady() || !this.automation.heartbeat(owner, automationTime())) {
            return false;
        }
        changed();
        return true;
    }

    public boolean automationRelease(UUID owner) {
        if (!automationReady() || !this.automation.release(owner)) {
            return false;
        }
        untrackAutomation();
        changed();
        return true;
    }

    public boolean automationForceUnlock() {
        if (!automationReady() || !this.automation.force(automationTime())) {
            return false;
        }
        untrackAutomation();
        changed();
        return true;
    }

    private static void replaceStack(ItemStack target, ItemStack source) {
        if (target == source) {
            return;
        }
        if (source.isEmpty()) {
            target.setAmount(0);
            return;
        }
        target.setType(source.getType());
        if (!target.setItemMeta(source.getItemMeta())) {
            throw new IllegalStateException("Cannot preserve automation item components");
        }
        target.setAmount(source.getAmount());
    }

    private static ItemStack damageAutomationTool(ItemStack item, LivingEntity actor, EquipmentSlot slot) {
        return GrillingItemComponents.damageAutomationTool(item, actor, slot);
    }

    public GrillAutomationApi.Result automate(
            Operation action,
            ItemStack item,
            LivingEntity actor,
            EquipmentSlot slot,
            boolean simulate,
            boolean consume
    ) {
        if (!automationReady()) {
            return GrillAutomationApi.Result.failure(NOT_READY);
        }
        if (action == null || item == null || slot == null) {
            return GrillAutomationApi.Result.failure(INVALID_INPUT);
        }
        if (actor != null && (!Bukkit.isOwnedByCurrentRegion(actor) || actor.getWorld() != location().getWorld())) {
            return GrillAutomationApi.Result.failure(REGION_UNAVAILABLE);
        }
        if (action != Operation.IGNITE && action != Operation.EXTINGUISH && !batchAllowed()) {
            return GrillAutomationApi.Result.failure(NOT_READY);
        }
        this.automating = true;
        try {
            return switch (action) {
                case INSERT -> automateInsert(item, simulate, consume);
                case OIL -> automateOil(item, simulate, consume);
                case FLIP -> automateFlip(simulate);
                case SEASON -> automateSeason(item, simulate, consume);
                case EXTRACT -> automateExtract(simulate);
                case IGNITE -> automateIgnite(item, actor, slot, simulate, consume);
                case EXTINGUISH -> automateExtinguish(simulate);
            };
        } finally {
            this.automating = false;
        }
    }

    private GrillAutomationApi.Result automateInsert(ItemStack item, boolean simulate, boolean consume) {
        if (!automationRaw((KaleidoscopeGrillingPlugin) this.plugin, item)) {
            return GrillAutomationApi.Result.failure(INVALID_INPUT);
        }
        if (!lit()) {
            return GrillAutomationApi.Result.failure(NOT_LIT);
        }
        if (this.process.phase != 0 || this.seasoned || this.failed) {
            return GrillAutomationApi.Result.failure(WRONG_PHASE);
        }
        if (this.inputs.size() >= 3) {
            return GrillAutomationApi.Result.failure(FULL);
        }
        if (!simulate) {
            int next = GrillSlots.insert(this.slots);
            int index = GrillSlots.index(next, Integer.numberOfTrailingZeros(next ^ this.slots));
            ItemStack added = item.asOne();
            if (consume) {
                item.subtract(1);
            }
            this.inputs.add(index, added);
            this.slots = next;
            changed();
        }
        return GrillAutomationApi.Result.success(1);
    }

    private GrillAutomationApi.Result automateOil(ItemStack item, boolean simulate, boolean consume) {
        if (!OilPotData.pot(item) || item.getAmount() != 1) {
            return GrillAutomationApi.Result.failure(INVALID_INPUT);
        }
        if (this.process.phase != 0 || this.seasoned || this.failed) {
            return GrillAutomationApi.Result.failure(WRONG_PHASE);
        }
        int needed = this.inputs.size();
        if (needed == 0) {
            return GrillAutomationApi.Result.failure(EMPTY);
        }
        var oil = OilPotData.read(item);
        if (oil.points() < needed) {
            return GrillAutomationApi.Result.failure(INSUFFICIENT_RESOURCE);
        }
        KaleidoscopeGrillingPlugin grilling = (KaleidoscopeGrillingPlugin) this.plugin;
        int heat = grilling.oils().heatTicks(oil.type());
        if (!simulate) {
            if (consume) {
                oil.consume(needed);
                ItemStack next = OilPotData.write(item, oil, grilling);
                if (next == null) {
                    return GrillAutomationApi.Result.failure(NOT_READY);
                }
                replaceStack(item, next);
            }
            this.process.oil();
            this.heatTicks = heat;
            changed();
        }
        return GrillAutomationApi.Result.success(needed);
    }

    private GrillAutomationApi.Result automateFlip(boolean simulate) {
        if (this.process.phase != 1) {
            return GrillAutomationApi.Result.failure(WRONG_PHASE);
        }
        if (this.process.cooldown > 0) {
            return GrillAutomationApi.Result.failure(COOLDOWN);
        }
        if (!simulate) {
            this.process.flip();
            if (this.process.phase == 2) {
                this.failed = false;
                for (ItemStack input : this.inputs) {
                    SkewerData.ensureCooked(input, (KaleidoscopeGrillingPlugin) this.plugin);
                }
            }
            changed();
        }
        return GrillAutomationApi.Result.success(this.inputs.size());
    }

    private GrillAutomationApi.Result automateSeason(ItemStack item, boolean simulate, boolean consume) {
        if (!SeasoningData.finished(item) || item.getAmount() != 1) {
            return GrillAutomationApi.Result.failure(INVALID_INPUT);
        }
        if (this.process.phase != 2 || this.seasoned) {
            return GrillAutomationApi.Result.failure(WRONG_PHASE);
        }
        int needed = this.inputs.size();
        if (needed == 0) {
            return GrillAutomationApi.Result.failure(EMPTY);
        }
        if (16 - SeasoningData.used(item) < needed) {
            return GrillAutomationApi.Result.failure(INSUFFICIENT_RESOURCE);
        }
        ItemStack replacement = ItemStack.empty();
        if (!simulate) {
            List<String> values = List.copyOf(SeasoningData.ingredients(item));
            if (consume) {
                ItemStack next = SeasoningData.afterUse(item, needed, (KaleidoscopeGrillingPlugin) this.plugin);
                if (next == null) {
                    return GrillAutomationApi.Result.failure(NOT_READY);
                }
                if (SeasoningData.finished(next)) {
                    replaceStack(item, next);
                } else {
                    replacement = next;
                }
            }
            this.seasoned = true;
            this.spices = values;
            changed();
        }
        return new GrillAutomationApi.Result(SUCCESS, needed, ItemStack.empty(), replacement);
    }

    private GrillAutomationApi.Result automateExtract(boolean simulate) {
        if (this.process.phase != 3 && (this.process.phase != 2 || !this.seasoned)) {
            return GrillAutomationApi.Result.failure(NOT_READY);
        }
        if (this.inputs.isEmpty()) {
            return GrillAutomationApi.Result.failure(EMPTY);
        }
        ItemStack output = buildResult(this.inputs.getFirst());
        if (output == null || !batchAllowed()) return GrillAutomationApi.Result.failure(NOT_READY);
        if (!simulate) {
            this.inputs.removeFirst();
            this.slots = GrillSlots.removeFirst(this.slots, 1);
            if (this.inputs.isEmpty()) {
                reset();
            }
            changed();
        }
        return new GrillAutomationApi.Result(SUCCESS, 1, output, ItemStack.empty());
    }

    private GrillAutomationApi.Result automateIgnite(
            ItemStack item,
            LivingEntity actor,
            EquipmentSlot slot,
            boolean simulate,
            boolean consume
    ) {
        if (item.getType() != Material.FLINT_AND_STEEL || item.isEmpty()) {
            return GrillAutomationApi.Result.failure(INVALID_INPUT);
        }
        if (lit()) {
            return GrillAutomationApi.Result.success(0);
        }
        if (!simulate) {
            BlockIgniteEvent event = new BlockIgniteEvent(
                    location().getBlock(),
                    BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL,
                    (Entity) actor
            );
            if (!event.callEvent() || !owned() || !sourceOwned() || !setLit(true)) {
                return GrillAutomationApi.Result.failure(NOT_READY);
            }
            sound("minecraft:item.flintandsteel.use", 1, 0.8f + ThreadLocalRandom.current().nextFloat() * 0.4f);
            if (consume) {
                if (actor != null) {
                    replaceStack(item, damageAutomationTool(item, actor, slot));
                } else {
                    GrillingItemComponents.damageToolWithoutActor(item);
                }
            }
        }
        return GrillAutomationApi.Result.success(1);
    }

    private GrillAutomationApi.Result automateExtinguish(boolean simulate) {
        if (!lit()) {
            return GrillAutomationApi.Result.success(0);
        }
        if (!simulate) {
            if (!setLit(false)) {
                return GrillAutomationApi.Result.failure(NOT_READY);
            }
            float pitch = 2.6f + (ThreadLocalRandom.current().nextFloat() - ThreadLocalRandom.current().nextFloat()) * 0.8f;
            sound("minecraft:block.fire.extinguish", 0.5f, pitch);
        }
        return GrillAutomationApi.Result.success(1);
    }

    @Override
    public boolean begin() {
        return false;
    }

    @Override
    public void interact(Player player) {
        use(player, EquipmentSlot.HAND);
    }

    public BooleanSupplier inputGuard(Player player, EquipmentSlot hand) {
        if (!owned() || !Bukkit.isOwnedByCurrentRegion(player)) {
            return () -> false;
        }
        Player session = Bukkit.getPlayer(player.getUniqueId());
        if (session != null && session != player) {
            return () -> false;
        }
        long activation = this.plugin.activation();
        long generation = this.plugin.contentGeneration();
        return inputGuard(
                player,
                hand,
                () -> this.plugin.activation() == activation
                        && this.plugin.contentGeneration() == generation
                        && !CraftEngine.instance().isReloading()
                        && owned()
                        && Bukkit.isOwnedByCurrentRegion(player)
                        && Bukkit.getPlayer(player.getUniqueId()) == session
                        && player.getWorld() == location().getWorld()
        );
    }

    static BooleanSupplier inputGuard(Player player, EquipmentSlot hand, BooleanSupplier ready) {
        if ((hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND)
                || !ready.getAsBoolean()
                || !player.isValid()
                || player.isDead()
                || player.getGameMode() == GameMode.SPECTATOR) {
            return () -> false;
        }
        PlayerInventory inventory = player.getInventory();
        int selected = inventory.getHeldItemSlot();
        Location origin = player.getLocation();
        GameMode mode = player.getGameMode();
        ItemStack held = inventory.getItem(hand);
        if (held == null) {
            return () -> false;
        }
        ItemStack before = held.clone();
        return () -> ready.getAsBoolean()
                && player.isValid()
                && !player.isDead()
                && player.getGameMode() == mode
                && player.getInventory() == inventory
                && inventory.getHeldItemSlot() == selected
                && origin.equals(player.getLocation())
                && before.equals(inventory.getItem(hand));
    }

    private boolean matchesProcessSnapshot(
            long generation,
            long activation,
            List<ItemStack> original,
            int mask,
            int expectedPhase,
            int age,
            int flips,
            int cooldown
    ) {
        return this.plugin.contentGeneration() == generation
                && this.plugin.activation() == activation
                && original.equals(this.inputs)
                && mask == this.slots
                && this.process.phase == expectedPhase
                && this.process.age == age
                && this.process.flips == flips
                && this.process.cooldown == cooldown;
    }

    public boolean use(Player player, EquipmentSlot hand) {
        if (this.automating || delivering()) {
            return true;
        }
        BooleanSupplier contextValid = inputGuard(player, hand);
        if (!contextValid.getAsBoolean()) {
            return false;
        }
        syncState();
        if (!contextValid.getAsBoolean()) {
            return false;
        }
        ItemStack held = player.getInventory().getItem(hand);
        String id = Items.id(held);
        if (held.isEmpty() && !this.outputs.isEmpty()) {
            returnItems(player, this.outputs, this.outputs.size());
        } else if (held.getType() == Material.FLINT_AND_STEEL) {
            if (lit()) {
                return true;
            }
            BlockIgniteEvent event = new BlockIgniteEvent(
                    location().getBlock(),
                    BlockIgniteEvent.IgniteCause.FLINT_AND_STEEL,
                    player
            );
            if (!event.callEvent() || !contextValid.getAsBoolean() || !setLit(true)) {
                return true;
            }
            if (contextValid.getAsBoolean()) {
                player.damageItemStack(hand, 1);
            }
            sound("minecraft:item.flintandsteel.use", 1, 0.8f + ThreadLocalRandom.current().nextFloat() * 0.4f);
        } else if (!this.inputs.isEmpty() && !batchAllowed()) {
            // A policy reload must not consume oil, spices or the skewers already on the grill.
            if (held.isEmpty()) returnInputs(player);
            return true;
        } else if (OilPotData.pot(held)) {
            return useOilPot(player, hand, held);
        } else if (id.equals(GrillingKeys.SPECIAL_SEASONING)) {
            return useSeasoning(player, hand, held);
        } else if (held.isEmpty() && this.process.phase == 1) {
            if (this.process.flip()) {
                if (this.process.phase == 2) {
                    this.failed = false;
                    for (ItemStack input : this.inputs) {
                        SkewerData.ensureCooked(input, (KaleidoscopeGrillingPlugin) this.plugin);
                    }
                }
                sound("kaleidoscope_grilling:grill_flip", 0.75f, 1);
                message(player, "翻面 " + this.process.flips + "/4" + (this.process.phase == 2 ? "；使用调料粉调味" : ""));
            } else {
                message(player, "翻面需要间隔一秒");
            }
        } else if (held.isEmpty() && (this.process.phase == 3 || (this.process.phase == 2 && this.seasoned))) {
            List<ItemStack> before = copyItems(this.inputs);
            int phase = this.process.phase;
            int mask = this.slots;
            int heat = this.heatTicks;
            boolean wasSeasoned = this.seasoned;
            List<String> originalSpices = this.spices;
            int count = player.isSneaking() ? this.inputs.size() : 1;
            List<ItemStack> prepared = this.inputs.subList(0, count).stream().map(this::buildResult).toList();
            if (prepared.stream().anyMatch(java.util.Objects::isNull)) {
                returnInputs(player);
                return true;
            }
            BooleanSupplier guard = () -> phase == this.process.phase
                    && (!CraftingPolicy.restricted() || batchAllowed()
                        && prepared.stream().allMatch(result -> CraftingPolicy.allowedResult(Items.id(result))))
                    && mask == this.slots
                    && heat == this.heatTicks
                    && wasSeasoned == this.seasoned
                    && originalSpices.equals(this.spices)
                    && before.equals(this.inputs);
            if (claim(player, prepared, guard, () -> {
                this.inputs.subList(0, count).clear();
                this.slots = GrillSlots.removeFirst(this.slots, count);
                if (this.inputs.isEmpty()) {
                    reset();
                }
            })) {
                sound("kaleidoscope_grilling:pickup_item", 0.8f, 1);
            }
        } else if (!held.isEmpty()) {
            if (!acceptsRaw((KaleidoscopeGrillingPlugin) this.plugin, held, id)) return false;
            if (!lit()) {
                message(player, "先使用打火石点燃烧烤架");
                changed();
                return true;
            }
            int next = insertionSlots(held, id);
            if (next < 0) {
                return false;
            }
            List<ItemStack> before = copyItems(this.inputs);
            int previousSlots = this.slots;
            int index = GrillSlots.index(next, Integer.numberOfTrailingZeros(next ^ this.slots));
            ItemStack original = held.clone();
            ItemStack added = original.asOne();
            ItemStack remaining = player.getGameMode() == GameMode.CREATIVE
                    ? original
                    : original.asQuantity(original.getAmount() - 1);
            BooleanSupplier guard = () -> owned()
                    && lit()
                    && this.process.phase == 0
                    && this.slots == previousSlots
                    && grilling().skewers().grillAllowed(id)
                    && before.equals(this.inputs)
                    && this.pending == null
                    && this.outputs.isEmpty();
            if (!replaceHand(player, hand, original, remaining, guard, () -> {
                this.inputs.add(index, added);
                this.slots = next;
                return true;
            })) {
                return true;
            }
            sound("kaleidoscope_grilling:action_success", 0.65f, 1);
            message(player, "已放入 " + this.inputs.size() + "/3 串；使用油壶刷油");
            return true;
        } else if (held.isEmpty() && this.process.phase == 0 && !this.inputs.isEmpty()) {
            message(player, "先给烤串刷油");
        } else if (held.isEmpty() && this.process.phase == 2 && !this.seasoned) {
            message(player, "需要给烤串调味");
        } else {
            return false;
        }
        changed();
        return true;
    }

    private boolean useOilPot(Player player, EquipmentSlot hand, ItemStack held) {
        if (this.inputs.isEmpty() || this.process.phase != 0) {
            message(player, "当前没有可刷油的烤串");
            return true;
        }
        if (held.getAmount() != 1) {
            message(player, "油壶数据无效，已保留原物品");
            return true;
        }
        KaleidoscopeGrillingPlugin grilling = (KaleidoscopeGrillingPlugin) this.plugin;
        ItemStack before = held.clone();
        List<ItemStack> original = copyItems(this.inputs);
        int mask = this.slots;
        int age = this.process.age;
        int flips = this.process.flips;
        int cooldown = this.process.cooldown;
        long generation = this.plugin.contentGeneration();
        long activation = this.plugin.activation();
        ict.minesunshineone.grilling.recipe.OilPotState oil;
        try {
            oil = OilPotData.read(held);
        } catch (IllegalArgumentException invalid) {
            message(player, "油壶数据无效，已保留原物品");
            return true;
        }
        int duration = grilling.oils().heatTicks(oil.type());
        String brush = oil.type().id.isEmpty() ? "canola" : oil.type().id;
        if (!oil.consume(this.inputs.size())) {
            message(player, "油量不足，需要每串一点油");
            return true;
        }
        ItemStack replacement = OilPotData.write(held, oil, grilling);
        if (replacement == null) {
            message(player, "当前无法完成刷油，油料已保留");
            return true;
        }
        BooleanSupplier guard = () -> batchAllowed()
                && matchesProcessSnapshot(generation, activation, original, mask, 0, age, flips, cooldown);
        if (!replaceHand(player, hand, before, replacement, guard, () -> {
            if (!this.process.oil()) {
                return false;
            }
            this.heatTicks = duration;
            return true;
        })) {
            return true;
        }
        grilling.advancements().award(player, "gleaming_with_oil");
        grilling.grillActions().start(player, hand, brush, replacement);
        sound("kaleidoscope_grilling:grill_flip", 0.75f, 1);
        message(player, "已刷油：空手右键翻面四次，每次间隔一秒");
        return true;
    }

    private boolean useSeasoning(Player player, EquipmentSlot hand, ItemStack held) {
        if (this.process.phase != 2 || this.seasoned || this.inputs.isEmpty()) {
            message(player, "当前没有可调味的烤串");
            return true;
        }
        if (held.getAmount() != 1) {
            message(player, "调料数据无效，已保留原物品");
            return true;
        }
        KaleidoscopeGrillingPlugin grilling = (KaleidoscopeGrillingPlugin) this.plugin;
        ItemStack before = held.clone();
        List<ItemStack> original = copyItems(this.inputs);
        int mask = this.slots;
        int age = this.process.age;
        int flips = this.process.flips;
        int cooldown = this.process.cooldown;
        long generation = this.plugin.contentGeneration();
        long activation = this.plugin.activation();
        List<String> preparedSpices;
        ItemStack replacement;
        try {
            preparedSpices = List.copyOf(SeasoningData.ingredients(held));
            if (16 - SeasoningData.used(held) < this.inputs.size()) {
                message(player, "调料剩余次数不足，需要每串一次");
                return true;
            }
            replacement = SeasoningData.afterUse(held, this.inputs.size(), grilling);
        } catch (IllegalArgumentException invalid) {
            message(player, "调料数据无效，已保留原物品");
            return true;
        }
        if (replacement == null) {
            message(player, "当前无法完成调味，调料已保留");
            return true;
        }
        BooleanSupplier guard = () -> !this.seasoned && batchAllowed()
                && matchesProcessSnapshot(generation, activation, original, mask, 2, age, flips, cooldown);
        if (!replaceHand(player, hand, before, replacement, guard, () -> {
            this.seasoned = true;
            this.spices = preparedSpices;
            return true;
        })) {
            return true;
        }
        if (hand == EquipmentSlot.HAND && SeasoningData.finished(replacement)) {
            grilling.grillActions().start(player, hand, "season", replacement);
        }
        sound("kaleidoscope_grilling:season", 0.85f, 1);
        message(player, "调味完成，空手右键取串");
        return true;
    }

    private void returnInputs(Player player) {
        List<ItemStack> before = copyItems(this.inputs);
        claim(player, before, () -> before.equals(this.inputs), () -> {
            this.inputs.clear();
            reset();
        });
    }

    private List<ItemStack> buildResults() {
        if (!batchAllowed()) return List.copyOf(this.inputs);
        List<ItemStack> drops = new ArrayList<>(this.inputs.size());
        for (ItemStack input : this.inputs) {
            ItemStack output = buildResult(input);
            drops.add(output == null ? input : output);
        }
        return drops;
    }

    private ItemStack buildResult(ItemStack input) {
        boolean success = this.process.phase == 2 && this.seasoned && !this.failed;
        var skewers = ((KaleidoscopeGrillingPlugin) this.plugin).skewers();
        String id = Items.id(input);
        if (!skewers.grillAllowed(id)) return null;
        StationRecipe recipe = success ? skewers.grillRecipe(id) : null;
        String resultId = this.process.phase == 3
                ? GrillingKeys.DARK_GRILLING
                : (!success || recipe == null ? GrillingKeys.MYSTERIOUS_SKEWER : recipe.result());
        ItemStack result = success && !SkewerData.secretId(id)
                ? SkewerCompatApi.customCookedResult(input)
                : ItemStack.empty();
        if (result.isEmpty() && success && recipe == null) {
            String inferred = skewers.cookedResult(id);
            if (!inferred.isEmpty()) {
                result = Items.create(inferred, 1);
            }
        }
        if (result == null || result.isEmpty()) {
            result = Items.create(resultId, 1);
        }
        if (result == null) {
            throw new IllegalStateException("Unregistered grill result: " + resultId);
        }
        // A cooking provider may return an ID other than the configured or inferred result.
        if (!CraftingPolicy.allowed(recipe == null ? null : recipe.id(), Items.id(result))) return null;
        SkewerData.copy(input, result, success, (KaleidoscopeGrillingPlugin) this.plugin);
        if (success) {
            SeasoningData.ingredients(result, this.spices);
            long gameTime = ((World) this.blockEntity.world.world().platformWorld()).getGameTime();
            GrillingListener.setHeat(result, gameTime + this.heatTicks);
        }
        return result;
    }

    @Override
    public void tick() {
        if (this.automating || delivering() || !owned()) {
            return;
        }
        if (this.slots != 0) {
            reconcileContainerReferences();
        }
        if (this.automation.owner != null || this.automation.blockedOwner != null) {
            expireAutomation();
        }
        if (this.refreshState || this.restoreLegacy) {
            syncState();
        }
        boolean cooking = lit() && !this.inputs.isEmpty() && batchAllowed();
        if (!cooking) {
            if (this.process.cooldown > 0) {
                this.process.tick(false);
            }
            if (this.renderDirty) {
                this.renderDirty = false;
                render();
            }
            if (this.slots == 0 && this.automation.owner == null && this.automation.blockedOwner == null
                    && !this.refreshState && !this.restoreLegacy && this.process.cooldown == 0 && !this.renderDirty) {
                this.ticker.sleep();
            }
            return;
        }
        // Do not destroy an in-flight batch by advancing to a disabled byproduct.
        if (this.process.phase < 3 && this.process.age >= GrillProcess.BURN_TICKS - 1
                && !CraftingPolicy.allowedResult(GrillingKeys.DARK_GRILLING)) return;
        if (this.process.phase == 3 && this.process.age >= GrillProcess.ASH_TICKS - 1
                && !CraftingPolicy.allowedResult("minecraft:charcoal")) return;
        this.process.tick(true);
        if (this.process.ashes()) {
            this.inputs.clear();
            reset();
            changed();
            World world = (World) this.blockEntity.world.world().platformWorld();
            if (GameRuleCompat.blockDrops(world)) {
                world.dropItem(
                        new Location(world, this.blockEntity.pos.x() + 0.5, this.blockEntity.pos.y() + 0.5, this.blockEntity.pos.z() + 0.5),
                        new ItemStack(Material.CHARCOAL, ThreadLocalRandom.current().nextInt(1, 3))
                );
            }
            this.renderDirty = false;
            render();
            return;
        }
        if (this.process.age % 20 == 0) {
            changed();
        }
        this.renderDirty = false;
        render();
    }

    private void render() {
        if (!owned()) {
            return;
        }
        updateAmbience();
        if (!this.visualCookedChecked) {
            this.visualCookedChecked = true;
            if (!this.failed && (this.process.phase == 2 || (this.process.phase == 3 && this.process.flips >= 4))) {
                for (ItemStack input : this.inputs) {
                    SkewerData.ensureCooked(input, (KaleidoscopeGrillingPlugin) this.plugin);
                }
                changed();
            }
        }
        var property = this.blockEntity.blockState.<Direction>getProperty("facing");
        Direction facing = property == null ? Direction.NORTH : this.blockEntity.blockState.get(property);
        this.contents.render(this.inputs, this.slots, this.process.phase, this.process.flips, facing, System.nanoTime());
    }

    private void reset() {
        this.process.reset();
        this.slots = 0;
        this.seasoned = false;
        this.failed = false;
        this.spices = List.of();
        this.heatTicks = 0;
    }

    @Override
    public void onRemove() {
        LOADED.remove(this);
        untrackAutomation();
        this.automation.release(this.automation.owner);
        clearAmbience();
        this.contents.unload();
        List<ItemStack> drops = new ArrayList<>(this.outputs);
        drops.addAll(this.process.phase > 0 ? buildResults() : List.copyOf(this.inputs));
        this.inputs.clear();
        this.outputs.clear();
        this.pending = null;
        this.remainder = null;
        this.remaining = 0;
        reset();
        // Detach the batch before drop callbacks can remove/re-enter this block again.
        if (!this.suppressDrops && this.blockEntity.world != null && GameRuleCompat.blockDrops(location().getWorld())) {
            for (ItemStack item : drops) {
                location().getWorld().dropItem(location(), item);
            }
        }
    }

    @Override
    protected void saveProcess(CompoundTag data) {
        data.putBoolean("lit", lit());
        data.putInt("grill_state_version", 1);
        data.putBoolean("seasoned", this.seasoned);
        data.putBoolean("failed", this.failed);
        data.putString("automation_owner", this.automation.owner == null ? "" : this.automation.owner.toString());
        data.putLong("automation_heartbeat", this.automation.heartbeat);
        data.putString("automation_blocked_owner", this.automation.blockedOwner == null ? "" : this.automation.blockedOwner.toString());
        data.putLong("automation_blocked_until", this.automation.blockedUntil);
        data.putInt("phase", this.process.phase);
        data.putInt("flips", this.process.flips);
        data.putInt("age", this.process.age);
        data.putInt("heat_ticks", this.heatTicks);
        data.putString("spices", String.join(",", this.spices));
        data.putInt("flip_cooldown", this.process.cooldown);
        data.putInt("occupied_slots", this.slots);
    }

    @Override
    protected void loadProcess(CompoundTag data) {
        this.slots = data.containsKey("occupied_slots")
                ? GrillSlots.restore(data.getInt("occupied_slots"), this.inputs.size())
                : GrillSlots.legacy(this.inputs.size());
        int stateVersion = data.getInt("grill_state_version", 0);
        if (stateVersion != 0 && stateVersion != 1) {
            throw new IllegalArgumentException("Unknown grill state data version");
        }
        this.legacyLit = data.getBoolean("lit", false);
        this.restoreLegacy = stateVersion == 0;
        this.refreshState = true;
        this.seasoned = data.getBoolean("seasoned", false);
        this.failed = data.getBoolean("failed", false);
        String owner = data.getString("automation_owner", "");
        String blocked = data.getString("automation_blocked_owner", "");
        this.automation.owner = owner.isEmpty() ? null : UUID.fromString(owner);
        this.automation.heartbeat = data.getLong("automation_heartbeat", 0);
        this.automation.blockedOwner = blocked.isEmpty() ? null : UUID.fromString(blocked);
        this.automation.blockedUntil = data.getLong("automation_blocked_until", 0);
        this.process.phase = Math.clamp(data.getInt("phase", 0), 0, 3);
        this.process.flips = Math.clamp(data.getInt("flips", 0), 0, 4);
        this.process.age = Math.max(0, data.getInt("age", 0));
        this.heatTicks = data.containsKey("heat_ticks")
                ? Math.clamp(data.getInt("heat_ticks", 0), 0, 1_728_000)
                : (int) Math.clamp(data.getInt("heat_seconds", 30) * 20L, 0, 1_728_000);
        String savedSpices = data.getString("spices", "");
        this.spices = savedSpices.isEmpty() ? List.of() : Arrays.stream(savedSpices.split(",")).limit(8).toList();
        this.process.cooldown = Math.clamp(data.getInt("flip_cooldown", 0), 0, 20);
    }
}
