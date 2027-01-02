package ict.minesunshineone.grilling.worldgen;

import net.kaleidoscope.lib.plugin.RetainingSectionParser;

import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.pack.Pack;
import net.momirealms.craftengine.core.plugin.CraftEngine;
import net.momirealms.craftengine.core.plugin.config.*;
import net.momirealms.craftengine.core.plugin.config.lifecycle.*;
import net.momirealms.craftengine.core.util.Key;
import org.bukkit.*;
import org.bukkit.block.data.Ageable;
import org.bukkit.event.*;
import org.bukkit.event.world.*;
import org.bukkit.persistence.PersistentDataType;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Observe generation without writing its region; commit CE blocks later on the loaded chunk's owner. */
public final class FortressWartReplacement extends RetainingSectionParser implements Listener,AutoCloseable {
    private static final NamespacedKey RECORD=new NamespacedKey("kaleidoscope_grilling","fortress_wart_pending");
    private static final NamespacedKey CURSOR=new NamespacedKey("kaleidoscope_grilling","fortress_wart_cursor");
    private static final NamespacedKey OBSERVER=new NamespacedKey("kaleidoscope_grilling","fortress_wart_observer");
    private record Rules(Key structure,Key crop,int percentage,int budget,List<Integer> ages) { }
    private record ChunkKey(UUID world,int x,int z) { }
    private static final class Observed {
        final Rules rules;final Set<FortressWartRules.Position> positions=ConcurrentHashMap.newKeySet();
        final long createdNanos=System.nanoTime();
        volatile FortressWartRules.Box bounds;
        Observed(Rules rules){this.rules=rules;}
    }
    private static final int MAX_OBSERVED=4096;
    private static final long OBSERVED_TTL_NANOS=5L*60L*1_000_000_000L;
    private static final List<LoadingStage> DEPENDENCIES = List.of(LoadingStages.BLOCK);
    private final AddonPlugin plugin;
    private final long activation;
    private final LoadingStage stage=new LoadingStage("grilling fortress wart replacement");
    private final Map<ChunkKey,Observed> observed=new ConcurrentHashMap<>();
    private final Map<ChunkKey,Job> jobs=new ConcurrentHashMap<>();
    private final Set<ChunkKey> reported=ConcurrentHashMap.newKeySet();
    private final ThreadLocal<FortressWartRules.Budget> budget=ThreadLocal.withInitial(FortressWartRules.Budget::new);
    private volatile Rules rules;
    private Rules pending;
    private volatile boolean closed;
    private final java.util.concurrent.atomic.AtomicBoolean boundsFailure=new java.util.concurrent.atomic.AtomicBoolean();
    public FortressWartReplacement(AddonPlugin plugin) {
        this.plugin=plugin;activation=plugin.activation();
        String boundsUnavailable=NativeFortressBounds.unavailableReason();
        if(boundsUnavailable!=null){plugin.getLogger().warning("Native fortress bounds unavailable ("+boundsUnavailable+"); using structure-event candidate fallback.");}
        Bukkit.getPluginManager().registerEvents(this,plugin);
    }
    @Override public Key type(){return Key.of("kaleidoscope_grilling:fortress_wart_replacement");}
    @Override public String[] sectionId(){return new String[]{type().asString()};}
    @Override public LoadingStage loadingStage(){return stage;}
    @Override public List<LoadingStage> dependencies(){return closed?List.of():DEPENDENCIES;}
    @Override public int count(){return pending==null?0:1;}
    @Override public void preProcess(){pending=null;clearIdToPath();}
    @Override protected void parseSection(Pack pack,Path path,Key id,ConfigSection data) {
        if(closed)return;if(pending!=null)throw new IllegalArgumentException("Expected one fortress replacement profile");
        var ages=data.getList("age_mapping",value->value.getAsInt());int percentage=data.getInt("percentage",25),limit=data.getInt("blocks_per_tick",2048);
        if(percentage<0||percentage>100||limit<1)throw new IllegalArgumentException("Invalid fortress percentage/work budget");
        Key crop=data.getNonNullIdentifier("replacement");new FortressWartRules.Plan(crop.asString(),ages,List.of());states(crop,ages);
        pending=new Rules(data.getNonNullIdentifier("structure"),crop,percentage,limit,List.copyOf(ages));
    }
    @Override public void postProcess() {
        if(closed)return;
        if(loadFailed()){plugin.getLogger().warning("Fortress replacement reload failed; retaining previous rules.");return;}
        rules=pending;
        if(rules==null){for(Job job:jobs.values())job.stop();return;}
        resumePending();
    }

