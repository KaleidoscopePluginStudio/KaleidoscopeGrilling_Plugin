package ict.minesunshineone.grilling.item;

import net.kaleidoscope.lib.compat.PacketTransport;
import ict.minesunshineone.grilling.block.entity.render.GrillSoundPackets;
import ict.minesunshineone.grilling.block.entity.render.VirtualSoundEmitter;
import ict.minesunshineone.grilling.plugin.KaleidoscopeGrillingPlugin;
import ict.minesunshineone.grilling.recipe.SkewerEatingProfile;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.SoundUtils;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.proxy.minecraft.sounds.SoundSourceProxy;
import org.bukkit.entity.Player;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/** One invisible client source for the eater, so stopping it never stops another actor's clip. */
public final class SkewerEatingSound implements AutoCloseable {
    private static final Map<SkewerEatingProfile, Object> SOUND_HOLDERS = new ConcurrentHashMap<>();

    private final Player actor;
    private final net.momirealms.craftengine.core.entity.player.Player client;
    private final UUID world;
    private final int id=VirtualSoundEmitter.nextEntityId();
    private final Object remove,sound;
    private final GrillSoundPackets.Binding packets;
    private final NativeSkewerSound hooks;
    private final KaleidoscopeGrillingPlugin plugin;
    private final BiFunction<Object,Object,Object> handler;
    private final long length;
    private long next;
    private double x,y,z;
    private boolean closed;
    public SkewerEatingSound(KaleidoscopeGrillingPlugin plugin,Player actor,SkewerEatingProfile profile,GrillSoundPackets.Binding packets,NativeSkewerSound hooks){
        this.plugin=plugin;this.actor=actor;this.packets=packets;this.hooks=hooks;client=BukkitAdaptor.adapt(actor);world=actor.getWorld().getUID();
        sound=SOUND_HOLDERS.computeIfAbsent(profile, p -> SoundUtils.getOrCreateSoundHolder(Key.of("kaleidoscope_grilling:"+p.sound())));
        length=profile.soundNanos();next=System.nanoTime()+length;
        remove=VirtualSoundEmitter.removePacket(id);
        x=actor.getX();y=actor.getY();z=actor.getZ();
        handler=hooks.start(actor);
        try{
            Object spawn=VirtualSoundEmitter.spawnPacket(id,x,y,z);
            PacketTransport.sendAll(client, List.of(spawn,play()));
        }catch(RuntimeException error){close();throw error;}
    }
    public synchronized void tick(){
        if(closed)return;if(!world.equals(actor.getWorld().getUID())){close();return;}
        double nx=actor.getX(),ny=actor.getY(),nz=actor.getZ();
        if(x!=nx||y!=ny||z!=nz){
            x = nx;
            y = ny;
            z = nz;
            PacketTransport.send(client, VirtualSoundEmitter.movePacket(id, x, y, z));
        }
        long now=System.nanoTime();if(now-next>=0){PacketTransport.send(client, play());next=now+length;}
    }
    private Object play(){return VirtualSoundEmitter.soundPacket(packets,sound,SoundSourceProxy.PLAYERS,client.minecraftPlayer(),id,1,1);}
    @Override public synchronized void close(){if(closed)return;closed=true;hooks.stop(actor.getUniqueId(),handler);try{PacketTransport.send(client, remove);}catch(RuntimeException error){plugin.getLogger().log(java.util.logging.Level.WARNING,"Could not remove skewer eating sound source",error);}}
}
