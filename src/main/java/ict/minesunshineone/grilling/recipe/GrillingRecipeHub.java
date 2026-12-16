package ict.minesunshineone.grilling.recipe;

import net.kaleidoscope.lib.recipe.IngredientSelectors;
import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.item.OilPotData;
import ict.minesunshineone.grilling.item.WeddingCandy;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.kaleidoscope.lib.recipe.RecipeBook;
import net.kaleidoscope.lib.recipe.CraftingPolicy;
import net.kaleidoscope.lib.recipe.RecipeEntry;
import net.kaleidoscope.lib.recipe.RecipeHub;
import net.kaleidoscope.lib.recipe.StationRecipe;
import net.momirealms.craftengine.core.util.Key;

/**
 * Live RecipeHub station definitions for Kaleidoscope Grilling.
 * Reads directly from live registries on every open so /ce reload updates immediately.
 * Excludes kitchen compat recipes (pot/stockpot/chopping/millstone) already listed in /kcrecipe.
 */
public final class GrillingRecipeHub {
    private static final List<String> FILLED_POTS = List.of(OilPotData.FILLED, OilPotData.FALLBACK);

    private GrillingRecipeHub() { }

    public static List<RecipeHub.Station> stations(KaleidoscopeGrillingPlugin plugin) {
        return List.of(
                RecipeHub.Station.of(
                        "skewers",
                        "有序穿串",
                        "kaleidoscope_grilling:raw_beef_skewer",
                        List.of("副手持木棍，主手按 1→2→3 顺序穿制生串", "含全部有序串谱与自定义秘制串规则"),
                        RecipeHub.indexed(() -> plugin.skewers() == null ? null : plugin.skewers().recipes(),
                                () -> skewerRecipes(plugin))
                ),
                RecipeHub.Station.of(
                        "grill",
                        "烧烤架",
                        "kaleidoscope_grilling:grill",
                        List.of("生串烤制为熟串（800 tick / 40 秒）", "需点炭、刷油、间隔翻面 4 次并撒调料"),
                        RecipeHub.indexed(() -> plugin.recipes() == null ? null : plugin.recipes().forStation("grill"),
                                () -> grillRecipes(plugin))
                ),
                RecipeHub.Station.of(
                        "oil_press",
                        "榨油机",
                        "kaleidoscope_grilling:oil_press",
                        List.of("放入 4 块油饼，用压榨石或铁砧压榨出菜籽油", "菜籽油自动输出至附近大油缸，副产油渣"),
                        RecipeHub.indexed(() -> plugin.recipes() == null ? null : List.of(
                                plugin.recipes().forStation("oil_press"), plugin.getConfig().getStringList("press-stones")),
                                () -> oilPressRecipes(plugin))
                ),
                RecipeHub.Station.of(
                        "seasoning",
                        "调料瓶调配",
                        GrillingKeys.SPECIAL_SEASONING,
                        List.of("最多 8 味粉料（含 3 种必需基料），摇匀 4 秒", "点击各粉料查看属性与增益效果"),
                        RecipeHub.indexed(() -> plugin.seasonings() == null ? null : plugin.seasonings().revision(),
                                () -> seasoningRecipes(plugin))
                ),
                RecipeHub.Station.of(
                        "special",
                        "特殊手搓与大油缸",
                        "kaleidoscope_grilling:big_vat",
                        List.of("红薯粉皮手搓、凉拌折耳根、烤串书记录/清空", "大油缸流体存取与油壶热效换装"),
                        RecipeHub.indexed(() -> plugin.getServer().getPluginManager().isPluginEnabled("KaleidoscopeTavernPlugin"),
                                () -> specialAndVatRecipes(plugin))
                )
        );
    }

