package io.github.genichimaruo.singulo.ruin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

final class GuardDockOutcomes extends SavedData {
    private final Map<BlockPos, Map<UUID, Boolean>> ended = new HashMap<>();

    static GuardDockOutcomes get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(GuardDockOutcomes::new,
                GuardDockOutcomes::load, null), "singulo_guard_dock_outcomes");
    }

    void record(BlockPos dock, UUID drone, boolean playerKill) {
        ended.computeIfAbsent(dock.immutable(), unused -> new HashMap<>())
                .merge(drone, playerKill, (old, latest) -> old || latest);
        setDirty();
    }

    Map<UUID, Boolean> take(BlockPos dock) {
        var outcomes = ended.remove(dock);
        if (outcomes == null) return Map.of();
        setDirty();
        return outcomes;
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        ListTag rows = new ListTag();
        ended.forEach((dock, outcomes) -> outcomes.forEach((drone, playerKill) -> {
            CompoundTag row = new CompoundTag();
            row.putLong("dock", dock.asLong());
            row.putUUID("drone", drone);
            row.putBoolean("player_kill", playerKill);
            rows.add(row);
        }));
        root.put("ended", rows);
        return root;
    }

    static GuardDockOutcomes load(CompoundTag root, HolderLookup.Provider registries) {
        GuardDockOutcomes data = new GuardDockOutcomes();
        for (Tag value : root.getList("ended", Tag.TAG_COMPOUND)) {
            CompoundTag row = (CompoundTag) value;
            if (row.hasUUID("drone") && row.contains("dock", Tag.TAG_LONG)) {
                data.record(BlockPos.of(row.getLong("dock")), row.getUUID("drone"), row.getBoolean("player_kill"));
            }
        }
        return data;
    }
}
