package ict.minesunshineone.grilling.plugin;

import java.util.List;
import java.util.logging.Logger;
import net.kaleidoscope.lib.plugin.ConfigValues;
import org.bukkit.configuration.ConfigurationSection;

/** Immutable, per-plugin gameplay values. Missing keys reset; invalid overrides keep the last good value. */
public record GrillingParameters(
        double ordinaryDamage,
        double blockChance,
        int goldenSparks,
        int effectTicks,
        int numbTicks,
        int numbThreshold,
        double dragonHealth,
        double strongDragonHealth,
        double reviveHealth,
        int poisoningTicks,
        boolean extendInvincibility,
        boolean protectReviveCooldown,
        boolean eatingAnimations,
        boolean allowFullHunger,
        boolean cookeryIntegration,
        boolean interceptKitchenTable,
        List<String> pressStones) {
    public static final GrillingParameters DEFAULTS = new GrillingParameters(
            Float.MAX_VALUE, .5, 18, 3600, 900, 4, 6, 10, 1, 12000,
            true, true, true, true, true, true, List.of("#kaleidoscope_grilling:press_stones"));

    GrillingParameters reload(ConfigurationSection config, Logger log) {
        List<String> stones = List.copyOf(config.getStringList("press-stones"));
        return new GrillingParameters(
                ConfigValues.number(config, log, "skewers.ordinary.damage", DEFAULTS.ordinaryDamage, ordinaryDamage, 0, Float.MAX_VALUE),
                ConfigValues.number(config, log, "skewers.ordinary.invincible-block-chance", DEFAULTS.blockChance, blockChance, 0, 1),
                ConfigValues.integer(config, log, "skewers.golden.spark-count", DEFAULTS.goldenSparks, goldenSparks, 0, 256),
                ConfigValues.integer(config, log, "seasoning.effect-ticks", DEFAULTS.effectTicks, effectTicks, 1, 1000000),
                ConfigValues.integer(config, log, "seasoning.numb-ticks", DEFAULTS.numbTicks, numbTicks, 1, 1000000),
                ConfigValues.integer(config, log, "seasoning.numb-threshold", DEFAULTS.numbThreshold, numbThreshold, 1, 8),
                ConfigValues.number(config, log, "passives.dragon-health", DEFAULTS.dragonHealth, dragonHealth, 0, 1024),
                ConfigValues.number(config, log, "passives.dragon-health-strong", DEFAULTS.strongDragonHealth, strongDragonHealth, 0, 1024),
                ConfigValues.number(config, log, "passives.revive-health", DEFAULTS.reviveHealth, reviveHealth, 0.01, 1024),
                ConfigValues.integer(config, log, "passives.poisoning-ticks", DEFAULTS.poisoningTicks, poisoningTicks, 1, 4000000),
                ConfigValues.flag(config, log, "hot-food.extend-invincibility", DEFAULTS.extendInvincibility, extendInvincibility),
                ConfigValues.flag(config, log, "passives.protect-revive-cooldown", DEFAULTS.protectReviveCooldown, protectReviveCooldown),
                ConfigValues.flag(config, log, "skewers.eating-animations", DEFAULTS.eatingAnimations, eatingAnimations),
                ConfigValues.flag(config, log, "skewers.allow-full-hunger", DEFAULTS.allowFullHunger, allowFullHunger),
                ConfigValues.flag(config, log, "hot-food.cookery-integration", DEFAULTS.cookeryIntegration, cookeryIntegration),
                ConfigValues.flag(config, log, "skewers.intercept-kitchen-table", DEFAULTS.interceptKitchenTable, interceptKitchenTable),
                stones);
    }
}
