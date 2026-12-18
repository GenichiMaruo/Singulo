package io.github.genichimaruo.singulo.camera;

import com.mojang.serialization.MapCodec;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** 1台で4画面または9画面を受信する独立型モニター。 */
public final class SplitMonitorBlock extends CameraFacingBlock {
    private static final MapCodec<SplitMonitorBlock> CODEC = simpleCodec(SplitMonitorBlock::new);

    public SplitMonitorBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<SplitMonitorBlock> codec() {
        return CODEC;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SplitMonitorBlockEntity(pos, state);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && placer instanceof Player player
                && level.getBlockEntity(pos) instanceof SplitMonitorBlockEntity monitor) monitor.assignOwner(player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || player.isSpectator() || !player.isAlive() || !player.mayBuild()
                || !(level.getBlockEntity(pos) instanceof SplitMonitorBlockEntity monitor)) return InteractionResult.PASS;
        if (level.isClientSide()) {
            if (player.isSecondaryUseActive()) CameraAccess.open(player, pos);
            else if (monitor.canOperate(player) && monitor.canView(player)) {
                io.github.genichimaruo.singulo.client.MonitorScreen.open(monitor);
            } else player.sendOverlayMessage(Component.translatable("gui.singulo.camera.denied"));
        }
        return io.github.genichimaruo.singulo.compat.Interactions.sidedSuccess(level.isClientSide());
    }
}
