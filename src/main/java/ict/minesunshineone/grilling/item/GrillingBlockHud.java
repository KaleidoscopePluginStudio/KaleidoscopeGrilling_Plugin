package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.block.entity.AdvancedRackController;
import ict.minesunshineone.grilling.block.entity.GrillController;
import ict.minesunshineone.grilling.block.entity.OilPotController;
import ict.minesunshineone.grilling.block.entity.OilPressController;
import ict.minesunshineone.grilling.block.entity.SeasoningBottleController;
import ict.minesunshineone.grilling.block.entity.SkewerBookController;
import ict.minesunshineone.grilling.block.entity.SkewerPlateController;
import ict.minesunshineone.grilling.block.entity.VatController;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.OilPotState;
import ict.minesunshineone.grilling.recipe.SeasoningRules;
import ict.minesunshineone.grilling.recipe.SkewerPlateRules;
import ict.minesunshineone.grilling.recipe.VatTank;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.kaleidoscope.lib.effect.EffectHud;
import net.kaleidoscope.lib.hud.BlockHudProvider;
import net.kaleidoscope.lib.hud.BlockHudAccess;
import net.kaleidoscope.lib.hud.BlockHudSnapshot;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import net.momirealms.craftengine.bukkit.entity.furniture.BukkitFurniture;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * Look-at Block HUD provider for Grilling machines, typed oil pots, seasoning bottles,
 * advanced racks, skewer plates, and wall-mounted skewer recipe books.
 */
public final class GrillingBlockHud implements BlockHudProvider {
    public static final int PRIORITY = 10;

    private static final int GRILL_ACCENT = 0xFFE05A32;
    private static final int PRESS_ACCENT = 0xFFB9A06A;
    private static final int GOLD_ACCENT = 0xFFE0A83B;
    private static final int RACK_ACCENT = 0xFFD4A75A;
    private static final int PLATE_ACCENT = 0xFFE09648;
    private static final int OK_COLOR = 0xFFB8D8CD;
    private static final int READY_COLOR = 0xFF6BE07B;
    private static final int WARN_COLOR = 0xFFE68B73;
    private static final int BURNING_COLOR = 0xFFFF4B3A;
    private static final int FLIP_PENDING_COLOR = 0xFFE6B873;
    private static final int MUTED_COLOR = 0xFF8D9697;
    private static final int NUMB_COLOR = 0xFFD8A22A;

    private final KaleidoscopeGrillingPlugin plugin;

