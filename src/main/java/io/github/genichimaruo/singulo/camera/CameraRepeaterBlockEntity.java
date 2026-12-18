package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 読み込み済みのチャンクから中継器だけを探せるようにする。常時の探索や撮影はしない。 */
public final class CameraRepeaterBlockEntity extends BlockEntity {
    public CameraRepeaterBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CAMERA_REPEATER.get(), pos, state);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        CameraNetwork.changed(level);
    }

    @Override
    public void setRemoved() {
        CameraNetwork.changed(level);
        super.setRemoved();
    }
}
