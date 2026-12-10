package io.github.genichimaruo.singulo.monitor;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.EnumMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * ホログラム看板（0.26.0）。壁に付ける薄い板で、前の空中に名前と、付けた先の装置の様子を映す。
 * 素手で使うと編集画面（{@code HoloSignScreen}）を開き、名前と表示（名前だけ・様子・数値も）を決める（決めた値は
 * {@link io.github.genichimaruo.singulo.network.HoloSignPayload} で送り、サーバーが距離と場所を確かめてから書く）。
 * 金床で名前を付けた物を持って使っても、その名前を書く（物は減らない）。スニークして素手で使うと名前を消す。
 * 観戦者・倒れている人・守られた場所（スポーン保護・シールドの鍵）では何もしない。
 */
public class HoloSignBlock extends Block implements EntityBlock {
    public static final MapCodec<HoloSignBlock> CODEC = simpleCodec(HoloSignBlock::new);
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        SHAPES.put(Direction.NORTH, Block.box(1, 2, 14, 15, 14, 16));
        SHAPES.put(Direction.SOUTH, Block.box(1, 2, 0, 15, 14, 2));
        SHAPES.put(Direction.WEST, Block.box(14, 2, 1, 16, 14, 15));
        SHAPES.put(Direction.EAST, Block.box(0, 2, 1, 2, 14, 15));
    }

    public HoloSignBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** 壁の横の面に付ければその面の向き、床・天井なら置いた人の方を向く。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction facing = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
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

    /** 使ってよい人か（観戦者・倒れている人・スポーン保護・シールドの鍵を除く）。 */
    public static boolean allowed(ServerLevel level, BlockPos pos, ServerPlayer player) {
        return !player.isSpectator() && player.isAlive() && level.mayInteract(player, pos)
                && !ShieldTowerBlockEntity.locked(level, pos, player);
    }

    /** 金床で名前を付けた物で使うと、その名前を書く。 */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!stack.has(DataComponents.CUSTOM_NAME)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!allowed(server, pos, sp) || !(server.getBlockEntity(pos) instanceof HoloSignBlockEntity sign)) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        sign.setText(stack.getHoverName().getString());
        sp.displayClientMessage(Component.translatable("message.singulo.holo_sign.text", sign.text()), true);
        server.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.3F, 1.8F);
        return ItemInteractionResult.SUCCESS;
    }

    /** 素手で使うと編集画面を開き、スニークすると名前を消す。何かを持っていれば、ふつうに置く・使う。 */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
            if (level.isClientSide && !player.isShiftKeyDown() && !player.isSpectator()) {
                io.github.genichimaruo.singulo.client.HoloSignScreen.open(pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!allowed(server, pos, sp) || !(server.getBlockEntity(pos) instanceof HoloSignBlockEntity sign)) {
            return InteractionResult.PASS;
        }
        if (!sp.isShiftKeyDown()) {
            return InteractionResult.CONSUME;      // 手元で編集画面を開いた
        }
        sign.setText("");
        sign.releaseManual();                      // 制御ターミナルが書いた表示もやめ、自動に戻す（0.27.0）
        sp.displayClientMessage(Component.translatable("message.singulo.holo_sign.cleared"), true);
        server.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.25F, 1.5F);
        return InteractionResult.SUCCESS;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new HoloSignBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != SinguloBlockEntities.HOLO_SIGN.get()) return null;
        return (l, p, s, be) -> HoloSignBlockEntity.serverTick(l, p, s, (HoloSignBlockEntity) be);
    }
}