    public GrillingBlockHud(KaleidoscopeGrillingPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public BlockHudSnapshot provide(Player player, Block block, BlockFace face, Location hitLocation) {
        if (player == null || block == null || !this.plugin.isEnabled()) {
            return null;
        }
        BlockHudAccess access = BlockHudAccess.target(player, block);
        if (access == null) return null;
        BlockEntity entity = access.entity();
        if (entity != null) {
            BlockEntityController controller = hudController(entity.controller);
            if (controller instanceof GrillController grill) {
                return buildGrill(player, grill);
            }
            if (controller instanceof OilPressController press) {
                return buildOilPress(player, press);
            }
            if (controller instanceof VatController vat && vat.owned()) {
                return buildVat(player, vat);
            }
            if (controller instanceof OilPotController oilPot) {
                return buildOilPot(player, oilPot);
            }
            if (controller instanceof SeasoningBottleController bottle) {
                return buildSeasoningBottle(player, bottle);
            }
            if (controller instanceof AdvancedRackController rack && rack.valid()) {
                return buildAdvancedRack(player, rack);
            }
            if (controller instanceof SkewerPlateController plate) {
                return buildSkewerPlate(player, plate);
            }
        }
        // Only the book's Interaction hitboxes warrant a nearby metadata lookup, not every solid block.
        if (face == BlockFace.SELF && hitLocation != null) {
            SkewerBookController book = findSkewerBook(player, hitLocation);
            if (book != null) {
                return buildSkewerBook(player, book);
            }
        }
        return null;
    }

    private static BlockEntityController hudController(BlockEntityController controllers) {
        BlockEntityController best = null;
        int priority = Integer.MAX_VALUE;
        for (int i = 0; ; i++) {
            BlockEntityController candidate = controllers.getAt(BlockEntityController.class, i);
            if (candidate == null) return best;
            if (candidate == controllers || candidate instanceof GrillController) return candidate;
            int rank = switch (candidate) {
                case OilPressController ignored -> 1;
                case VatController ignored -> 2;
                case OilPotController ignored -> 3;
                case SeasoningBottleController ignored -> 4;
                case AdvancedRackController ignored -> 5;
                case SkewerPlateController ignored -> 6;
                default -> Integer.MAX_VALUE;
            };
            if (rank < priority) {
                best = candidate;
                priority = rank;
            }
        }
    }

    private BlockHudSnapshot buildGrill(Player player, GrillController grill) {
        GrillController.HudData data = grill.hudData();
        if (data == null) {
            return null;
        }
        boolean zh = isChinese(player);
        boolean lit = grill.burningReadOnly();
        boolean ready = data.phase() == 2 && data.seasoned() && data.count() > 0;
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_grilling.grill", "烧烤架"))
                .accentColor(GRILL_ACCENT);

        if (!lit && data.count() == 0) {
            builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_grilling.grill_need_heat", "待点燃烧烤架的炭火"));
        } else if (ready) {
            builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_grilling.grill_ready_to_take", "烹饪已完成，等待取出！"));
        } else {
            builder.subtitle(BlockHudSnapshot.tr("hud.kaleidoscope_grilling.grill.state." + data.phase(), grillStageFallback(data.phase())));
        }

        List<ItemStack> skewers = grill.contents();
        for (ItemStack skewer : skewers) {
            builder.item(player, skewer, skewer.getAmount());
        }
        if (data.count() > 0) {
            builder.bottomCounter(data.count() + " / 3");
            int max = data.phase() <= 2 ? 800 : 400;
            int ticks = Math.min(Math.max(0, data.ticks()), max);
            int barColor = data.phase() >= 3 ? BURNING_COLOR : (ready ? READY_COLOR : GRILL_ACCENT);
            builder.bar(zh ? "阶段进度" : "Stage", (float) ticks / max, barColor, ticks + " / " + max);
        }

        if (ready) {
            builder.line(BlockHudSnapshot.tr("message.kaleidoscope_grilling.grill_ready_to_take", "烹饪已完成，等待取出！"), READY_COLOR);
        }
        builder.line(
                (zh ? "翻面：" : "Flips: ") + data.flips() + " / 4",
                data.flips() >= 4 ? OK_COLOR : FLIP_PENDING_COLOR);
        builder.line(
                BlockHudSnapshot.tr(
                        "hud.kaleidoscope_grilling.grill.seasoning." + (data.seasoned() ? "added" : "none"),
                        data.seasoned() ? "已撒调料 · 可以取出" : "未撒调料 · 暂不可正常取出"),
                data.seasoned() ? GOLD_ACCENT : MUTED_COLOR);
        return builder.build();
    }

    private BlockHudSnapshot buildOilPress(Player player, OilPressController press) {
        OilPressController.HudData data = press.hudData();
        if (data == null) {
            return null;
        }
        boolean zh = isChinese(player);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_grilling.oil_press", "榨油器"))
                .accentColor(PRESS_ACCENT)
                .bottomCounter(data.cakes() + " / 4");

        if (data.cakes() > 0) {
            ItemStack cake = Items.create("kaleidoscope_grilling:oil_cake", data.cakes());
            if (cake != null) {
                builder.item(player, cake, data.cakes());
            }
        } else {
            builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_grilling.press_need_cake", "请先向榨油器放入油饼"));
        }

        builder.bar(zh ? "压榨进度" : "Pressing", data.progress() / 16.0f, PRESS_ACCENT, data.progress() + " / 16");

        // The machine's nearby-container probe reads up to 405 positions without viewer permissions.
        // Only show tank contents on the separately authorized vat card.
        builder.line(zh ? "对准大缸查看容量" : "Look at a vat to see its capacity", MUTED_COLOR);

        builder.line(
                zh ? ("本批产出：菜籽油 " + data.cakes() + " 桶 · 油渣 " + data.cakes() + " 个")
                        : ("Batch: Canola " + data.cakes() + " B · Residue " + data.cakes()),
                GOLD_ACCENT);
        return builder.build();
    }

    private BlockHudSnapshot buildVat(Player player, VatController vat) {
        String fluid = vat.fluid();
        int amount = vat.amount();
        int accent = vatAccent(fluid, amount);
        String contentLabel = amount <= 0 || fluid.isEmpty()
                ? BlockHudSnapshot.tr("hud.kaleidoscope_grilling.vat.content.empty", "内容：空")
                : vatFluidLabel(fluid);

        return BlockHudSnapshot.builder(BlockHudSnapshot.tr("block.kaleidoscope_grilling.big_vat", "大缸"))
                .accentColor(accent)
                .subtitle(contentLabel)
                .bar(contentLabel, (float) amount / VatTank.CAPACITY, accent, amount + " / " + VatTank.CAPACITY + " mB")
                .bottomCounter(amount + " / " + VatTank.CAPACITY + " mB")
                .line(BlockHudSnapshot.tr("hud.kaleidoscope_grilling.vat.accepts", "可装任意一种流体，不可混装"), MUTED_COLOR)
                .build();
    }

    private BlockHudSnapshot buildOilPot(Player player, OilPotController oilPot) {
        OilPotController.HudData data = oilPot.hudData();
        if (data == null) {
            return null;
        }
        boolean zh = isChinese(player);
        OilPotState.Type type = data.type();
        int points = data.points();
        int capacity = type.capacity();
        int accent = oilPotAccent(type, points);
        String title = switch (type) {
            case CANOLA -> BlockHudSnapshot.tr("item.kaleidoscope_grilling.oil_pot.canola", "菜籽油壶");
            case SECRET_CHILI -> BlockHudSnapshot.tr("item.kaleidoscope_grilling.oil_pot.secret_chili", "辣椒油壶");
            case PREMIUM_CHILI -> BlockHudSnapshot.tr("item.kaleidoscope_grilling.oil_pot.premium_chili", "熔岩辣椒油壶");
            case FAT -> BlockHudSnapshot.tr("hud.kaleidoscope_grilling.oil_pot.title", "油壶 · 储油状态");
        };
        String oilLabel = points <= 0
                ? (zh ? "空" : "Empty")
                : switch (type) {
                    case FAT -> BlockHudSnapshot.tr("hud.kaleidoscope_grilling.pot.oil.fat", "油脂");
                    case CANOLA -> BlockHudSnapshot.tr("hud.kaleidoscope_grilling.pot.oil.canola", "菜籽油");
                    case SECRET_CHILI -> BlockHudSnapshot.tr("hud.kaleidoscope_grilling.pot.oil.secret_chili", "辣椒油");
                    case PREMIUM_CHILI -> BlockHudSnapshot.tr("hud.kaleidoscope_grilling.pot.oil.premium_chili", "熔岩辣椒油");
                };

        return BlockHudSnapshot.builder(title)
                .accentColor(accent)
                .subtitle(oilLabel)
                .bar(oilLabel, (float) points / capacity, accent, points + " / " + capacity)
                .bottomCounter(points + " / " + capacity)
                .build();
    }

    private BlockHudSnapshot buildSeasoningBottle(Player player, SeasoningBottleController controller) {
        List<ItemStack> bottles = controller.contents();
        if (bottles.isEmpty()) {
            return null;
        }
        boolean zh = isChinese(player);
        ItemStack top = bottles.getLast();
        List<String> values;
        try {
            values = SeasoningData.ingredients(top);
        } catch (IllegalArgumentException invalid) {
            values = List.of();
        }
        boolean finished = SeasoningData.finished(top);
        boolean hasBase = this.plugin.seasonings().hasBase(values);

        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_grilling.seasoning_bottle", "调料瓶"))
                .accentColor(GOLD_ACCENT);

        if (finished) {
            int remaining = Math.max(0, SeasoningRules.MAX_USES - SeasoningData.used(top));
            builder.subtitle(BlockHudSnapshot.tr("tooltip.kaleidoscope_grilling.seasoning_state.finished", "状态：已调制"));
            builder.bar(zh ? "剩余次数" : "Uses", remaining / (float) SeasoningRules.MAX_USES, GOLD_ACCENT,
                    remaining + " / " + SeasoningRules.MAX_USES);
            builder.bottomCounter(remaining + " / " + SeasoningRules.MAX_USES);
        } else {
            String stateKey = values.isEmpty()
                    ? BlockHudSnapshot.tr("tooltip.kaleidoscope_grilling.seasoning_state.empty", "状态：空调料瓶")
                    : (hasBase
                            ? BlockHudSnapshot.tr("tooltip.kaleidoscope_grilling.seasoning_state.pending", "状态：待摇晃")
                            : (zh ? "缺少基础辅材" : "Missing base spices"));
            builder.subtitle(stateKey);
            builder.bar(zh ? "材料容量" : "Capacity", values.size() / (float) SeasoningRules.CAPACITY, GOLD_ACCENT,
                    values.size() + " / " + SeasoningRules.CAPACITY);
            builder.bottomCounter(values.size() + " / " + SeasoningRules.CAPACITY);
        }

        Map<String, Integer> counts = new LinkedHashMap<>();
        if (!finished) {
            for (String base : this.plugin.seasonings().bases()) {
                counts.put(base, 0);
            }
        }
        for (String id : values) {
            counts.merge(id, 1, Integer::sum);
        }

        List<String> missingBases = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            String id = entry.getKey();
            int count = entry.getValue();
            if (count > 0) {
                ItemStack spice = Items.create(id, Math.min(64, count));
                if (spice != null) {
                    builder.item(player, spice, count);
                }
            } else {
                missingBases.add(shortSpiceName(id, zh));
            }
        }

        if (!missingBases.isEmpty()) {
            builder.line((zh ? "缺少基料：" : "Missing: ") + String.join(zh ? "、" : ", ", missingBases), WARN_COLOR);
        }

        appendSeasoningEffectPreview(builder, values, zh);

        if (bottles.size() > 1) {
            builder.line((zh ? "堆叠瓶数：" : "Bottles: ") + bottles.size() + " / 4", MUTED_COLOR);
        }
        return builder.build();
    }

