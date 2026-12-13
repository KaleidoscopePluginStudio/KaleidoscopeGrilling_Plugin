package ict.minesunshineone.grilling;

import ict.minesunshineone.grilling.block.entity.GrillProcess;
import ict.minesunshineone.grilling.block.entity.OilPressContracts;
import ict.minesunshineone.grilling.recipe.CookerySeasoningState;
import ict.minesunshineone.grilling.recipe.GrillMatchingContracts;
import ict.minesunshineone.grilling.recipe.OilPotState;
import ict.minesunshineone.grilling.recipe.OilPressMigrationContracts;
import ict.minesunshineone.grilling.recipe.SeasoningRules;
import ict.minesunshineone.grilling.recipe.SkewerNutrition;
import ict.minesunshineone.grilling.recipe.SkewerPalette;
import ict.minesunshineone.grilling.recipe.SkewerVisualRules;
import ict.minesunshineone.grilling.recipe.VatTank;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure-JVM unit and pack-integrity contracts for KaleidoscopeGrilling. */
public final class GrillingContracts {
    private GrillingContracts() { }

    public static void main(String[] args) throws Exception {
        ict.minesunshineone.grilling.block.behavior.PepperLeafContracts.main(args);
        testGrillProcess();
        GrillMatchingContracts.run();
        testSeasoningRules();
        testOilPotState();
        OilPressContracts.run();
        OilPressMigrationContracts.run();
        testVatTank();
        testSkewerNutrition();
        testSkewerVisualRules();
        testSkewerPalette();
        testHeatBucketing();
        testGrillingKeys();
        testPackIntegrity();
        System.out.println("GrillingContracts: ALL PASSED");
    }

    private static void testGrillProcess() {
        GrillProcess process = new GrillProcess();
        check(process.phase == 0 && process.flips == 0, "initial grill state");
        check(!process.flip(), "cannot flip before oil");
        check(process.oil(), "oil transitions to phase 1");
        check(!process.oil(), "cannot oil twice");
        check(process.phase == 1, "phase 1 after oil");

        for (int flip = 1; flip <= 4; flip++) {
            check(process.flip(), "flip " + flip + " succeeds");
            check(process.flips == flip, "flip count matches " + flip);
            if (flip < 4) {
                check(!process.flip(), "cooldown blocks immediate re-flip");
                for (int t = 0; t < 20; t++) {
                    process.tick(true);
                }
            }
        }
        check(process.phase == 2, "4 flips reach cooked phase 2");
        for (int t = 0; t < 800; t++) {
            process.tick(true);
        }
        check(process.phase == 3, "800 ticks without removal burns to phase 3");
        check(!process.ashes(), "not ashes immediately at burn");
        for (int t = 0; t < 400; t++) {
            process.tick(true);
        }
        check(process.ashes(), "400 ticks in phase 3 turns to ashes");
        process.reset();
        check(process.phase == 0 && process.flips == 0 && process.age == 0 && process.cooldown == 0, "reset zeroes all fields");
    }

    private static void testSeasoningRules() {
        Set<String> required = Set.of("a", "b", "c");
        check(!SeasoningRules.hasBase(List.of("a", "b"), required), "missing base rejected");
        check(SeasoningRules.hasBase(List.of("a", "b", "c", "d"), required), "complete base accepted");
        check(!SeasoningRules.hasBase(List.of("a"), Set.of()), "empty required set never matches");

        check(SeasoningRules.remainingLayers(0) == 8, "0 uses -> 8 layers");
        check(SeasoningRules.remainingLayers(1) == 8, "1 use -> 8 layers");
        check(SeasoningRules.remainingLayers(2) == 7, "2 uses -> 7 layers");
        check(SeasoningRules.remainingLayers(16) == 0, "16 uses -> 0 layers");

        check(SeasoningRules.multiplier(0) == 1, "0 duration spices -> 1x");
        check(SeasoningRules.multiplier(1) == 2, "1 duration spice -> 2x");
        check(SeasoningRules.multiplier(3) == 2, "3 duration spices -> 2x");
        check(SeasoningRules.multiplier(4) == 4, "4 duration spices -> 4x");

        check(SeasoningRules.amplifier(3) == 0, "3 spices -> amp 0");
        check(SeasoningRules.amplifier(4) == 1, "4 spices -> amp 1");

        check(SeasoningRules.usedAfter(10, 6) == 16, "exact remaining usage accepted");
        expectThrows(() -> SeasoningRules.usedAfter(14, 3), IllegalArgumentException.class, "over-use rejected");
    }

