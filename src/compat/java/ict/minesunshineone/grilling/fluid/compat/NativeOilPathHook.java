package ict.minesunshineone.grilling.fluid.compat;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kaleidoscope.lib.compat.NativeHookInstaller;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.momirealms.craftengine.libraries.bytebuddy.asm.Advice;
import net.momirealms.craftengine.libraries.bytebuddy.asm.AsmVisitorWrapper;
import net.momirealms.craftengine.libraries.bytebuddy.dynamic.DynamicType;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassReader;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.ClassWriter;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Label;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.MethodVisitor;
import net.momirealms.craftengine.libraries.bytebuddy.jar.asm.Opcodes;

import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.isConstructor;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.isStatic;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.named;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.namedOneOf;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.returns;
import static net.momirealms.craftengine.libraries.bytebuddy.matcher.ElementMatchers.takesArguments;

/** Optional, independently reversible path classification. Never write a plugin result into Leaf's global state cache. */
final class NativeOilPathHook implements AutoCloseable {
    private static final String BRIDGE = NativeOilPathBridge.class.getName().replace('.', '/');
    private static final String PATH_TYPE = "net/minecraft/world/level/pathfinder/PathType";
    private static final Logger LOGGER = Logger.getLogger("KaleidoscopeGrillingPlugin");
    private final Class<?> bridge;
    private final NativeOilCommon.PathBound paths;
    private final NativeHookInstaller.InstalledHook hook;
    private final AtomicBoolean active = new AtomicBoolean();
    private final AtomicBoolean failed = new AtomicBoolean();

    static NativeOilPathHook install(String label) {
        try {
            return new NativeOilPathHook(label);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            LOGGER.log(Level.WARNING, label + " oil pathfinding unavailable; using server paths. Oil entity physics remains enabled.", error);
            return null;
        }
    }

    private NativeOilPathHook(String label) throws ReflectiveOperationException {
        paths = NativeOilCommon.resolvePaths();
        PathfindingContext.class.getDeclaredConstructor(CollisionGetter.class, Mob.class);
        WalkNodeEvaluator.class.getDeclaredMethod("getPathTypeFromState", BlockGetter.class, BlockPos.class);
        bridge = NativeHookInstaller.injectClass(WalkNodeEvaluator.class.getClassLoader(), NativeOilPathBridge.class,
                NativeOilPathBridge.CacheMeta.class, NativeOilPathBridge.WeakKey.class, NativeOilPathBridge.LookupKey.class);
        bridge.getMethod("isOil", Object.class);
        NativeOilCommon.publish(bridge, paths);
        bridge.getField("active").set(null, active);
        bridge.getField("failed").set(null, failed);
        String walk = WalkNodeEvaluator.class.getName();
        hook = NativeHookInstaller.retransform(label + " oil pathfinding", Set.of(walk, PathfindingContext.class.getName()),
                (builder, type, loader, module, domain) -> type.getName().equals(walk) ? visitor(builder)
                        : builder.visit(Advice.to(ContextAdvice.class).on(isConstructor().and(takesArguments(CollisionGetter.class, Mob.class)))));
    }

    public static final class ContextAdvice {
        @Advice.OnMethodExit
        public static void exit(@Advice.FieldValue("cache") Object cache, @Advice.Argument(1) Object actor) {
            NativeOilPathBridge.context(cache, actor);
        }
    }

    void bind(Map<Object, Boolean> states) throws ReflectiveOperationException {
        bridge.getField("states").set(null, states);
        bridge.getMethod("invalidate").invoke(null);
    }

    void enabled(boolean value) {
        active.set(value && !failed.get());
    }

    boolean ready() {
        return active.get() && !failed.get();
    }

    @Override public void close() {
        active.set(false);
        try {
            NativeOilCommon.clearPaths(bridge, paths);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot clear oil path caches", error);
        } finally {
            hook.close();
        }
    }

    private static DynamicType.Builder<?> visitor(DynamicType.Builder<?> builder) {
        // Both server paths read the state once. Leaf's two-argument method delegates to a
        // one-argument classifier, while its live cache uses leaf$pathType instead of that method.
        var query = isStatic().and(returns(PathType.class)).and(takesArguments(BlockGetter.class, BlockPos.class));
        var methods = builder.toTypeDescription().getDeclaredMethods();
        if (methods.filter(query.and(named("getPathTypeFromState"))).size() != 1
                || methods.filter(named("leaf$pathType")).size() != methods.filter(query.and(named("leaf$pathType"))).size()) {
            throw new IllegalStateException("Unsupported native path query signature");
        }
        return builder.visit(new AsmVisitorWrapper.ForDeclaredMethods()
                .method(query.and(namedOneOf("getPathTypeFromState", "leaf$pathType")), (type, method, visitor, context, pool, writer, reader) ->
                        new MethodVisitor(Opcodes.ASM9, visitor) {
                            private int reads;

                            @Override public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
                                super.visitMethodInsn(opcode, owner, name, desc, itf);
                                if (!("getBlockStateIfLoaded".equals(name) || "getBlockState".equals(name))
                                        || !"(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;".equals(desc)) return;
                                reads++;
                                // Only the 48 bound states classify as water. Preserve the original stack
                                // and null/unloaded branch for everything else, without a second world read.
                                Label original = new Label();
                                super.visitInsn(Opcodes.DUP);
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, BRIDGE, "isOil", "(Ljava/lang/Object;)Z", false);
                                super.visitJumpInsn(Opcodes.IFEQ, original);
                                super.visitInsn(Opcodes.POP);
                                super.visitFieldInsn(Opcodes.GETSTATIC, PATH_TYPE, "WATER", "L" + PATH_TYPE + ";");
                                super.visitInsn(Opcodes.ARETURN);
                                super.visitLabel(original);
                            }

                            @Override public void visitEnd() {
                                if (reads != 1) throw new IllegalStateException(method + ": expected one block state read, got " + reads);
                                super.visitEnd();
                            }
                        })
                .writerFlags(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS)
                .readerFlags(ClassReader.EXPAND_FRAMES));
    }
}