    private void appendSeasoningEffectPreview(BlockHudSnapshot.Builder builder, List<String> values, boolean zh) {
        if (values.isEmpty()) {
            return;
        }
        int added = 0;
        long speed = this.plugin.seasonings().count(values, "speed");
        if (speed > 0) {
            builder.line((zh ? "迅捷 · 红石粉 ×" : "Speed ×") + speed, OK_COLOR);
            added++;
        }
        long strength = this.plugin.seasonings().count(values, "strength");
        if (strength > 0) {
            builder.line((zh ? "力量 · 火药粉 ×" : "Strength ×") + strength, OK_COLOR);
            added++;
        }
        long duration = this.plugin.seasonings().count(values, "duration");
        if (duration > 0) {
            builder.line((zh ? "效果延长 · 折耳根粉 ×" : "Duration ×") + duration, OK_COLOR);
            added++;
        }
        long totem = this.plugin.seasonings().count(values, "totem");
        if (totem > 0) {
            builder.line((zh ? "一次保命 · 不死图腾粉 ×" : "Totem Save ×") + totem, OK_COLOR);
            added++;
        }
        long vitality = this.plugin.seasonings().count(values, "vitality");
        if (vitality > 0) {
            builder.line((zh ? "生命上限 · 龙蛋粉 ×" : "Max Health ×") + vitality, OK_COLOR);
            added++;
        }
        long pepper = this.plugin.seasonings().count(values, "numbness");
        if (pepper >= 4) {
            builder.line((zh ? "麻了 · 花椒 ×" : "Numb ×") + pepper, NUMB_COLOR);
            added++;
        } else if (pepper > 0) {
            builder.line((zh ? "麻了（未触发）· 花椒 " : "Numb (pending) ") + pepper + "/4", MUTED_COLOR);
            added++;
        }
        if (added == 0) {
            builder.line(BlockHudSnapshot.tr("hud.kaleidoscope_grilling.seasoning.no_effect", "仅提供基础调味"), MUTED_COLOR);
        }
    }

