package ict.minesunshineone.grilling.recipe;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;

/** Stock-only upgrade, renderer bindings and byte-exact operator configuration preservation. */
public final class OilPressMigrationContracts {
    private static final String FILE = "configuration/appliance/oil_press.yml";
    private static final List<String> FACES = List.of("north", "east", "south", "west");

    private OilPressMigrationContracts() { }

    public static void run() throws Exception {
        String stock = Files.readString(Path.of("pack", FILE));
        String items = Files.readString(Path.of("pack/configuration/item/items.yml"));
        String old = previousStock();
        // Retain the legacy renderer IDs too: an operator's 100-state definition can still use them.
        for (int cake = 0; cake <= 4; cake++) {
            for (int stage = 0; stage <= 4; stage++) {
                String id = "show:kaleidoscope_grilling/oil_press/" + cake + "/" + stage;
                check(items.contains("  " + id + ":"), "missing renderer " + id);
                check(stock.contains("item: " + id) == (stage == 0 || cake == 4), "reachable binding " + id);
            }
        }
        Path root = Files.createTempDirectory("grilling-press-");
        try {
            Path file = root.resolve(FILE);
            Files.createDirectories(file.getParent());
            String customized = old.replace("hardness: 2.5", "hardness: 3.5");
            Files.writeString(file, customized);
            check(ApplianceMigration.stockPressCarrier(root, stock) == 0 && Files.readString(file).equals(customized),
                    "preserve customized dual fields");
            Files.writeString(file, old);
            for (String bad : List.of(old, stock.replace("default: empty", "default: cake_4"),
                    stock.replace("/oil_press/4/3", "/oil_press/3/3"), stock.replace("yaw: 90", "yaw: 0"),
                    stock.replace("appearance: facing=west,phase=press_4", "appearance: facing=east,phase=press_4"))) {
                try {
                    ApplianceMigration.stockPressCarrier(root, bad);
                    throw new AssertionError("Invalid press template accepted");
                } catch (IOException expected) {
                    check(Files.readString(file).equals(old), "invalid template changed original");
                }
            }
            for (String original : List.of(old, old.replace("\n", "\r\n"))) {
                Files.writeString(file, original);
                check(ApplianceMigration.stockPressCarrier(root, stock) == 1, "upgrade previous stock");
                check(Files.readString(file).equals(stock), "installed phase configuration");
                Path backup = file.resolveSibling(file.getFileName() + ".pre-native-appliances-"
                        + hash(original).substring(0, 16) + ".bak");
                check(Files.readString(backup).equals(original), "byte-exact backup");
                Properties managed = new Properties();
                try (var input = Files.newInputStream(root.resolve(".kaleidoscope-managed.properties"))) {
                    managed.load(input);
                }
                check(hash(stock).equals(managed.getProperty(FILE)), "updated managed fingerprint");
                check(ApplianceMigration.stockPressCarrier(root, stock) == 0, "idempotent upgrade");
            }
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static String hash(String text) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    // Reconstruct the shipped 26.12.9/10 bytes without storing 100 duplicate YAML entries.
    private static String previousStock() {
        StringBuilder body = new StringBuilder("""
                # CE maps vanilla unwaxed grates to waxed ones. This transparent visual keeps adjacent faces visible.
                blocks:
                  kaleidoscope_grilling:oil_press:
                    settings:
                      hardness: 2.5
                      resistance: 2.5
                      push_reaction: immoveable
                      item: kaleidoscope_grilling:oil_press
                      is_suffocating: false
                      is_view_blocking: false
                      can_occlude: false
                      light_block: 0
                      sounds:
                        break: minecraft:block.wood.break
                        step: minecraft:block.wood.step
                        place: minecraft:block.wood.place
                        hit: minecraft:block.wood.hit
                        fall: minecraft:block.wood.fall
                      tags:
                        - minecraft:mineable/axe
                    behavior:
                      type: kaleidoscope_grilling:oil_appliance
                      station: oil_press
                    loot:
                      pools:
                        - rolls: 1
                          entries:
                            - type: item
                              item: kaleidoscope_grilling:oil_press
                    states:
                      properties:
                        facing:
                          type: 4-direction
                          default: north
                        cake_count:
                          type: int
                          min: 0
                          max: 4
                          default: 0
                        press_stage:
                          type: int
                          min: 0
                          max: 4
                          default: 0
                      appearances:
                """);
        StringBuilder variants = new StringBuilder("      variants:\n");
        for (int cake = 0; cake <= 4; cake++) {
            for (int stage = 0; stage <= 4; stage++) {
                for (int face = 0; face < FACES.size(); face++) {
                    String key = "facing=" + FACES.get(face) + ",cake_count=" + cake + ",press_stage=" + stage;
                    body.append("        ").append(key).append(":\n")
                            .append("          state: minecraft:exposed_copper_grate[waterlogged=false]\n")
                            .append("          model: kaleidoscope_grilling:block/oil_press_mining_carrier\n")
                            .append("          transparent: true\n          entity_renderer:\n")
                            .append("            item: show:kaleidoscope_grilling/oil_press/").append(cake).append('/').append(stage)
                            .append("\n            yaw: ").append(face * 90).append('\n');
                    variants.append("        ").append(key).append(":\n          appearance: ").append(key).append('\n');
                }
            }
        }
        return body.append(variants).toString();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("Oil press migration: " + message);
    }
}
