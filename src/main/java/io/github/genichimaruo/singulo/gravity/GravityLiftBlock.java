package io.github.genichimaruo.singulo.gravity;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 重力リフト（0.26.0）。置いた面の向きへ光の昇降路を伸ばし、中に入ったプレイヤー・アンドロイド・アイテムを運ぶ（{@link GravityLiftBlockEntity}）。
 * <ul>
 * <li>素手で使うと流れの向き（離れる・近づく）を切り替える。横向きのリフトはスニークして使うと斜め上へ傾ける・戻す</li>
 * <li>レッドストーンの信号を受けると止まる</li>
 * </ul>
 */
public class GravityLiftBlock extends Block implements EntityBlock {
    public static final MapCodec<GravityLiftBlock> CODEC = simpleCodec(GravityLiftBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** 横向きのリフトを斜め上（45度）へ傾けたか。 */
    public static final BooleanProperty ANGLED = BooleanProperty.create("angled");
    /** 流れの向き: false で台から離れる向き、true で台へ近づく向き。 */
    public static final BooleanProperty REVERSE = BooleanProperty.create("reverse");
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** 昇降路が出ているか（電力があり、止められていない。サーバーが決める）。 */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.UP, Block.box(0, 0, 0, 16, 5, 16));
        SHAPES.put(Direction.DOWN, Block.box(0, 11, 0, 16, 16, 16));
        SHAPES.put(Direction.NORTH, Block.box(0, 0, 11, 16, 16, 16));
        SHAPES.put(Direction.SOUTH, Block.box(0, 0, 0, 16, 16, 5));
        SHAPES.put(Direction.WEST, Block.box(11, 0, 0, 16, 16, 16));
        SHAPES.put(Direction.EAST, Block.box(0, 0, 0, 5, 16, 16));
    }

    public GravityLiftBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.UP).setValue(ANGLED, false).setValue(REVERSE, false)
                .setValue(POWERED, false).setValue(LIT, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ANGLED, REVERSE, POWERED, LIT);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace())
                .setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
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
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
        super.neighborChanged(state, level, pos, block, from, moving);
        if (level.isClientSide) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (powered != state.getValue(POWERED)) {
            level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_ALL);
        }
        if (level.getBlockEntity(pos) instanceof GravityLiftBlockEntity be) be.rescanSoon();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (sp.isSpectator() || !sp.isAlive() || !server.mayInteract(sp, pos)
                || io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.locked(server, pos, sp)) {
            return InteractionResult.PASS;
        }
        if (sp.isShiftKeyDown()) {
            if (state.getValue(FACING).getAxis().isVertical()) {
                sp.displayClientMessage(Component.translatable("message.singulo.gravity_lift.vertical"), true);
                return InteractionResult.CONSUME;
            }
            BlockState next = state.cycle(ANGLED);
            server.setBlock(pos, next, Block.UPDATE_ALL);
            sp.displayClientMessage(Component.translatable(next.getValue(ANGLED) ? "message.singulo.gravity_lift.angled"
                    : "message.singulo.gravity_lift.straight"), true);
        } else {
            BlockState next = state.cycle(REVERSE);
            server.setBlock(pos, next, Block.UPDATE_ALL);
            sp.displayClientMessage(Component.translatable(next.getValue(REVERSE) ? "message.singulo.gravity_lift.toward"
                    : "message.singulo.gravity_lift.away"), true);
        }
        if (server.getBlockEntity(pos) instanceof GravityLiftBlockEntity be) be.rescanSoon();
        server.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.5F, 1.4F);
        return InteractionResult.CONSUME;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new GravityLiftBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return type == SinguloBlockEntities.GRAVITY_LIFT.get()
                ? (l, p, s, be) -> GravityLiftBlockEntity.tick(l, p, s, (GravityLiftBlockEntity) be) : null;
    }
}
