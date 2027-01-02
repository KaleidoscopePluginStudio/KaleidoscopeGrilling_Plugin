package ict.minesunshineone.grilling.api;

import ict.minesunshineone.grilling.block.entity.VatController;
import ict.minesunshineone.grilling.item.VatData;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.chunk.CEChunk;
import net.kaleidoscope.lib.fluid.FluidPort;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Registered handlers must probe without mutation and insert the complete batch atomically. */
public final class OilPressContainerApi {
    public static final String CANOLA = "kaleidoscope_grilling:canola_oil";
    public enum Probe { NOT_CONTAINER, READY, FULL, INCOMPATIBLE }
    public enum Status { SUCCESS, NO_CONTAINER, FULL, INCOMPATIBLE, REGION_UNAVAILABLE }
    public record TransferResult(Status status,BlockPos containerPos,NamespacedKey handlerId){public boolean success(){return status==Status.SUCCESS;}}
    public interface Handler { Probe probe(Location location, int buckets); boolean insert(Location location, int buckets); }
    private static final NamespacedKey VAT = new NamespacedKey("kaleidoscope_grilling", "big_vat");
    private static final NamespacedKey STORAGE = new NamespacedKey("kaleidoscope_grilling", "shared_storage");
    private static final TransferResult NONE = new TransferResult(Status.NO_CONTAINER, null, null);
    private static final TransferResult UNAVAILABLE = new TransferResult(Status.REGION_UNAVAILABLE, null, null);
    private record Extension(NamespacedKey id, Handler handler) { }
    private static final Map<NamespacedKey, Extension> HANDLERS = new LinkedHashMap<>();
    private static volatile Extension[] extensions = new Extension[0];

    private OilPressContainerApi() { }

    public static synchronized void register(NamespacedKey key, Handler handler) {
        Objects.requireNonNull(key);
        Objects.requireNonNull(handler);
        if (VAT.equals(key) || STORAGE.equals(key) || HANDLERS.putIfAbsent(key, new Extension(key, handler)) != null) {
            throw new IllegalArgumentException("Duplicate oil container handler: " + key);
        }
        extensions = HANDLERS.values().toArray(Extension[]::new);
    }

    public static synchronized void unregister(NamespacedKey key) {
        if (HANDLERS.remove(key) != null) extensions = HANDLERS.values().toArray(Extension[]::new);
    }

    public static Status insertNearby(Location press, int buckets) { return scan(press, buckets, true).status; }
    public static Status probeNearby(Location press, int buckets) { return scan(press, buckets, false).status; }
    public static TransferResult inspectNearby(Location press, int buckets) { return scan(press, buckets, false); }

