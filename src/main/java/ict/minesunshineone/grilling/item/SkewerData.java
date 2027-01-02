package ict.minesunshineone.grilling.item;

import ict.minesunshineone.grilling.GrillingKeys;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SkewerDataFood;
import ict.minesunshineone.grilling.recipe.SkewerNutrition;
import io.papermc.paper.persistence.PersistentDataContainerView;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.item.PlacementTooltips;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import java.util.*;

public final class SkewerData {
    private static final Key RAW_SECRET = Key.of(GrillingKeys.RAW_SECRET_SKEWER);
    private static final Key SECRET = Key.of(GrillingKeys.SECRET_SKEWER);
    private static final NamespacedKey LEGACY = key("ingredients");
    private static final NamespacedKey STACKS = key("ingredient_stacks");
    private static final NamespacedKey COOKED_STACKS = key("cooked_ingredient_stacks");
    private static final NamespacedKey CREATOR = key("creator_name");
    private static final NamespacedKey CREATOR_UUID = key("creator_uuid");
    private static final NamespacedKey COOKED = key("cooked");
    private static final NamespacedKey VARIANTS = key("model_variants");
    private static final NamespacedKey FAILED_SOURCE = key("failed_skewer_source");
    private SkewerData() { }
    private static NamespacedKey key(String name) { return new NamespacedKey("kaleidoscope_grilling", name); }
    static boolean intrinsic(Key id) {
        String value = id.value();
        return id.namespace().equals(GrillingKeys.NAMESPACE)
                && (value.endsWith("_skewer") || value.equals("dark_grilling"))
                && !value.equals("unfinished_skewer")
                && !value.equals("secret_skewer_stick");
    }

    public static boolean secret(ItemStack stack) { return secretKey(Items.key(stack)); }
    public static boolean secretKey(Key id) { return RAW_SECRET.equals(id) || SECRET.equals(id); }
    public static boolean secretId(String id) {
        return GrillingKeys.RAW_SECRET_SKEWER.equals(id) || GrillingKeys.SECRET_SKEWER.equals(id);
    }
    public static boolean failed(ItemStack stack) { return failedId(Items.id(stack)); }
    public static boolean failedId(String id) {
        return GrillingKeys.MYSTERIOUS_SKEWER.equals(id) || GrillingKeys.DARK_GRILLING.equals(id);
    }
    static boolean hasVisualData(PersistentDataContainerView data) {
        return data.has(STACKS) || data.has(COOKED_STACKS) || data.has(LEGACY) || data.has(FAILED_SOURCE);
    }
    public static boolean visualData(ItemStack stack) {
        return stack != null && !stack.isEmpty() && hasVisualData(stack.getPersistentDataContainer());
    }
    public static boolean isForbiddenIngredient(Key id, ItemStack stack) {
        if (id != null) {
            String full = id.asString();
            if (intrinsic(id)
                    || GrillingKeys.UNFINISHED_SKEWER.equals(full)
                    || GrillingKeys.SKEWER_RECIPE_BOOK.equals(full)) {
                return true;
            }
        }
        return visualData(stack);
    }
    public static String failedSource(ItemStack stack){return stack.getPersistentDataContainer().getOrDefault(FAILED_SOURCE,PersistentDataType.STRING,"custom");}
    public static boolean cooked(ItemStack stack) { return cooked(stack, SECRET.equals(Items.key(stack))); }
    public static boolean cooked(ItemStack stack, String id) {
        return cooked(stack, GrillingKeys.SECRET_SKEWER.equals(id));
    }
    private static boolean cooked(ItemStack stack, boolean defaultCooked) {
        return stack.getPersistentDataContainer().getOrDefault(COOKED, PersistentDataType.BYTE,
                defaultCooked ? (byte) 1 : (byte) 0) != 0;
    }
    public static String creator(ItemStack stack) { return stack.getPersistentDataContainer().getOrDefault(CREATOR, PersistentDataType.STRING, ""); }
    public static ItemStack rawCopy(ItemStack recorded, List<ItemStack> ingredients, Player creator, KaleidoscopeGrillingPlugin plugin) {
        if (ingredients == null || ingredients.size() != 3) {
            throw new IllegalArgumentException("A secret skewer requires 3 ingredients");
        }
        ItemStack output = Items.create(GrillingKeys.RAW_SECRET_SKEWER, 1);
        if (output == null) return null;
        if (recorded != null) {
            int[] variants = variants(recorded);
            if (variants.length > 0) {
                output.editMeta(meta -> meta.getPersistentDataContainer().set(VARIANTS, PersistentDataType.INTEGER_ARRAY, variants));
            }
        }
        write(output, ingredients, creator, plugin);
        return output;
    }

