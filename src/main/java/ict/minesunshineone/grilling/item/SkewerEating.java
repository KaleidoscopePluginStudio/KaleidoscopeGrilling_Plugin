package ict.minesunshineone.grilling.item;

import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.block.entity.render.GrillSoundPackets;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SkewerEatingProfile;
import io.papermc.paper.event.player.PlayerStopUsingItemEvent;
import io.papermc.paper.event.server.ServerResourcesReloadedEvent;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.plugin.RetainingSectionParser;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.api.event.CraftEngineReloadEvent;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ResourceException;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

/** Bite models are visual; the original commits the entire food once after the 25-tick checkpoint. */
public final class SkewerEating extends RetainingSectionParser implements Listener, AutoCloseable {
    private static final Key ORDINARY = Key.of(GrillingKeys.ORDINARY_SKEWER);
    private static final NamespacedKey TOKEN = new NamespacedKey("kaleidoscope_grilling", "eating_token");
    private static final NamespacedKey BEFORE = new NamespacedKey("kaleidoscope_grilling", "eating_before_flags");
    private static final NamespacedKey ALT = new NamespacedKey("kaleidoscope_grilling", "eating_alt");

    private static final class Use {
        final Player actor;
        final UUID id;
        final EquipmentSlot hand;
        final String token = UUID.randomUUID().toString();
        final SkewerEatingProfile selected;
        final SkewerEatingHud hud;
        volatile boolean active;
        volatile SkewerEatingSound sound;
        volatile ScheduledTask task;
        boolean hudShown;
        boolean reported;

        Use(Player actor, EquipmentSlot hand, SkewerEatingProfile selected, SkewerEatingHud hud) {
            this.actor = actor;
            this.id = actor.getUniqueId();
            this.hand = hand;
            this.selected = selected;
            this.hud = hud;
        }
    }

    private record Definition(SkewerEatingProfile animation, SkewerEatingHud.Definition hud) { }

    private final GrillingListener listener;
    private final KaleidoscopeGrillingPlugin plugin;
    private final Map<Key, Definition> pending = new HashMap<>();
    private volatile Map<Key, Definition> profiles = Map.of();
    private volatile boolean vanillaProfiles;
    private volatile Consumer<Boolean> vanillaProfileListener;
    private final ConcurrentMap<UUID, Use> using = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Use> tokens = new ConcurrentHashMap<>();
    private final Set<UUID> preparing = ConcurrentHashMap.newKeySet();
    private volatile ConcurrentMap<UUID, Integer> clock;
    private final ConcurrentMap<UUID, LivingEntity> trackedActors = new ConcurrentHashMap<>();
    private GrillSoundPackets.Binding soundPackets;
    private NativeSkewerSound soundHooks;
    private final LoadingStage stage = new LoadingStage("grilling eating profiles");
    private boolean failed;
    private volatile boolean closed;
    private final AtomicBoolean externalSnapshotWarning = new AtomicBoolean();

    public SkewerEating(KaleidoscopeGrillingPlugin plugin, GrillingListener listener) {
        this.plugin = plugin;
        this.listener = listener;
    }

    public boolean animationsEnabled() {
        return this.plugin.getConfig().getBoolean("skewers.eating-animations", true);
    }

    @Override
    public Key type() {
        return Key.of("kaleidoscope_grilling:skewer_eating");
    }

    public boolean animatedRecipe(ItemStack recorded) {
        if (!animationsEnabled()) {
            return false;
        }
        Definition definition = this.profiles.get(Items.key(recorded));
        if (definition == null || definition.hud.ready().size() <= 1) {
            return false;
        }
        if (definition.hud.custom().isEmpty()) {
            return true;
        }
        SkewerEatingHud hud = recipeHud(recorded);
        return hud != null && hud.frames() > 1;
    }

