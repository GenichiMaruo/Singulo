package io.github.genichimaruo.singulo.fabric;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

import io.github.genichimaruo.singulo.cable.CableProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Signal-only conduit with the same arms, waterlogging and removable frame as the stock copper profile. */
public abstract class SignalCableBlock extends Block implements SimpleWaterloggedBlock {
    protected SignalCableBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any();
        for (var arm : CableBlock.CONNECTIONS.values()) state = state.setValue(arm, false);
        registerDefaultState(state.setValue(WATERLOGGED, false).setValue(CableBlock.STRAIGHT, CableProfile.Straight.NONE)
                .setValue(ConduitFrame.PROPERTY, ConduitFrame.State.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CableBlock.CONNECTIONS.values().forEach(builder::add);
        builder.add(CableBlock.STRAIGHT, WATERLOGGED, ConduitFrame.PROPERTY);
    }

    protected abstract boolean connects(BlockState neighbor);

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState().setValue(WATERLOGGED, level.getFluidState(pos).is(Fluids.WATER));
        for (var entry : CableBlock.CONNECTIONS.entrySet()) {
            BlockPos next = pos.relative(entry.getKey());
            state = state.setValue(entry.getValue(), level.isLoaded(next) && connects(level.getBlockState(next)));
        }
        return CableBlock.withStraight(state);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        return CableBlock.withStraight(state.setValue(CableBlock.CONNECTIONS.get(dir), connects(neighbor)));
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        var result = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            result = result.setValue(CableBlock.CONNECTIONS.get(rotation.rotate(side)), state.getValue(CableBlock.CONNECTIONS.get(side)));
        }
        return CableBlock.withStraight(result);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        var result = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            result = result.setValue(CableBlock.CONNECTIONS.get(mirror.mirror(side)), state.getValue(CableBlock.CONNECTIONS.get(side)));
        }
        return CableBlock.withStraight(result);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ConduitFrame.attach(stack, state, level, pos, player);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var profile = CableProfile.COPPER;
        VoxelShape shape = profile.core(state.getValue(CableBlock.STRAIGHT));
        for (var entry : CableBlock.CONNECTIONS.entrySet()) {
            if (state.getValue(entry.getValue())) shape = Shapes.or(shape, profile.arm(entry.getKey()));
        }
        return ConduitFrame.shape(state, shape);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ConduitFrame.of(state) == ConduitFrame.State.FRAME
                ? ConduitFrame.HOLLOW : getShape(state, level, pos, context);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.getValue(WATERLOGGED);
    }

    @Override
    protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(WATERLOGGED) ? 1 : 0;
    }

    @Override
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) { return 1.0F; }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        ConduitFrame.dropOnRemove(state, level, pos, next);
        super.onRemove(state, level, pos, next, moved);
    }
}
