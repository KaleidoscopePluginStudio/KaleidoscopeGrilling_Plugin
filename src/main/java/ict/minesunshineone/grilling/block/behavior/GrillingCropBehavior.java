package ict.minesunshineone.grilling.block.behavior;

import net.kaleidoscope.lib.recipe.CropSettings;
import ict.minesunshineone.grilling.crop.CropRules;
import ict.minesunshineone.grilling.crop.PepperNative;
import ict.minesunshineone.grilling.crop.PlantNeighborhoods;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import net.kaleidoscope.lib.compat.BlockGrowCompat;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.block.behavior.BukkitBlockBehavior;
import net.momirealms.craftengine.bukkit.block.behavior.CropBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.BlockStateUtils;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.bukkit.util.ParticleUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.item.ItemKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigConstants;
import net.momirealms.craftengine.core.plugin.config.ConfigKeys;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.plugin.context.ContextHolder;
import net.momirealms.craftengine.core.plugin.context.SimpleContext;
import net.momirealms.craftengine.core.plugin.context.number.NumberProvider;
import net.momirealms.craftengine.core.plugin.context.parameter.DirectContextParameters;
import net.momirealms.craftengine.core.util.ItemUtils;
import net.momirealms.craftengine.core.util.VersionHelper;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.Vec3d;
import net.momirealms.craftengine.core.world.Vec3i;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.core.BlockPosProxy;
import net.momirealms.craftengine.proxy.minecraft.core.Vec3iProxy;
import net.momirealms.craftengine.proxy.minecraft.core.particles.ParticleTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BlocksProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BonemealSourceProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.BonemealableBlockProxy;
import org.bukkit.*;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.entity.Ravager;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.block.BlockPhysicsEvent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

public final class GrillingCropBehavior extends BukkitBlockBehavior implements RandomTickBlock, BonemealableBlock {
    private static final List<String> FOLDED_STAGES = List.of("0", "1", "2", "3", "4", "5", "5_red", "6", "6_red", "7", "7_red");
    private static final String[] IS_BONE_MEAL_TARGET = ConfigKeys.of("is_bone_meal_target");
    private static final String[] AGE_BONUS = ConfigKeys.of("bone_meal_age_bonus");

    private final Property<Integer> age;
    private final Property<Boolean> red;
    private final Property<String> stage;
    private final boolean supportsSoulSand;
    private final boolean isBoneMealTarget;
    private final NumberProvider boneMealBonus;
    private final CropBlockBehavior bonemeal;
    private final KaleidoscopeGrillingPlugin plugin;
    private static final MethodHandle DESTROY = resolveDestroy();

    public GrillingCropBehavior(BlockDefinition block, ConfigSection section, KaleidoscopeGrillingPlugin plugin) {
        super(block);
        this.plugin = plugin;
        section = CropSettings.of(block).growthSection(section);
        Property<String> folded = BlockBehaviorFactory.getOptionalProperty(block, "stage", String.class);
        if (folded != null) {
            if (!folded.possibleValues().containsAll(FOLDED_STAGES)) {
                throw new IllegalArgumentException("Folded grilling crops require stages " + FOLDED_STAGES);
            }
            this.stage = folded;
            this.age = null;
            this.red = null;
            this.supportsSoulSand = true;
            this.isBoneMealTarget = section.getBoolean(IS_BONE_MEAL_TARGET, true);
            this.boneMealBonus = section.getNumber(AGE_BONUS, ConfigConstants.CONSTANT_ONE);
            this.bonemeal = null;
        } else {
            this.stage = null;
            this.age = BlockBehaviorFactory.getProperty(section.path(), block, "age", Integer.class);
            if (!(this.age instanceof net.momirealms.craftengine.core.block.property.IntegerProperty range) || range.min != 0 || range.max != 7)
                throw new IllegalArgumentException("Grilling crops require age 0..7");
            this.red = BlockBehaviorFactory.getOptionalProperty(block, "red_variant", Boolean.class);
            this.supportsSoulSand = this.red != null;
            this.isBoneMealTarget = true;
            this.boneMealBonus = null;
            this.bonemeal = CropBlockBehavior.FACTORY.create(block, section);
        }
    }

