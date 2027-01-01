package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import java.util.function.Supplier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** 監視カメラの操作盤と、全天球映像を投影する人工空パネルの制御盤。 */
public final class CameraControllerBlock extends HorizontalDirectionalBlock implements EntityBlock, WiredVideoTerminal {
    private final boolean panoramic;

    private final Supplier<BlockEntityType<CameraControllerBlockEntity>> entityType;

    CameraControllerBlock(Properties properties, boolean panoramic, Supplier<BlockEntityType<CameraControllerBlockEntity>> entityType) {
        super(properties);
        this.entityType = entityType;
        this.panoramic = panoramic;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public boolean panoramic() { return panoramic; }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof CameraControllerBlockEntity be) {
            be.assignOwner(player);
        }
    }

    @Override
    protected MapCodec<CameraControllerBlock> codec() {
        return simpleCodec(p -> new CameraControllerBlock(p, panoramic, entityType));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (panoramic || !player.getMainHandItem().isEmpty()
                || player.isSpectator() || !player.isAlive() || !player.mayBuild()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer actor) || !(level.getBlockEntity(pos) instanceof CameraControllerBlockEntity control))
            return InteractionResult.PASS;
        if (player.isSecondaryUseActive()) {
            CameraTransportNetworking.openAccess(actor, control);
            return InteractionResult.CONSUME;
        }
        if (!control.canControl(actor)) {
            actor.displayClientMessage(Component.translatable("gui.singulo.camera.denied"), true);
            return InteractionResult.CONSUME;
        }
        CameraTransportNetworking.openControl(actor, control);
        return InteractionResult.CONSUME;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CameraControllerBlockEntity(entityType.get(), pos, state);
    }
}
