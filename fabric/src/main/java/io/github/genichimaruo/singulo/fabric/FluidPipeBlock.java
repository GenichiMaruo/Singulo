package io.github.genichimaruo.singulo.fabric;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.pipe.PipeProfile;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** Fabric's transfer lookup on the original four conduit shapes and default rates. */
public final class FluidPipeBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    private final long rateMb;
    private final PipeProfile profile;

    public FluidPipeBlock(Properties properties, long rateMb, PipeProfile profile) {
        super(properties);
        this.rateMb = rateMb;
        this.profile = profile;
        BlockState state = stateDefinition.any().setValue(WATERLOGGED, false)
                .setValue(ConduitFrame.PROPERTY, ConduitFrame.State.NONE);
        for (var property : CableBlock.CONNECTIONS.values()) state = state.setValue(property, false);
        registerDefaultState(CableBlock.withStraight(state));
    }

    long rateMb() { return rateMb; }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(p -> new FluidPipeBlock(p, rateMb, profile));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CableBlock.CONNECTIONS.values().forEach(builder::add);
        builder.add(CableBlock.STRAIGHT, WATERLOGGED, ConduitFrame.PROPERTY);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add((rateMb == Long.MAX_VALUE ? Component.translatable("tooltip.singulo.fluid_pipe.unlimited")
                : Component.translatable("tooltip.singulo.fluid_pipe.capacity", String.format("%,d", rateMb)))
                .withStyle(ChatFormatting.AQUA));
        super.appendHoverText(stack, context, lines, flag);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new FluidPipe(pos, state); }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ConduitFrame.attach(stack, state, level, pos, player);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = profile.core(state.getValue(CableBlock.STRAIGHT));
        for (var arm : CableBlock.CONNECTIONS.entrySet()) {
            if (state.getValue(arm.getValue())) shape = Shapes.or(shape, profile.arm(arm.getKey()));
        }
        return ConduitFrame.shape(state, shape);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return ConduitFrame.of(state) == ConduitFrame.State.FRAME
                ? ConduitFrame.HOLLOW : getShape(state, level, pos, context);
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) { return Shapes.empty(); }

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
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(WATERLOGGED,
                context.getLevel().getFluidState(context.getClickedPos()).is(Fluids.WATER));
        return withConnections(state, context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction side, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos from) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (level.getBlockEntity(pos) instanceof FluidPipe pipe) pipe.neighborChanged(from);
        return CableBlock.withStraight(state.setValue(CableBlock.CONNECTIONS.get(side),
                level instanceof Level world ? connects(world, pos, side) : neighbor.getBlock() instanceof FluidPipeBlock));
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        if (level.getBlockEntity(pos) instanceof FluidPipe pipe) pipe.neighborChanged(from);
        BlockState updated = withConnections(state, level, pos);
        if (updated != state) level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        ConduitFrame.dropOnRemove(state, level, pos, replacement);
        if (!state.is(replacement.getBlock()) && level.getBlockEntity(pos) instanceof FluidPipe pipe) pipe.invalidateNetwork();
        super.onRemove(state, level, pos, replacement, moving);
    }

    BlockState withConnections(BlockState state, Level level, BlockPos pos) {
        for (Direction dir : Direction.values()) {
            state = state.setValue(CableBlock.CONNECTIONS.get(dir), connects(level, pos, dir));
        }
        return CableBlock.withStraight(state);
    }

    private static boolean connects(Level level, BlockPos pos, Direction side) {
        BlockPos neighbor = pos.relative(side);
        if (!level.isLoaded(neighbor)) return false;
        var state = level.getBlockState(neighbor);
        if (state.getBlock() instanceof FluidPipeBlock) return true;
        if (state.getBlock() instanceof FluidPumpBlock) {
            var entity = level.getBlockEntity(neighbor);
            return entity instanceof FluidPump pump ? pump.open(side.getOpposite())
                    : state.getValue(FluidPumpBlock.INTAKE) != side.getOpposite();
        }
        return FluidStorage.SIDED.find(level, neighbor, side.getOpposite()) != null;
    }
}