    private static List<ItemStack> read(ItemStack stack, NamespacedKey key) {
        byte[] data = stack.getPersistentDataContainer().get(key, PersistentDataType.BYTE_ARRAY);
        if (data == null) return List.of();
        if (data.length > 2_097_152) throw new IllegalArgumentException("Skewer ingredient data is too large");
        // Validate the array count before deserializing: the native format allocates from this header.
        if (data.length < 5) throw new IllegalArgumentException("Invalid skewer ingredient header");
        var buffer = java.nio.ByteBuffer.wrap(data);
        buffer.get();
        int count = buffer.getInt();
        if (count < 0 || count > 3) throw new IllegalArgumentException("Invalid skewer ingredient count");
        for (int i = 0; i < count; i++) {
            if (buffer.remaining() < 4) throw new IllegalArgumentException("Truncated skewer ingredient");
            int length = buffer.getInt();
            if (length < 0 || length > buffer.remaining()) throw new IllegalArgumentException("Invalid skewer ingredient length");
            buffer.position(buffer.position() + length);
        }
        if (buffer.hasRemaining()) throw new IllegalArgumentException("Unexpected skewer ingredient data");
        return Arrays.stream(ItemStack.deserializeItemsFromBytes(data)).filter(item -> item != null && !item.isEmpty()).map(ItemStack::asOne).toList();
    }
    public static List<ItemStack> raw(ItemStack stack) {
        List<ItemStack> full = read(stack, STACKS);
        if (!full.isEmpty()) return full;
        String ids = stack.getPersistentDataContainer().get(LEGACY, PersistentDataType.STRING);
        if (ids == null || ids.isEmpty()) return List.of();
        return Arrays.stream(ids.split(",")).limit(3).map(id -> Items.create(id, 1)).filter(Objects::nonNull).toList();
    }
    public static List<ItemStack> effective(ItemStack stack) {
        List<ItemStack> values = cooked(stack) ? read(stack, COOKED_STACKS) : List.of();
        return values.isEmpty() ? raw(stack) : values;
    }
    public record VisualIngredients(List<ItemStack> ingredients,boolean hasCooked) { }
    public static VisualIngredients visualIngredients(ItemStack stack, int stage) {
        return visualIngredients(stack, stage, Items.id(stack), null);
    }
    // The GUI mask needs the raw ingredients even when the palette uses the cooked ones.
    public static VisualIngredients visualIngredients(ItemStack stack, int stage, String id, List<ItemStack> raw) {
        var cooked = read(stack, COOKED_STACKS);
        if ((stage >= 4 || cooked(stack, id)) && !cooked.isEmpty()) return new VisualIngredients(cooked, true);
        return new VisualIngredients(raw != null ? raw : raw(stack), !cooked.isEmpty());
    }
    public static int[] variants(ItemStack stack){int[] values=stack.getPersistentDataContainer().get(VARIANTS,PersistentDataType.INTEGER_ARRAY);if(values==null)return new int[0];if(values.length>3||Arrays.stream(values).anyMatch(value->value<0||value>9))throw new IllegalArgumentException("Invalid skewer variants");return values;}
    public static void threadingVariants(ItemStack from,ItemStack to,int count) {
        if(count<1||count>3)throw new IllegalArgumentException("Invalid skewer ingredient count");int[] old=variants(from),next=new int[count];
        for(int i=0;i<count;i++)next[i]=i<old.length?old[i]:4+java.util.concurrent.ThreadLocalRandom.current().nextInt(6);
        to.editMeta(meta->meta.getPersistentDataContainer().set(VARIANTS,PersistentDataType.INTEGER_ARRAY,next));
    }
    public static void ensureCooked(ItemStack stack,KaleidoscopeGrillingPlugin plugin) {
        if(!secret(stack)||!read(stack,COOKED_STACKS).isEmpty())return;
        var cooked=raw(stack).stream().map(plugin.skewers()::smoke).toList();if(cooked.isEmpty())return;byte[] encoded=ItemStack.serializeItemsAsBytes(cooked);
        if(encoded.length>2_097_152)throw new IllegalArgumentException("Cooked skewer data is too large");stack.editMeta(meta->meta.getPersistentDataContainer().set(COOKED_STACKS,PersistentDataType.BYTE_ARRAY,encoded));
    }
    public static void write(ItemStack stack, List<ItemStack> ingredients, Player creator,KaleidoscopeGrillingPlugin plugin) {
        if (ingredients.isEmpty() || ingredients.size() > 3) throw new IllegalArgumentException("A skewer holds 1..3 ingredients");
        byte[] serialized = ItemStack.serializeItemsAsBytes(ingredients.stream().map(ItemStack::asOne).toList());
        if (serialized.length > 2_097_152) throw new IllegalArgumentException("Skewer ingredient data is too large");
        stack.editMeta(meta -> {
            var data = meta.getPersistentDataContainer();
            data.set(STACKS, PersistentDataType.BYTE_ARRAY, serialized);
            data.set(LEGACY, PersistentDataType.STRING, String.join(",", ingredients.stream().map(Items::id).toList()));
            if (creator != null) {
                data.set(CREATOR, PersistentDataType.STRING, creator.getName());
                data.set(CREATOR_UUID, PersistentDataType.STRING, creator.getUniqueId().toString());
            }
        });
        updateFood(stack);
        plugin.skewerVisuals().apply(stack);
    }
    public static void copy(ItemStack from, ItemStack to, boolean cook, KaleidoscopeGrillingPlugin plugin) {
        var generated = to.getItemMeta().getPersistentDataContainer();
        GrillingItemComponents.editPdc(to, data -> from.getPersistentDataContainer().copyTo(data, false));
        String failedId = failed(to) ? Items.id(from) : null;
        if (failedId != null) GrillingItemComponents.editPdc(to, data -> data.set(FAILED_SOURCE,
                PersistentDataType.STRING, secretId(failedId) ? "custom" : failedId));
        // Optional malformed visual data must not prevent returning the real food when a grill breaks.
        try {
            int[] variants = variants(from);
            if (variants.length > 0) {
                to.editMeta(meta -> meta.getPersistentDataContainer().set(VARIANTS, PersistentDataType.INTEGER_ARRAY, variants));
            }
        } catch (IllegalArgumentException invalid) {
            plugin.getLogger().log(java.util.logging.Level.FINE, "Ignoring malformed skewer visual variants while copying skewer", invalid);
        }
        List<ItemStack> ingredients = raw(from);
        if (ingredients.isEmpty()) {
            String fromId = failedId != null ? failedId : Items.id(from);
            if (plugin.skewers().raw(fromId)) ingredients = plugin.skewers().display(fromId);
        }
        if (!ingredients.isEmpty()) write(to, ingredients, null,plugin);
        to.editMeta(meta -> {
            for (NamespacedKey key : List.of(CREATOR, CREATOR_UUID)) {
                String value = from.getPersistentDataContainer().get(key, PersistentDataType.STRING);
                if (value != null) meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, value);
            }
        });
        if (cook && secret(to)) {
            var existing=read(from,COOKED_STACKS);List<ItemStack> cookedIngredients = existing.isEmpty()?ingredients.stream().map(plugin.skewers()::smoke).toList():existing;
            byte[] serialized = ItemStack.serializeItemsAsBytes(cookedIngredients);
            if(serialized.length>2_097_152)throw new IllegalArgumentException("Cooked skewer data is too large");
            to.editMeta(meta -> {
                meta.getPersistentDataContainer().set(COOKED, PersistentDataType.BYTE, (byte) 1);
                meta.getPersistentDataContainer().set(COOKED_STACKS, PersistentDataType.BYTE_ARRAY, serialized);
            });
        }
        // Source cooking merges generated result data over inherited raw data.
        if (!generated.isEmpty()) GrillingItemComponents.editPdc(to, data -> generated.copyTo(data, true));
        updateFood(to);
        plugin.skewerVisuals().apply(to);
    }
    // Migrate only the owned translation, without regenerating custom lore or the food body.
    static boolean upgradePlacementHint(ItemStack stack) {
        var meta = stack.getItemMeta();
        var lore = meta.lore();
        if (lore == null) return false;
        List<Component> updated = null;
        for (int i = 0; i < lore.size(); i++) {
            if (lore.get(i) instanceof TranslatableComponent line && line.key().equals(PlacementTooltips.KEY_PLACEABLE_SNEAK)) {
                if (updated == null) updated = new ArrayList<>(lore);
                updated.set(i, line.key(PlacementTooltips.KEY_PLACEABLE));
            }
        }
        if (updated == null) return false;
        meta.lore(updated);
        return stack.setItemMeta(meta);
    }

    public static void updateFood(ItemStack stack) {
        Key id = Items.key(stack);
        if (!secretKey(id)) return;
        List<ItemStack> raw = raw(stack);
        boolean duplicate = false;
        for (int i = 1; i < raw.size(); i++) for (int j = 0; j < i; j++) if (raw.get(i).isSimilar(raw.get(j))) duplicate = true;
        boolean cooked = cooked(stack, SECRET.equals(id));
        List<ItemStack> prepared = cooked ? read(stack, COOKED_STACKS) : List.of();
        var effective = prepared.isEmpty() ? raw : prepared;
        var food = SkewerNutrition.combine(effective.stream().map(SkewerDataFood::food).filter(Objects::nonNull).toList(), duplicate, cooked);
        var wrapped = ItemStackUtils.wrap(stack);
        GrillingItemComponents.setNutrition(wrapped, food.nutrition(), food.saturation(), true);
        stack.setItemMeta(((ItemStack) wrapped.platformItem()).getItemMeta());
        List<Component> lore = new ArrayList<>();
        for (ItemStack ingredient : raw) lore.add(Component.text("- ", NamedTextColor.GRAY).append(GrillingItemComponents.effectiveName(ingredient)).decoration(TextDecoration.ITALIC, false));
        String creator = stack.getPersistentDataContainer().getOrDefault(CREATOR, PersistentDataType.STRING, "某个人");
        lore.add(Component.text("由 " + creator + " 亲手穿成的串", NamedTextColor.DARK_GRAY).decorate(TextDecoration.ITALIC));
        lore.add(Component.text(cooked(stack) ? "熟串" : "生串", cooked(stack) ? NamedTextColor.GOLD : NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        if (duplicate) lore.add(Component.text("食材重复，营养有所降低", NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, false));
        lore.add(Component.translatable(PlacementTooltips.KEY_PLACEABLE).color(NamedTextColor.DARK_GRAY).decoration(TextDecoration.ITALIC, true));
        stack.editMeta(meta -> meta.lore(lore));
    }
    public static void stripMergeIgnored(ItemStack stack) {
        stripMergeIgnored(stack, null);
    }
    static void stripMergeIgnored(ItemStack stack, NamespacedKey heat) {
        var data = stack.getPersistentDataContainer();
        String creator = data.has(CREATOR, PersistentDataType.STRING) ? data.get(CREATOR, PersistentDataType.STRING) : "某个人";
        Key id = Items.key(stack);
        int authorLine = secretKey(id) ? raw(stack).size() : -1;
        // Threading rolls a cosmetic seed even for fixed models. Never strip ingredients or CMD.
        boolean cosmetic = intrinsic(id) && data.has(STACKS, PersistentDataType.BYTE_ARRAY)
                && data.has(VARIANTS, PersistentDataType.INTEGER_ARRAY) && variants(stack).length > 0;
        Component expected = Component.text("由 " + creator + " 亲手穿成的串", NamedTextColor.DARK_GRAY).decorate(TextDecoration.ITALIC);
        stack.editMeta(meta -> {
            var lore = meta.lore();
            if (lore != null && authorLine >= 0 && authorLine < lore.size() && lore.get(authorLine).equals(expected)) {
                lore = new ArrayList<>(lore); lore.remove(authorLine); meta.lore(lore);
            }
            var tags = meta.getPersistentDataContainer();
            tags.remove(CREATOR);
            tags.remove(CREATOR_UUID);
            if (cosmetic) tags.remove(VARIANTS);
            if (heat != null) tags.remove(heat);
        });
    }
}
