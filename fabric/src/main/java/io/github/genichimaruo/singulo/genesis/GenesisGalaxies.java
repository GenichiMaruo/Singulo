package io.github.genichimaruo.singulo.genesis;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** The v0.30.1 overworld record, without observatory hooks or client messages. */
final class GenesisGalaxies extends SavedData {
    private static final String NAME = "singulo_galaxies";
    private static final int MAX = 8;
    private final List<Long> seeds = new ArrayList<>();
    private final List<Integer> traits = new ArrayList<>();

    static GenesisGalaxies get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(GenesisGalaxies::new, GenesisGalaxies::load, null), NAME);
    }

    List<Long> seeds() { return List.copyOf(seeds); }
    List<Integer> traits() { return List.copyOf(traits); }

    void add(long seed, int galaxyTraits) {
        if (seeds.contains(seed)) return;
        seeds.add(seed);
        traits.add(galaxyTraits);
        while (seeds.size() > MAX) {
            seeds.removeFirst();
            traits.removeFirst();
        }
        setDirty();
    }

    static GenesisGalaxies load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new GenesisGalaxies();
        long[] storedSeeds = tag.getLongArray("seeds");
        int[] storedTraits = tag.getIntArray("traits");
        for (int i = 0; i < storedSeeds.length; ++i) {
            data.seeds.add(storedSeeds[i]);
            data.traits.add(i < storedTraits.length ? storedTraits[i] : 0);
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("seeds", new LongArrayTag(seeds));
        tag.put("traits", new IntArrayTag(traits));
        return tag;
    }
}
