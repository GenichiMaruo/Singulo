package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.BlockState;

/** 同じ平面に並べた表示面で1枚の映像を共有する。 */
public final class CameraMonitorBlock extends CameraFacingBlock {
    private final Supplier<BlockEntityType<CameraMonitorBlockEntity>> entityType;

    CameraMonitorBlock(Properties properties, Supplier<BlockEntityType<CameraMonitorBlockEntity>> entityType) {
        super(properties);
        this.entityType = entityType;
    }

    @Override
    protected MapCodec<CameraMonitorBlock> codec() {
        return simpleCodec(p -> new CameraMonitorBlock(p, entityType));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        if (!context.isSecondaryUseActive() && !context.replacingClickedOnBlock()) {
            BlockState neighbor = context.getLevel().getBlockState(context.getClickedPos().relative(face.getOpposite()));
            if (neighbor.is(this) && neighbor.getValue(FACING).getAxis() != face.getAxis()) return neighbor;
        }
        return super.getStateForPlacement(context);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CameraMonitorBlockEntity(entityType.get(), pos, state);
    }
}