    private static TransferResult scan(Location press, int buckets, boolean insert) {
        if (press.getWorld() == null || buckets <= 0 || buckets > 8 || !Bukkit.isOwnedByCurrentRegion(press)) return UNAVAILABLE;
        var world = press.getWorld();
        int px = press.getBlockX(), py = press.getBlockY(), pz = press.getBlockZ();
        int minX = (px - 4) >> 4, maxX = (px + 4) >> 4, minZ = (pz - 4) >> 4, maxZ = (pz + 4) >> 4;
        var storage = BukkitAdaptor.adapt(world).storageWorld();
        // At most 2 x 2 chunks. Never retain a chunk, controller or successful probe across calls.
        CEChunk[] chunks = new CEChunk[4];
        int loaded = 0;
        for (int cx = minX; cx <= maxX; cx++) for (int cz = minZ; cz <= maxZ; cz++) {
            if (!world.isChunkLoaded(cx, cz)) continue;
            if (!Bukkit.isOwnedByCurrentRegion(world, cx, cz)) return UNAVAILABLE;
            int slot = 2 * (cx - minX) + cz - minZ;
            loaded |= 1 << slot;
            if (storage != null) chunks[slot] = storage.getChunkAtIfLoaded(cx, cz);
        }
        int bottom = Math.max(py - 2, world.getMinHeight()), top = Math.min(py + 2, world.getMaxHeight() - 1);
        int volume = buckets * FluidPort.BUCKET;
        Extension[] handlers = extensions;
        TransferResult vatFailure = NONE;
        // First pass: native vats have absolute priority. Remember the first shared candidate,
        // but never call a third-party handler before checking every higher-priority vat.
        BlockPos firstStorage = null;
        for (int z = pz - 4; z <= pz + 4; z++) for (int y = bottom; y <= top; y++) for (int x = px - 4; x <= px + 4; x++) {
            CEChunk chunk = chunks[2 * ((x >> 4) - minX) + (z >> 4) - minZ];
            if (chunk == null || !chunk.isActivated()) continue;
            var state = chunk.getBlockState(x, y, z);
            if (!state.hasBlockEntity()) continue;
            var entity = chunk.getBlockEntity(BlockPos.asLong(x, y, z));
            if (entity == null) {
                // Preserve lazy native vats, but never initialize unrelated machines on a HUD lookup.
                if (!state.owner().value().id().asString().equals(VatData.ID)) continue;
                entity = chunk.getBlockEntity(new BlockPos(x, y, z), true);
                if (entity == null) continue;
            }
            var vat = entity.controller.get(VatController.class, 0);
            if (vat == null) {
                if (firstStorage == null && entity.controller.get(FluidPort.Storage.class, 0) != null) firstStorage = entity.pos;
                continue;
            }
            if (!vat.owned()) continue;
            boolean other = vat.amount() > 0 && !CANOLA.equals(vat.fluid());
            if (!other && vat.insertExact(CANOLA, volume, !insert)) return new TransferResult(Status.SUCCESS, entity.pos, VAT);
            if (!other || vatFailure == NONE) vatFailure = new TransferResult(other ? Status.INCOMPATIBLE : Status.FULL, entity.pos, VAT);
        }
        if (handlers.length == 0 && firstStorage == null) return vatFailure;
        // Legacy extensions may target non-CE blocks, retain their Location, or change the world.
        // Give them independent arguments and preserve per-position insertion order.
        TransferResult failure = NONE;
        int z0 = handlers.length == 0 ? firstStorage.z() : pz - 4;
        int y0 = handlers.length == 0 ? firstStorage.y() : bottom;
        int x0 = handlers.length == 0 ? firstStorage.x() : px - 4;
        for (int z = z0; z <= pz + 4; z++, y0 = bottom) for (int y = y0; y <= top; y++, x0 = px - 4) {
            for (int x = x0; x <= px + 4; x++) {
                int slot = 2 * ((x >> 4) - minX) + (z >> 4) - minZ;
                if ((loaded & (1 << slot)) == 0) continue;
                for (Extension extension : handlers) {
                    Probe probe = extension.handler.probe(new Location(world, x, y, z), buckets);
                    if (probe == Probe.NOT_CONTAINER) continue;
                    if (probe == Probe.READY && (!insert || extension.handler.insert(new Location(world, x, y, z), buckets))) {
                        return new TransferResult(Status.SUCCESS, new BlockPos(x, y, z), extension.id);
                    }
                    if (failure == NONE || probe != Probe.INCOMPATIBLE) failure = new TransferResult(
                            probe == Probe.INCOMPATIBLE ? Status.INCOMPATIBLE : Status.FULL, new BlockPos(x, y, z), extension.id);
                }
                if (storage == null) continue;
                var chunk = storage.getChunkAtIfLoaded(x >> 4, z >> 4);
                if (chunk == null || !chunk.isActivated()) continue;
                var entity = chunk.getBlockEntity(BlockPos.asLong(x, y, z));
                if (entity == null) continue;
                var port = entity.controller.get(FluidPort.Storage.class, 0);
                if (port == null || port instanceof VatController) continue;
                boolean other = port.amount() > 0 && !CANOLA.equals(port.fluid());
                if (!other && port.insertExact(CANOLA, volume, true) && (!insert || port.insertExact(CANOLA, volume, false))) {
                    return new TransferResult(Status.SUCCESS, entity.pos, STORAGE);
                }
                if (failure == NONE || !other) failure = new TransferResult(other ? Status.INCOMPATIBLE : Status.FULL, entity.pos, STORAGE);
            }
        }
        return vatFailure != NONE ? vatFailure : failure;
    }
}
