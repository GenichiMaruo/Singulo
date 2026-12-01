package io.github.genichimaruo.singulo.pipe;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.cable.CableProfile;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;

/**
 * 液体パイプ（4段階）。隣のパイプ（段階を問わない）と液体を扱うブロックに自動で接続する。
 * 運ぶ液体やガスの種類を問わない。どの面から出し入れするかは、つないだ装置の面の設定で決まる。
 * <p>
 * capacity は1 tick に運べる量（mB）。分かれ目のない区間は {@link FluidPipeNetwork} が1つにまとめ、
 * 経路のいちばん細いところで量が決まる（電線と同じ）。パイプ自体は tick しない。
 */
public class FluidPipeBlock extends CoveredConduitBlock {
    private final java.util.function.LongSupplier capacity;
    private final PipeProfile profile;

    public FluidPipeBlock(Properties properties, long capacity, PipeProfile profile) {
        this(properties, () -> capacity, profile);
    }

    public FluidPipeBlock(Properties properties, java.util.function.LongSupplier capacity, PipeProfile profile) {
        super(properties);
        this.capacity = capacity;
        this.profile = profile;
        BlockState state = stateDefinition.any();
        for (BooleanProperty p : CableBlock.CONNECTIONS.values()) {
            state = state.setValue(p, false);
        }
        registerDefaultState(state.setValue(WATERLOGGED, false).setValue(CableBlock.STRAIGHT, CableProfile.Straight.NONE)
                .setValue(ConduitCover.PROPERTY, ConduitCover.State.NONE));
    }

    /** 1 tick に運べる量（mB）。Long.MAX_VALUE は上限なし。 */
    public long capacity() {
        return capacity.getAsLong();
    }

    public PipeProfile profile() {
        return profile;
    }

    @Override
    public void appendHoverText(net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.Item.TooltipContext context,
                                java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add((capacity() == Long.MAX_VALUE
                ? net.minecraft.network.chat.Component.translatable("tooltip.singulo.fluid_pipe.unlimited")
                : net.minecraft.network.chat.Component.translatable("tooltip.singulo.fluid_pipe.capacity", String.format("%,d", capacity())))
                .withStyle(net.minecraft.ChatFormatting.AQUA));
        super.appendHoverText(stack, context, lines, flag);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(p -> new FluidPipeBlock(p, capacity, profile));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CableBlock.CONNECTIONS.values().forEach(builder::add);
        builder.add(CableBlock.STRAIGHT, ConduitCover.PROPERTY, WATERLOGGED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = profile.core(state.getValue(CableBlock.STRAIGHT));
        for (var e : CableBlock.CONNECTIONS.entrySet()) {
            if (state.getValue(e.getValue())) {
                shape = Shapes.or(shape, profile.arm(e.getKey()));
            }
        }
        return ConduitCover.shape(state, shape);
    }

    private static BlockState connections(BlockState state, Level level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            state = state.setValue(CableBlock.CONNECTIONS.get(d), connects(level, pos, d));
        }
        return CableBlock.withStraight(state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState().setValue(WATERLOGGED, context.getLevel().getFluidState(context.getClickedPos()).is(Fluids.WATER));
        return connections(state, context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighborState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        if (level.getBlockEntity(pos) instanceof FluidPipeBlockEntity pipe) {
            pipe.neighborChanged(neighborPos);
        }
        return CableBlock.withStraight(state.setValue(CableBlock.CONNECTIONS.get(dir), level instanceof Level l ? connects(l, pos, dir)
                : neighborState.getBlock() instanceof FluidPipeBlock));
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos fromPos, boolean moving) {
        // ブロックエンティティや面の設定だけが変わった場合も、接続を取り直す
        if (level.getBlockEntity(pos) instanceof FluidPipeBlockEntity pipe) {
            pipe.neighborChanged(fromPos);
        }
        BlockState updated = connections(state, level, pos);
        if (updated != state) {
            level.setBlock(pos, updated, Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        ConduitCover.dropOnRemove(state, level, pos, newState);
        // 別の段階のパイプに置き換えたときも、ネットワークを作り直す（区間の容量が変わる）
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof FluidPipeBlockEntity pipe) {
            pipe.invalidateNetwork();
        }
        super.onRemove(state, level, pos, newState, moving);
    }

    static boolean connects(Level level, BlockPos pos, Direction dir) {
        BlockPos other = pos.relative(dir);
        if (!level.isLoaded(other)) {
            return false;
        }
        BlockState state = level.getBlockState(other);
        return state.getBlock() instanceof FluidPipeBlock
                || level.getCapability(Capabilities.FluidHandler.BLOCK, other, dir.getOpposite()) != null;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FluidPipeBlockEntity(pos, state);
    }
}
