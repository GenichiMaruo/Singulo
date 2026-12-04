package io.github.genichimaruo.singulo.data;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;

public final class SavedUuids {
    private SavedUuids() {}

    @Nullable
    public static UUID read(Tag value) {
        return value instanceof IntArrayTag ints && ints.size() == 4 ? io.github.genichimaruo.singulo.compat.NbtCompat.loadUUID(ints) : null;
    }

    /** Missing selections in older saves mean "any worker". An unreadable selection must not grant that fallback. */
    @Nullable
    public static List<UUID> readList(CompoundTag tag, String key) {
        Tag value = tag.get(key);
        if (value == null) return List.of();
        if (!(value instanceof ListTag entries)) return null;
        List<UUID> ids = new ArrayList<>();
        for (Tag entry : entries) {
            UUID id = read(entry);
            if (id == null) return null;
            ids.add(id);
        }
        return ids;
    }
}
