package ict.minesunshineone.grilling.recipe;

import ict.minesunshineone.grilling.GrillingKeys;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.plugin.RetainingSectionParser;
import net.kaleidoscope.lib.recipe.AvailableIngredients;
import net.kaleidoscope.lib.recipe.FluidContainers;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStage;
import net.momirealms.craftengine.core.plugin.config.lifecycle.LoadingStages;
import net.momirealms.craftengine.core.util.Key;

public final class VatFluids extends RetainingSectionParser {
    public record Container(String filled, String empty, String fluid, int amount, OilPotState.Type oil,
                            String surface, boolean glowing, boolean lavaSound) implements FluidContainers.Container { }
    private final AddonPlugin plugin;
    private final LoadingStage stage = new LoadingStage("grilling vat fluid containers");
    private final List<Container> pending = new ArrayList<>();
    private volatile FluidContainers<Container> containers = new FluidContainers<>(List.of());
    private FluidContainers.Provider provider;
    private List<FluidContainers.Mapping> prepared;
    private volatile List<FluidContainers.Mapping> oils = List.of();

    public VatFluids(AddonPlugin plugin) { this.plugin = plugin; }
    @Override public Key type() { return Key.of("kaleidoscope_grilling:vat_fluids"); }
    @Override public String[] sectionId() { return new String[]{type().asString()}; }
    @Override public LoadingStage loadingStage() { return stage; }
    @Override public List<LoadingStage> dependencies() { return List.of(LoadingStages.ITEM); }
    @Override public int count() { return pending.size(); }
    @Override public void preProcess() { pending.clear(); clearIdToPath(); prepared = null; }
    @Override protected void parseSection(Pack pack, Path path, Key id, ConfigSection data) {
        int amount = data.getInt("amount", 1000);
        if (amount < 1 || amount > VatTank.CAPACITY) throw new IllegalArgumentException("Invalid vat container volume");
        pending.add(new Container(id.asString(), data.getNonNullIdentifier("empty").asString(), data.getNonNullIdentifier("fluid").asString(), amount,
                OilPotState.Type.of(data.getString("oil_type", "")), data.getNonNullIdentifier("surface").asString(), data.getBoolean("glowing", false), data.getBoolean("lava_sound", false)));
    }

    @Override protected void validateSnapshot() {
        for (Container value : pending) {
            for (String id : List.of(value.filled, value.empty, value.surface)) {
                if (Items.create(id, 1) == null) throw new IllegalArgumentException("Unregistered vat container/surface: " + id);
            }
        }
        prepared = oilMappings(pending);
    }

    public synchronized AutoCloseable shareOils() {
        if (provider != null) return provider;
        provider = FluidContainers.register(plugin);
        provider.replace(oils);
        return provider;
    }

    // Water, lava and third-party vat mappings are local. Export only our own liquid oils.
    static List<FluidContainers.Mapping> oilMappings(List<Container> values) {
        return values.stream().filter(c -> c.oil != OilPotState.Type.FAT && c.filled.startsWith(GrillingKeys.PREFIX))
                .map(c -> new FluidContainers.Mapping(c.fluid, c.filled, c.empty, c.amount, switch (c.oil) {
                    case CANOLA -> "菜籽油";
                    case SECRET_CHILI -> "秘制红油";
                    case PREMIUM_CHILI -> "特级红油";
                    default -> c.fluid;
                }, switch (c.oil) {
                    case CANOLA -> 0xE3B62E;
                    case SECRET_CHILI -> 0xB73013;
                    case PREMIUM_CHILI -> 0xFF5C16;
                    default -> 0x80B8D4;
                })).toList();
    }

    @Override public synchronized void postProcess() {
        if (prepared == null) {
            plugin.getLogger().warning("CE vat reload failed; retaining previous fluid definitions.");
            // CE may have removed items even though this parser retained its previous snapshot.
            var items = AvailableIngredients.ce(ignored -> List.of());
            oils = oilMappings(all()).stream().filter(c -> c.available(items)).toList();
        } else {
            oils = prepared;
            containers = new FluidContainers<>(pending);
        }
        if (provider != null) provider.replace(oils);
    }

    public String sharingStatus() { return oils.size() + " 种"; }
    public Container filled(String id) { return containers.filled(id); }
    public Container empty(String id, String fluid, int amount) { return containers.empty(id, fluid, amount); }
    public Container fluid(String fluid) { return containers.byFluid(fluid); }
    public List<Container> all() { return containers.all(); }
}