    // Keep persisted plans and cursors while paused. A config-only reload does not reparse CE profiles.
    public void resumePending() {
        if (rules == null || !enabled()) return;
        SafeScheduler.runGlobal(plugin, () -> {
            if (!enabled()) {
                return;
            }
            for (World world : Bukkit.getWorlds()) {
                if (world.getEnvironment() != World.Environment.NETHER) {
                    continue;
                }
                for (Chunk chunk : world.getLoadedChunks()) {
                    queue(world, chunk.getX(), chunk.getZ());
                }
            }
        });
    }
    private boolean active(){return !closed&&plugin.isEnabled()&&plugin.activation()==activation;}
    private boolean enabled(){return active() && plugin.features().enabled("fortress-wart-replacement");}
    @EventHandler(priority=EventPriority.HIGHEST)
    public void generated(AsyncStructureGenerateEvent event) {
        Rules current=rules;
        if(!enabled()||current==null||event.getCause()!=AsyncStructureGenerateEvent.Cause.WORLD_GENERATION||event.getWorld().getEnvironment()!=World.Environment.NETHER
                ||!event.getStructure().getKey().asString().equals(current.structure.asString()))return;
        var key=new ChunkKey(event.getWorld().getUID(),event.getChunkX(),event.getChunkZ());
        // Keep candidate capture as a fallback for generation contexts unsupported by the bounded native observer.
        event.setBlockTransformer(OBSERVER,(region,x,y,z,state,phase)->{
            if(!enabled()||state.getType()!=Material.NETHER_WART||x>>4!=key.x||z>>4!=key.z)return state;
            pruneObserved();
            var batch=observed.computeIfAbsent(key,ignored->new Observed(current));var pos=new FortressWartRules.Position(x,y,z);
            if(FortressWartRules.selected(pos,batch.rules.percentage))batch.positions.add(pos);
            if(!active())observed.remove(key,batch);
            return state;
        });
    }
    private void pruneObserved() {
        if (observed.size() < MAX_OBSERVED) return;
        long cutoff = System.nanoTime() - OBSERVED_TTL_NANOS;
        observed.entrySet().removeIf(entry -> entry.getValue().createdNanos < cutoff);
    }
    public void decoration(Object[] context) {
        Rules current=rules;if(!enabled()||current==null||current.percentage==0||!NativeFortressBounds.isAvailable())return;
        try {
            var origin=LocationUtils.fromBlockPos(context[1]);int x=origin.x()>>4,z=origin.z()>>4;
            var capture=NativeFortressBounds.capture(context[0],x,z,current.structure);
            if(capture==null||capture.bounds()==null||!enabled())return;
            var key=new ChunkKey(capture.world().getUID(),x,z);
            pruneObserved();
            observed.compute(key,(ignored,previous)->{
                var batch=previous==null?new Observed(current):previous;
                batch.bounds=batch.bounds==null?capture.bounds():batch.bounds.union(capture.bounds());return batch;
            });
            if(!active())observed.remove(key);
        }catch(ReflectiveOperationException|RuntimeException failure) {
            if(boundsFailure.compareAndSet(false,true))plugin.getLogger().log(java.util.logging.Level.SEVERE,"Fortress bounds observation unavailable; retaining structure-event candidate fallback",failure);
        }
    }
    @EventHandler
    public void loaded(ChunkLoadEvent event) {
        World world = event.getWorld();
        if (world.getEnvironment() != World.Environment.NETHER) {
            return;
        }
        Chunk chunk = event.getChunk();
        int x = chunk.getX();
        int z = chunk.getZ();
        // Fast-exit on normal Nether chunks that have neither a persisted record nor an observed generation batch.
        if (Bukkit.isOwnedByCurrentRegion(world, x, z)
                && !chunk.getPersistentDataContainer().has(RECORD)
                && (observed.isEmpty() || !observed.containsKey(new ChunkKey(world.getUID(), x, z)))) {
            return;
        }
        queue(world, x, z);
    }

