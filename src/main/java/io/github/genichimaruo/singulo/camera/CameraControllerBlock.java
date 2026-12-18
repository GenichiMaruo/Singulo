package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

/** 監視カメラの操作盤と、全天球映像を投影する人工空パネルの制御盤。 */
public final class CameraControllerBlock extends HorizontalDirectionalBlock implements EntityBlock {
    private final boolean panoramic;

    public CameraControllerBlock(Properties properties, boolean panoramic) {
        super(properties);
        this.panoramic = panoramic;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public boolean panoramic() { return panoramic; }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof CameraSettingsBlockEntity be) {
            be.assignOwner(player);
        }
    }

    @Override
    protected MapCodec<CameraControllerBlock> codec() {
        return simpleCodec(p -> new CameraControllerBlock(p, panoramic));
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
        if (!player.getMainHandItem().isEmpty() || player.isSpectator() || !player.isAlive() || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            if (player.isSecondaryUseActive()) CameraAccess.open(player, pos);
            else io.github.genichimaruo.singulo.client.CameraControlScreen.open(pos);
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CameraControllerBlockEntity(pos, state);
    }
}
