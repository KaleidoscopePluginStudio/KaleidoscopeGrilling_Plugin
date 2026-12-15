package ict.minesunshineone.grilling.fluid.compat;

import com.google.common.collect.MapMaker;
import java.lang.invoke.MethodHandle;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.tags.FluidTags;

/** Server-loader storage for fixed water/lava maps. Never replace the map cast by the server's reset code. */
public final class NativeOilTrackerBridge {
    // MapMaker weak keys use identity, not Map.equals(). Values never retain the native map or its entity.
    private static final ConcurrentMap<Object, Map<Object, Object>> views = new MapMaker().weakKeys().makeMap();
    public static MethodHandle reset;
    public static MethodHandle apply;
    public static Object[] tags;

    private NativeOilTrackerBridge() { }

    public static Map<Object, Object> writable(Map<Object, Object> nativeMap) {
        if (reset == null) return nativeMap;
        Map<Object, Object> view = views.get(nativeMap);
        if (view != null) return view;
        // One view per oil-contacting entity. The owner thread mutates its trackers, including
        // the two original objects that Leaf resets in place and the item buoyancy code compares.
        view = new IdentityHashMap<>(5);
        for (Object tag : new Object[]{FluidTags.WATER, FluidTags.LAVA}) {
            Object value = nativeMap.get(tag);
            if (value != null) view.put(tag, value);
        }
        Map<Object, Object> existing = views.putIfAbsent(nativeMap, view);
        return existing != null ? existing : view;
    }

    public static Map<?, ?> read(Map<?, ?> nativeMap) {
        if (reset == null) return nativeMap;
        Map<?, ?> view = views.get(nativeMap);
        return view != null ? view : nativeMap;
    }

    public static void begin(Object nativeMap) throws Throwable {
        Map<?, ?> view = views.get(nativeMap);
        if (view == null) return;
        for (Object tag : tags) {
            Object tracker = view.get(tag);
            if (tracker != null) reset.invokeExact(tracker);
        }
    }

    public static void clear() {
        views.clear();
    }
}
