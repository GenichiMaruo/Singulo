package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.machine.SimpleMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** アンドロイド組立ステーション。置いた人が持ち主になる（印刷した護衛のアンドロイドの持ち主）。 */
public class AndroidStationBlock extends SimpleMachineBlock<AndroidStationBlockEntity> {
    public AndroidStationBlock(Properties properties) {
        super(properties, SinguloBlockEntities.ANDROID_STATION, AndroidStationBlockEntity::new, AndroidStationBlockEntity::serverTick);
    }

    /** コンパレーターに、アンドロイドの体力（1〜15、いなければ 0）を出す。 */
    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, net.minecraft.core.Direction direction) {
        return level.getBlockEntity(pos) instanceof AndroidStationBlockEntity station ? station.signal() : 0;
    }

    /** 警報: 巡回中のアンドロイドが敵の群れ・ボスを見つけると、しばらくレッドストーン信号を出す。 */
    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos, net.minecraft.core.Direction direction) {
        return level.getBlockEntity(pos) instanceof AndroidStationBlockEntity station && station.alarming() ? 15 : 0;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof AndroidStationBlockEntity station) {
            if (placer instanceof Player player) {
                station.setOwner(player.getUUID());
            }
            station.reconcileUnits();       // 中身ごとの物から置いたとき、覚えていたアンドロイドを確かめる
        }
    }

    /**
     * スニーク中に物を持って右クリックすると、標準ではブロックの useItemOn が呼ばれない。ステーションに入れられる物
     * （{@link AndroidStationBlockEntity#quickSlot}）のときだけ、ブロックへの操作を通す（画面を開かずに入れる）。
     */
    public static void onRightClickBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity().isSecondaryUseActive() && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof AndroidStationBlock
                && AndroidStationBlockEntity.quickSlot(event.getItemStack()) >= 0) {
            event.setUseBlock(net.minecraft.util.TriState.TRUE);
        }
    }
}
