package io.github.genichimaruo.singulo.monitor;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.monitor.StatusProbe.Status;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 状態表示灯（0.26.0）。壁・床・天井に付け、付けた先の装置（機械・誘引ビーコン・制御ターミナル・マルチブロックのコントローラーと
 * 搬入出ポート）の様子を色と明滅で示す: 稼働は緑、待機は琥珀のゆっくりした明滅、停止（電源を切った）は暗い赤、警告（電力不足・満杯・
 * 未形成・ビーコンの耐久の危険など）は赤の速い点滅。何もつながっていなければ消える。
 * <p>ブロックエンティティは持たず、1秒ごとの予約した tick で読み直し、変わったときだけ状態を書き換える（色と明滅はモデルの絵）。
 * 付けた先が変わったときはすぐに読み直す。コンパレーターへ状態の番号（なし0・停止1・待機2・稼働3・警告4）を出す。
 */
public class StatusLampBlock extends DirectionalBlock {
    public static final MapCodec<StatusLampBlock> CODEC = simpleCodec(StatusLampBlock::new);
    public static final DirectionProperty FACING = DirectionalBlock.FACING;
    public static final EnumProperty<Status> STATUS = EnumProperty.create("status", Status.class);
    /** 読み直す間隔（tick）。 */
    public static final int POLL = 20;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.UP, Block.box(4, 0, 4, 12, 5, 12));
        SHAPES.put(Direction.DOWN, Block.box(4, 11, 4, 12, 16, 12));
        SHAPES.put(Direction.NORTH, Block.box(4, 4, 11, 12, 12, 16));
        SHAPES.put(Direction.SOUTH, Block.box(4, 4, 0, 12, 12, 5));
        SHAPES.put(Direction.WEST, Block.box(11, 4, 4, 16, 12, 12));
        SHAPES.put(Direction.EAST, Block.box(0, 4, 4, 5, 12, 12));
    }

    public StatusLampBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(STATUS, Status.NONE));
    }

    @Override
    protected MapCodec<? extends DirectionalBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STATUS);
    }

    /** 置いた面の向きを向く（付けた先は、その反対の隣）。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    /** 見る装置の場所（表示灯の後ろの隣）。 */
    public static BlockPos target(BlockPos pos, BlockState state) {
        return pos.relative(state.getValue(FACING).getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide && !old.is(this)) {
            level.scheduleTick(pos, this, 1);
        }
    }

    /** 付けた先が変わったら、すぐに読み直す（すでに予約があれば、それを待つ）。 */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (!level.isClientSide && from.equals(target(pos, state)) && !level.getBlockTicks().hasScheduledTick(pos, this)) {
            level.scheduleTick(pos, this, 1);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        refresh(level, pos, state);
        level.scheduleTick(pos, this, POLL);
    }

    /** 付けた先の様子を読み、変わっていれば状態を書き換える。今の状態を返す。 */
    public static Status refresh(Level level, BlockPos pos, BlockState state) {
        Status now = Status.of(StatusProbe.read(level, target(pos, state)));
        if (now != state.getValue(STATUS)) {
            level.setBlock(pos, state.setValue(STATUS, now), Block.UPDATE_ALL);
        }
        return now;
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(STATUS).signal();
    }
}
