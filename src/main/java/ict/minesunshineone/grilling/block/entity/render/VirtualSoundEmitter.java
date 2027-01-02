package ict.minesunshineone.grilling.block.entity.render;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.kaleidoscope.lib.compat.EntityPositionPackets;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundAddEntityPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityTypesProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.Vec3Proxy;

/** Shared factory for invisible client-side ITEM_DISPLAY entities used as stoppable sound anchors. */
public final class VirtualSoundEmitter {
    private VirtualSoundEmitter() { }

    public static int nextEntityId() {
        return EntityUtils.ENTITY_COUNTER.incrementAndGet();
    }

    public static Object spawnPacket(int entityId, double x, double y, double z) {
        return ClientboundAddEntityPacketProxy.INSTANCE.newInstance(
                entityId, UUID.randomUUID(), x, y, z,
                0, 0, EntityTypesProxy.ITEM_DISPLAY, 0, Vec3Proxy.ZERO, 0);
    }

    public static Object removePacket(int entityId) {
        IntArrayList ids = new IntArrayList(1);
        ids.add(entityId);
        return ClientboundRemoveEntitiesPacketProxy.INSTANCE.newInstance(ids);
    }

    public static Object movePacket(int entityId, double x, double y, double z) {
        return EntityPositionPackets.sync(entityId, x, y, z);
    }

    public static Object soundPacket(
            GrillSoundPackets.Binding binding,
            Object soundHolder,
            Object soundSource,
            Object nativeActor,
            int entityId,
            float volume,
            float pitch
    ) {
        return binding.create(soundHolder, soundSource, nativeActor, entityId, ThreadLocalRandom.current().nextLong(), volume, pitch);
    }
}