    public SkewerEatingHud recipeHud(ItemStack recorded) {
        if (!animationsEnabled()) {
            return null;
        }
        Definition definition = this.profiles.get(Items.key(recorded));
        if (definition == null) {
            return null;
        }
        ItemStack stack = recorded.clone();
        this.plugin.skewerVisuals().refresh(stack);
        var data = GrillingItemComponents.getCustomModelData(stack);
        int state = data != null && data.floats().size() > 1 ? data.floats().get(1).intValue() : -1;
        List<Integer> colors = data != null && data.colors().size() >= 111
                ? data.colors().subList(96, 111)
                : List.of();
        return new SkewerEatingHud(definition.hud, state, colors);
    }

    @Override
    public String[] sectionId() {
        return new String[]{type().asString()};
    }

    @Override
    public LoadingStage loadingStage() {
        return this.stage;
    }

    @Override
    public List<LoadingStage> dependencies() {
        return List.of(LoadingStages.ITEM);
    }

    @Override
    public int count() {
        return this.pending.size();
    }

    @Override
    public void preProcess() {
        this.pending.clear();
        this.failed = false;
        clearIdToPath();
    }

    @Override
    public void setErrorHandler(Consumer<ResourceException> handler) {
        super.setErrorHandler(error -> {
            this.failed = true;
            handler.accept(error);
        });
    }

    @Override
    protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {
        this.pending.put(
                id,
                new Definition(
                        SkewerEatingProfile.valueOf(data.getNonNullString("profile")),
                        SkewerEatingHud.Definition.parse(data.getSection("hud"))
                )
        );
    }

    @Override
    public void postProcess() {
        if (!this.failed) {
            Map<Key, Definition> next = Map.copyOf(this.pending);
            this.profiles = next;
            boolean hasVanilla = false;
            for (Key key : next.keySet()) {
                if (key.isMinecraftNamespace()) {
                    hasVanilla = true;
                    break;
                }
            }
            this.vanillaProfiles = hasVanilla;
            Consumer<Boolean> profileListener = this.vanillaProfileListener;
            if (profileListener != null) {
                profileListener.accept(hasVanilla);
            }
        } else {
            this.plugin.getLogger().warning("Eating profile reload failed; retaining previous profiles.");
        }
    }

    public boolean hasVanillaProfiles() {
        return this.vanillaProfiles;
    }

    public boolean hasProfile(String id) {
        // String callers historically had to supply the full ID, not a default namespace.
        return id != null && id.indexOf(':') > 0 && hasProfileKey(Key.of(id));
    }

    boolean hasProfileKey(Key id) {
        return this.profiles.containsKey(id);
    }

    public void bindVanillaProfileListener(Consumer<Boolean> listener) {
        this.vanillaProfileListener = listener;
        if (listener != null) {
            listener.accept(this.vanillaProfiles);
        }
    }

