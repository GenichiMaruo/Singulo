package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 重力井戸の罠（0.25.0）。敵（敵対モブ。護衛のアンドロイドは除く）が上に乗ると、まわり {@link #RADIUS} ブロックの敵を
 * 中心へ引き寄せ、{@link #SLOW_TICKS} tick 足を止める。そのあと {@link #COOLDOWN} tick 休む（灯が消える）。電力は要らない。
 * 破砕型は何度か受けると振り切る（{@link RuinAndroid#raidResistsDisruption}）。防衛戦の外でも、ほかの MOD の敵に効く。
 */
public class GravityWellTrapBlock extends Block {
    public static final double RADIUS = 5;
    public static final int SLOW_TICKS = 60, COOLDOWN = 200;
    /**
     * 床に伏せた低い板（四隅の柱の先まで 5.5 ピクセル）。乗ったかどうか（stepOn）は足もとから 0.2 下のブロックで決まるので、
     * 0.2 ブロックより低くはしない。
     */
    static final net.minecraft.world.phys.shapes.VoxelShape SHAPE = Block.box(0, 0, 0, 16, 5.5, 16);

    @Override
    protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos,
            net.minecraft.world.phys.shapes.CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return true;
    }

    public GravityWellTrapBlock(Properties properties) {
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

    /** 罠にかかる相手か（敵対モブ。護衛のアンドロイドは除く）。 */
    public static boolean prey(Entity e) {
        return e instanceof Mob m && m.isAlive() && e instanceof Enemy && !(e instanceof RuinAndroid a && a.isGuard());
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        super.stepOn(level, pos, state, entity);
        if (level instanceof ServerLevel server && state.getValue(AbstractMachineBlock.LIT) && prey(entity)) {
            spring(server, pos, state);
        }
    }

    /** 罠が働く: まわりの敵を引き寄せて足を止める。引いた数を返す。 */
    public static int spring(ServerLevel level, BlockPos pos, BlockState state) {
        Vec3 c = Vec3.atCenterOf(pos).add(0, 0.5, 0);
        int n = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(RADIUS),
                e -> prey(e) && e.distanceToSqr(c) <= RADIUS * RADIUS)) {
            if (e instanceof RuinAndroid a && a.raidResistsDisruption()) {
                continue;                              // 破砕型の振り切り
            }
            Vec3 pull = c.subtract(e.position());
            double len = pull.length();
            if (len > 0.3) {
                e.setDeltaMovement(pull.scale(Math.min(1.2, 0.35 * len) / len).add(0, 0.1, 0));
                e.hurtMarked = true;
            }
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOW_TICKS, 5, false, true));
            n++;
        }
        level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, false), Block.UPDATE_ALL);
        level.scheduleTick(pos, state.getBlock(), COOLDOWN);
        level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, 1.2F, 0.6F);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 60, RADIUS / 2, 0.5, RADIUS / 2, 0.2);
        return n;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(AbstractMachineBlock.LIT)) {
            level.setBlock(pos, state.setValue(AbstractMachineBlock.LIT, true), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 0.6F, 1.4F);
        }
    }
}
