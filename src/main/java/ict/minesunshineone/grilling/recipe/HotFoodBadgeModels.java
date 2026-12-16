package ict.minesunshineone.grilling.recipe;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Decorate completed item definitions before CE validation, obfuscation, ZIP and hosting. */
public final class HotFoodBadgeModels {
    public static final String MODEL="kaleidoscope_grilling:item/ported/hot_food_badge",MARKER="kaleidoscope_grilling:hot_badge";
    public static final String PREDICATE="{PublicBukkitValues:{\""+MARKER+"\":1b}}";
    private static final Gson JSON = new Gson();
    private static final java.util.regex.Pattern SPRITE = java.util.regex.Pattern.compile("[a-z0-9_]+");
    private static final java.util.regex.Pattern CUSTOM_MODEL = java.util.regex.Pattern.compile(
            "[a-z0-9_-][a-z0-9_.-]*:[a-z0-9_-][a-z0-9_./-]*");
    private HotFoodBadgeModels(){ }
    public static JsonObject wrap(JsonObject source){
        // shortcut: vanilla cuboid submodels inherit item foil; isolating badge glint needs a client rendering path.
        if(!source.has("model")||!source.get("model").isJsonObject())throw new IllegalArgumentException("Invalid item model definition");
        if(decorated(source.getAsJsonObject("model")))return source;
        var result=source.deepCopy();var badge=new JsonObject();badge.addProperty("type","minecraft:model");badge.addProperty("model",MODEL);
        var empty=new JsonObject();empty.addProperty("type","minecraft:empty");
        var hot=new JsonObject();hot.addProperty("type","minecraft:condition");hot.addProperty("property","minecraft:component");hot.addProperty("predicate","minecraft:custom_data");hot.addProperty("value",PREDICATE);hot.add("on_true",badge);hot.add("on_false",empty);
        var gui=new JsonObject();gui.addProperty("type","minecraft:select");gui.addProperty("property","minecraft:display_context");var entry=new JsonObject();entry.addProperty("when","gui");entry.add("model",hot);var cases=new JsonArray();cases.add(entry);gui.add("cases",cases);gui.add("fallback",empty);
        var children=new JsonArray();children.add(result.get("model"));children.add(gui);var composite=new JsonObject();composite.addProperty("type","minecraft:composite");composite.add("models",children);result.add("model",composite);return result;
    }
    private static boolean decorated(JsonElement node){
        if(node.isJsonObject()){
            var object=node.getAsJsonObject();
            if(object.has("property")&&object.has("predicate")&&object.has("value")&&object.has("on_true")
                    &&(new JsonPrimitive("minecraft:component").equals(object.get("property"))||new JsonPrimitive("component").equals(object.get("property")))
                    &&(new JsonPrimitive("minecraft:custom_data").equals(object.get("predicate"))||new JsonPrimitive("custom_data").equals(object.get("predicate")))
                    &&new JsonPrimitive(PREDICATE).equals(object.get("value")))return true;
            for(var entry:object.entrySet())if(decorated(entry.getValue()))return true;
        }else if(node.isJsonArray())for(var child:node.getAsJsonArray())if(decorated(child))return true;
        return false;
    }
    public static void apply(Path root, Set<String> vanillaFoods, Set<String> cookedModels,
                             Map<String, byte[]> assets) throws IOException {
        root = root.toRealPath();
        for (var entry : assets.entrySet()) {
            Path file = root.resolve(entry.getKey()).normalize();
            if (!file.startsWith(root)) throw new IOException("Invalid badge asset path");
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) Files.write(file, entry.getValue());
        }
        // Only plain edible item sprites need a fallback. Never synthesize custom models or
        // let an arbitrary recipe result opt a non-food minecraft model into decoration.
        Map<String, String> targets = new HashMap<>();
        for (String name : vanillaFoods) {
            if (SPRITE.matcher(name).matches()) targets.put("minecraft/items/" + name + ".json", name);
        }
        for (String id : cookedModels) {
            if (id == null || id.startsWith("minecraft:") || id.contains("..")
                    || !CUSTOM_MODEL.matcher(id).matches()) continue;
            targets.put(id.replace(":", "/items/") + ".json", null);
        }
        decorate(root.resolve("assets"), targets, true);
        // Existing overlay definitions take precedence over the base; do not create shadows.
        try (var children = Files.list(root)) {
            for (Path child : children.filter(Files::isDirectory).toList()) {
                Path overlay = child.resolve("assets");
                if (Files.isDirectory(overlay)) decorate(overlay, targets, false);
            }
        }
    }

    private static void decorate(Path assets, Map<String, String> targets, boolean base) throws IOException {
        for (var target : targets.entrySet()) {
            Path file = assets.resolve(target.getKey());
            String sprite = target.getValue();
            try {
                JsonObject original;
                if (Files.isRegularFile(file)) {
                    original = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                } else if (base && sprite != null && !Files.exists(file)) {
                    var model = new JsonObject();
                    model.addProperty("type", "minecraft:model");
                    model.addProperty("model", "minecraft:item/" + sprite);
                    original = new JsonObject();
                    original.add("model", model);
                    Files.createDirectories(file.getParent());
                } else continue;
                var updated = wrap(original);
                if (updated != original) Files.writeString(file, JSON.toJson(updated), StandardCharsets.UTF_8);
            } catch (RuntimeException error) {
                throw new IOException("Cannot decorate item model " + file, error);
            }
        }
    }
}