    private BlockHudSnapshot buildAdvancedRack(Player player, AdvancedRackController rack) {
        boolean zh = isChinese(player);
        List<ItemStack> raw = rack.contents().items();
        int occupied = 0;
        int totalItems = 0;
        List<ItemStack> nonEmpty = new ArrayList<>();
        for (ItemStack stack : raw) {
            if (stack != null && !stack.isEmpty()) {
                occupied++;
                totalItems += stack.getAmount();
                nonEmpty.add(stack);
            }
        }
        String counter = totalItems > 0 ? (occupied + " / 9 · " + totalItems) : "0 / 9";
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_grilling.advanced_rack", "高级厨具架"))
                .accentColor(RACK_ACCENT)
                .bottomCounter(counter);

        if (nonEmpty.isEmpty()) {
            builder.subtitle(zh ? "空" : "Empty");
            return builder.build();
        }
        for (ItemStack stack : nonEmpty) {
            builder.item(player, stack, stack.getAmount());
        }
        return builder.build();
    }

    private BlockHudSnapshot buildSkewerPlate(Player player, SkewerPlateController plate) {
        List<ItemStack> skewers = plate.contents();
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_grilling.skewer_plate", "烤串盘"))
                .accentColor(PLATE_ACCENT)
                .bottomCounter(skewers.size() + " / " + SkewerPlateRules.CAPACITY);

        if (skewers.isEmpty()) {
            builder.subtitle(BlockHudSnapshot.tr("jade.kaleidoscope_grilling.skewer_plate.empty", "空盘，手持烤串右键放入"));
            return builder.build();
        }
        for (ItemStack skewer : skewers) {
            builder.item(player, skewer, skewer.getAmount());
        }
        return builder.build();
    }

