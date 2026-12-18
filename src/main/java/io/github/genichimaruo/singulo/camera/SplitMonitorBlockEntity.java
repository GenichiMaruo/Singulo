package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.state.BlockState;

/** 左上から行順にカメラを保持する。4分割に戻しても後ろの5枠は消さない。 */
public final class SplitMonitorBlockEntity extends CameraSettingsBlockEntity {
    public static final int SLOTS = 9;
    private final BlockPos[] sources = new BlockPos[SLOTS];
    private int grid = 2;

    public SplitMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.SPLIT_MONITOR.get(), pos, state);
    }

    public int grid() { return grid; }
    @Nullable public BlockPos source(int slot) { return sources[slot]; }

    void configure(int grid, List<Optional<BlockPos>> visible) {
        this.grid = grid;
        for (int i = 0; i < visible.size(); i++) sources[i] = visible.get(i).map(BlockPos::immutable).orElse(null);
        sync();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Grid", grid);
        for (int i = 0; i < SLOTS; i++) {
            if (sources[i] != null) tag.putLong("Feed" + i, sources[i].asLong());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        grid = tag.getIntOr("Grid", 0) == 3 ? 3 : 2;
        for (int i = 0; i < SLOTS; i++) {
            sources[i] = tag.getLong("Feed" + i).isPresent() ? BlockPos.of(tag.getLongOr("Feed" + i, 0L)) : null;
        }
    }
}
