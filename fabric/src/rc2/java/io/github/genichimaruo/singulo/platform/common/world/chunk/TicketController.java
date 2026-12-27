package io.github.genichimaruo.singulo.platform.common.world.chunk;

import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import io.github.genichimaruo.singulo.machine.WorldlineAnchorBlockEntity;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;

/** Owner-scoped, persistent entity-ticking tickets. Do not touch the vanilla /forceload set. */
public final class TicketController {
    // A region ticket of radius 2 has level 31 in the requested chunk.
    private static final int TICKING_RADIUS = 2;
    private final String key;
    private final TicketType<BlockPos> ticket;
    private final BiConsumer<ServerLevel, Validation> validate;

    /** Runtime index on the level's chunk source, shared by both ticket types. */
    public interface TickingChunks {
        void singulo$updateTickingChunk(long pos, boolean add);
        boolean singulo$hasTickingChunks();
    }

    public TicketController(ResourceLocation id, BiConsumer<ServerLevel, Validation> validate) {
        key = id.getNamespace() + "_tickets_" + id.getPath();
        ticket = TicketType.create(key, BlockPos::compareTo);
        this.validate = validate;
    }

    public static void register() {
        ServerWorldEvents.LOAD.register((server, level) -> {
            WorldlineAnchorBlockEntity.TICKETS.restore(level);
            OpenPitStationBlockEntity.TICKETS.restore(level);
        });
        // Vanilla suspends entities and block entities in an empty dimension after 300
        // ticks. Its idle check only sees /forceload, so include our owner-scoped tickets.
        ServerTickEvents.START_WORLD_TICK.register(level -> {
            if (level.players().isEmpty() && ((TickingChunks) level.getChunkSource()).singulo$hasTickingChunks()) {
                level.resetEmptyTime();
            }
        });
    }

    private void update(ServerLevel level, BlockPos owner, ChunkPos chunk, boolean add) {
        var source = level.getChunkSource();
        if (add) source.addRegionTicket(ticket, chunk, TICKING_RADIUS, owner);
        else source.removeRegionTicket(ticket, chunk, TICKING_RADIUS, owner);
        ((TickingChunks) source).singulo$updateTickingChunk(chunk.toLong(), add);
    }

    public record Tickets(LongSet ticking) {}

    public static final class Validation {
        private final Map<BlockPos, Tickets> snapshot = new HashMap<>();
        private final TicketData data;

        private Validation(TicketData data) {
            this.data = data;
            data.owners.forEach((pos, chunks) -> snapshot.put(pos, new Tickets(new LongOpenHashSet(chunks))));
        }

        public Map<BlockPos, Tickets> getBlockTickets() { return snapshot; }

        public void removeAllTickets(BlockPos owner) {
            if (data.owners.remove(owner) != null) data.setDirty();
        }
    }

    private void restore(ServerLevel level) {
        var data = level.getDataStorage().get(TicketData.FACTORY, key);
        if (data == null) return;
        validate.accept(level, new Validation(data));
        data.owners.forEach((owner, chunks) -> chunks.forEach((long chunk) ->
                update(level, owner, new ChunkPos(chunk), true)));
    }

    /** Return a detached view of exactly this owner's persisted entity-ticking tickets. */
    public LongSet ticking(ServerLevel level, BlockPos owner) {
        var data = level.getDataStorage().get(TicketData.FACTORY, key);
        var chunks = data == null ? null : data.owners.get(owner);
        return chunks == null ? LongSet.of() : new LongOpenHashSet(chunks);
    }

    public boolean forceChunk(ServerLevel level, BlockPos owner, int x, int z, boolean add, boolean ticking) {
        if (!ticking) throw new IllegalArgumentException("Only ticking tickets are defined for " + key);
        var data = level.getDataStorage().computeIfAbsent(TicketData.FACTORY, key);
        var chunk = new ChunkPos(x, z);
        var position = owner.immutable();
        if (add) {
            if (!data.owners.computeIfAbsent(position, ignored -> new LongOpenHashSet()).add(chunk.toLong())) return false;
        } else {
            var chunks = data.owners.get(position);
            if (chunks == null || !chunks.remove(chunk.toLong())) return false;
            if (chunks.isEmpty()) data.owners.remove(position);
        }
        update(level, position, chunk, add);
        data.setDirty();
        return true;
    }

    private static final class TicketData extends SavedData {
        private static final Factory<TicketData> FACTORY = new Factory<>(TicketData::new, TicketData::load, null);
        private final Map<BlockPos, LongSet> owners = new HashMap<>();

        private static TicketData load(CompoundTag tag, HolderLookup.Provider registries) {
            var result = new TicketData();
            for (var entry : tag.getList("owners", Tag.TAG_COMPOUND)) {
                CompoundTag saved = (CompoundTag) entry;
                result.owners.put(BlockPos.of(saved.getLong("pos")), new LongOpenHashSet(saved.getLongArray("chunks")));
            }
            return result;
        }

        @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var list = new ListTag();
            owners.forEach((pos, chunks) -> {
                var entry = new CompoundTag();
                entry.putLong("pos", pos.asLong());
                entry.putLongArray("chunks", chunks.toLongArray());
                list.add(entry);
            });
            tag.put("owners", list);
            return tag;
        }
    }
}
