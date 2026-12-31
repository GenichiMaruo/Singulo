package io.github.genichimaruo.singulo.compat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

/** Keeps the existing root NBT schema and imports old flat save files without deleting their backup. */
public final class LegacySavedDataTypes {
    private LegacySavedDataTypes() { }
    @FunctionalInterface public interface Writer<T> { CompoundTag save(T value, CompoundTag tag, HolderLookup.Provider lookup); }
    public static <T extends SavedData> SavedDataType<T> create(String oldName, Supplier<T> empty,
            BiFunction<CompoundTag, HolderLookup.Provider, T> read, Writer<T> write) {
        var id = Identifier.fromNamespaceAndPath("singulo", oldName);
        return new SavedDataType<>(id, level -> migrateOrCreate(level, id, oldName, empty, read),
            level -> CompoundTag.CODEC.xmap(tag -> read.apply(tag, level.registryAccess()),
                value -> write.save(value, new CompoundTag(), level.registryAccess())));
    }
    /** For notes that are not worth blocking the world for: an unreadable file is logged and replaced by an empty value. */
    public static <T extends SavedData> SavedDataType<T> createOrReset(String oldName, Supplier<T> empty,
            BiFunction<CompoundTag, HolderLookup.Provider, T> read, Writer<T> write) {
        var strict = create(oldName, empty, read, write);
        return new SavedDataType<>(strict.id(), level -> {
            try {
                return strict.factory().create(level);
            } catch (IllegalStateException unreadable) {
                io.github.genichimaruo.singulo.Singulo.LOGGER.warn("Starting {} again", oldName, unreadable);
                return empty.get();
            }
        }, strict.codecFactory());
    }
    /**
     * The file written by 1.21.1 or earlier, or null. Vanilla's world upgrade moves regions and its own data into
     * dimensions/minecraft/, but leaves the data files of mods where 1.21.1 kept them: data, DIM-1/data and DIM1/data.
     */
    @Nullable
    public static Path legacyFile(Path world, ResourceKey<Level> dimension, String oldName) {
        var file = oldName + ".dat";
        var flat = DimensionType.getStorageFolder(dimension, world).resolve("data").resolve(file);
        if (Files.exists(flat)) return flat;
        String old = dimension == Level.OVERWORLD ? "data" : dimension == Level.NETHER ? "DIM-1/data" : dimension == Level.END ? "DIM1/data" : null;
        var unmoved = old == null ? null : world.resolve(old).resolve(file);
        return unmoved != null && Files.exists(unmoved) ? unmoved : null;
    }
    private static <T extends SavedData> T migrateOrCreate(ServerLevel level, Identifier id, String oldName,
            Supplier<T> empty, BiFunction<CompoundTag, HolderLookup.Provider, T> read) {
        var data = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("data");
        var current = id.withSuffix(".dat").resolveAgainst(data);
        // Factory is invoked after failed reads too. Never reset custody or replay stale legacy state in that case.
        if (Files.exists(current)) throw new IllegalStateException("Cannot decode existing Singulo saved data: " + id + "; restore a verified backup instead of resetting it");
        var legacy = legacyFile(level.getServer().getWorldPath(LevelResource.ROOT), level.dimension(), oldName);
        if (legacy == null) return empty.get();
        try {
            var root = NbtIo.readCompressed(legacy, NbtAccounter.unlimitedHeap());
            var tag = root.getCompound("data").orElseThrow(() -> new IllegalStateException("Missing legacy saved-data root: " + oldName));
            var value = read.apply(tag, level.registryAccess());
            value.setDirty(); // New namespaced file is written by normal world saving. Legacy file stays intact.
            return value;
        } catch (java.io.IOException | RuntimeException failure) {
            throw new IllegalStateException("Cannot safely migrate Singulo saved data " + oldName, failure);
        }
    }
}