    private static List<RecipeEntry> skewerRecipes(KaleidoscopeGrillingPlugin plugin) {
        SkewerRecipes registry = plugin.skewers();
        if (registry == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        for (SkewerRecipe recipe : registry.recipes()) {
            if (!CraftingPolicy.allowed(recipe.raw(), recipe.result())) continue;
            RecipeEntry.Builder builder = RecipeEntry.builder("skewer/" + recipe.raw(), recipe.result(), 1)
                    .ordered(true)
                    .carrier("minecraft:stick")
                    .note("副手持木棍（或未完成烤串），主手按 1 → " + recipe.ingredients().size() + " 顺序右键穿入食材")
                    .note("潜行右键手持生串或未完成烤串可拆解返还食材与木棍")
                    .searchTerm("穿串")
                    .searchTerm("生串");
            for (Set<String> group : recipe.ingredients()) {
                List<String> sorted = group.stream().sorted().toList();
                if (!sorted.isEmpty()) {
                    builder.input(sorted, 1);
                }
            }
            if (!recipe.cooked().isEmpty()) {
                builder.note("在烧烤架烤熟后产出对应熟串")
                        .searchTerm(recipe.cooked());
            } else if ("kaleidoscope_grilling:ordinary_skewer".equals(recipe.raw())) {
                builder.note("特殊烤串，无需上烤架，食用将触发特殊诅咒效果");
            }
            entries.add(builder.build());
        }

        // Secret custom skewer guide entry
        RecipeEntry secret = RecipeEntry.builder("skewer/~secret_skewer", "kaleidoscope_grilling:raw_secret_skewer", 1)
                .resultName("秘制生串（自由组合规则）")
                .ordered(true)
                .input(List.of("minecraft:beef", "minecraft:porkchop", "minecraft:chicken", "minecraft:mutton"), 1)
                .input(List.of("minecraft:carrot", "minecraft:potato", "minecraft:brown_mushroom", "minecraft:beetroot"), 1)
                .input(List.of("minecraft:cod", "minecraft:salmon", "kaleidoscopecookery:red_chili", "kaleidoscope_grilling:houttuynia"), 1)
                .carrier("minecraft:stick")
                .note("任意 3 种可穿串食材按顺序穿在木棍上，若未命中固定串谱，将生成「秘制生串」")
                .note("秘制串会合并 3 种食材的饱食度、饱和度与食用效果（重复食材营养略降）")
                .note("可用空白食谱记录秘制串配方，并在墙挂烤串书上一键复刻")
                .searchTerm("秘制串")
                .searchTerm("自定义烤串")
                .searchTerm("穿串")
                .build();
        if (CraftingPolicy.allowedResult(GrillingKeys.RAW_SECRET_SKEWER)) entries.add(secret);
        return entries;
    }

    private static List<RecipeEntry> grillRecipes(KaleidoscopeGrillingPlugin plugin) {
        RecipeBook book = plugin.recipes();
        if (book == null) {
            return List.of();
        }
        List<RecipeEntry> entries = new ArrayList<>();
        for (StationRecipe recipe : book.forStation("grill")) {
            RecipeEntry.Builder builder = RecipeEntry.builder("grill/" + recipe.id(), recipe.result(), recipe.count())
                    .note("烤制时长：" + formatTicks(recipe.ticks()))
                    .note("步骤 1：使用煤炭/木炭点燃烧烤架，放上 1~3 串生串")
                    .note("步骤 2：用装油的油壶刷油（不同油品决定保温时长：60s / 600s / 1200s）")
                    .note("步骤 3：间隔 ≥1 秒翻面共 4 次，可撒上特制调料赋予增益")
                    .note("超时分支：烤熟后不及时取下会烤焦，继续灼烧 400 tick 将化为木炭")
                    .searchTerm("烧烤架")
                    .searchTerm("烤串");
            int limit = Math.min(recipe.ingredients().size(), RecipeEntry.MAX_INPUTS);
            for (int i = 0; i < limit; i++) {
                List<String> choices = recipe.ingredients().get(i).stream().sorted().toList();
                if (!choices.isEmpty()) {
                    builder.input(choices, 1);
                }
            }
            builder.tool(FILLED_POTS);
            entries.add(builder.build());
        }
        List<String> rawSkewers = expandTag("#kaleidoscope_grilling:raw_skewers", "kaleidoscope_grilling:raw_beef_skewer");
        entries.add(RecipeEntry.builder("grill/~mysterious_skewer", "kaleidoscope_grilling:mysterious_skewer", 1)
                .resultName("迷之烤串（烤制失败产物）")
                .input(new RecipeEntry.InputSlot(rawSkewers, 1, false, "任意生串 / 秘制生串",
                        List.of("烤制过程漏翻面、未刷油或未撒调料时产出")))
                .tool(FILLED_POTS)
                .note("触发条件：在烧烤架烤制失败、漏翻面（不足 4 次）、未刷油或未撒特制调料")
                .note("正确流程：点炭 → 放生串 → 用油壶刷油 → 间隔 ≥1 秒翻面 4 次 → 撒特制调料")
                .note("超时分支：烤熟后若继续留在火上超时 400 tick 将进一步烧焦")
                .searchTerm("迷之烤串")
                .searchTerm("烤制失败")
                .searchTerm("漏翻面")
                .searchTerm("未调味")
                .searchTerm("烧烤架")
                .searchTerm("烤串")
                .build());
        entries.add(RecipeEntry.builder("grill/~dark_grilling", "kaleidoscope_grilling:dark_grilling", 1)
                .resultName("黑暗烧烤（烤熟超时烧焦）")
                .input(new RecipeEntry.InputSlot(rawSkewers, 1, false, "任意生串 / 秘制生串",
                        List.of("烤熟后留在火上超时烧焦为黑暗烧烤")))
                .tool(FILLED_POTS)
                .note("触发条件：烤串在烧烤架上烤熟后超时未取下而烧焦（400 tick / 20 秒继续灼烧将彻底化为木炭）")
                .note("若烧焦后仍不取下，继续留在炭火上 400 tick 会化为 1~2 个木炭")
                .note("避免方法：烤熟并撒好特制调料后及时空手右键取下，切勿久留炭火上")
                .searchTerm("黑暗烧烤")
                .searchTerm("烧焦")
                .searchTerm("烤糊")
                .searchTerm("超时")
                .searchTerm("烧烤架")
                .searchTerm("烤串")
                .build());
        if (CraftingPolicy.restricted()) entries.removeIf(entry -> !CraftingPolicy.allowedResult(entry.result().itemId()));
        return entries;
    }

    private static List<RecipeEntry> oilPressRecipes(KaleidoscopeGrillingPlugin plugin) {
        RecipeBook book = plugin.recipes();
        if (book == null) {
            return List.of();
        }
        List<String> pressTools = resolvePressTools(plugin);
        List<RecipeEntry> entries = new ArrayList<>();
        for (StationRecipe recipe : book.forStation("oil_press")) {
            if (!recipe.remainder().isEmpty() && !CraftingPolicy.allowedResult(recipe.remainder())) continue;
            int cakeCount = Math.max(1, recipe.ingredients().size());
            String cakeId = recipe.ingredients().isEmpty()
                    ? "kaleidoscope_grilling:oil_cake"
                    : recipe.ingredients().get(0).stream().sorted().findFirst().orElse("kaleidoscope_grilling:oil_cake");
            RecipeEntry.Builder builder = RecipeEntry.builder("oil_press/" + recipe.id(), recipe.result(), recipe.count())
                    .input(cakeId, cakeCount)
                    .input(new RecipeEntry.InputSlot(
                            pressTools,
                            1,
                            true,
                            "压榨工具",
                            List.of("铁砧每次增加 4 点进度，配置中的压榨石每次增加 1 点")
                    ))
                    .liquid(recipe.result(), "菜籽油（自动注入 4 格内大油缸）", recipe.count() * 1000)
                    .carrier("kaleidoscope_grilling:big_vat")
                    .note("向榨油机放入 " + cakeCount + " 块油饼后，手持压榨工具右键压榨至 16/16 进度")
                    .note("出油前需在 4 格范围内放置空或装有菜籽油且有余量的大油缸")
                    .note("压榨完成后自动输出 " + (recipe.count() * 1000) + " mB 菜籽油至大油缸，并吐出 4 块油渣")
                    .searchTerm("榨油机")
                    .searchTerm("菜籽油")
                    .searchTerm("油饼")
                    .searchTerm("油渣");
            if (recipe.remainder() != null && !recipe.remainder().isBlank()) {
                builder.byproduct(recipe.remainder(), cakeCount, 1.0);
            }
            entries.add(builder.build());
        }
        return entries;
    }

    private static List<RecipeEntry> seasoningRecipes(KaleidoscopeGrillingPlugin plugin) {
        if (!ict.minesunshineone.grilling.item.SeasoningData.canMix()) return List.of();
        SeasoningIngredients registry = plugin.seasonings();
        if (registry == null) {
            return List.of();
        }
        Map<String, SeasoningIngredients.Ingredient> all = registry.all();
        Set<String> bases = registry.bases();
        List<RecipeEntry> entries = new ArrayList<>();

        // Overview mixing rule card
        RecipeEntry.Builder mixBuilder = RecipeEntry.builder("seasoning/00_mix_rule", GrillingKeys.SPECIAL_SEASONING, 1)
                .resultName("特制调料（调配与摇匀规则）")
                .carrier(GrillingKeys.EMPTY_SEASONING_BOTTLE)
                .note("1. 向空调料瓶装入全部 " + bases.size() + " 种必需基料（花椒、青椒粉、洋葱粉）")
                .note("2. 最多可装入 " + SeasoningRules.CAPACITY + " 味粉料，装瓶后变为「待摇晃的调料」")
                .note("3. 手持「待摇晃的调料」长按右键 4 秒摇匀，制成 16 次可用的特制调料")
                .note("4. 右键撒在烧烤架烤串、炒锅或汤锅上，为食物附加对应增益")
                .searchTerm("调料瓶")
                .searchTerm("特制调料")
                .searchTerm("摇匀");
        int baseAdded = 0;
        for (String baseId : bases) {
            if (baseAdded < RecipeEntry.MAX_INPUTS) {
                mixBuilder.input(new RecipeEntry.InputSlot(List.of(baseId), 1, false, null, List.of("必需基料")));
                baseAdded++;
            }
        }
        List<String> extras = new ArrayList<>();
        for (Map.Entry<String, SeasoningIngredients.Ingredient> entry : all.entrySet()) {
            if (!entry.getValue().base()) {
                extras.add(entry.getKey());
            }
        }
        if (!extras.isEmpty() && baseAdded < RecipeEntry.MAX_INPUTS) {
            mixBuilder.input(new RecipeEntry.InputSlot(extras, 1, false, "可选增益粉料（可装至多 8 味）",
                    List.of("重复加入可叠加对应增益等级/时长")));
        }
        entries.add(mixBuilder.build());

        // Per-ingredient effect entries
        int idx = 1;
        for (Map.Entry<String, SeasoningIngredients.Ingredient> entry : all.entrySet()) {
            String itemId = entry.getKey();
            SeasoningIngredients.Ingredient info = entry.getValue();
            String kindDesc = describeSeasoningKind(info.kind());
            RecipeEntry.Builder itemBuilder = RecipeEntry.builder(
                            String.format("seasoning/%02d_%s", idx++, stripNamespace(itemId)),
                            itemId,
                            1)
                    .input(itemId, 1)
                    .carrier(GrillingKeys.EMPTY_SEASONING_BOTTLE)
                    .note(info.base() ? "定位：必需基料（摇匀前必须至少加入 1 份）" : "定位：可选功能粉料（可多份叠加）")
                    .note("效果：" + kindDesc)
                    .note("最多 8 味装瓶后长按右键 4 秒摇匀制成 16 次可用特制调料")
                    .searchTerm("调料")
                    .searchTerm(info.kind())
                    .searchTerm(kindDesc);
            entries.add(itemBuilder.build());
        }
        return entries;
    }

    private static List<RecipeEntry> specialAndVatRecipes(KaleidoscopeGrillingPlugin plugin) {
        List<RecipeEntry> entries = new ArrayList<>();

        // 1. Hand-kneading sweet potato powder -> raw sweet potato sheet
        entries.add(RecipeEntry.builder("special/01_knead_sweet_potato_sheet", "kaleidoscope_grilling:raw_sweet_potato_sheet", 1)
                .input("kaleidoscope_grilling:sweet_potato_powder", 1)
                .note("手搓工艺：手持红薯粉长按右键 1.5 秒即可揉成红薯粉皮")
                .note("也支持在厨房砧板上切制")
                .searchTerm("红薯粉皮")
                .searchTerm("手搓")
                .build());

        // 2. Cold Houttuynia (consumes 2 points of premium chili oil from oil pot)
        List<String> houttuyniaChoices = expandTag("#kaleidoscope_grilling:ingredients/houttuynia", "kaleidoscope_grilling:houttuynia");
        entries.add(RecipeEntry.builder("special/02_cold_houttuynia", "kaleidoscope_grilling:cold_houttuynia", 1)
                .input(houttuyniaChoices, 3)
                .input(new RecipeEntry.InputSlot(
                        FILLED_POTS,
                        1,
                        true,
                        "装有秘制极品辣椒油的油壶",
                        List.of("消耗壶内 2 点秘制极品辣椒油，不消耗油壶本体")
                ))
                .note("工作台无序合成：3 份折耳根 + 装有秘制极品辣椒油（≥2 点）的油壶")
                .note("仅扣除油壶 2 点油量，油壶原样返还")
                .searchTerm("凉拌折耳根")
                .searchTerm("秘制极品辣椒油")
                .build());

        // 3. Record skewer recipe book
        List<String> rawSkewers = expandTag("#kaleidoscope_grilling:raw_skewers", "kaleidoscope_grilling:raw_beef_skewer");
        entries.add(RecipeEntry.builder("special/03_record_skewer_book", "kaleidoscope_grilling:skewer_recipe_book", 1)
                .input("kaleidoscopecookery:recipe_item_no_recipe", 1)
                .input(new RecipeEntry.InputSlot(rawSkewers, 1, true, "任意生串 / 秘制串",
                        List.of("作为合成返还物原样保留，不消耗烤串")))
                .note("工作台无序合成：空白食谱 + 任意生串/秘制串 → 已记录烤串书")
                .note("生串原样保留不消耗；右键墙面可挂起烤串书快速复刻穿串")
                .searchTerm("烤串书")
                .searchTerm("记录")
                .build());

        // 4. Clear skewer recipe book
        entries.add(RecipeEntry.builder("special/04_clear_skewer_book", "kaleidoscopecookery:recipe_item_no_recipe", 1)
                .input("kaleidoscope_grilling:skewer_recipe_book", 1)
                .note("工作台无序合成：放入已记录烤串书即可清空还原为空白食谱")
                .searchTerm("烤串书")
                .searchTerm("清空")
                .build());

        // 5. Clear seasoning bottle
        entries.add(RecipeEntry.builder("special/05_clear_seasoning_bottle", GrillingKeys.EMPTY_SEASONING_BOTTLE, 1)
                .input(List.of(
                        GrillingKeys.EMPTY_SEASONING_BOTTLE,
                        GrillingKeys.PENDING_SEASONING,
                        GrillingKeys.SPECIAL_SEASONING
                ), 1)
                .note("工作台无序合成：将装有粉料或已摇匀的调料瓶单独放入即可倒空还原")
                .searchTerm("调料瓶")
                .searchTerm("清空")
                .build());

        // 6. Big Vat & Oil Pot fluid conversions (live from VatFluids + OilProfiles)
        VatFluids vatFluids = plugin.vatFluids();
        OilProfiles oils = plugin.oils();
        int vatIdx = 6;
        if (vatFluids != null) {
            for (VatFluids.Container container : vatFluids.all()) {
                OilProfiles.Profile oilProfile = oils == null || container.oil() == OilPotState.Type.FAT
                        ? null
                        : oils.get(container.oil());
                RecipeEntry.Builder builder = RecipeEntry.builder(
                                String.format("special/%02d_vat_%s", vatIdx++, stripNamespace(container.filled())),
                                container.filled(),
                                1)
                        .input(container.empty(), 1)
                        .liquid(container.filled(), "大油缸流体存取（每桶 " + container.amount() + " mB）", container.amount())
                        .carrier("kaleidoscope_grilling:big_vat")
                        .note("大油缸最大容量 8000 mB（8 桶），手持液桶右键存入，空桶右键舀出")
                        .searchTerm("大油缸")
                        .searchTerm("换装");
                if (oilProfile != null) {
                    builder.input(new RecipeEntry.InputSlot(
                            List.of(OilPotData.EMPTY, OilPotData.FILLED, OilPotData.FALLBACK_EMPTY, OilPotData.FALLBACK),
                            1,
                            true,
                            "油壶（空壶或装有同种油的壶）",
                            List.of("持壶右键大油缸，或副手持壶、主手持油桶右键空气",
                                    "1 桶 = " + oilProfile.bucketPoints() + " 点油量，液态油壶上限 64 点")
                    ));
                    builder.note("油壶换装：1 桶可灌入 " + oilProfile.bucketPoints() + " 点，刷油/炒菜保温时长 "
                            + formatTicks(oilProfile.heatTicks()))
                            .searchTerm("油壶")
                            .searchTerm("热效");
                }
                entries.add(builder.build());
            }
        }
        // Pig fat oil pot entry (base FAT oil)
        entries.add(RecipeEntry.builder(String.format("special/%02d_oil_pot_fat", vatIdx++), OilPotData.FILLED, 1)
                .resultName("油壶 · 猪油（热效换装）")
                .input("kaleidoscopecookery:oil", 1)
                .carrier(OilPotData.EMPTY)
                .note("手持油脂右键已放置的空壶或猪油壶，逐份补油（上限 256 点）")
                .note("猪油刷油/炒菜保温时长：60 秒（1200 tick）")
                .note("菜籽油 60s（1200t）· 秘制辣椒油 600s（12000t）· 秘制极品辣椒油 1200s（24000t）")
                .searchTerm("油壶")
                .searchTerm("猪油")
                .searchTerm("保温")
                .build());

        // Seasonal Wedding Candy acquisition guide
        WeddingCandy weddingCandy = plugin.weddingCandy();
        String weddingWindow = weddingCandy == null ? "限时活动期间" : weddingCandy.windowSummary();
        entries.add(RecipeEntry.builder(String.format("special/%02d_wedding_candy", vatIdx++), "kaleidoscope_grilling:wedding_candy", 1)
                .resultName("喜糖（限时活动获取）")
                .note("获取方式：活动期间（" + weddingWindow + "）每日在线达到当日日期对应分钟数自动发放")
                .note("例：9 月 1 日在线满 1 分钟发放 1 颗，9 月 12 日在线满 12 分钟发放 12 颗（每日限领 1 次）")
                .note("无法通过工作台或厨具合成")
                .searchTerm("喜糖")
                .searchTerm("活动")
                .searchTerm("限时")
                .build());

        // Sour & Spicy Noodles fallback guide when Tavern addon is absent (otherwise covered by Kitchen FoodRecipeRegistry)
        if (!plugin.getServer().getPluginManager().isPluginEnabled("KaleidoscopeTavernPlugin")) {
            entries.add(RecipeEntry.builder(String.format("special/%02d_sour_spicy_noodles", vatIdx++), "kaleidoscope_grilling:sour_spicy_noodles", 1)
                    .resultName("酸辣粉（需安装酒馆附属）")
                    .input(new RecipeEntry.InputSlot(
                            List.of("kaleidoscope_grilling:vinegar_ingredient"),
                            1,
                            false,
                            "醋（需安装森罗物语：酒馆）",
                            List.of("安装 KaleidoscopeTavernPlugin 后自动解锁汤锅菜谱")
                    ))
                    .input("kaleidoscopecookery:red_chili", 2)
                    .input("kaleidoscope_grilling:raw_sweet_potato_sheet", 2)
                    .input("kaleidoscopecookery:lettuce", 1)
                    .liquid("minecraft:water_bucket", "清水", 1000)
                    .carrier("minecraft:bowl")
                    .note("汤锅菜谱：需要安装附属「森罗物语：酒馆（KaleidoscopeTavernPlugin）」后解锁")
                    .note("完整配方：醋 + 红辣椒 ×2 + 红薯粉皮 ×2 + 生菜，于汤锅加水煮制 15 秒（300 tick）并用碗盛出")
                    .searchTerm("酸辣粉")
                    .searchTerm("汤锅")
                    .searchTerm("酒馆")
                    .searchTerm("醋")
                    .build());
        }

        return entries;
    }

    private static List<String> resolvePressTools(KaleidoscopeGrillingPlugin plugin) {
        List<String> configured = plugin.getConfig().getStringList("press-stones");
        Set<String> resolved = new LinkedHashSet<>();
        for (String entry : configured) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            String trimmed = entry.trim();
            if (trimmed.startsWith("#")) {
                resolved.addAll(expandTag(trimmed, null));
            } else {
                resolved.add(trimmed);
            }
        }
        // OilPressTools accepts anvils even when the optional datapack tag is unavailable.
        resolved.addAll(List.of("minecraft:anvil", "minecraft:chipped_anvil", "minecraft:damaged_anvil"));
        return List.copyOf(resolved);
    }

