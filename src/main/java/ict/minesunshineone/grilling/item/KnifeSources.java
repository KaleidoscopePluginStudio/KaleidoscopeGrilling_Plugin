package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.recipe.KnifeSourceRules;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.kaleidoscope.lib.compat.EquipmentChangeCompat;
import net.kaleidoscope.lib.compat.GameRuleCompat;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.plugin.RetainingSectionParser;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kaleidoscope.lib.util.PreparedPlayerOutput;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.ResourceException;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Source knife acquisition rules; event-driven main-hand cache with O(1) unchanged-item skip. */
public final class KnifeSources extends RetainingSectionParser implements Listener, AutoCloseable {
    private record Selector(Key id, boolean tag) { }

    private record Egg(Material block, KnifeSourceRules.Drop drop, int durability) { }

    private record Profile(List<Selector> knives, Egg egg, Map<String, KnifeSourceRules.Drop> mobs) { }

    static final class Hand {
        final Player actor;
        final Profile rules;
        final long generation;
        final Material type;
        final boolean hasMeta;
        final ItemStack snapshot;
        final boolean isKnife;
        final int looting;

        Hand(
                Player actor,
                Profile rules,
                long generation,
                Material type,
                boolean hasMeta,
                ItemStack snapshot,
                boolean isKnife,
                int looting
        ) {
            this.actor = actor;
            this.rules = rules;
            this.generation = generation;
            this.type = type;
            this.hasMeta = hasMeta;
            this.snapshot = snapshot;
            this.isKnife = isKnife;
            this.looting = looting;
        }

        boolean current(Player player, Profile profile, long version) {
            return this.actor == player && this.rules == profile && this.generation == version;
        }

        boolean sameStack(ItemStack held) {
            if (held == null || held.isEmpty()) {
                return this.type == Material.AIR;
            }
            if (held.getType() != this.type) {
                return false;
            }
            boolean meta = held.hasItemMeta();
            if (meta != this.hasMeta) {
                return false;
            }
            return !meta || (this.snapshot != null && held.isSimilar(this.snapshot));
        }
    }

    private static final List<LoadingStage> DEPENDENCIES = List.of(LoadingStages.ITEM);
    private final AddonPlugin plugin;
    private final long activation;
    private final LoadingStage stage = new LoadingStage("grilling knife ingredient sources");
    private final Set<UUID> grinding = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Hand> hands = new ConcurrentHashMap<>();
    private final Listener equipmentListener;
    private volatile Profile profile;
    private Profile pending;
    private boolean failed;
    private volatile boolean closed;

    public KnifeSources(AddonPlugin plugin) {
        this.plugin = plugin;
        this.activation = plugin.activation();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        this.equipmentListener = EquipmentChangeCompat.register(plugin, EquipmentSlot.HAND, actor -> {
            if (actor instanceof Player player) {
                publish(player);
            }
        });
        for (Player player : Bukkit.getOnlinePlayers()) {
            SafeScheduler.runEntity(plugin, player, () -> publish(player));
        }
    }

    @Override
    public Key type() {
        return Key.of("kaleidoscope_grilling:knife_sources");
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
        return this.closed ? List.of() : DEPENDENCIES;
    }

    @Override
    public int count() {
        return this.pending == null ? 0 : 1;
    }