    public int getAge(ImmutableBlockState state) {
        if (stage != null) return stageAge(state.get(stage));
        return state.get(age);
    }

    public static int growthAge(ImmutableBlockState state) {
        var crop = state.behavior().getFirst(GrillingCropBehavior.class);
        return crop == null ? -1 : crop.getAge(state);
    }

    public static ImmutableBlockState resetAfterSickle(ImmutableBlockState state) {
        var crop = state.behavior().getFirst(GrillingCropBehavior.class);
        if (crop == null) return null;
        // Preserve unrelated state fields; folded variants have only one legal seedling state.
        int reset = CropSettings.of(state).reset(true, 0, 7);
        return crop.stage == null ? state.with(crop.age, reset) : state.with(crop.stage, stageName(reset, crop.isRed(state)));
    }

    private boolean isRed(ImmutableBlockState state) {
        if (stage != null) return state.get(stage).endsWith("_red");
        return red != null && state.get(red);
    }

    private ImmutableBlockState stateFor(int targetAge, boolean targetRed) {
        if (stage != null) return blockDefinition.defaultState().with(stage, stageName(targetAge, targetRed));
        if (red != null) return blockDefinition.defaultState().with(age, targetAge).with(red, targetRed);
        return blockDefinition.defaultState().with(age, targetAge);
    }

    private static int stageAge(String value) {
        return switch (value) {
            case "0" -> 0;
            case "1" -> 1;
            case "2" -> 2;
            case "3" -> 3;
            case "4" -> 4;
            case "5", "5_red" -> 5;
            case "6", "6_red" -> 6;
            case "7", "7_red" -> 7;
            default -> throw new IllegalArgumentException("Unknown folded crop stage: " + value);
        };
    }

    private static String stageName(int age, boolean redVariant) {
        int clamped = Math.clamp(age, 0, 7);
        return clamped >= 5 && redVariant ? (clamped + "_red") : Integer.toString(clamped);
    }

    private boolean resolveRedForGrowth(Object level, Object pos, ImmutableBlockState before, int beforeAge, int afterAge, Object random) {
        if (afterAge < 5) return false;
        if (soulSand(level, pos)) return true;
        if (beforeAge >= 5) return isRed(before);
        return PepperNative.nextFloat(random) < CropSettings.of(blockDefinition).special().fruitChance(.3f);
    }

    @Override public boolean canRandomlyTick(ImmutableBlockState state) { return plugin.isEnabled() && getAge(state) < 7; }

