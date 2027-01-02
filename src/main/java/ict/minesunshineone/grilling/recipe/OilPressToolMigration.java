package ict.minesunshineone.grilling.recipe;

import net.kaleidoscope.lib.util.AtomicFiles;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.nodes.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Only the five literal defaults are upgraded; customized and explicitly empty lists remain authoritative. */
public final class OilPressToolMigration {
    private static final Set<String> LEGACY=Set.of("minecraft:blackstone","minecraft:cobbled_deepslate","minecraft:cobblestone","minecraft:deepslate","minecraft:stone");
    private OilPressToolMigration(){ }
    public static boolean apply(Path file)throws IOException{
        if(!Files.exists(file))return false;
        if(Files.size(file)>8_388_608)throw new IOException("Oversized oil press configuration; original retained");
        byte[] original=Files.readAllBytes(file);String text=new String(original,StandardCharsets.UTF_8);
        var options=new LoaderOptions();options.setAllowDuplicateKeys(false);options.setProcessComments(true);options.setCodePointLimit(8_388_608);
        var dump=new DumperOptions();dump.setProcessComments(true);
        var yaml=new Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(options),new org.yaml.snakeyaml.representer.Representer(dump),dump,options);
        Node root;
        try{yaml.load(text);root=yaml.compose(new StringReader(text));}catch(org.yaml.snakeyaml.error.YAMLException error){throw new IOException("Invalid oil press configuration; original retained",error);}
        if(!(root instanceof MappingNode map))return false;
        SequenceNode list=null;
        for(var entry:map.getValue())if(entry.getKeyNode() instanceof ScalarNode key&&key.getValue().equals("press-stones")&&entry.getValueNode() instanceof SequenceNode value)list=value;
        if(list==null||list.getValue().size()!=LEGACY.size())return false;
        var values=new HashSet<String>();for(Node node:list.getValue()){if(!(node instanceof ScalarNode value)||!value.getTag().equals(Tag.STR))return false;values.add(value.getValue());}
        if(!values.equals(LEGACY))return false;
        var replacement=new ScalarNode(Tag.STR,"#kaleidoscope_grilling:press_stones",null,null,DumperOptions.ScalarStyle.SINGLE_QUOTED);
        var comments=list.getValue().stream().flatMap(node->node.getBlockComments()==null?java.util.stream.Stream.empty():node.getBlockComments().stream()).toList();
        if(!comments.isEmpty())replacement.setBlockComments(comments);
        var upgraded=new SequenceNode(Tag.SEQ,List.of(replacement),list.getFlowStyle());upgraded.setBlockComments(list.getBlockComments());upgraded.setInLineComments(list.getInLineComments());upgraded.setEndComments(list.getEndComments());
        for(int i=0;i<map.getValue().size();i++){var entry=map.getValue().get(i);if(entry.getKeyNode() instanceof ScalarNode key&&key.getValue().equals("press-stones"))map.getValue().set(i,new NodeTuple(entry.getKeyNode(),upgraded));}
        var output=new StringWriter();yaml.serialize(root,output);
        if(AtomicFiles.migrateFile(null,file.toAbsolutePath(),original,output.toString().getBytes(StandardCharsets.UTF_8),"pre-press-tags")==null)
            throw new IOException("Oil press configuration changed during migration");
        return true;
    }
}
