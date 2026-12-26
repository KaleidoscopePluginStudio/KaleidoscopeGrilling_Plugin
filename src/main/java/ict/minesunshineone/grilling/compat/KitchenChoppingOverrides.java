package ict.minesunshineone.grilling.compat;

import net.kaleidoscope.lib.plugin.RetainingSectionParser;

import net.kaleidoscope.cookery.recipe.*;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import java.nio.file.Path;
import java.util.*;

/** Apply the source mod's kitchen-namespace override while one recipe object is being constructed. */
public final class KitchenChoppingOverrides extends RetainingSectionParser {
    public record Profile(Key target,Key input,Key expected,Key result,int count,int stage,int expectedStage){ }
    private static final Key SOURCE_BEEF_RECIPE=Key.of("kaleidoscopecookery:chop_raw_cow_offal_from_beef");
    private static final Profile SOURCE_BEEF_OVERRIDE=new Profile(SOURCE_BEEF_RECIPE,Key.of("minecraft:beef"),
            Key.of("kaleidoscopecookery:raw_cow_offal"),Key.of("kaleidoscope_grilling:beef_chunks"),2,5,5);
    private static final List<String> SOURCE_BEEF_MODELS=java.util.stream.IntStream.range(0,5)
            .mapToObj(stage->"cb:block/custom/cook/block/chopping_board/raw_cow_offal/"+stage).toList();
    private final Map<Key,Profile> pending=new HashMap<>();
    private volatile Map<Key,Profile> profiles=Map.of();
    private boolean failed;
    @Override public Key type(){return Key.of("kaleidoscope_grilling:kitchen_chopping_overrides");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    private final LoadingStage stage=new LoadingStage("grilling kitchen chopping rules");
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return List.of();}
    @Override public int count(){return pending.size();}
    @Override public void preProcess(){pending.clear();clearIdToPath();failed=false;}
    @Override public void setErrorHandler(java.util.function.Consumer<ResourceException> handler){super.setErrorHandler(error->{failed=true;handler.accept(error);});}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data){
        int count=data.getInt("count",2),stage=data.getInt("stage",5),expectedStage=data.getInt("expected_stage",5);if(count<1||count>64||stage<1||stage>64||expectedStage<1||expectedStage>64)throw new IllegalArgumentException("Invalid kitchen chopping override bounds");
        var value=new Profile(data.getNonNullIdentifier("target"),data.getNonNullIdentifier("input"),data.getNonNullIdentifier("expected"),data.getNonNullIdentifier("result"),count,stage,expectedStage);if(pending.putIfAbsent(value.target,value)!=null)throw new IllegalArgumentException("Duplicate kitchen chopping target: "+value.target);
    }
    @Override public void postProcess(){if(!failed)profiles=Map.copyOf(pending);}
    public void clearProfiles(){pending.clear();profiles=Map.of();failed=false;}
    /** Keep rule publication and recipe construction in the kitchen's one loading task. */
    public ChoppingWrapper before(ConfigParser delegate){
        return new ChoppingWrapper(this, delegate);
    }

    /** Detachable pass-through wrapper so CraftEngine's permanent CONFIG_PARSER registry stays valid after disable. */
    public static final class ChoppingWrapper implements ConfigParser {
        private final Key type;
        private final ConfigParser delegate;
        private final String rulesSection;
        private final String[] sectionIds;
        private volatile KitchenChoppingOverrides rules;

        ChoppingWrapper(KitchenChoppingOverrides rules, ConfigParser delegate) {
            this.type = rules.type();
            this.delegate = delegate;
            this.rulesSection = rules.type().asString();
            List<String> ids = new ArrayList<>(List.of(delegate.sectionId()));
            ids.add(this.rulesSection);
            this.sectionIds = ids.toArray(String[]::new);
            this.rules = rules;
        }

        public synchronized void attach(KitchenChoppingOverrides next) {
            this.rules = next;
        }

        public synchronized void detach(KitchenChoppingOverrides expected) {
            if (expected == null || this.rules == expected) {
                KitchenChoppingOverrides previous = this.rules;
                this.rules = null;
                if (previous != null) {
                    previous.clearConfigs();
                    previous.clearIdToPath();
                    previous.clearProfiles();
                }
            }
        }

        @Override public Key type() { return this.type; }
        @Override public String[] sectionId() { return this.sectionIds.clone(); }
        @Override public LoadingStage loadingStage() { return this.delegate.loadingStage(); }
        @Override public List<LoadingStage> dependencies() { return this.delegate.dependencies(); }
        @Override public boolean async() { return this.delegate.async(); }
        @Override public boolean silentIfNotExists() { return this.delegate.silentIfNotExists(); }
        @Override public int count() {
            KitchenChoppingOverrides current = this.rules;
            return (current == null ? 0 : current.count()) + this.delegate.count();
        }
        @Override public void addConfig(net.momirealms.craftengine.core.pack.CachedConfigSection data) {
            if (data.config.path().split("#", 2)[0].equals(this.rulesSection)) {
                KitchenChoppingOverrides current = this.rules;
                if (current != null) {
                    current.addConfig(data);
                }
            } else {
                this.delegate.addConfig(data);
            }
        }
        @Override public void clearConfigs() {
            KitchenChoppingOverrides current = this.rules;
            if (current != null) {
                current.clearConfigs();
            }
            this.delegate.clearConfigs();
        }
        @Override public void setErrorHandler(java.util.function.Consumer<ResourceException> handler) {
            KitchenChoppingOverrides current = this.rules;
            if (current != null) {
                current.setErrorHandler(handler);
            }
            this.delegate.setErrorHandler(handler);
        }
        @Override public void preProcess() {
            KitchenChoppingOverrides current = this.rules;
            if (current != null) {
                current.preProcess();
            }
            this.delegate.preProcess();
        }
        @Override public void loadAll() {
            KitchenChoppingOverrides current = this.rules;
            if (current != null) {
                current.loadAll();
                current.postProcess();
            }
            this.delegate.loadAll();
        }
        @Override public void postProcess() {
            this.delegate.postProcess();
        }
    }
    public ChoppingBoardRecipe transform(ChoppingBoardRecipe recipe) {
        if (recipe == null) {
            return null;
        }
        Profile profile = this.profiles.get(recipe.id());
        if (profile == null) {
            return recipe;
        }
        if (!profile.input.equals(recipe.input())
                || profile.expectedStage != recipe.stage()
                || recipe.mode() != ChoppingMode.SINGLE
                || recipe.results().size() != 1
                || !recipe.extras().isEmpty()) {
            return recipe;
        }
        ChoppingResult old = recipe.results().getFirst();
        if (!old.key().equals(profile.expected)
                || !matchesBaseCount(profile, recipe.id(), recipe.values(), old.count())
                || old.weight() != 100) {
            return recipe;
        }
        return new ChoppingBoardRecipe(
                recipe.id(),
                recipe.input(),
                profile.stage,
                recipe.values(),
                recipe.mode(),
                List.of(new ChoppingResult(profile.result, profile.count, 100)),
                recipe.extras()
        );
    }

    private static boolean matchesBaseCount(Profile profile, Key recipeId, List<String> values, int count) {
        // Old CE packs shipped two; source Kitchen ships three. Only the exact base recipe
        // and default Grilling contract gain the three-count match, not arbitrary operator edits.
        return count == 2 || (count == 3
                && SOURCE_BEEF_OVERRIDE.equals(profile)
                && SOURCE_BEEF_RECIPE.equals(recipeId)
                && SOURCE_BEEF_MODELS.equals(values));
    }
}
