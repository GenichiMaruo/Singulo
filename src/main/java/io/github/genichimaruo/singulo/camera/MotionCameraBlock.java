package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 見ている範囲で動きがあったときにレッドストーン信号を出す監視カメラ。 */
public final class MotionCameraBlock extends CameraBlock {
    private static final MapCodec<CameraBlock> CODEC = simpleCodec(MotionCameraBlock::new);

    public MotionCameraBlock(Properties properties) {
        super(properties, false);
    }

    @Override protected MapCodec<CameraBlock> codec() { return CODEC; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MotionCameraBlockEntity(pos, state);
    }

    @Override
    @Nullable
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != SinguloBlockEntities.SECURITY_CAMERA.get()) return null;
        return (l, pos, s, be) -> {
            if (be instanceof MotionCameraBlockEntity camera) camera.tick(l);
        };
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof MotionCameraBlockEntity camera && camera.active() ? 15 : 0;
    }
}
