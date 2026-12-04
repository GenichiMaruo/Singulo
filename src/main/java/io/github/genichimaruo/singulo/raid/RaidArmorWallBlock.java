package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 自己修復の装甲壁（0.25.0）。防衛戦の部隊は壊せる（ふつうの部隊も）が、持ち去れず、崩れた壁は {@link #REPAIR_TICKS} tick たつと
 * その場で直る（中に何かいれば、いなくなるまで待つ）。崩れている間は通り抜けられる。灯（LIT）が立っている印。
 * プレイヤーはふつうに壊して回収できる。
 */
public class RaidArmorWallBlock extends Block {
    public static final int REPAIR_TICKS = 300;

    public RaidArmorWallBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AbstractMachineBlock.FACING, net.minecraft.core.Direction.NORTH)
                .setValue(AbstractMachineBlock.LIT, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AbstractMachineBlock.FACING, AbstractMachineBlock.LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(AbstractMachineBlock.FACING, context.getHorizontalDirection().getOpposite());
    }

    /** 立っている（崩れていない）か。 */
    public static boolean standing(BlockState state) {
        return state.getValue(AbstractMachineBlock.LIT);
    }

    /** 部隊に崩された: 通り抜けられるようになり、しばらくして直る。 */
    public static void breach(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, false), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.BLOCKS, 1.0F, 0.6F);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.4, 0.4, 0.4, 0.1);
        level.scheduleTick(pos, state.getBlock(), REPAIR_TICKS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (standing(state)) {
            return;
        }
        if (!level.getEntitiesOfClass(Entity.class, new AABB(pos), e -> !e.isSpectator()).isEmpty()) {
            level.scheduleTick(pos, this, 20);         // 中に何かいる: 待つ
            return;
        }
        level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, true), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.8F, 1.6F);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 10, 0.3, 0.3, 0.3, 0.02);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return standing(state) ? Shapes.block() : Shapes.empty();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return !standing(state);
    }
}