    @Override public boolean canSurvive(Object block, Object[] args) {
        Object level = args[1], pos = args[2];
        var ground = BlockStateUtils.fromBlockData(BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.below(pos)));
        return supportsSoulSand && ground.getMaterial() == Material.SOUL_SAND
                || ground.getMaterial() == Material.FARMLAND && CropBlockBehavior.getRawBrightness(level, pos) >= 8;
    }

    @Override public Object updateShape(Object block, Object[] args) {
        Object level = args[updateShape$level], pos = args[updateShape$blockPos];
        if (canSurvive(block, new Object[]{args[0], level, pos})) return args[0];
        if (LevelProxy.CLASS.isInstance(level)) {
            var target = CraftBlockProxy.INSTANCE.at(level, pos);
            if (!new BlockPhysicsEvent(target, BlockStateUtils.fromBlockData(args[0])).callEvent()) return args[0];
        }
        return BlocksProxy.AIR$defaultState;
    }

    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        if (red == null) return state;
        Object level = context.getLevel().minecraftWorld(), pos = LocationUtils.toBlockPos(context.getClickedPos());
        return state.with(red, soulSand(level, pos) || PepperNative.nextFloat(LevelProxy.INSTANCE.getRandom(level)) < CropSettings.of(blockDefinition).special().fruitChance(.3f));
    }

    @Override public void randomTick(Object block, Object[] args) {
        if(!plugin.isEnabled())return;
        Object level = args[1], pos = args[2];
        ImmutableBlockState before = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (before == null || getAge(before) >= 7) return;
        if (CropBlockBehavior.getRawBrightness(level, pos) >= CropSettings.of(before).light(9)) {
            var center = LocationUtils.fromBlockPos(pos);
            World world = LevelProxy.INSTANCE.getWorld(level);
            int[] soil = new int[9]; boolean[] crops = new boolean[9];
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                int bx = center.x() + x, bz = center.z() + z, i = (x + 1) * 3 + z + 1;
                if(!world.isChunkLoaded(bx>>4,bz>>4)){preserveVariant(level,pos,before);return;}
                if (!Bukkit.isOwnedByCurrentRegion(world,bx>>4,bz>>4)) {
                    long generation=plugin.contentGeneration(),activation=plugin.activation();
                    Object targetPos=LocationUtils.toBlockPos(center);
                    java.util.function.BooleanSupplier live=()->plugin.isEnabled()&&plugin.activation()==activation&&plugin.contentGeneration()==generation&&!net.momirealms.craftengine.core.plugin.CraftEngine.instance().isReloading();
                    plugin.plantNeighborhoods().requestCrop(world,center.x(),center.y(),center.z(),before,live,cell->{
                        var data=world.getBlockAt(cell.x(),center.y(),cell.z()).getBlockData();
                        var neighbor=BlockStateUtils.getOptionalCustomBlockState(BlockStateUtils.blockDataToBlockState(data)).orElse(null);
                        var ground=world.getBlockAt(cell.x(),center.y()-1,cell.z()).getBlockData();
                        return new PlantNeighborhoods.Value(ground instanceof Farmland farmland?farmland.getMoisture():-1,neighbor!=null&&neighbor.owner().value()==blockDefinition);
                    },(sample,attempts)->{
                        if(!live.getAsBoolean()||BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level,targetPos)).orElse(null)!=before||CropBlockBehavior.getRawBrightness(level,targetPos)<CropSettings.of(before).light(9))return;
                        var current=before;
                        for(int attempt=0;attempt<attempts&&getAge(current)<7;attempt++){
                            grow(level,targetPos,current,LevelProxy.INSTANCE.getRandom(level),sample.values(),sample.matches());
                            if(!live.getAsBoolean())return;
                            current=BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level,targetPos)).orElse(null);
                            if(current==null||current.owner().value()!=blockDefinition)return;
                        }
                    });
                    preserveVariant(level, pos, before); return;
                }
                Object neighbor = BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.toBlockPos(bx, center.y(), bz));
                crops[i] = BlockStateUtils.getOptionalCustomBlockState(neighbor).filter(s -> s.owner().value() == blockDefinition).isPresent();
                var data = BlockStateUtils.fromBlockData(BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.toBlockPos(bx, center.y() - 1, bz)));
                soil[i] = data instanceof Farmland farmland ? farmland.getMoisture() : -1;
            }
            grow(level,pos,before,args[3],soil,crops);return;
        }
        preserveVariant(level, pos, before);
    }

    private void grow(Object level,Object pos,ImmutableBlockState before,Object random,int[] soil,boolean[] crops){
        int bound = CropRules.growthBound(soil, crops);
        var rule = CropSettings.of(before);
        if (rule.growth() == 1 ? PepperNative.nextInt(random, bound) == 0 : rule.grows(bound)) {
            int beforeAge = getAge(before);
            int afterAge = Math.min(7, beforeAge + 1);
            if (stage != null) {
                boolean targetRed = resolveRedForGrowth(level, pos, before, beforeAge, afterAge, random);
                BlockGrowCompat.handleBlockGrowEvent(level, pos,
                        stateFor(afterAge, targetRed).customBlockState().minecraftState(), UpdateFlags.UPDATE_CLIENTS);
                preserveVariant(level, pos, before);
                return;
            }
            BlockGrowCompat.handleBlockGrowEvent(level,pos,
                blockDefinition.defaultState().with(age,afterAge).customBlockState().minecraftState(),UpdateFlags.UPDATE_CLIENTS);
        }
        preserveVariant(level,pos,before);
    }

    @Override public boolean isValidBonemealTarget(Object block, Object[] args) {
        if (bonemeal != null) return bonemeal.isValidBonemealTarget(block, args);
        if (!isBoneMealTarget) return false;
        return BlockStateUtils.getOptionalCustomBlockState(args[2]).filter(s -> getAge(s) < 7).isPresent();
    }

    @Override public boolean isBonemealSuccess(Object block, Object[] args) { return true; }

    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!CropSettings.of(state).boneMeal()) return InteractionResult.PASS;
        if (bonemeal != null) return bonemeal.useOnBlock(context, state);
        Item item = context.getItem();
        Player player = context.getPlayer();
        if (ItemUtils.isEmpty(item) || !item.vanillaId().equals(ItemKeys.BONE_MEAL) || player == null || player.isAdventureMode())
            return InteractionResult.PASS;
        BlockPos pos = context.getClickedPos();
        net.momirealms.craftengine.core.world.World world = context.getLevel();
        Location location = new Location((World) world.platformWorld(), pos.x, pos.y, pos.z);
        if (!BukkitCraftEngine.instance().antiGriefProvider().test((org.bukkit.entity.Player) player.platformPlayer(), Flag.INTERACT, location)) {
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (getAge(state) >= 7) return InteractionResult.PASS;
        if (needsManualBonemealFeedback(world.minecraftWorld(), LocationUtils.toBlockPos(pos), state, true)) {
            player.swingHand(context.getHand());
        }
        return InteractionResult.SUCCESS;
    }

    @Override public void performBonemeal(Object block, Object[] args) {
        if (bonemeal != null) {
            ImmutableBlockState before = BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);
            // Source getStateForAge proposes the default green state, then restores the previous variant after the grow event.
            Object[] growth = args;
            if (before != null && red != null) { growth = args.clone(); growth[3] = before.with(red, false).customBlockState().minecraftState(); }
            bonemeal.performBonemeal(block, growth);
            if (before != null) preserveVariant(args[0], args[2], before);
            return;
        }
        Object level = args[0], pos = args[2];
        ImmutableBlockState before = BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);
        if (before == null) return;
        int beforeAge = getAge(before);
        if (beforeAge >= 7) return;
        boolean sendParticles = needsManualBonemealFeedback(level, pos, before, true);
        World world = LevelProxy.INSTANCE.getWorld(level);
        int x = Vec3iProxy.INSTANCE.getX(pos), y = Vec3iProxy.INSTANCE.getY(pos), z = Vec3iProxy.INSTANCE.getZ(pos);
        int bonus = boneMealBonus.getInt(SimpleContext.of(ContextHolder.builder(
                DirectContextParameters.CUSTOM_BLOCK_STATE, before,
                DirectContextParameters.POSITION, new WorldPosition(BukkitAdaptor.adapt(world), Vec3d.atCenterOf(new Vec3i(x, y, z)))
        ).build()));
        int afterAge = Math.min(7, beforeAge + bonus);
        if (afterAge > beforeAge) {
            boolean targetRed = resolveRedForGrowth(level, pos, before, beforeAge, afterAge, LevelProxy.INSTANCE.getRandom(level));
            boolean success = BlockGrowCompat.handleBlockGrowEvent(level, pos,
                    stateFor(afterAge, targetRed).customBlockState().minecraftState(), UpdateFlags.UPDATE_CLIENTS);
            if (sendParticles && success) {
                ParticleUtils.broadcastParticles(level, ParticleTypesProxy.HAPPY_VILLAGER, x + 0.5, y + 0.5, z + 0.5, 15, 0.25, 0.25, 0.25, 1);
            }
        }
        preserveVariant(level, pos, before);
    }

    private static boolean needsManualBonemealFeedback(Object level, Object pos, ImmutableBlockState state, boolean isClient) {
        Object visualState = state.visualBlockState().minecraftState();
        Object visualStateBlock = BlockStateUtils.getBlockOwner(visualState);
        if (!BonemealableBlockProxy.CLASS.isInstance(visualStateBlock)) return true;
        // CE 26.12 no longer forwards the four-argument call on MC 26.3+.
        if (VersionHelper.isOrAbove26_3) {
            return !BonemealableBlockProxy.INSTANCE.isValidBonemealTarget(
                    visualStateBlock, level, pos, visualState, BonemealSourceProxy.INTERACTION);
        }
        boolean valid = VersionHelper.isOrAbove1_20_2
                ? BonemealableBlockProxy.INSTANCE.isValidBonemealTarget(visualStateBlock, level, pos, visualState)
                : BonemealableBlockProxy.INSTANCE.isValidBonemealTarget(visualStateBlock, level, pos, visualState, isClient);
        return !valid;
    }

    private void preserveVariant(Object level, Object pos, ImmutableBlockState before) {
        if (stage != null) {
            var current = BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level, pos)).orElse(null);
            if (current == null || current.owner().value() != blockDefinition) return;
            int currentAge = getAge(current);
            if (currentAge >= 5) {
                boolean value = soulSand(level, pos) || isRed(before) || isRed(current);
                if (isRed(current) != value) {
                    LevelWriterProxy.INSTANCE.setBlock(level, pos, stateFor(currentAge, value).customBlockState().minecraftState(), UpdateFlags.UPDATE_CLIENTS);
                }
            }
            return;
        }
        if (red == null) return;
        var current = BlockStateUtils.getOptionalCustomBlockState(BlockGetterProxy.INSTANCE.getBlockState(level, pos)).orElse(null);
        if (current == null || current.owner().value() != blockDefinition) return;
        boolean value = soulSand(level, pos) || before.get(red);
        if (current.get(red) != value) LevelWriterProxy.INSTANCE.setBlock(level, pos, current.with(red, value).customBlockState().minecraftState(), UpdateFlags.UPDATE_CLIENTS);
    }

    private boolean soulSand(Object level, Object pos) {
        return BlockStateUtils.fromBlockData(BlockGetterProxy.INSTANCE.getBlockState(level, LocationUtils.below(pos))).getMaterial() == Material.SOUL_SAND;
    }

    @Override public void entityInside(Object block, Object[] args) {
        var entity = EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        var target = CraftBlockProxy.INSTANCE.at(args[1], args[2]);
        if (!new EntityInsideBlockEvent(entity, target).callEvent() || !(entity instanceof Ravager)) return;
        var change = new EntityChangeBlockEvent(entity, target, Material.AIR.createBlockData());
        change.setCancelled(!net.kaleidoscope.lib.compat.GameRuleCompat.mobGriefing(target.getWorld()));
        if (change.callEvent()) destroyBlock(args[1], args[2], args[3]);
    }

    private static MethodHandle resolveDestroy() {
        try {
            return MethodHandles.publicLookup()
                    .unreflect(LevelProxy.CLASS.getMethod("destroyBlock", BlockPosProxy.CLASS, boolean.class, EntityProxy.CLASS))
                    .asType(MethodType.methodType(boolean.class, Object.class, Object.class, boolean.class, Object.class));
        } catch (ReflectiveOperationException error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    private static void destroyBlock(Object level, Object pos, Object entity) {
        try {
            boolean ignored = (boolean) DESTROY.invokeExact(level, pos, true, entity);
        } catch (Throwable error) {
            if (error instanceof Error fatal) {
                throw fatal;
            }
            throw new IllegalStateException("Native crop destroyBlock failed", error);
        }
    }
}
