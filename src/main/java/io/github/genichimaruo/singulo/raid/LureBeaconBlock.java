package io.github.genichimaruo.singulo.raid;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 誘引ビーコン（0.25.0）。右クリックで画面を開き、誘引触媒を入れて起動する。休憩中の準備完了・撤収、回収箱の受け取りも画面で行う。
 * 防衛戦の間は壊せない。外されたときの回収箱と触媒の扱いは {@link LureBeaconBlockEntity#onBroken}。
 */
public class LureBeaconBlock extends AbstractMachineBlock {
    public static final MapCodec<LureBeaconBlock> CODEC = simpleCodec(LureBeaconBlock::new);
    private static final VoxelShape FRAME = Shapes.or(
            Block.box(1, 0, 1, 15, 3, 15),
            Block.box(3.5, 3, 3.5, 12.5, 6.65, 12.5),
            Block.box(5.875, 6.65, 5.875, 10.125, 7.25, 10.125),
            electrodeBoxes(1.25, 2, 1.75, 5, 7, 5.25),
            electrodeBoxes(2.25, 7, 2.125, 6, 11.3125, 4.875));
    private static final VoxelShape SIGNAL = Shapes.or(
            Block.box(6.9375, 7.25, 6.9375, 9.0625, 8.25, 9.0625),
            Block.box(5.875, 8.25, 5.875, 10.125, 9.25, 10.125),
            Block.box(5.125, 9.25, 5.125, 10.875, 12.25, 10.875),
            Block.box(5.875, 12.25, 5.875, 10.125, 13.5, 10.125),
            Block.box(6.9375, 13.5, 6.9375, 9.0625, 14.75, 9.0625));
    private static final VoxelShape IDLE_SHAPE = Shapes.or(FRAME, SIGNAL);
    private static final VoxelShape LIT_SHAPE = Shapes.or(FRAME, SIGNAL.move(0, 1.25 / 16, 0));

    /** 北西の電極の一段をブロック中心のまわりに90度ずつ回す。 */
    private static VoxelShape electrodeBoxes(double x0, double y0, double z0, double x1, double y1, double z1) {
        return Shapes.or(Block.box(x0, y0, z0, x1, y1, z1),
                Block.box(16 - z1, y0, x0, 16 - z0, y1, x1),
                Block.box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0),
                Block.box(z0, y0, 16 - x1, z1, y1, 16 - x0));
    }

    public LureBeaconBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(LIT) ? LIT_SHAPE : IDLE_SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new LureBeaconBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, SinguloBlockEntities.LURE_BEACON.get(),
                withBoost(LureBeaconBlockEntity::serverTick));
    }

    /** 防衛戦の間は壊せない（守る核なので、自分で外して逃げることもできない）。 */
    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof LureBeaconBlockEntity be && be.active()) {
            return 0;
        }
        return super.getDestroyProgress(state, player, level, pos);
    }
}
