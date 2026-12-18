package io.github.genichimaruo.singulo.gravity;

import com.mojang.serialization.MapCodec;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * 重力パネル（低重力・高重力）と無重力ブロック。電力が届いている（POWERED）低重力・高重力パネルに乗ると、次に着地するまで重力が変わる
 * （{@link GravityEffects}）。働いている無重力ブロックの上の空間は無重力になる（{@link ZeroGravity}）。
 * 電力はパネル受電器から、つながったパネルを伝って届く（{@link GravityReceiverBlockEntity}）。
 * <p>
 * 見た目は隣の同じパネルとつながる: 6方向の接続（同じ種類のパネルが隣にあるか）を状態に持ち、
 * つながっていない辺にだけ縁取りを重ねる（ブロックの状態定義は tools/gen_data.py の gravity_panel_models）。
 */
public class GravityPanelBlock extends Block {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final Map<Direction, BooleanProperty> CONNECTIONS = new EnumMap<>(Direction.class);

    static {
        CONNECTIONS.put(Direction.NORTH, BlockStateProperties.NORTH);
        CONNECTIONS.put(Direction.SOUTH, BlockStateProperties.SOUTH);
        CONNECTIONS.put(Direction.EAST, BlockStateProperties.EAST);
        CONNECTIONS.put(Direction.WEST, BlockStateProperties.WEST);
        CONNECTIONS.put(Direction.UP, BlockStateProperties.UP);
        CONNECTIONS.put(Direction.DOWN, BlockStateProperties.DOWN);
    }

    /** 重力の種類。 */
    public enum Kind {
        LOW, HIGH, ZERO
    }

    private final Kind kind;

    public GravityPanelBlock(Properties properties, Kind kind) {
        super(properties);
        this.kind = kind;
        BlockState state = stateDefinition.any().setValue(POWERED, false);
        for (BooleanProperty p : CONNECTIONS.values()) {
            state = state.setValue(p, false);
        }
        registerDefaultState(state);
    }

    public Kind kind() {
        return kind;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(p -> new GravityPanelBlock(p, kind));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        CONNECTIONS.values().forEach(builder::add);
        builder.add(POWERED);
    }

    /** 見た目がつながる相手（同じ種類のパネル）。 */
    private boolean joins(BlockState other) {
        return other.getBlock() instanceof GravityPanelBlock p && p.kind == kind;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        BlockGetter level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        for (Direction dir : Direction.values()) {
            state = state.setValue(CONNECTIONS.get(dir), joins(level.getBlockState(pos.relative(dir))));
        }
        return state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!old.is(this)) PanelTopology.changed(level, pos);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, boolean moving) {
        BlockState newState = level.getBlockState(pos);
        if (!state.is(newState.getBlock())) PanelTopology.changed(level, pos);
        if (kind == Kind.ZERO && !state.is(newState.getBlock())) {
            ZeroGravity.remove(level, pos);                           // 壊れた無重力ブロックの上は、すぐに重力が戻る
        }
    }

    @Override
    protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos neighborPos, BlockState neighborState, net.minecraft.util.RandomSource random) {
        return state.setValue(CONNECTIONS.get(dir), joins(neighborState));
    }
}
