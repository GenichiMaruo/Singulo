package io.github.genichimaruo.singulo.control;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.machine.SimpleMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 制御ターミナル（0.26.0）のブロック。置いた人が持ち主になる。プログラムの emit() で決めた強さの信号を、面ごとに出す
 * （隣のブロックを通して伝える強い信号も同じ強さ）。
 */
public class FactoryControllerBlock extends SimpleMachineBlock<FactoryControllerBlockEntity> {
    public static final MapCodec<FactoryControllerBlock> CODEC = simpleCodec(FactoryControllerBlock::new);

    public FactoryControllerBlock(Properties properties) {
        super(properties, SinguloBlockEntities.FACTORY_CONTROLLER, FactoryControllerBlockEntity::new, FactoryControllerBlockEntity::serverTick);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player player && level.getBlockEntity(pos) instanceof FactoryControllerBlockEntity be
                && be.owner() == null) {
            be.setOwner(player.getUUID());
        }
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    /** direction は、問い合わせた隣のブロックからこのブロックへの向き（触れている面はその逆）。 */
    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof FactoryControllerBlockEntity be ? be.output(direction.getOpposite()) : 0;
    }

    @Override
    protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return getSignal(state, level, pos, direction);
    }
}