    private static void testOilPotState() {
        OilPotState pot = new OilPotState(OilPotState.Type.FAT, 0);
        check(pot.visual() == 0, "empty pot visual is 0");
        check(pot.fill(OilPotState.Type.CANOLA, 16), "fill canola");
        check(pot.type() == OilPotState.Type.CANOLA && pot.points() == 16, "canola type and points");
        check(!pot.fill(OilPotState.Type.SECRET_CHILI, 8), "cannot mix different oil types");
        check(pot.fill(OilPotState.Type.CANOLA, 48), "can fill to 64");
        check(!pot.fill(OilPotState.Type.CANOLA, 1), "cannot exceed 64 capacity");
        check(pot.consume(64), "consume all 64 points");
        check(pot.points() == 0 && pot.type() == OilPotState.Type.FAT && pot.visual() == 0, "emptied resets to FAT");

        check(pot.addFat(300) == 256, "fat capped at 256");
        check(pot.takeFat(100) == 100 && pot.points() == 156, "take fat decrements");
    }

    private static void testVatTank() {
        VatTank tank = new VatTank();
        check(tank.amount() == 0 && tank.level() == 0, "empty vat");
        check(tank.fill("kaleidoscope_grilling:canola_oil", 3000, true) == 3000, "simulate fill");
        check(tank.amount() == 0, "simulate does not mutate");
        check(tank.fill("kaleidoscope_grilling:canola_oil", 5000, false) == 5000, "actual fill");
        check(tank.fill("kaleidoscope_grilling:secret_chili_oil", 1000, false) == 0, "reject foreign fluid");
        check(tank.fill("kaleidoscope_grilling:canola_oil", 5000, false) == 3000, "capped at 8000");
        check(tank.level() == 4, "full level is 4");
        check(VatTank.oilPotBuckets(5000, 16) == 5, "oil pot bucket calculation");
        check(VatTank.oilPotBuckets(8000, 56) == 1, "oil pot remaining capacity limits buckets");
        check(tank.drain("kaleidoscope_grilling:canola_oil", 8000, false) == 8000, "full drain");
        check(tank.amount() == 0 && tank.fluid().isEmpty(), "empty vat clears fluid");
        expectThrows(() -> VatTank.validate("INVALID!"), IllegalArgumentException.class, "invalid fluid id rejected");
    }

    private static void testSkewerNutrition() {
        List<SkewerNutrition> items = List.of(
                new SkewerNutrition(8, 12.8),
                new SkewerNutrition(6, 7.2),
                new SkewerNutrition(4, 4.8)
        );
        SkewerNutrition cookedUnique = SkewerNutrition.combine(items, false, true);
        SkewerNutrition cookedDup = SkewerNutrition.combine(items, true, true);
        SkewerNutrition rawUnique = SkewerNutrition.combine(items, false, false);
        check(cookedUnique.nutrition() == 10, "cooked unique nutrition = floor(18*0.6) = 10");
        check(cookedDup.nutrition() == 8, "cooked duplicate penalty = floor(18*0.48) = 8");
        check(rawUnique.nutrition() == 5, "raw halves cooked nutrition");
        check(cookedUnique.saturation() > rawUnique.saturation(), "cooked saturation > raw saturation");
        SkewerNutrition zero = SkewerNutrition.combine(List.of(new SkewerNutrition(0, 0)), false, true);
        check(zero.nutrition() == 1 && zero.saturation() == 0.0, "zero total floors at 1 nutrition");
    }

