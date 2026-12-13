package ict.minesunshineone.grilling.plugin;

import ict.minesunshineone.grilling.api.GrillAutomationApi;
import ict.minesunshineone.grilling.api.OilPressApi;
import ict.minesunshineone.grilling.block.entity.GrillController;
import ict.minesunshineone.grilling.item.MachineHud;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import net.kaleidoscope.lib.recipe.RecipeHub;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.kyori.adventure.text.Component;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;

/** Brigadier command registration and subcommand dispatch for KaleidoscopeGrilling. */
final class GrillingCommands {
    private GrillingCommands() { }

    static void register(KaleidoscopeGrillingPlugin plugin) {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(plugin.commandName(), "烟火配方与管理", List.of("kgrilling"), new BasicCommand() {
                @Override
                public void execute(CommandSourceStack source, String[] args) {
                    plugin.executeCommand(source.getSender(), plugin.commandName(), args);
                }

                @Override
                public Collection<String> suggest(CommandSourceStack source, String[] args) {
                    return plugin.completeCommand(source.getSender(), args.length == 0 ? new String[]{""} : args);
                }
            });
            event.registrar().register("kgrack", "选择附近高级厨具架的仓格并借还物品", new BasicCommand() {
                @Override
                public void execute(CommandSourceStack source, String[] args) {
                    if (source.getSender() instanceof Player player && plugin.rackShortcuts() != null) {
                        plugin.rackShortcuts().openNearest(player);
                    } else {
                        source.getSender().sendMessage("该命令需要玩家执行");
                    }
                }
            });
            event.registrar().register("kgrecipe", "打开烟火烧烤配方指南", new BasicCommand() {
                @Override
                public void execute(CommandSourceStack source, String[] args) {
                    CommandSender sender = source.getSender();
                    if (!sender.hasPermission(plugin.namespace() + ".recipe.browse")) {
                        sender.sendMessage("没有配方浏览权限");
                        return;
                    }
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage("该命令仅限玩家使用");
                        return;
                    }
                    if (args.length > 0 && RecipeHub.hasStation(plugin.namespace(), args[0])) {
                        RecipeHub.openStation(player, plugin.namespace(), args[0]);
                    } else {
                        RecipeHub.openAddon(player, plugin.namespace());
                    }
                }

                @Override
                public Collection<String> suggest(CommandSourceStack source, String[] args) {
                    if (args.length <= 1) {
                        String prefix = args.length == 0 ? "" : args[0];
                        return RecipeHub.activeAddons().stream()
                                .filter(addon -> addon.id().equals(plugin.namespace()))
                                .flatMap(addon -> addon.stations().stream().map(RecipeHub.Station::id))
                                .filter(id -> id.startsWith(prefix))
                                .toList();
                    }
                    return List.of();
                }

                @Override
                public String permission() {
                    return plugin.namespace() + ".recipe.browse";
                }
            });
        });
    }

    static boolean execute(KaleidoscopeGrillingPlugin plugin, CommandSender sender, String label, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("grill")) {
            return executeGrill(plugin, sender, label, args);
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("hud")) {
            return executeHud(plugin, sender, label, args);
        }
        return false;
    }

    private static boolean executeGrill(KaleidoscopeGrillingPlugin plugin, CommandSender sender, String label, String[] args) {
        if (args.length != 2 || (!args[1].equalsIgnoreCase("unlock") && !args[1].equalsIgnoreCase("unlockall"))) {
            sender.sendMessage("/" + label + " grill unlock|unlockall");
            return true;
        }
        if (args[1].equalsIgnoreCase("unlockall")) {
            if (!sender.hasPermission("kaleidoscope_grilling.admin")) {
                sender.sendMessage("你没有执行此命令的权限");
                return true;
            }
            GrillAutomationApi.forceUnlockAll().thenAccept(count -> {
                if (!plugin.isEnabled()) {
                    return;
                }
                Component message = Component.translatable("command.kaleidoscope_grilling.grill.unlock_all", Component.text(count));
                if (sender instanceof Player player) {
                    SafeScheduler.runEntity(plugin, player, () -> player.sendMessage(message));
                } else {
                    sender.sendMessage("已解除 " + count + " 个烧烤架的自动化占用");
                }
            });
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("该命令需要玩家执行");
            return true;
        }
        SafeScheduler.runEntity(plugin, player, () -> {
            RayTraceResult hit = player.rayTraceBlocks(6, FluidCollisionMode.NEVER);
            Block block = hit == null ? null : hit.getHitBlock();
            String key = "not_found";
            if (block != null) {
                Location at = block.getLocation();
                Location origin = player.getLocation();
                GrillController original = OilPressApi.controller(at, GrillController.class);
                GrillAutomationApi.Snapshot snapshot = GrillAutomationApi.snapshot(at);
                if (snapshot != null
                        && BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, at)
                        && Bukkit.isOwnedByCurrentRegion(player)
                        && player.isValid()
                        && origin.equals(player.getLocation())
                        && OilPressApi.controller(at, GrillController.class) == original) {
                    key = GrillAutomationApi.forceUnlock(at) ? "unlocked" : "not_locked";
                }
            }
            player.sendActionBar(Component.translatable("command.kaleidoscope_grilling.grill." + key));
        });
        return true;
    }

    private static boolean executeHud(KaleidoscopeGrillingPlugin plugin, CommandSender sender, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("该命令需要玩家执行");
            return true;
        }
        if (args.length != 2 || (!args[1].equalsIgnoreCase("on") && !args[1].equalsIgnoreCase("off"))) {
            sender.sendMessage("/" + label + " hud <on|off>");
            return true;
        }
        boolean enabled = args[1].equalsIgnoreCase("on");
        SafeScheduler.runEntity(plugin, player, () -> {
            MachineHud hud = plugin.machineHud();
            if (hud != null) {
                hud.enabled(player, enabled);
                player.sendMessage(Component.translatable("hud.kaleidoscope_grilling.ce." + (enabled ? "enabled" : "disabled")));
            }
        });
        return true;
    }

    static List<String> complete(List<String> baseCompletions, String[] args) {
        if (args.length == 1) {
            return Stream.concat(baseCompletions.stream(), Stream.of("hud", "grill"))
                    .filter(value -> value.startsWith(args[0]))
                    .distinct()
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("grill")) {
            return List.of("unlock", "unlockall").stream().filter(value -> value.startsWith(args[1])).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("hud")) {
            return List.of("on", "off").stream().filter(value -> value.startsWith(args[1])).toList();
        }
        return baseCompletions;
    }
}
