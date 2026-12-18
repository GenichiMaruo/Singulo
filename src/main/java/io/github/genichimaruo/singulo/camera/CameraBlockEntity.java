package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** 監視カメラの向きは本体に保存する。別の操作盤からも同じ向きで見える。 */
public class CameraBlockEntity extends CameraSettingsBlockEntity {
    public static CameraBlockEntity create(BlockPos pos, BlockState state) {
        return state.getBlock() instanceof MotionCameraBlock
                ? new MotionCameraBlockEntity(pos, state) : new CameraBlockEntity(pos, state);
    }

    public CameraBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.SECURITY_CAMERA.get(), pos, state);
    }

    public boolean panoramic() { return getBlockState().getBlock() instanceof CameraBlock block && block.panoramic(); }
    public Direction facing() { return getBlockState().hasProperty(CameraBlock.FACING) ? getBlockState().getValue(CameraBlock.FACING) : Direction.NORTH; }

    void aim(int yaw, int pitch) {
        if (panoramic() || (this.yaw == yaw && this.pitch == pitch)) return;
        this.yaw = yaw;
        this.pitch = pitch;
        sync();
    }
}
