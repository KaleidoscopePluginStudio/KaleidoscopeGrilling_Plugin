package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.block.entity.GrillController;
import ict.minesunshineone.grilling.block.entity.OilPotController;
import ict.minesunshineone.grilling.block.entity.OilPressController;
import ict.minesunshineone.grilling.block.entity.VatController;
import ict.minesunshineone.grilling.compat.CookeryHudData;
import ict.minesunshineone.grilling.compat.CookeryIntegration;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import net.kaleidoscope.lib.compat.CompatLoader;
import net.kaleidoscope.lib.hud.BlockHudAccess;
import net.kaleidoscope.lib.hud.ClientEnhancedHandshake;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in source HUD. Existing player maintenance owns its tick; no action-bar or scoreboard writes. */
public final class MachineHud implements AutoCloseable {
    private static final Key CAKE = Key.of("kaleidoscope_grilling:machine/oil_cake");

    private static final class View {
        final Player actor;
        final Object nativeActor;
        final UUID world;
        final BossBar first = BossBar.bossBar(Component.empty(), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        final BossBar second = BossBar.bossBar(Component.empty(), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        MachineHudText.Frame frame;
        boolean visible;
        int tickCounter;

        View(Player actor) {
            this.actor = actor;
            this.nativeActor = CraftEntityProxy.INSTANCE.getEntity(actor);
            this.world = actor.getWorld().getUID();
        }
    }

    private record Cake(long generation, Component value) {
    }

    private final KaleidoscopeGrillingPlugin plugin;
    private final Map<UUID, View> views = new ConcurrentHashMap<>();
    private final AtomicBoolean reported = new AtomicBoolean();
    private volatile Cake cake = new Cake(Long.MIN_VALUE, Component.text("▪", NamedTextColor.WHITE));
    private volatile boolean closed;

    public MachineHud(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
        ClientEnhancedHandshake.instance().onEnhanced(plugin, this::hideIfEnhanced);
    }

    private void hideIfEnhanced(Player player) {
        View view = this.views.get(player.getUniqueId());
        if (view != null && view.actor == player && view.visible) {
            player.hideBossBar(view.first);
            player.hideBossBar(view.second);
            view.visible = false;
            view.frame = null;
        }
    }

    public void enabled(Player player, boolean enabled) {
        if (!Bukkit.isOwnedByCurrentRegion(player)) {
            throw new IllegalStateException("Machine HUD must change on the player region");
        }
        if (!this.plugin.isEnabled() || Bukkit.getPlayer(player.getUniqueId()) != player) {
            return;
        }
        if (!enabled) {
            forget(player);
            return;
        }
        View old;
        synchronized (this.views) {
            if (this.closed) {
                return;
            }
            old = this.views.get(player.getUniqueId());
            if (old != null && old.actor == player) {
                return;
            }
            this.views.put(player.getUniqueId(), new View(player));
        }
        if (old != null) {
            hide(old);
        }
        tick(player);
    }

    public void restart(Player player) {
        if (!Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        if (Bukkit.getPlayer(player.getUniqueId()) != player) {
            return;
        }
        View old = this.views.get(player.getUniqueId());
        if (old == null) {
            return;
        }
        synchronized (this.views) {
            if (this.closed || this.views.get(player.getUniqueId()) != old) {
                return;
            }
            this.views.put(player.getUniqueId(), new View(player));
        }
        hide(old);
    }

    public void forget(Player player) {
        View old = this.views.get(player.getUniqueId());
        if (old != null && old.actor == player && this.views.remove(player.getUniqueId(), old)) {
            hide(old);
        }
    }

    public void tick(Player player) {
        View view = this.views.get(player.getUniqueId());
        if (this.closed || !this.plugin.isEnabled() || view == null || !Bukkit.isOwnedByCurrentRegion(player)) {
            return;
        }
        if (Bukkit.getPlayer(player.getUniqueId()) != player) {
            forget(player);
            return;
        }
        if (view.actor != player || CraftEntityProxy.INSTANCE.getEntity(player) != view.nativeActor || !player.getWorld().getUID().equals(view.world)) {
            restart(player);
            return;
        }
        if (ClientEnhancedHandshake.instance().isEnhanced(player)) {
            if (view.visible) {
                player.hideBossBar(view.first);
                player.hideBossBar(view.second);
                view.visible = false;
            }
            view.frame = null;
            return;
        }
        if (view.tickCounter++ % 3 != 0) {
            return;
        }
        try {
            MachineHudText.Frame next = target(player);
            if (next == null) {
                if (view.visible) {
                    player.hideBossBar(view.first);
                    player.hideBossBar(view.second);
                    view.visible = false;
                }
                view.frame = null;
                return;
            }
            if (!next.equals(view.frame)) {
                view.first.name(next.first()).progress(next.progress()).color(next.color());
                view.second.name(next.second()).color(next.color());
                view.frame = next;
            }
            if (this.closed || this.views.get(player.getUniqueId()) != view) {
                return;
            }
            if (!view.visible) {
                player.showBossBar(view.first);
                player.showBossBar(view.second);
                view.visible = true;
            }
            if (this.closed || this.views.get(player.getUniqueId()) != view) {
                hide(view);
            }
        } catch (RuntimeException | LinkageError error) {
            forget(player);
            if (this.reported.compareAndSet(false, true)) {
                this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Machine HUD stopped for this viewer; gameplay is unchanged", error);
            }
        }
    }

    public interface Compat {
        double blockInteractionRange(Player player);

        double entityInteractionRange(Player player);

        Object rootVehicle(Player player);

        boolean isPickable(Entity entity, Object vehicle);
    }

    private static final String COMPAT_CLASS = "ict.minesunshineone.grilling.item.compat.MachineHudCompat";
    private static volatile Compat compat;

    private static Compat compat() {
        Compat instance = compat;
        if (instance == null) {
            instance = CompatLoader.create(COMPAT_CLASS, Compat.class);
            compat = instance;
        }
        return instance;
    }

    private MachineHudText.Frame target(Player player) {
        Compat nativeCompat = compat();
        double blocks = nativeCompat.blockInteractionRange(player);
        double entities = nativeCompat.entityInteractionRange(player);
        double range = Math.max(blocks, entities);
        if (!Double.isFinite(range) || range <= 0 || range > 64 || blocks <= 0) {
            return null;
        }
        Location eye = player.getEyeLocation();
        Vector direction = eye.getDirection();
        double endX = eye.getX() + direction.getX() * range;
        double endZ = eye.getZ() + direction.getZ() * range;
        World world = player.getWorld();
        if (!BlockHudAccess.ownedSearchArea(world,
                Math.min(eye.getX(), endX), Math.min(eye.getZ(), endZ),
                Math.max(eye.getX(), endX), Math.max(eye.getZ(), endZ))) {
            return null;
        }
        RayTraceResult hit = world.rayTraceBlocks(eye, direction, blocks, FluidCollisionMode.NEVER, false);
        if (hit == null || hit.getHitBlock() == null) {
            return null;
        }
        Block block = hit.getHitBlock();
        if (!Bukkit.isOwnedByCurrentRegion(block.getLocation())) {
            return null;
        }
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        BlockEntity be = storage == null ? null : storage.getBlockEntityAtIfLoaded(new BlockPos(block.getX(), block.getY(), block.getZ()));
        if (be == null || !be.isValid()) {
            return null;
        }
        MachineHudText.Frame frame = resolveControllerFrame(be);
        if (frame == null) {
            return null;
        }
        if (entities > 0) {
            Object vehicle = nativeCompat.rootVehicle(player);
            RayTraceResult actor = world.rayTraceEntities(
                    eye,
                    direction,
                    entities,
                    0.1,
                    entity -> entity != player && nativeCompat.isPickable(entity, vehicle)
            );
            if (actor != null && actor.getHitPosition().distanceSquared(eye.toVector()) < hit.getHitPosition().distanceSquared(eye.toVector())) {
                return null;
            }
        }
        return frame;
    }

    private MachineHudText.Frame resolveControllerFrame(BlockEntity be) {
        BlockEntityController best = null;
        int priority = Integer.MAX_VALUE;
        for (int i = 0; ; i++) {
            BlockEntityController candidate = be.controller.getAt(BlockEntityController.class, i);
            if (candidate == null) break;
            int rank = switch (candidate) {
                case OilPressController ignored -> 0;
                case GrillController ignored -> 1;
                case VatController ignored -> 2;
                case OilPotController ignored -> 4;
                default -> Integer.MAX_VALUE;
            };
            if (rank < priority) {
                best = candidate;
                priority = rank;
                if (rank == 0) break;
            }
            if (candidate == be.controller) break;
        }
        if (best instanceof OilPressController press) {
            OilPressController.HudData data = press.hudData();
            if (data == null) {
                return null;
            }
            OilPressController.HudTarget container = press.hudContainer();
            return MachineHudText.press(data, container.result(), container.amount(), cake());
        }
        if (best instanceof GrillController grill) {
            GrillController.HudData data = grill.hudData();
            return data == null ? null : MachineHudText.grill(data);
        }
        if (best instanceof VatController vat && vat.owned()) {
            return MachineHudText.vat(vat.fluid(), vat.amount());
        }
        CookeryIntegration integration = this.plugin.cookery();
        if (integration != null) {
            CookeryHudData state = integration.hudData(be);
            if (state != null) {
                return MachineHudText.cooking(state);
            }
        }
        if (best instanceof OilPotController pot) {
            OilPotController.HudData data = pot.hudData();
            return data == null ? null : MachineHudText.pot(data);
        }
        return null;
    }

    private Component cake() {
        long generation = this.plugin.contentGeneration();
        Cake cached = this.cake;
        if (cached.generation != generation) {
            var bitmap = CraftEngine.instance().fontManager().bitmapImageById(CAKE);
            cached = new Cake(
                    generation,
                    bitmap.<Component>map(image -> Component.text(new String(Character.toChars(image.codepointAt(0, 0))))
                                    .font(net.kyori.adventure.key.Key.key(image.font().asString()))
                                    .color(NamedTextColor.WHITE))
                            .orElse(Component.text("▪", NamedTextColor.WHITE))
            );
            this.cake = cached;
        }
        return cached.value;
    }

    private void hide(View view) {
        Runnable task = () -> {
            try {
                view.actor.hideBossBar(view.first);
                view.actor.hideBossBar(view.second);
                view.visible = false;
            } catch (RuntimeException | LinkageError error) {
                if (this.reported.compareAndSet(false, true)) {
                    this.plugin.getLogger().log(java.util.logging.Level.WARNING, "Cannot hide a retired machine HUD", error);
                }
            }
        };
        SafeScheduler.runEntityOrNow(Bukkit.getPluginManager().getPlugin("CraftEngine"), view.actor, task);
    }

    @Override
    public void close() {
        ClientEnhancedHandshake.instance().unregisterCallbacks(this.plugin);
        List<View> old;
        synchronized (this.views) {
            this.closed = true;
            old = List.copyOf(this.views.values());
            this.views.clear();
        }
        for (View view : old) {
            hide(view);
        }
    }
}