    private void queue(World world, int x, int z) {
        if (world.getEnvironment() != World.Environment.NETHER) {
            return;
        }
        if (enabled() || observed.containsKey(new ChunkKey(world.getUID(), x, z))) {
            SafeScheduler.runRegion(plugin, world, x, z, () -> bind(world, x, z, true));
        }
    }
    private static boolean owned(World world,int x,int z){return Bukkit.isOwnedByCurrentRegion(world,x,z)&&world.isChunkLoaded(x,z);}
    private void bind(World world,int x,int z,boolean start) {
        var key=new ChunkKey(world.getUID(),x,z);
        // A generation pass that started before the switch changed may still need to persist its batch.
        if(!active()||(!enabled()&&!observed.containsKey(key))||!owned(world,x,z)||jobs.containsKey(key))return;
        Chunk chunk=world.getChunkAt(x,z);var data=chunk.getPersistentDataContainer();
        try {
            byte[] record=data.get(RECORD,PersistentDataType.BYTE_ARRAY);Observed batch=observed.remove(key);
            if(record==null&&batch!=null&&(batch.bounds!=null||!batch.positions.isEmpty())) {
                FortressWartRules.Plan plan;
                if(batch.bounds!=null)plan=new FortressWartRules.Plan(batch.rules.crop.asString(),batch.rules.ages,List.of(),batch.bounds,batch.rules.percentage);
                else {
                    var positions=batch.positions.stream().sorted(Comparator.comparingInt(FortressWartRules.Position::x).thenComparingInt(FortressWartRules.Position::z).thenComparingInt(FortressWartRules.Position::y)).toList();
                    plan=new FortressWartRules.Plan(batch.rules.crop.asString(),batch.rules.ages,positions);
                }
                record=FortressWartRules.encode(plan);
                data.set(RECORD,PersistentDataType.BYTE_ARRAY,record);data.set(CURSOR,PersistentDataType.INTEGER,0);
            }
            if(record==null||!start||rules==null||!enabled())return;
            var plan=FortressWartRules.decode(record,x,z,world.getMinHeight(),world.getMaxHeight());Key.of(plan.crop());
            int cursor=data.getOrDefault(CURSOR,PersistentDataType.INTEGER,0);
            if(cursor<0||cursor>plan.size())throw new IOException("Invalid fortress progress cursor");
            var job=new Job(key,world,plan,cursor);
            if(jobs.putIfAbsent(key,job)!=null)return;
            if(!enabled()){jobs.remove(key,job);return;}
            ScheduledTask scheduled=SafeScheduler.runRegionAtFixedRate(plugin,world,x,z,tick->job.tick(),1L,1L);
            if(scheduled==null){jobs.remove(key,job);return;}
            job.task=scheduled;
            if(!enabled()){job.stop();}
        }catch(IOException|IllegalArgumentException invalid){if(reported.add(key))plugin.getLogger().log(java.util.logging.Level.WARNING,"Invalid fortress replacement data; retained chunk data at "+x+","+z,invalid);}
    }
    private static ImmutableBlockState[] states(Key id,List<Integer> ages) {
        var block=CraftEngineBlocks.byId(id);if(block==null)throw new IllegalArgumentException("Missing fortress crop: "+id);
        var state=block.defaultState();
        var stage=state.<String>getProperty("stage");
        if(stage!=null) {
            var result=new ImmutableBlockState[4];
            for(int i=0;i<4;i++) {
                int age=ages.get(i);
                String name=age>=5?(age+"_red"):Integer.toString(age);
                if(!stage.possibleValues().contains(name))throw new IllegalArgumentException("Fortress crop missing stage: "+name);
                result[i]=state.with(stage,name);
            }
            return result;
        }
        var age=state.<Integer>getProperty("age");var red=state.<Boolean>getProperty("red_variant");
        if(age==null||red==null)throw new IllegalArgumentException("Fortress crop requires stage or age/red_variant");
        var result=new ImmutableBlockState[4];for(int i=0;i<4;i++)result[i]=state.with(age,ages.get(i)).with(red,true);return result;
    }
    private final class Job {
        final ChunkKey key;final World world;final FortressWartRules.Plan plan;int cursor;volatile ScheduledTask task;
        private ImmutableBlockState[] cachedStates;
        private long cachedGeneration=Long.MIN_VALUE;
        Job(ChunkKey key,World world,FortressWartRules.Plan plan,int cursor){this.key=key;this.world=world;this.plan=plan;this.cursor=cursor;}
        private ImmutableBlockState[] resolveStates() {
            long gen = plugin.contentGeneration();
            if (cachedStates == null || cachedGeneration != gen) {
                cachedStates = states(Key.of(plan.crop()), plan.ages());
                cachedGeneration = gen;
            }
            return cachedStates;
        }
        void tick() {
            Rules currentRules=rules;
            if(!enabled()||currentRules==null||jobs.get(key)!=this||!owned(world,key.x,key.z)){stop();return;}
            if(CraftEngine.instance().isReloading()||CraftEngine.instance().isEnabling())return;
            int count=budget.get().take(currentRules.budget,plan.size()-cursor,()->(int)world.getGameTime());
            if(count==0&&cursor<plan.size())return;
            Chunk chunk=world.getChunkAt(key.x,key.z);
            var data=chunk.getPersistentDataContainer();
            int before=cursor;
            try {
                var replacements=resolveStates();
                for(int checked=0;checked<count;checked++) {
                    if((checked&63)==0&&(!enabled()||!owned(world,key.x,key.z)||CraftEngine.instance().isReloading()))break;
                    var pos=plan.position(cursor);
                    if(!plan.selected(pos)){cursor++;continue;}
                    var block=chunk.getBlock(pos.x()&15,pos.y(),pos.z()&15);
                    if(block.getType()==Material.NETHER_WART&&block.getBlockData() instanceof Ageable age) {
                        if(!enabled()||!owned(world,key.x,key.z)||CraftEngine.instance().isReloading())break;
                        // Source flag 2 updates clients without cascading neighbor physics; CE owns chunk persistence.
                        if(!CraftEngineBlocks.place(block.getLocation(),replacements[age.getAge()],2,false,false)) {
                            if(reported.add(key))plugin.getLogger().warning("CE refused fortress replacement; retaining pending chunk batch at "+key.x+","+key.z);
                            stop();break;
                        }
                    }
                    cursor++;
                }
            }catch(RuntimeException failure){if(reported.add(key))plugin.getLogger().log(java.util.logging.Level.WARNING,"Fortress replacement paused; chunk batch retained",failure);stop();}
            finally {
                if(owned(world,key.x,key.z)) {
                    if(cursor==plan.size()){data.remove(RECORD);data.remove(CURSOR);stop();}
                    else if(cursor!=before)data.set(CURSOR,PersistentDataType.INTEGER,cursor);
                }
            }
        }
        void stop(){jobs.remove(key,this);if(task!=null)task.cancel();}
    }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unloading(ChunkUnloadEvent event) {
        World world = event.getWorld();
        if (world.getEnvironment() != World.Environment.NETHER) {
            return;
        }
        Chunk chunk = event.getChunk();
        ChunkKey key = new ChunkKey(world.getUID(), chunk.getX(), chunk.getZ());
        bind(world, chunk.getX(), chunk.getZ(), false);
        Job job = jobs.remove(key);
        if (job != null) {
            job.stop();
        }
        reported.remove(key);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void worldUnloaded(WorldUnloadEvent event) {
        UUID id=event.getWorld().getUID();observed.keySet().removeIf(key->key.world.equals(id));
        for(var entry:jobs.entrySet())if(entry.getKey().world.equals(id))entry.getValue().stop();reported.removeIf(key->key.world.equals(id));
    }
    @Override public void close(){closed=true;HandlerList.unregisterAll(this);for(Job job:jobs.values())job.stop();observed.clear();reported.clear();}
}