    @Override
    public void preProcess() {
        this.pending = null;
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

    private static KnifeSourceRules.Drop drop(ConfigSection data) {
        return new KnifeSourceRules.Drop(
                data.getNonNullIdentifier("result").asString(),
                data.getInt("min", 1),
                data.getInt("max", 1),
                data.getDouble("chance", 1)
        );
    }

    @Override
    protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {
        if (this.closed) {
            return;
        }
        if (this.pending != null) {
            throw new IllegalArgumentException("Expected one knife acquisition profile");
        }
        List<Selector> knives = new ArrayList<>();
        for (String selector : data.getStringList("knives")) {
            boolean tag = selector.startsWith("#");
            knives.add(new Selector(Key.of(tag ? selector.substring(1) : selector), tag));
        }
        if (knives.isEmpty()) {
            throw new IllegalArgumentException("Knife selectors must not be empty");
        }
        Egg egg = null;
        ConfigSection eggData = data.getSection("dragon_egg");
        if (eggData != null) {
            Material block = Material.matchMaterial(eggData.getNonNullIdentifier("block").asString());
            int damage = eggData.getInt("durability", 1);
            if (block == null || !block.isBlock() || damage < 0) {
                throw new IllegalArgumentException("Invalid egg source block/durability");
            }
            egg = new Egg(block, drop(eggData), damage);
        }
        Map<String, KnifeSourceRules.Drop> mobs = new HashMap<>();
        ConfigSection mobData = data.getSection("mob_drops");
        if (mobData != null) {
            for (String entity : mobData.keySet()) {
                mobs.put(Key.of(entity).asString(), drop(mobData.getNonNullSection(entity)));
            }
        }
        this.pending = new Profile(List.copyOf(knives), egg, Map.copyOf(mobs));
    }

    @Override
    public void postProcess() {
        if (!this.closed && !this.failed) {
            this.profile = this.pending;
            this.hands.clear();
            for (Player player : Bukkit.getOnlinePlayers()) {
                SafeScheduler.runEntity(this.plugin, player, () -> publish(player));
            }
        } else if (this.failed) {
            this.plugin.getLogger().warning("Knife acquisition reload failed; retaining previous source rules.");
        }
    }

    private boolean active(Profile rules) {
        return rules != null
                && !this.closed
                && this.plugin.isEnabled()
                && this.plugin.activation() == this.activation
                && this.profile == rules
                && !CraftEngine.instance().isReloading();
    }

    private static boolean knife(Profile rules, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        var item = ItemStackUtils.wrap(stack);
        for (Selector selector : rules.knives) {
            if (selector.tag
                    ? item.hasPluginTag(selector.id) || item.hasVanillaTag(selector.id)
                    : item.id().equals(selector.id)) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack result(KnifeSourceRules.Drop drop, ItemStack knife) {
        return result(drop, knife.getEnchantmentLevel(Enchantment.LOOTING));
    }

    private static ItemStack result(KnifeSourceRules.Drop drop, int looting) {
        int count = drop.roll(ThreadLocalRandom.current(), looting);
        return count == 0 ? null : Items.create(drop.result(), count);
    }

    public void publish(Player player) {
        if (!Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        publishItem(player, player.getInventory().getItemInMainHand());
    }

    private void publishItem(Player player, ItemStack held) {
        Profile rules = this.profile;
        UUID id = player.getUniqueId();
        Hand previous = this.hands.get(id);
        long generation = this.plugin.contentGeneration();
        if (!active(rules)) {
            if (previous != null && previous.actor == player) {
                this.hands.remove(id, previous);
            }
            return;
        }
        if (previous != null && previous.current(player, rules, generation) && previous.sameStack(held)) {
            return;
        }
        if (held == null || held.isEmpty()) {
            Hand empty = new Hand(player, rules, generation, Material.AIR, false, null, false, 0);
            this.hands.put(id, empty);
            if (!active(rules) || generation != this.plugin.contentGeneration()) {
                this.hands.remove(id, empty);
            }
            return;
        }
        boolean isKnife = knife(rules, held);
        int looting = isKnife ? held.getEnchantmentLevel(Enchantment.LOOTING) : 0;
        boolean hasMeta = held.hasItemMeta();
        ItemStack snapshot = hasMeta ? held.asOne() : null;
        Hand next = new Hand(player, rules, generation, held.getType(), hasMeta, snapshot, isKnife, looting);
        this.hands.put(id, next);
        if (!active(rules) || generation != this.plugin.contentGeneration()) {
            this.hands.remove(id, next);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void join(PlayerJoinEvent event) {
        publish(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void held(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            publishItem(player, player.getInventory().getItem(event.getNewSlot()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void swap(PlayerSwapHandItemsEvent event) {
        Player player = event.getPlayer();
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            publishItem(player, event.getMainHandItem());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        int heldSlot = player.getInventory().getHeldItemSlot();
        if (event.getSlot() == heldSlot || event.getHotbarButton() == heldSlot || event.isShiftClick()) {
            SafeScheduler.runEntity(this.plugin, player, () -> publish(player));
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Hand hand = this.hands.get(id);
        if (hand != null && hand.actor == event.getPlayer()) {
            this.hands.remove(id, hand);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void grind(PlayerInteractEvent event) {
        Profile rules = this.profile;
        var block = event.getClickedBlock();
        Player player = event.getPlayer();
        EquipmentSlot hand = event.getHand();
        if (!active(rules)
                || rules.egg == null
                || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || block == null
                || (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND)
                || event.useInteractedBlock() == Event.Result.DENY
                || !Bukkit.isOwnedByCurrentRegion(player)
                || !Bukkit.isOwnedByCurrentRegion(block.getLocation())
                || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        ItemStack held = player.getInventory().getItem(hand).clone();
        if (block.getType() != rules.egg.block || !knife(rules, held)) {
            return;
        }
        if (hand == EquipmentSlot.OFF_HAND && knife(rules, player.getInventory().getItemInMainHand())) {
            return;
        }
        if (!this.grinding.add(player.getUniqueId())) {
            return;
        }
        try {
            Location point = block.getLocation();
            var state = block.getBlockData();
            java.util.function.BooleanSupplier source = () -> active(rules)
                    && Bukkit.isOwnedByCurrentRegion(player)
                    && Bukkit.isOwnedByCurrentRegion(point)
                    && event.useInteractedBlock() != Event.Result.DENY
                    && block.getBlockData().equals(state)
                    && held.equals(player.getInventory().getItem(hand));
            if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, point)
                    || !source.getAsBoolean()) {
                return;
            }
            ItemStack output = result(rules.egg.drop, held);
            if (output == null || output.isEmpty()) {
                return;
            }
            boolean committed = PreparedPlayerOutput.claim(
                    player,
                    List.of(output),
                    this.plugin,
                    source,
                    () -> source.getAsBoolean()
                            && BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, point)
                            && source.getAsBoolean()
            );
            // Source order grants the powder before native durability events; cancelled wear still grants powder.
            if (committed
                    && active(rules)
                    && Bukkit.isOwnedByCurrentRegion(player)
                    && held.equals(player.getInventory().getItem(hand))
                    && player.getGameMode() != GameMode.CREATIVE
                    && rules.egg.durability > 0) {
                player.damageItemStack(hand, rules.egg.durability);
            }
        } finally {
            this.grinding.remove(player.getUniqueId());
        }
        // Leave the egg's normal interaction/teleport behavior to vanilla, as the source event does.
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void death(EntityDeathEvent event) {
        Profile rules = this.profile;
        var victim = event.getEntity();
        if (!active(rules) || !Bukkit.isOwnedByCurrentRegion(victim)) {
            return;
        }
        KnifeSourceRules.Drop rule = rules.mobs.get(victim.getType().getKey().asString());
        if (rule == null || !(event.getDamageSource().getCausingEntity() instanceof Player player)) {
            return;
        }
        if (!loot(victim.getLocation())) {
            return;
        }
        if (Bukkit.isOwnedByCurrentRegion(player)) {
            ItemStack held = player.getInventory().getItemInMainHand();
            if (!knife(rules, held)) {
                return;
            }
            ItemStack output = result(rule, held);
            if (output != null && !output.isEmpty() && active(rules)) {
                event.getDrops().add(output);
            }
            return;
        }
        // shortcut: foreign equipment is the latest cached hand snapshot, not a synchronous cross-region inventory read.
        Hand hand = this.hands.get(player.getUniqueId());
        long generation = this.plugin.contentGeneration();
        if (hand == null || !hand.isKnife || !hand.current(player, rules, generation)) {
            return;
        }
        ItemStack output = result(rule, hand.looting);
        if (output != null && !output.isEmpty() && active(rules) && generation == this.plugin.contentGeneration()) {
            event.getDrops().add(output);
        }
    }

    private static boolean loot(Location point) {
        return Bukkit.isOwnedByCurrentRegion(point)
                && point.getWorld().isChunkLoaded(point.getBlockX() >> 4, point.getBlockZ() >> 4)
                && GameRuleCompat.mobDrops(point.getWorld());
    }

    @Override
    public void close() {
        this.closed = true;
        this.profile = null;
        this.hands.clear();
        HandlerList.unregisterAll(this);
        EquipmentChangeCompat.unregister(this.equipmentListener);
    }
}
