package ict.minesunshineone.grilling.recipe;

import net.kaleidoscope.lib.plugin.RetainingSectionParser;

import ict.minesunshineone.grilling.item.SkewerData;
import ict.minesunshineone.grilling.item.SkewerPlateData;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.api.SkewerCompatApi;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.kaleidoscope.lib.item.Items;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.util.VersionHelper;
import org.bukkit.inventory.ItemStack;
import org.bukkit.NamespacedKey;
import ict.minesunshineone.grilling.item.GrillingItemComponents;
import org.bukkit.persistence.PersistentDataType;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** CE owns model selection; renderers request an immutable public visual only when their input changes. */
public final class SkewerVisuals extends RetainingSectionParser {
    private record View(Map<String,List<Key>> fixed,Key generated,Map<String,int[]> palettes,Map<String,Key> composed,Map<String,Integer> sources,String revision) { }
    private record Data(int shape,int source,List<Integer> colors) { }
    public record PlateData(List<Float> floats,List<String> strings,List<Integer> colors,String revision) { }
    private static final NamespacedKey REVISION=new NamespacedKey("kaleidoscope_grilling","visual_revision");
    private static final String PLATE_REVISION="plate-3:";
    private static final int DEFAULT_PREVIEW_SHAPE=21;
    private static final String DEFAULT_DARK_SOURCE="kaleidoscope_grilling:raw_beef_skewer";
    private static final List<String> DEFAULT_SECRET_INGREDIENTS=List.of(
            "minecraft:apple",
            "kaleidoscope_grilling:beef_chunks",
            "minecraft:brown_mushroom"
    );
    private final KaleidoscopeGrillingPlugin plugin;
    private final LoadingStage stage=new LoadingStage("grilling skewer visuals");
    private View pending;
    private volatile View view;
    private boolean failed,reported;
    private static final int[] FALLBACK=new int[16];
    static {Arrays.fill(FALLBACK,SkewerPalette.FALLBACK);}
    public SkewerVisuals(KaleidoscopeGrillingPlugin plugin){this.plugin=plugin;}
    @Override public Key type(){return Key.of("kaleidoscope_grilling:skewer_visuals");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of(LoadingStages.ITEM);}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;failed=false;clearIdToPath();}
    @Override public void setErrorHandler(Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {
        if(pending!=null)throw new IllegalArgumentException("Duplicate skewer visual profile");
        var fixed=new HashMap<String,List<Key>>();var models=data.getNonNullSection("fixed");
        for(String item:models.keySet()){Key.of(item);var values=models.getStringList(item).stream().map(Key::of).toList();if(values.size()!=6)throw new IllegalArgumentException("Fixed skewers require six stages");fixed.put(item,values);}
        var palettes=new HashMap<String,int[]>();var colors=data.getNonNullSection("palettes");
        for(String item:colors.keySet()){Key.of(item);var values=colors.getList(item,value->value.getAsInt());if(values.size()!=16||values.stream().anyMatch(color->color<0||color>0xFFFFFF))throw new IllegalArgumentException("Skewer sprite requires sixteen RGB cells");palettes.put(item,values.stream().mapToInt(Integer::intValue).toArray());}
        Key generated=data.getNonNullIdentifier("generated");var composed=new HashMap<String,Key>();var sources=new HashMap<String,Integer>();
        var compositions=data.getSection("composed");if(compositions!=null)for(String item:compositions.keySet()){Key.of(item);composed.put(item,compositions.getNonNullIdentifier(item));}
        else {composed.put("kaleidoscope_grilling:secret_skewer",generated);composed.put("kaleidoscope_grilling:raw_secret_skewer",generated);}
        var failures=data.getSection("failed_sources");if(failures!=null)for(String item:failures.keySet()){Key.of(item);int value=failures.getInt(item);if(value<1||value>31)throw new IllegalArgumentException("Invalid failed skewer source");sources.put(item,value);}
        pending=new View(Map.copyOf(fixed),generated,Map.copyOf(palettes),Map.copyOf(composed),Map.copyOf(sources),revision(data));
    }
    private static String revision(ConfigSection data){try{return "held-2:"+HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(data.toValue().value().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException error){throw new IllegalStateException(error);}}
    private static String cache(View view,long generation){return view.revision+"@"+generation;}
    @Override public void postProcess(){if(!failed&&pending!=null)view=pending;else plugin.getLogger().warning("Skewer visual reload failed; retaining previous source models and palettes.");}
    public boolean refresh(ItemStack stack){
        View current=view;if(current==null||stack==null||stack.isEmpty())return false;
        boolean plate=GrillingItemComponents.hasContainer(stack)&&SkewerPlateData.plate(stack);
        if(!plate&&!SkewerData.visualData(stack))return false;
        String token=cache(current,plugin.contentGeneration()),expected=plate?PLATE_REVISION+token:token;
        if(expected.equals(stack.getPersistentDataContainer().get(REVISION,PersistentDataType.STRING)))return false;
        if(!plate)return apply(stack);
        try{var updated=SkewerPlateData.write(stack,SkewerPlateData.read(stack,plugin),plugin);stack.setItemMeta(updated.getItemMeta());}
        catch(IllegalArgumentException invalid){report(invalid);GrillingItemComponents.editPdc(stack,data->data.set(REVISION,PersistentDataType.STRING,expected));}
        return true;
    }
    public PlateData plateData(List<ItemStack> stacks,long generation) {
        if(stacks.size()>SkewerPlateRules.CAPACITY)throw new IllegalArgumentException("Too many plated skewers");
        View current=view;var parts=new ArrayList<Data>(stacks.size());
        var ids = new ArrayList<String>(stacks.size());
        for (var stack : stacks) {
            String id = Items.id(stack);
            ids.add(id);
            Data part = new Data(0, 0, List.of());
            if (current != null && current.composed.containsKey(id)) {
                try { part = metadata(current, stack, id, heldStage(stack, id), null); }
                catch (IllegalArgumentException invalid) { report(invalid); }
            }
            parts.add(part);
        }
        return new PlateData(SkewerPlateRules.modelFloats(parts.stream().map(Data::source).toList()),SkewerPlateRules.modelStrings(ids,parts.stream().map(Data::shape).toList()),SkewerPlateRules.modelColors(parts.stream().map(Data::colors).toList()),current==null?"":PLATE_REVISION+cache(current,generation));
    }
    public void markPlate(ItemStack stack,PlateData data){GrillingItemComponents.editPdc(stack,tags->tags.set(REVISION,PersistentDataType.STRING,data.revision));}
    public boolean apply(ItemStack stack) {
        View current = view;
        if (current == null) return false;
        Key key = Items.key(stack);
        String id = key.asString();
        if (!current.composed.containsKey(id)) return false;
        String token=cache(current,plugin.contentGeneration());
        try {
            var data = metadata(current, stack, id, heldStage(stack, id), null);
            var definition = Item.byId(key);
            if(definition!=null){
                ItemStack defStack=(ItemStack)definition.platformItem();
                var expected=GrillingItemComponents.getConsumable(defStack);var previous=GrillingItemComponents.getConsumable(stack);
                if(expected!=null&&(previous==null||previous.consumeSeconds()==1.25f||previous.consumeSeconds()==1.6f)){
                    if(previous==null)GrillingItemComponents.copyConsumable(defStack,stack);
                    else GrillingItemComponents.updateConsumable(stack,expected.consumeSeconds(),null,null);
                }
            }
            if(SkewerData.secretId(id)&&!GrillingItemComponents.hasFood(stack)){var described=stack.clone();SkewerData.updateFood(described);GrillingItemComponents.copyFood(described,stack);}
            var previous=GrillingItemComponents.getCustomModelData(stack);
            List<Float> floats=SkewerVisualRules.prefix(previous==null?List.of():previous.floats(),List.of((float)data.shape,(float)data.source));
            List<Integer> prevColors=previous==null?List.of():previous.colors();
            List<Integer> colors=data.colors.isEmpty()?prevColors:SkewerVisualRules.prefix(prevColors,data.colors);
            GrillingItemComponents.setCustomModelData(stack,floats,previous==null?List.of():previous.flags(),previous==null?List.of():previous.strings(),colors);
        }catch(IllegalArgumentException invalid){report(invalid);}
        // Cache malformed legacy visuals too; real food data stays intact and a pack reload retries them.
        GrillingItemComponents.editPdc(stack,data->data.set(REVISION,PersistentDataType.STRING,token));return true;
    }
    private void report(IllegalArgumentException invalid){if(!reported){reported=true;plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid skewer visual data; retaining the original food",invalid);}}
    private static int heldStage(ItemStack stack, String id) {
        return SkewerData.secretId(id) && SkewerData.cooked(stack, id) ? 4 : 0;
    }
    public Item display(ItemStack stack) {
        Key key = Items.key(stack);
        String id = key.asString();
        return display(stack, key, id, heldStage(stack, id) == 4 ? 2 : 0, 0);
    }
    public Item recipeIcon(ItemStack stack){
        try{
            Key key = Items.key(stack);
            if (!SkewerData.secretKey(key)) {
                return key.namespace().equals("kaleidoscope_grilling")
                        ? Item.byId(Key.of("show", "kaleidoscope_grilling/recipe_icon/" + key.value())) : null;
            }
            // Older clients use the book controller's ordinary skewer fallback, not a structured CMD icon.
            if (!VersionHelper.isOrAbove1_21_4) return null;
            View current = view;
            if (current == null) return null;
            var raw = SkewerData.raw(stack);
            if (raw.isEmpty()) return null;
            var icon=Item.byId(Key.of("show:kaleidoscope_grilling/recipe_icon/custom"));if(icon==null)return null;
            String id = key.asString();
            var data = metadata(current, stack, id, heldStage(stack, id), raw);
            icon.setJavaComponent("minecraft:custom_model_data",Map.of("floats",List.of((float)data.shape,(float)data.source),"colors",data.colors));return icon;
        }catch(IllegalArgumentException invalid){report(invalid);return null;}
    }
    public Item display(ItemStack stack,int phase,int flips) {
        Key key = Items.key(stack);
        return display(stack, key, key.asString(), phase, flips);
    }
    private Item display(ItemStack stack, Key key, String id, int phase, int flips) {
        View current = view;
        if (current == null) return Item.byId(key);
        try {
            int stage = SkewerVisualRules.stage(phase, flips);
            Key composed = current.composed.get(id);
            if (composed == null) {
                String modelId = id;
                if (phase == 2) {
                    ItemStack custom = SkewerCompatApi.customCookedResult(stack);
                    if (!custom.isEmpty()) return ItemStackUtils.wrap(custom);
                    String cooked = plugin.skewers().cookedResult(id);
                    if (!cooked.isEmpty()) modelId = cooked;
                }
                var models = current.fixed.get(modelId);
                if (models != null) return Item.byId(models.get(phase == 2 ? 0 : stage));
                return Item.byId(modelId.equals(id) ? key : Key.of(modelId));
            }
            if (!VersionHelper.isOrAbove1_21_4) return Item.byId(key);
            var data = metadata(current, stack, id, stage, null);
            Item item = Item.byId(composed);
            if (item == null) return null;
            item.setJavaComponent("minecraft:custom_model_data", Map.of(
                    "floats", List.of((float) data.shape, (float) data.source), "colors", data.colors));
            return item;
        } catch (IllegalArgumentException invalid) {
            report(invalid);
            return Item.byId(key);
        }
    }
    private Data metadata(View current, ItemStack stack, String id, int stage, List<ItemStack> raw) {
        boolean failed = SkewerData.failedId(id);
        // Failed models have no GUI mask; don't force decoding unused raw data on cooked failures.
        if (!failed && raw == null) raw = SkewerData.raw(stack);
        var data = SkewerData.visualIngredients(stack, stage, id, raw);
        var ingredients = data.ingredients();
        int[] variants=SkewerData.variants(stack);
        int shape=SkewerVisualRules.state(id,ingredients.size(),variants);
        if(failed){
            int source=current.sources.getOrDefault(SkewerData.failedSource(stack),0);
            if(source==0&&shape==0){
                if(id.equals("kaleidoscope_grilling:dark_grilling"))source=current.sources.getOrDefault(DEFAULT_DARK_SOURCE,1);
                else if(id.equals("kaleidoscope_grilling:mysterious_skewer"))shape=DEFAULT_PREVIEW_SHAPE;
            }
            return new Data(shape,source,List.of());
        }
        List<int[]> palettes;
        int gui;
        int visibleCount=ingredients.size();
        if(visibleCount==0&&SkewerData.secretId(id)){
            shape=DEFAULT_PREVIEW_SHAPE;
            visibleCount=DEFAULT_SECRET_INGREDIENTS.size();
            palettes=DEFAULT_SECRET_INGREDIENTS.stream().map(ingredient->current.palettes.getOrDefault(ingredient,FALLBACK)).toList();
            gui=SkewerGui.state(DEFAULT_SECRET_INGREDIENTS,new int[0],visibleCount);
        }else{
            var rawIds = raw.stream().map(Items::id).toList();
            var visibleIds = ingredients == raw ? rawIds : ingredients.stream().map(Items::id).toList();
            palettes = visibleIds.stream().map(key -> current.palettes.getOrDefault(key, FALLBACK)).toList();
            // The second float selects a failure source only on failed items; assembled items use it for GUI masks.
            gui=SkewerGui.state(rawIds,variants,visibleCount);
        }
        return new Data(shape,gui,SkewerGui.colors(SkewerPalette.colors(palettes,stage,data.hasCooked()),visibleCount));
    }
}
