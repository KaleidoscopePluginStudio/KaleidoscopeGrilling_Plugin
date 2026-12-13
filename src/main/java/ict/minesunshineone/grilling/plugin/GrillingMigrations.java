package ict.minesunshineone.grilling.plugin;

import ict.minesunshineone.grilling.recipe.AdvancedRackMigration;
import ict.minesunshineone.grilling.recipe.ApplianceMigration;
import ict.minesunshineone.grilling.recipe.BowlFoodMigration;
import ict.minesunshineone.grilling.recipe.ClearSeasoningMigration;
import ict.minesunshineone.grilling.recipe.OilPressToolMigration;
import ict.minesunshineone.grilling.recipe.SkewerVisualMigration;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import net.kaleidoscope.lib.consumption.ConsumptionGuards;
import net.kaleidoscope.lib.util.AtomicFiles;

/** Runs startup configuration and CraftEngine pack migrations for KaleidoscopeGrilling. */
final class GrillingMigrations {
    private static final List<String> EXTRA_KITCHEN_FILES = List.of("grilling_bowls.yml", "source_cooking.yml");

    private GrillingMigrations() { }

    static void runOnLoad(KaleidoscopeGrillingPlugin plugin) {
        Path packRoot = plugin.getDataFolder().toPath().getParent().resolve("CraftEngine/resources/" + plugin.namespace());
        try {
            boolean hasKitchen = plugin.getServer().getPluginManager().getPlugin("KaleidoscopeCookeryPlugin") != null;
            syncExtraKitchenCompat(packRoot, hasKitchen);
            if (OilPressToolMigration.apply(plugin.getDataFolder().toPath().resolve("config.yml"))) {
                plugin.reloadConfig();
                plugin.getLogger().info("Updated default press tools to source item tag; original configuration bytes backed up.");
            }
            int clearRecipes = ClearSeasoningMigration.apply(packRoot, plugin.getResource("pack.zip"));
            if (clearRecipes > 0) {
                plugin.getLogger().info("Updated " + clearRecipes + " canonical legacy recipes; original bytes backed up.");
            }
            int cold = ApplianceMigration.restoreSourceColdHouttuynia(packRoot, plugin.getResource("pack.zip"));
            if (cold > 0) {
                plugin.getLogger().info("Restored four-slot cold houttuynia without a bowl remainder: " + cold + " stock files updated.");
            }
            int migrated = BowlFoodMigration.apply(packRoot);
            if (migrated > 0) {
                plugin.getLogger().info("Updated bowl rules in " + migrated + " CE files; original bytes preserved in .pre-bowl-fix backups.");
            }
            int racks = AdvancedRackMigration.apply(packRoot);
            if (racks > 0) {
                plugin.getLogger().info("Updated advanced rack placement; old GUI furniture and byte-exact backup retained.");
            }
            int threading = ApplianceMigration.threading(packRoot, plugin.getResource("migrations/threading_legacy.yml"));
            if (threading > 0) {
                plugin.getLogger().info("Removed " + threading + " canonical prototype workbench skewers; offhand/recipe-book production and original configuration backups retained.");
            }
            int cooking = ApplianceMigration.cooking(packRoot, plugin.getResource("migrations/cooking_legacy.yml"));
            if (cooking > 0) {
                plugin.getLogger().info("Removed " + cooking + " canonical prototype cooking definitions; source exact/fuzzy recipes installed and original bytes backed up.");
            }
            int stockpotBuckets = ApplianceMigration.sourceStockpotBuckets(packRoot, plugin.getResource("pack.zip"));
            if (stockpotBuckets > 0) {
                plugin.getLogger().info("Updated " + stockpotBuckets + " default source stockpot configurations to bucket IDs; original bytes backed up.");
            }
            int appliances = ApplianceMigration.apply(packRoot, plugin.getResource("pack.zip"));
            int models = SkewerVisualMigration.apply(packRoot, plugin.getResource("pack.zip"));
            if (models > 0) {
                plugin.getLogger().info("Upgraded " + models + " source skewer model nodes; preserved pre-skewer-models backups.");
            }
            if (appliances > 0) {
                plugin.getLogger().info("Updated legacy grill/native appliance definitions; original configuration backup retained.");
            }
            int guards = ConsumptionGuards.apply(packRoot, Set.of(plugin.namespace()), plugin.namespace());
            if (guards > 0) {
                plugin.getLogger().info("Protected " + guards + " Java-backed consumables with CE provider guards; original files backed up.");
            }
        } catch (IOException error) {
            throw new IllegalStateException("Cannot migrate Grilling configuration; original files or backups preserved", error);
        }
    }

    private static void syncExtraKitchenCompat(Path packRoot, boolean hasKitchen) throws IOException {
        Path normalizedRoot = packRoot.toAbsolutePath().normalize();
        Path index = normalizedRoot.resolve(".kaleidoscope-extra-compat.properties");
        Properties previous = new Properties();
        Properties current = new Properties();
        if (Files.exists(index)) {
            try (InputStream stream = Files.newInputStream(index)) {
                previous.load(stream);
            }
        }
        if (!hasKitchen) {
            for (String fileName : EXTRA_KITCHEN_FILES) {
                String rel = "configuration/compat/" + fileName;
                if (!previous.containsKey(rel)) {
                    continue;
                }
                Path target = normalizedRoot.resolve(rel);
                if (Files.exists(target)) {
                    Path backupDir = normalizedRoot.resolve("compat");
                    Files.createDirectories(backupDir);
                    Path saved = Files.createTempFile(backupDir, fileName.replace(".yml", "-disabled-"), ".yml");
                    Files.copy(target, saved, StandardCopyOption.REPLACE_EXISTING);
                    Files.delete(target);
                }
                previous.remove(rel);
            }
        } else {
            for (String fileName : EXTRA_KITCHEN_FILES) {
                Path source = normalizedRoot.resolve("compat").resolve(fileName);
                if (!Files.isRegularFile(source)) {
                    continue;
                }
                String rel = "configuration/compat/" + fileName;
                Path target = normalizedRoot.resolve(rel);
                byte[] bytes = Files.readAllBytes(source);
                String nextHash = sha256(bytes);
                String oldHash = previous.getProperty(rel);
                if (!Files.exists(target)) {
                    AtomicFiles.writeAtomic(target, bytes);
                    current.setProperty(rel, nextHash);
                    continue;
                }
                String diskHash = sha256(Files.readAllBytes(target));
                if (diskHash.equals(nextHash)) {
                    current.setProperty(rel, nextHash);
                    continue;
                }
                if (oldHash != null && diskHash.equals(oldHash)) {
                    AtomicFiles.writeAtomic(target, bytes);
                    current.setProperty(rel, nextHash);
                    continue;
                }
                if (oldHash != null) {
                    current.setProperty(rel, oldHash);
                    if (oldHash.equals(nextHash)) {
                        continue;
                    }
                }
                Path candidate = target.resolveSibling(target.getFileName() + ".new");
                if (!Files.exists(candidate) || !sha256(Files.readAllBytes(candidate)).equals(nextHash)) {
                    AtomicFiles.writeAtomic(candidate, bytes);
                }
            }
        }
        previous.forEach(current::putIfAbsent);
        if (!current.isEmpty() && (!Files.exists(index) || !current.equals(previous))) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            current.store(output, "Managed extra kitchen compatibility defaults; user changes are retained");
            AtomicFiles.writeAtomic(index, output.toByteArray());
        } else if (current.isEmpty() && Files.exists(index)) {
            Files.delete(index);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
