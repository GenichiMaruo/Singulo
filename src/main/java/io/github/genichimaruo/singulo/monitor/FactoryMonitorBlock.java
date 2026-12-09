package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.network.MonitorRequestPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.lab.LabDecorBlock;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 机のモニター（0.21.0 から使える）: 使うと工場モニターの画面（{@link FactoryMonitor}）を開く。
 * 0.26.0 から、置いた・使ったモニターは電力と困りごとを記録し（{@link FactoryMonitorBlockEntity}）、困りごとがあると
 * まわりへレッドストーン信号を、コンパレーターへ困りごとの数を出す。
 */
public class FactoryMonitorBlock extends LabDecorBlock implements EntityBlock {

    public FactoryMonitorBlock(Properties properties, VoxelShape shape) {
        super(properties, shape, null, null);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && !serverPlayer.isSpectator()) {
            if (level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be) {
                be.activate();
            }
            MonitorRequestPayload.send(serverPlayer, pos, true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player && level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be) {
            be.activate();
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FactoryMonitorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != SinguloBlockEntities.FACTORY_MONITOR.get()) return null;
        return (l, p, s, be) -> FactoryMonitorBlockEntity.serverTick(l, p, s, (FactoryMonitorBlockEntity) be);
    }

    @Override
    public boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be ? be.alarm() : 0;
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof FactoryMonitorBlockEntity be ? be.signal() : 0;
    }
}