    private BlockHudSnapshot buildSkewerBook(Player player, SkewerBookController book) {
        boolean zh = isChinese(player);
        ItemStack recorded = book.recordedSkewer();
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_grilling.skewer_recipe", "串谱"))
                .accentColor(RACK_ACCENT);

        if (recorded == null || recorded.isEmpty()) {
            builder.subtitle(BlockHudSnapshot.tr("tooltip.kaleidoscope_grilling.recipe_book_empty", "未记录配方"));
            return builder.build();
        }

        builder.item(player, recorded, 1);
        List<ItemStack> ingredients = SkewerData.secret(recorded)
                ? SkewerData.raw(recorded)
                : this.plugin.skewers().display(Items.id(recorded));
        for (ItemStack ingredient : ingredients) {
            if (ingredient != null && !ingredient.isEmpty()) {
                builder.gridItem(player, ingredient, ingredient.getAmount());
            }
        }
        builder.line(BlockHudSnapshot.tr("tooltip.kaleidoscope_grilling.recipe_book.wall_usage",
                zh ? "可以直接用木棍右键挂墙串谱，快速串签" : "Right-click wall recipe with a stick to thread"), MUTED_COLOR);
        return builder.build();
    }

    private SkewerBookController findSkewerBook(Player player, Location hitLocation) {
        World world = hitLocation.getWorld();
        if (world == null || world != player.getWorld() || !BlockHudAccess.ownedSearchArea(world,
                hitLocation.getX() - 0.75, hitLocation.getZ() - 0.75,
                hitLocation.getX() + 0.75, hitLocation.getZ() + 0.75)) {
            return null;
        }
        Location eye = player.getEyeLocation();
        double ex = eye.getX(), ey = eye.getY(), ez = eye.getZ();
        Vector rayDir = eye.getDirection().normalize();
        double rx = rayDir.getX(), ry = rayDir.getY(), rz = rayDir.getZ();
        double hitDist = eye.distance(hitLocation);
        SkewerBookController best = null;
        double bestDistSq = 0.30; // ~0.55 block radius around ray/hit point
        for (Entity entity : world.getNearbyEntities(hitLocation, 0.75, 0.75, 0.75)) {
            if (!Bukkit.isOwnedByCurrentRegion(entity) || !entity.isValid()) {
                continue;
            }
            BukkitFurniture furniture = CraftEngineFurniture.getLoadedFurnitureByMetaEntity(entity);
            if (furniture == null || !furniture.isValid()) {
                continue;
            }
            Location center = furniture.location();
            if (!BlockHudAccess.canView(player, center) || !entity.isValid() || !furniture.isValid()) continue;
            SkewerBookController controller = furniture.controller.get(SkewerBookController.class, 0);
            if (controller == null) continue;
            double dx = center.getX() - ex;
            double dy = center.getY() - ey;
            double dz = center.getZ() - ez;
            double along = dx * rx + dy * ry + dz * rz;
            if (along < 0.0 || along > hitDist + 0.5) {
                continue;
            }
            double px = rx * along - dx;
            double py = ry * along - dy;
            double pz = rz * along - dz;
            double perpSq = px * px + py * py + pz * pz;
            if (perpSq < bestDistSq) {
                bestDistSq = perpSq;
                best = controller;
            }
        }
        return best;
    }

