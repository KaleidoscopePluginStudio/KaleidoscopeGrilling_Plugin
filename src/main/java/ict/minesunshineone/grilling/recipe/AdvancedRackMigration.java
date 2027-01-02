package ict.minesunshineone.grilling.recipe;

import ict.minesunshineone.grilling.item.AdvancedRackData;
import net.kaleidoscope.lib.util.AtomicFiles;
import org.bukkit.configuration.ConfigurationSection;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Preserve the old GUI and its data key; only new placement uses nine classified cells. */
public final class AdvancedRackMigration {
    private AdvancedRackMigration(){ }
    public static int apply(Path pack) throws IOException {
        Path root=pack.toRealPath(),logical=root.resolve("configuration/furniture/decorations.yml");if(!Files.exists(logical))return 0;
        Path file=logical.toRealPath();if(!file.startsWith(root))throw new IOException("Rack migration points outside pack");
        byte[] original=Files.readAllBytes(file);var yaml=net.kaleidoscope.lib.util.CeYaml.load(new String(original,StandardCharsets.UTF_8));
        String item="items."+AdvancedRackData.ID;var behavior=yaml.getConfigurationSection(item+".behavior");
        if(behavior==null||yaml.contains(item+".behaviors")||!type(behavior.getString("type",""),"furniture_item"))return 0;
        var furniture=behavior.getConfigurationSection("furniture");if(furniture==null||!type(furniture.getString("behavior.type",""),"simple_storage_furniture"))return 0;
        String target="furniture."+AdvancedRackData.ID;
        if(yaml.contains(target)&&!Objects.equals(value(yaml.get(target)),value(furniture)))throw new IOException("Conflicting old rack furniture; original retained");
        yaml.set(target,value(furniture));yaml.set(item+".behavior",Map.of("type",AdvancedRackData.ID));
        byte[] next=yaml.saveToString().getBytes(StandardCharsets.UTF_8);
        if(AtomicFiles.migrateFile(root,file,original,next,"pre-advanced-rack",ApplianceMigration.stockHashes())==null)
            throw new IOException("Rack configuration changed during migration");
        return 1;
    }
    private static boolean type(String value,String expected){return value.equals(expected)||value.equals("craftengine:"+expected);}
    private static Object value(Object object){if(object instanceof ConfigurationSection section)return value(section.getValues(false));if(object instanceof Map<?,?> map){var result=new LinkedHashMap<String,Object>();map.forEach((key,item)->result.put(key.toString(),value(item)));return result;}if(object instanceof List<?> list)return list.stream().map(AdvancedRackMigration::value).collect(java.util.stream.Collectors.toCollection(ArrayList::new));return object;}
}