    private static List<String> expandTag(String tagSelector, String fallback) {
        if (tagSelector != null && tagSelector.startsWith("#")) {
            Key tagKey = Key.of(tagSelector.substring(1));
            List<String> items = IngredientSelectors.members(tagKey).ids().stream()
                    .map(Key::asString)
                    .sorted()
                    .toList();
            if (!items.isEmpty()) {
                return items;
            }
        }
        return fallback == null ? List.of() : List.of(fallback);
    }

    private static String describeSeasoningKind(String kind) {
        return switch (kind) {
            case "speed" -> "提升移动速度（迅捷增益）";
            case "strength" -> "提升攻击伤害（力量增益）";
            case "duration" -> "延长食物附带状态效果的持续时间";
            case "totem" -> "重金属护体 / 图腾防御保护增益";
            case "vitality" -> "龙血生命活力增益";
            case "numbness" -> "赋予麻木效果，并作为必需基料";
            default -> "基础调味基料，用于解锁调料摇匀";
        };
    }

    private static String stripNamespace(String id) {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    private static String formatTicks(int ticks) {
        if (ticks <= 0) {
            return "瞬时";
        }
        if (ticks % 20 == 0) {
            return (ticks / 20) + " 秒（" + ticks + " tick）";
        }
        return String.format("%.1f 秒（%d tick）", ticks / 20.0, ticks);
    }
}