    private static String grillStageFallback(int phase) {
        return switch (phase) {
            case 0 -> "待放入烤串并刷油";
            case 1 -> "烤制中 · 需要翻面";
            case 2 -> "已熟 · 待撒料并取出";
            default -> "焦化中 · 请尽快取出";
        };
    }

    private static int vatAccent(String fluid, int amount) {
        if (amount <= 0 || fluid == null || fluid.isEmpty()) {
            return GOLD_ACCENT;
        }
        return switch (fluid) {
            case "minecraft:water" -> 0xFF5AA8D6;
            case "minecraft:lava" -> 0xFFFF6A22;
            case "kaleidoscope_grilling:canola_oil" -> 0xFFC08A24;
            case "kaleidoscope_grilling:secret_chili_oil" -> GRILL_ACCENT;
            case "kaleidoscope_grilling:premium_chili_oil" -> 0xFFB52828;
            default -> GOLD_ACCENT;
        };
    }

    private static String vatFluidLabel(String fluid) {
        return switch (fluid) {
            case "minecraft:water" -> BlockHudSnapshot.tr("block.minecraft.water", "水");
            case "minecraft:lava" -> BlockHudSnapshot.tr("block.minecraft.lava", "熔岩");
            case "kaleidoscope_grilling:canola_oil" -> BlockHudSnapshot.tr("block.kaleidoscope_grilling.canola_oil", "菜籽油");
            case "kaleidoscope_grilling:secret_chili_oil" -> BlockHudSnapshot.tr("block.kaleidoscope_grilling.secret_chili_oil", "辣椒油");
            case "kaleidoscope_grilling:premium_chili_oil" -> BlockHudSnapshot.tr("block.kaleidoscope_grilling.premium_chili_oil", "熔岩辣椒油");
            default -> {
                int colon = fluid.indexOf(':');
                String path = colon >= 0 ? fluid.substring(colon + 1) : fluid;
                yield BlockHudSnapshot.tr("block." + fluid.replace(':', '.'), EffectHud.humanize(path));
            }
        };
    }

    private static int oilPotAccent(OilPotState.Type type, int points) {
        if (points <= 0) {
            return GOLD_ACCENT;
        }
        return switch (type) {
            case CANOLA -> 0xFFC08A24;
            case SECRET_CHILI -> GRILL_ACCENT;
            case PREMIUM_CHILI -> 0xFFB52828;
            case FAT -> 0xFFC7C9B8;
        };
    }

    private static String shortSpiceName(String id, boolean zh) {
        return switch (id) {
            case "kaleidoscope_grilling:green_chili_powder" -> zh ? "绿辣椒粉" : "Green Chili Powder";
            case "kaleidoscope_grilling:sichuan_pepper" -> zh ? "花椒" : "Sichuan Pepper";
            case "kaleidoscope_grilling:onion_powder" -> zh ? "洋葱粉" : "Onion Powder";
            default -> {
                int colon = id.indexOf(':');
                yield EffectHud.humanize(colon >= 0 ? id.substring(colon + 1) : id);
            }
        };
    }

    private static boolean isChinese(Player player) {
        return BlockHudSnapshot.isChinese(player);
    }
}