    private static void testSkewerVisualRules() {
        check(SkewerVisualRules.stage(0, 0) == 0, "phase 0 -> stage 0");
        check(SkewerVisualRules.stage(1, 0) == 1, "phase 1 flip 0 -> stage 1");
        check(SkewerVisualRules.stage(1, 3) == 4, "phase 1 flip 3 -> stage 4");
        check(SkewerVisualRules.stage(2, 4) == 4, "phase 2 -> stage 4");
        check(SkewerVisualRules.stage(3, 4) == 5, "phase 3 -> stage 5");
        check(SkewerVisualRules.variant(1) == 1 && SkewerVisualRules.variant(4) == 1 && SkewerVisualRules.variant(6) == 3, "variant mapping");
        int rawState = SkewerVisualRules.state(GrillingKeys.RAW_SECRET_SKEWER, 3, new int[0]);
        int cookedState = SkewerVisualRules.state(GrillingKeys.SECRET_SKEWER, 3, new int[0]);
        check(rawState == cookedState && rawState > 0, "raw and cooked secret skewer share deterministic visual state");
        List<Integer> merged = SkewerVisualRules.prefix(List.of(10, 20, 30, 40), List.of(1, 2));
        check(merged.equals(List.of(1, 2, 30, 40)), "prefix preserves trailing elements");
    }

