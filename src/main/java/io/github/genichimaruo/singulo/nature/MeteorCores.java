package io.github.genichimaruo.singulo.nature;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** 掘り出された隕石の核の場所（ワールドごと）。隕石コンパスは、ここにある核をもう指さない。 */
public class MeteorCores extends SavedData {
    private static final net.minecraft.world.level.saveddata.SavedDataType<MeteorCores> TYPE =
        io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create("singulo_meteor_cores", MeteorCores::new, MeteorCores::load, MeteorCores::save);

    static final String NAME = "singulo_meteor_cores";
    private final LongOpenHashSet mined = new LongOpenHashSet();

    public static MeteorCores get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** その核がもう掘り出されたか。読み込まれている場所なら、置かれているブロックも確かめる。 */
    public static boolean mined(ServerLevel level, BlockPos core) {
        if (get(level).mined.contains(core.asLong())) {
            return true;
        }
        var state = LoadedChunks.state(level, core);
        return state != null && !state.is(io.github.genichimaruo.singulo.registry.SinguloBlocks.METEORITE_CORE.get());
    }

    public void markMined(BlockPos core) {
        if (mined.add(core.asLong())) {
            setDirty();
        }
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("mined", mined.toLongArray());
        return tag;
    }

    static MeteorCores load(CompoundTag tag, HolderLookup.Provider registries) {
        MeteorCores cores = new MeteorCores();
        for (long p : tag.getLongArray("mined").orElseGet(() -> new long[0])) {
            cores.mined.add(p);
        }
        return cores;
    }
}
