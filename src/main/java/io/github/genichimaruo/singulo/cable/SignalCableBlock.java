package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** 人工空と映像の配線。接続先は種類ごとに決め、電力や液体の入出力は持たない。 */
public abstract class SignalCableBlock extends CoveredConduitBlock implements io.github.genichimaruo.singulo.compat.RemovalAwareBlock {
    protected SignalCableBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any();
        for (var arm : CableBlock.CONNECTIONS.values()) state = state.setValue(arm, false);
        registerDefaultState(state.setValue(WATERLOGGED, false).setValue(CableBlock.STRAIGHT, CableProfile.Straight.NONE)
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CableBlock.CONNECTIONS.values().forEach(builder::add);
        builder.add(CableBlock.STRAIGHT, WATERLOGGED, ConduitCover.PROPERTY);
    }

    protected abstract boolean connects(BlockState neighbor);

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState().setValue(WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER));
        for (var entry : CableBlock.CONNECTIONS.entrySet()) {
            BlockPos next = pos.relative(entry.getKey());
            state = state.setValue(entry.getValue(), LoadedChunks.at(level, next) && connects(level.getBlockState(next)));
        }
        return CableBlock.withStraight(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighbor, net.minecraft.util.RandomSource random) {
        if (state.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return CableBlock.withStraight(state.setValue(CableBlock.CONNECTIONS.get(dir), connects(neighbor)));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState result = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            result = result.setValue(CableBlock.CONNECTIONS.get(rotation.rotate(side)), state.getValue(CableBlock.CONNECTIONS.get(side)));
        }
        return CableBlock.withStraight(result);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState result = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            result = result.setValue(CableBlock.CONNECTIONS.get(mirror.mirror(side)), state.getValue(CableBlock.CONNECTIONS.get(side)));
        }
        return result;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // 両方とも銅線と同じ4×4の断面。
        return CableBlock.shape(state, CableProfile.COPPER);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CoveredConduitBlockEntity(pos, state);
    }

    @Override
    public void beforeEntityRemoval(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        ConduitCover.dropOnRemove(state, level, pos, next);
    }
}