    private static void testSkewerPalette() {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                image.setRGB(x, y, (0xFF << 24) | 0xC05030);
            }
        }
        int[] sampled = SkewerPalette.sample(image, 16, 16, -1);
        check(sampled.length == 16, "sampled palette has 16 cells");
        for (int color : sampled) {
            check(color >= 0 && color <= 0xFFFFFF, "palette color in 24-bit RGB range");
        }
        List<Integer> colors = SkewerPalette.colors(List.of(sampled, sampled, sampled), 4, false);
        check(colors.size() == 352, "colors output has 352 entries");
        expectThrows(() -> SkewerPalette.colors(List.of(new int[15]), 0, false), IllegalArgumentException.class, "reject non-16 palette");
        expectThrows(() -> SkewerPalette.colors(List.of(sampled), 6, false), IllegalArgumentException.class, "reject stage > 5");
    }

    private static void testHeatBucketing() {
        check(CookerySeasoningState.bucketHeat(100) == 100, "exact bucket boundary unchanged");
        check(CookerySeasoningState.bucketHeat(159) == 100, "floors down to 100-tick bucket");
        check(CookerySeasoningState.bucketHeat(200) == 200, "next bucket boundary");
        CookerySeasoningState state = new CookerySeasoningState();
        state.oil("canola");
        state.seasoning(List.of("kaleidoscope_grilling:salt"));
        check("canola".equals(state.oil()) && state.seasoning().size() == 1, "cookery seasoning state stores oil and seasoning");
        state.resetPot();
        check(state.oil().isEmpty() && state.seasoning().isEmpty(), "resetPot clears oil and seasoning");
    }

    private static void testGrillingKeys() {
        check(GrillingKeys.SPECIAL_SEASONING.equals("kaleidoscope_grilling:special_seasoning"), "special seasoning key");
        check(GrillingKeys.EMPTY_SEASONING_BOTTLE.equals("kaleidoscope_grilling:empty_seasoning_bottle"), "empty bottle key");
        check(GrillingKeys.PENDING_SEASONING.equals("kaleidoscope_grilling:pending_seasoning"), "pending seasoning key");
    }

    private static void testPackIntegrity() throws IOException {
        Path packRoot = Path.of("pack");
        if (!Files.isDirectory(packRoot)) {
            return;
        }
        // Verify CP-P3-2: both minecraft:chain and minecraft:iron_chain exist in grill_contents.yml and recipe_tooltips.yml
        String grillContents = Files.readString(packRoot.resolve("configuration/item/grill_contents.yml"), StandardCharsets.UTF_8);
        check(grillContents.contains("minecraft:chain:") && grillContents.contains("minecraft:iron_chain:"),
                "grill_contents.yml must map both minecraft:chain and minecraft:iron_chain");
        String recipeTooltips = Files.readString(packRoot.resolve("configuration/font/recipe_tooltips.yml"), StandardCharsets.UTF_8);
        check(recipeTooltips.contains("minecraft:chain:") && recipeTooltips.contains("minecraft:iron_chain:"),
                "recipe_tooltips.yml must map both minecraft:chain and minecraft:iron_chain");

        // Verify BS-P2-5: GUI PNGs keep exact pixel dimensions after lossless recompression
        checkPngDimensions(packRoot.resolve("resourcepack/assets/kaleidoscope_grilling/textures/gui/recipe_tooltip_items.png"), 512, 640);
        checkPngDimensions(packRoot.resolve("resourcepack/assets/kaleidoscope_grilling/textures/gui/skewer_eating_bars.png"), 816, 512);

        // Verify BS-P2-5: every model path referenced in items.yml / world_oil_helpers.yml / model parents exists on disk
        Path modelsRoot = packRoot.resolve("resourcepack/assets/kaleidoscope_grilling/models");
        Pattern modelRef = Pattern.compile("(?:model|parent)\"?\\s*:\\s*\"?kaleidoscope_grilling:([a-zA-Z0-9_/\\-]+)\"?");
        for (Path configFile : List.of(
                packRoot.resolve("configuration/item/items.yml"),
                packRoot.resolve("configuration/item/world_oil_helpers.yml"))) {
            String text = Files.readString(configFile, StandardCharsets.UTF_8);
            Matcher matcher = modelRef.matcher(text);
            while (matcher.find()) {
                String rel = matcher.group(1);
                if (rel.startsWith("item/") || rel.startsWith("block/")) {
                    Path target = modelsRoot.resolve(rel + ".json");
                    check(Files.isRegularFile(target), "Missing referenced model " + target + " from " + configFile);
                }
            }
        }

        // Verify blockstate & visual pool optimizations stay intact
        String crops = Files.readString(packRoot.resolve("configuration/crop/crops.yml"), StandardCharsets.UTF_8);
        check(!crops.contains("canola_crop_stage4") && !crops.contains("canola_crop_stage6"),
                "canola_crop should deduplicate identical stage3/4 and stage5/6 appearances");
        check(!crops.contains("sweet_potato_crop_stage2") && !crops.contains("sweet_potato_crop_stage4") && !crops.contains("sweet_potato_crop_stage6"),
                "sweet_potato_crop should deduplicate identical stage1/2, stage3/4, stage5/6 appearances");
        check(!crops.contains("red_variant") && crops.contains("'7_red'") && crops.contains("type: any_of"),
                "houttuynia_crop should use folded 11-state stage property with any_of mature loot condition");
        String seasoning = Files.readString(packRoot.resolve("configuration/appliance/seasoning.yml"), StandardCharsets.UTF_8);
        check(!seasoning.contains("properties:") && seasoning.contains("state: minecraft:barrier"),
                "seasoning_bottle should use single-state barrier carrier");
        String renderHelpers = Files.readString(packRoot.resolve("configuration/effect/render_helpers.yml"), StandardCharsets.UTF_8);
        check(renderHelpers.contains("id: kaleidoscope/powder_snow_surface"),
                "powder_snow_surface should share public kaleidoscope/powder_snow_surface auto_state id");
    }

    private static void checkPngDimensions(Path png, int expectedWidth, int expectedHeight) throws IOException {
        byte[] bytes = Files.readAllBytes(png);
        check(bytes.length >= 24 && bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G',
                "valid PNG header for " + png.getFileName());
        int width = ByteBuffer.wrap(bytes, 16, 4).getInt();
        int height = ByteBuffer.wrap(bytes, 20, 4).getInt();
        check(width == expectedWidth && height == expectedHeight,
                png.getFileName() + " dimensions expected " + expectedWidth + "x" + expectedHeight + " but got " + width + "x" + height);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Contract failed: " + message);
        }
    }

    private static void expectThrows(Runnable action, Class<? extends Throwable> type, String message) {
        try {
            action.run();
        } catch (Throwable thrown) {
            if (type.isInstance(thrown)) {
                return;
            }
            throw new AssertionError("Wrong exception for " + message + ": " + thrown, thrown);
        }
        throw new AssertionError("Expected " + type.getSimpleName() + " for: " + message);
    }
}
