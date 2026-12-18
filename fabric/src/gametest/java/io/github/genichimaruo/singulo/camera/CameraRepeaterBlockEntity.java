package io.github.genichimaruo.singulo.camera;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Passive endpoint; software searches only loaded repeater chunks on demand. */
public final class CameraRepeaterBlockEntity extends BlockEntity {
    public CameraRepeaterBlockEntity(BlockPos pos, BlockState state) {
        super(CameraTransportGameTestRegistration.CAMERA_REPEATER_ENTITY, pos, state);
    }
}