    /** Remove derived external consumable fields as soon as a CE profile is removed. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void resourcesReloaded(ServerResourcesReloadedEvent event) {
        if (this.closed || this.failed || CraftEngine.instance().isReloading()) {
            return;
        }
        restoreTracked();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void craftEngineReloaded(CraftEngineReloadEvent event) {
        if (this.closed || this.failed) {
            return;
        }
        restoreTracked();
    }

    private void restoreTracked() {
        for (Player player : this.plugin.getServer().getOnlinePlayers()) {
            reloadEntity(player);
        }
        for (LivingEntity actor : this.trackedActors.values()) {
            if (!(actor instanceof Player)) {
                reloadEntity(actor);
            }
        }
    }

    private void reloadEntity(LivingEntity actor) {
        SafeScheduler.runEntityDelayed(this.plugin, actor, () -> {
            if (this.closed || !actor.isValid() || !Bukkit.isOwnedByCurrentRegion(actor)) {
                return;
            }
            if (actor instanceof Player player) {
                PlayerInventory inventory = player.getInventory();
                for (int slot = 0; slot < inventory.getSize(); slot++) {
                    hydrate(inventory.getItem(slot));
                }
            } else if (actor.getEquipment() != null) {
                EntityEquipment equipment = actor.getEquipment();
                ItemStack main = equipment.getItemInMainHand();
                if (hydrate(main)) {
                    equipment.setItemInMainHand(main);
                }
                ItemStack off = equipment.getItemInOffHand();
                if (hydrate(off)) {
                    equipment.setItemInOffHand(off);
                }
            }
        }, 1L);
    }

    public void bindClock(ConcurrentMap<UUID, Integer> clock) {
        this.clock = clock;
    }

    public void installSounds() {
        this.soundPackets = GrillSoundPackets.bind();
        this.soundHooks = new NativeSkewerSound(error ->
                this.plugin.getLogger().log(Level.SEVERE, "Skewer sound callback failed", error));
    }

    private static String token(ItemStack stack) {
        return stack == null || stack.isEmpty()
                ? null
                : stack.getPersistentDataContainer().get(TOKEN, PersistentDataType.STRING);
    }

    public String itemToken(ItemStack stack) {
        return token(stack);
    }

    public boolean live(ItemStack stack, Inventory inventory, int slot) {
        if (this.tokens.isEmpty()) {
            return false;
        }
        String tok = token(stack);
        if (tok == null) {
            return false;
        }
        Use state = this.tokens.get(tok);
        return state != null
                && state.active
                && inventory instanceof PlayerInventory player
                && player.getHolder() == state.actor
                && slot == (state.hand == EquipmentSlot.HAND ? player.getHeldItemSlot() : 40);
    }

    public boolean repair(ItemStack stack) {
        if (token(stack) == null) {
            return false;
        }
        int before = stack.getPersistentDataContainer().getOrDefault(BEFORE, PersistentDataType.INTEGER, -1);
        boolean expected = stack.getPersistentDataContainer().getOrDefault(ALT, PersistentDataType.BYTE, (byte) 0) != 0;
        var data = GrillingItemComponents.getCustomModelData(stack);
        List<Boolean> flags = data == null ? null : SkewerEatingProfile.restoreFlags(data.flags(), before, expected);
        if (flags != null) {
            if ((before & 4) == 0 && flags.isEmpty() && data.floats().isEmpty()
                    && data.strings().isEmpty() && data.colors().isEmpty()) {
                GrillingItemComponents.unsetCustomModelData(stack);
            } else {
                GrillingItemComponents.setCustomModelData(stack, data.floats(), flags, data.strings(), data.colors());
            }
        }
        GrillingItemComponents.editPdc(stack, tags -> {
            tags.remove(TOKEN);
            tags.remove(BEFORE);
            tags.remove(ALT);
        });
        return true;
    }

    public boolean hydrate(ItemStack stack) {
        return hydrate(stack, true);
    }

    public boolean hydrate(ItemStack stack, boolean attemptRepair) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        boolean changed = attemptRepair && repair(stack);
        Key id = Items.key(stack);
        Definition definition = this.profiles.get(id);
        if (definition == null || this.closed) {
            try {
                return ExternalEatingComponents.restore(stack) | changed;
            } catch (IllegalArgumentException invalid) {
                reportExternalSnapshot(invalid);
                return changed;
            }
        }
        SkewerEatingProfile profile = definition.animation;
        boolean intrinsic = SkewerData.intrinsic(id);
        Boolean canAlwaysEat = GrillingItemComponents.canAlwaysEat(stack);
        boolean full = this.plugin.getConfig().getBoolean("skewers.allow-full-hunger", true)
                || id.equals(ORDINARY);
        if (intrinsic && canAlwaysEat != null && canAlwaysEat != full) {
            GrillingItemComponents.setCanAlwaysEat(stack, full);
            changed = true;
        }
        boolean animations = animationsEnabled();
        var current = GrillingItemComponents.getConsumable(stack);
        if (current != null) {
            boolean duration = !intrinsic
                    || current.consumeSeconds() == 1.25f
                    || current.consumeSeconds() == 1.6f
                    || current.consumeSeconds() == profile.ticks / 20f;
            String previousSound = current.sound();
            boolean sound = VersionHelper.isOrAbove1_21_2
                    && (previousSound.equals("minecraft:entity.generic.eat")
                            || previousSound.equals("minecraft:intentionally_empty"));
            float seconds = animations ? profile.ticks / 20f : 1.25f;
            String cue = animations ? "minecraft:intentionally_empty" : "minecraft:entity.generic.eat";
            if ((duration && current.consumeSeconds() != seconds)
                    || (sound && !previousSound.equals(cue))
                    || (duration && sound && current.hasConsumeParticles() == animations)) {
                var updated = new GrillingItemComponents.ConsumableSnapshot(
                        duration ? seconds : current.consumeSeconds(),
                        current.animation(),
                        sound ? cue : previousSound,
                        duration && sound ? !animations : current.hasConsumeParticles()
                );
                if (!intrinsic) {
                    try {
                        ExternalEatingComponents.record(stack, current, updated);
                    } catch (IllegalArgumentException invalid) {
                        reportExternalSnapshot(invalid);
                        return changed;
                    }
                }
                GrillingItemComponents.updateConsumable(
                        stack,
                        duration ? seconds : null,
                        sound ? cue : null,
                        duration && sound ? !animations : null
                );
                changed = true;
            }
        }
        if (intrinsic && VersionHelper.isOrAbove1_21_4) {
            var model = GrillingItemComponents.getCustomModelData(stack);
            List<Boolean> flags = model == null ? List.of() : model.flags();
            if (flags.size() < 2 || flags.get(1) == animations) {
                List<Boolean> updated = new ArrayList<>(flags);
                while (updated.size() < 2) {
                    updated.add(false);
                }
                updated.set(1, !animations);
                GrillingItemComponents.setCustomModelData(
                        stack,
                        model == null ? List.of() : model.floats(),
                        updated,
                        model == null ? List.of() : model.strings(),
                        model == null ? List.of() : model.colors()
                );
                changed = true;
            }
        }
        return changed;
    }

    private void reportExternalSnapshot(IllegalArgumentException invalid) {
        if (this.externalSnapshotWarning.compareAndSet(false, true)) {
            this.plugin.getLogger().log(Level.WARNING, "Invalid external eating snapshot; original item retained", invalid);
        }
    }

    public boolean prepare(LivingEntity actor, String hand, boolean force, boolean wasUsing) {
        this.trackedActors.put(actor.getUniqueId(), actor);
        if (this.closed || !Bukkit.isOwnedByCurrentRegion(actor) || (wasUsing && !force)) {
            return false;
        }
        if (!(actor instanceof Player player)) {
            EntityEquipment equipment = actor.getEquipment();
            if (equipment != null) {
                EquipmentSlot slot = hand.equals("MAIN_HAND") ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
                ItemStack held = equipment.getItem(slot);
                if (hydrate(held)) {
                    equipment.setItem(slot, held);
                }
            }
            return false;
        }
        if (!this.preparing.add(player.getUniqueId())) {
            return true;
        }
        try {
            return prepareOwned(player, hand, wasUsing);
        } finally {
            this.preparing.remove(player.getUniqueId());
        }
    }

    private boolean prepareOwned(Player player, String hand, boolean wasUsing) {
        stop(player, wasUsing);
        EquipmentSlot slot = hand.equals("MAIN_HAND") ? EquipmentSlot.HAND : EquipmentSlot.OFF_HAND;
        ItemStack held = player.getInventory().getItem(slot);
        hydrate(held);
        if (!animationsEnabled()) {
            return false;
        }
        Key id = Items.key(held);
        Definition definition = this.profiles.get(id);
        if (definition == null || held.isEmpty() || !GrillingItemComponents.hasConsumable(held)) {
            return false;
        }
        SkewerEatingProfile profile = definition.animation;
        boolean intrinsic = SkewerData.intrinsic(id);
        this.plugin.skewerVisuals().refresh(held);
        var visual = GrillingItemComponents.getCustomModelData(held);
        int gui = visual != null && visual.floats().size() > 1 ? visual.floats().get(1).intValue() : -1;
        List<Integer> colors = visual != null && visual.colors().size() >= 111
                ? visual.colors().subList(96, 111)
                : List.of();
        SkewerEatingProfile selected = intrinsic && profile == SkewerEatingProfile.THREE_RANDOM
                ? profile.choose(ThreadLocalRandom.current().nextBoolean())
                : profile;
        Use state = new Use(player, slot, selected, new SkewerEatingHud(definition.hud, gui, colors));
        ItemStack prepared = held.clone();
        int before = -1;
        if (intrinsic && VersionHelper.isOrAbove1_21_4 && profile == SkewerEatingProfile.THREE_RANDOM) {
            var data = GrillingItemComponents.getCustomModelData(prepared);
            List<Boolean> flags = new ArrayList<>(data == null ? List.of() : data.flags());
            before = (data == null ? 0 : 4) + (flags.isEmpty() ? 0 : (flags.getFirst() ? 2 : 1));
            if (flags.isEmpty()) {
                flags.add(selected == SkewerEatingProfile.THREE_ALT);
            } else {
                flags.set(0, selected == SkewerEatingProfile.THREE_ALT);
            }
            GrillingItemComponents.setCustomModelData(
                    prepared,
                    data == null ? List.of() : data.floats(),
                    flags,
                    data == null ? List.of() : data.strings(),
                    data == null ? List.of() : data.colors()
            );
        }
        int original = before;
        GrillingItemComponents.editPdc(prepared, tags -> {
            tags.set(TOKEN, PersistentDataType.STRING, state.token);
            tags.set(BEFORE, PersistentDataType.INTEGER, original);
            tags.set(ALT, PersistentDataType.BYTE, (byte) (selected == SkewerEatingProfile.THREE_ALT ? 1 : 0));
        });
        if (this.closed) {
            return true;
        }
        if (intrinsic && held.getAmount() > 1) {
            if (!SkewerServing.start(player, slot, prepared, this.plugin)) {
                player.sendActionBar(Component.text("无法放置拆出的余量，已保留原物品"));
                return true;
            }
        } else {
            held.setItemMeta(prepared.getItemMeta());
        }
        Use replaced = null;
        synchronized (this.using) {
            if (!this.closed) {
                replaced = this.using.put(state.id, state);
                this.tokens.put(state.token, state);
            }
        }
        if (replaced != null) {
            retired(replaced);
        }
        if (this.closed) {
            stop(player);
            ItemStack current = player.getInventory().getItem(slot);
            if (state.token.equals(token(current))) {
                repair(current);
            }
        }
        return this.closed;
    }

    public int started(LivingEntity actor, int baseTicks) {
        if (!animationsEnabled()) {
            stop(actor);
            return 0;
        }
        Use state = this.using.get(actor.getUniqueId());
        if (state == null || state.actor != actor) {
            return 0;
        }
        if (this.closed) {
            stop(actor);
            return 0;
        }
        if (!actor.hasActiveItem() || !state.token.equals(token(actor.getActiveItem()))) {
            stop(actor);
            return 0;
        }
        int ticks = Math.min(baseTicks, state.selected.ticks);
        if (ticks <= 0) {
            stop(actor);
            return 0;
        }
        synchronized (this.using) {
            if (this.closed || this.using.get(state.id) != state || state.active) {
                return 0;
            }
            state.active = true;
            if (this.clock != null) {
                if (baseTicks == ticks) {
                    this.clock.remove(state.id);
                } else {
                    this.clock.put(state.id, baseTicks - ticks);
                }
            }
        }
        var consumable = GrillingItemComponents.getConsumable(actor.getActiveItem());
        // 1.21.1 has no consumable sound field. Its legacy hook intercepts the ordinary eating sound.
        if (this.soundHooks != null && consumable != null && (!VersionHelper.isOrAbove1_21_2
                || consumable.sound().equals("minecraft:intentionally_empty"))) {
            try {
                state.sound = new SkewerEatingSound(this.plugin, state.actor, state.selected, this.soundPackets, this.soundHooks);
            } catch (RuntimeException error) {
                this.plugin.getLogger().log(Level.SEVERE, "Cannot start skewer eating sound", error);
            }
        }
        if (this.closed) {
            if (this.clock != null) {
                this.clock.remove(actor.getUniqueId());
            }
            stop(actor);
            if (state.sound != null) {
                state.sound.close();
            }
            return 0;
        }
        state.task = SafeScheduler.runEntityAtFixedRate(this.plugin, actor, task -> {
            if (this.using.get(state.id) != state) {
                retired(state);
                task.cancel();
                return;
            }
            if (this.closed || !state.active || !actor.hasActiveItem() || !state.token.equals(token(actor.getActiveItem()))) {
                stop(actor);
                task.cancel();
                return;
            }
            if (!animationsEnabled()) {
                actor.clearActiveItem();
                stop(actor);
                task.cancel();
                return;
            }
            try {
                if (state.sound != null) {
                    state.sound.tick();
                }
            } catch (RuntimeException error) {
                if (state.sound != null) {
                    state.sound.close();
                }
                state.sound = null;
                if (!state.reported) {
                    state.reported = true;
                    this.plugin.getLogger().log(Level.SEVERE, "Skewer sound presentation failed; food use continues", error);
                }
            }
            try {
                state.actor.sendActionBar(state.hud.render(
                        actor.getActiveItemUsedTime(),
                        state.selected.ticks,
                        actor.getWorld().getGameTime()
                ));
                state.hudShown = true;
            } catch (RuntimeException error) {
                if (!state.reported) {
                    state.reported = true;
                    this.plugin.getLogger().log(Level.SEVERE, "Skewer use presentation failed; food use continues", error);
                }
            }
        }, () -> retired(state), 1, 1);
        if (state.task == null) {
            retired(state);
            if (!this.plugin.isEnabled()) {
                return 0;
            }
        } else if (!state.active || this.closed) {
            state.task.cancel();
        }
        return ticks;
    }

    public void beforeRelease(LivingEntity actor) {
        if (this.closed
                || !animationsEnabled()
                || !Bukkit.isOwnedByCurrentRegion(actor)
                || !actor.hasActiveItem()
                || !checkpoint(actor.getActiveItem(), actor.getActiveItemUsedTime())) {
            return;
        }
        EntityEquipment equipment = actor.getEquipment();
        if (equipment == null
                || !Items.key(actor.getActiveItem()).equals(Items.key(equipment.getItem(actor.getActiveItemHand())))) {
            return;
        }
        this.listener.settle(actor);
    }

    public void finished(LivingEntity actor, Object input, Object result, boolean primary, String original) {
        if (!Bukkit.isOwnedByCurrentRegion(actor) || original == null) {
            return;
        }
        Use state = this.using.get(actor.getUniqueId());
        if (primary && state != null && state.actor == actor && state.token.equals(original)) {
            stop(actor);
        }
        ItemStack before = ItemStackUtils.asCraftMirror(input);
        if (original.equals(token(before))) {
            repair(before);
        }
        if (result != null) {
            ItemStack after = ItemStackUtils.asCraftMirror(result);
            if (original.equals(token(after))) {
                repair(after);
            }
        }
    }

    public void stop(LivingEntity actor) {
        stop(actor, false);
    }

    private void stop(LivingEntity actor, boolean restoreClock) {
        UUID id = actor.getUniqueId();
        Use state;
        boolean active;
        Integer offset;
        synchronized (this.using) {
            state = this.using.get(id);
            if (state == null || state.actor != actor || !this.using.remove(id, state)) {
                return;
            }
            active = state.active;
            state.active = false;
            this.tokens.remove(state.token, state);
            offset = this.clock == null ? null : this.clock.remove(id);
        }
        if (state.task != null) {
            state.task.cancel();
        }
        if (state.sound != null) {
            state.sound.close();
        }
        Runnable restore = () -> {
            ItemStack held = state.actor.getInventory().getItem(state.hand);
            if (state.hudShown
                    && Bukkit.getPluginManager().getPlugin(this.plugin.getName()) == this.plugin
                    && this.plugin.skewerEating() == this
                    && !this.using.containsKey(actor.getUniqueId())) {
                state.actor.sendActionBar(SkewerEatingHud.clearFrame());
            }
            if (state.token.equals(token(held))) {
                if (restoreClock && active && offset != null && state.actor.hasActiveItem()) {
                    state.actor.setActiveItemRemainingTime(state.actor.getActiveItemRemainingTime() + offset);
                }
                repair(held);
            }
        };
        SafeScheduler.runEntityOrNow(Bukkit.getPluginManager().getPlugin("CraftEngine"), actor, restore);
    }

    private void retired(Use state) {
        synchronized (this.using) {
            state.active = false;
            this.tokens.remove(state.token, state);
            if (this.using.remove(state.id, state) && this.clock != null) {
                this.clock.remove(state.id);
            }
        }
        if (state.task != null) {
            state.task.cancel();
        }
        if (state.sound != null) {
            state.sound.close();
        }
    }

    @Override
    public void close() {
        List<Use> retiring;
        synchronized (this.using) {
            if (this.closed) {
                return;
            }
            this.closed = true;
            retiring = List.copyOf(this.using.values());
        }
        try {
            for (Use state : retiring) {
                stop(state.actor, true);
            }
        } finally {
            this.trackedActors.clear();
            if (this.soundHooks != null) {
                this.soundHooks.close();
                this.soundHooks = null;
            }
        }
    }

    public static boolean animated(ItemStack item) {
        return SkewerData.intrinsic(Items.key(item));
    }

    private boolean checkpoint(ItemStack item, int used) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        Key id = Items.key(item);
        return this.profiles.containsKey(id) && used + (SkewerData.intrinsic(id) ? 1 : 0) >= 25;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void begin(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = event.getItem();
        if (event.useItemInHand() == Event.Result.DENY || item == null || item.isEmpty()) return;
        Key id = Items.key(item);
        // CE handles devices and placement first. A rejected placement must not fall through
        // to vanilla eating or shaking; leave the block's own interaction result untouched.
        if (event.getAction() == Action.RIGHT_CLICK_BLOCK
                && (SkewerData.intrinsic(id) || SkewerPlateData.PLATE.equals(id) || SeasoningData.PENDING.equals(id))) {
            event.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (!this.profiles.containsKey(id)) return;
        if (event.getHand() != null) {
            ItemStack held = event.getPlayer().getInventory().getItem(event.getHand());
            if (!event.getPlayer().hasActiveItem()) {
                hydrate(held);
            }
            this.plugin.skewerVisuals().refresh(held);
        }
        if (SkewerData.intrinsic(id) && event.getPlayer().isSneaking()) {
            event.setUseItemInHand(Event.Result.DENY);
        }
        if (SkewerData.secretKey(id)) {
            try {
                if (SkewerData.raw(item).size() != 3) {
                    event.setUseItemInHand(Event.Result.DENY);
                }
            } catch (IllegalArgumentException invalid) {
                event.setUseItemInHand(Event.Result.DENY);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void validate(PlayerItemConsumeEvent event) {
        ItemStack item = event.getItem();
        Key id = Items.key(item);
        if (SkewerData.secretKey(id)) {
            try {
                if (SkewerData.raw(item).size() != 3) {
                    event.setCancelled(true);
                }
            } catch (IllegalArgumentException invalid) {
                event.setCancelled(true);
            }
        }
        if (id.equals(ORDINARY)
                && !this.plugin.effects().cursedSkewerSupported()) {
            event.setCancelled(true);
            event.getPlayer().sendMessage("烟火数据包尚未加载，无法食用此串；请安装随插件提供的 kaleidoscope_grilling 数据包后重启。");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void release(PlayerStopUsingItemEvent event) {
        if (animationsEnabled() && checkpoint(event.getItem(), event.getTicksHeldFor())) {
            settle(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void quit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        try {
            if (animationsEnabled()
                    && player.hasActiveItem()
                    && checkpoint(player.getActiveItem(), player.getActiveItemUsedTime())) {
                settle(player);
            }
        } finally {
            stop(player);
        }
    }

    @EventHandler
    public void removed(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity actor) {
            this.trackedActors.remove(actor.getUniqueId());
            if (actor instanceof Player player) {
                stop(player);
            }
        }
    }

    private void settle(Player player) {
        this.listener.settle(player);
    }
}
