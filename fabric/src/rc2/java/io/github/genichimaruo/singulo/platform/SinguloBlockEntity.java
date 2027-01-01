package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.platform.capabilities.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Shared lifecycle hooks for controllers, cables and inventories. */
public abstract class SinguloBlockEntity extends BlockEntity {
    protected SinguloBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public void onLoad() {}
    public void onChunkUnloaded() {}

    protected final void invalidateCapabilities() {
        if (level != null) Capabilities.invalidate(level, worldPosition);
    }
}
