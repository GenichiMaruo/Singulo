package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 映像の接続先は制御ブロックにだけ記録し、各画面には複製しない。 */
public final class CameraMonitorBlockEntity extends BlockEntity {
    public CameraMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CAMERA_MONITOR.get(), pos, state);
    }

    public Direction facing() { return getBlockState().getValue(CameraMonitorBlock.FACING); }
}
