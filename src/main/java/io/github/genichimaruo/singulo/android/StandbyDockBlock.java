package io.github.genichimaruo.singulo.android;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.Comparator;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import net.minecraft.ChatFormatting;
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
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * アンドロイド待機ドック（0.26.0）。素手で使うと、近くにいる自分の護衛アンドロイド（まだどのドックにも紐づいていない、いちばん近い1体）と紐づける。
 * 紐づいていれば、使うとその様子を知らせ、スニークして使うと紐づけを外す。壊すと紐づけも外れる。
 */
public class StandbyDockBlock extends Block implements EntityBlock, io.github.genichimaruo.singulo.compat.RemovalAwareBlock {
    public static final MapCodec<StandbyDockBlock> CODEC = simpleCodec(StandbyDockBlock::new);
    public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 6, 16);

    public StandbyDockBlock(Properties properties) {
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

    /** 置いた人の方を向く（アンドロイドは置いた人の方を向いて立つ）。 */
    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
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
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server)) {
            return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
        }
        if (sp.isSpectator() || !sp.isAlive() || !server.mayInteract(sp, pos)
                || io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.locked(server, pos, sp)
                || !(server.getBlockEntity(pos) instanceof StandbyDockBlockEntity dock)) {
            return InteractionResult.PASS;
        }
        UUID linked = dock.linked();
        if (linked != null) {
            RuinAndroid a = server.getEntity(linked) instanceof RuinAndroid r ? r : null;
            if (sp.isShiftKeyDown()) {
                unlink(server, pos, dock);
                sp.sendOverlayMessage(Component.translatable("message.singulo.standby_dock.unlinked"));
                server.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.4F, 1.6F);
            } else {
                Component name = a == null ? Component.translatable("message.singulo.standby_dock.far") : a.getDisplayName();
                sp.sendOverlayMessage(Component.translatable(dock.occupied() ? "message.singulo.standby_dock.docked"
                        : "message.singulo.standby_dock.away", name));
            }
            return InteractionResult.CONSUME;
        }
        RuinAndroid pick = candidate(server, pos, sp);
        if (pick == null) {
            sp.sendOverlayMessage(Component.translatable("message.singulo.standby_dock.none", StandbyDockBlockEntity.LINK_RANGE)
                    .withStyle(ChatFormatting.GRAY));
            return InteractionResult.CONSUME;
        }
        dock.link(pick.getUUID());
        pick.setStandbyDock(pos);
        sp.sendOverlayMessage(Component.translatable("message.singulo.standby_dock.linked", pick.getDisplayName()));
        server.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6F, 1.5F);
        return InteractionResult.CONSUME;
    }

    /** 紐づける相手: 持ち主の、印刷済みの護衛で、まだどのドックにも紐づいていない、いちばん近い1体。 */
    @Nullable
    public static RuinAndroid candidate(ServerLevel level, BlockPos pos, Player owner) {
        AABB box = new AABB(pos).inflate(StandbyDockBlockEntity.LINK_RANGE);
        return level.getEntitiesOfClass(RuinAndroid.class, box, a -> a.isAlive() && a.isGuard() && a.printed()
                        && owner.getUUID().equals(a.owner()) && a.standbyDock() == null)
                .stream().min(Comparator.comparingDouble(a -> a.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)))
                .orElse(null);
    }

    static void unlink(ServerLevel level, BlockPos pos, StandbyDockBlockEntity dock) {
        UUID linked = dock.linked();
        if (linked != null && level.getEntity(linked) instanceof RuinAndroid a && pos.equals(a.standbyDock())) {
            a.setStandbyDock(null);
        }
        dock.link(null);
    }

    @Override
    public void beforeEntityRemoval(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moving) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server
                && server.getBlockEntity(pos) instanceof StandbyDockBlockEntity dock) {
            unlink(server, pos, dock);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new StandbyDockBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() || type != SinguloBlockEntities.STANDBY_DOCK.get() ? null
                : (l, p, s, be) -> StandbyDockBlockEntity.serverTick(l, p, s, (StandbyDockBlockEntity) be);
    }
}
