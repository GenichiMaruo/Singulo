package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.energy.SinguloEnergyStorage;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.ruin.AndroidJam;
import java.util.Comparator;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 電力で動く守りの設備（0.25.0）。どちらも防衛戦の外でも働く。
 * <ul>
 *   <li>粒子ビーム砲台（{@link #turret}）: {@link #TURRET_RANGE} ブロック以内で見えている一番近い敵（敵対モブ。護衛のアンドロイド・
 *       飼われた動物は除く）を、{@link #TURRET_INTERVAL} tick ごとに撃つ（{@link #TURRET_DAMAGE} ダメージ、1発 {@link #TURRET_FE} FE）。
 *       ほかの MOD の敵にも効く</li>
 *   <li>待ち伏せジャマー塔（{@link #jammer}）: {@link #JAMMER_INTERVAL} tick ごとに、{@link #JAMMER_RADIUS} ブロック以内の遺構の
 *       アンドロイドと警備ドローンを {@link #JAMMER_TICKS} tick 止める（1回 {@link #JAMMER_FE} FE。止める相手がいるときだけ使う）。
 *       指揮官には効きにくく、破砕型は何度か受けると振り切る</li>
 * </ul>
 * 電力が1回分あるあいだ灯がつく。
 */
public class DefenseDeviceBlockEntity extends BlockEntity implements io.github.genichimaruo.singulo.machine.MachineReport.Source {
    public static final int TURRET_CAPACITY = 200_000, TURRET_FE = 4_000, TURRET_INTERVAL = 20;
    public static final double TURRET_RANGE = 20;
    public static final float TURRET_DAMAGE = 10;
    public static final int JAMMER_CAPACITY = 400_000, JAMMER_FE = 30_000, JAMMER_INTERVAL = 160, JAMMER_TICKS = 60;
    public static final double JAMMER_RADIUS = 12;
    static final int MAX_RECEIVE = 20_000;

    private final boolean jammer;
    private final SinguloEnergyStorage energy;
    private int cooldown;

    public DefenseDeviceBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, boolean jammer) {
        super(type, pos, state);
        this.jammer = jammer;
        this.energy = new SinguloEnergyStorage(jammer ? JAMMER_CAPACITY : TURRET_CAPACITY, MAX_RECEIVE, 0, this::setChanged);
    }

    public static DefenseDeviceBlockEntity turret(BlockPos pos, BlockState state) {
        return new DefenseDeviceBlockEntity(SinguloBlockEntities.BEAM_TURRET.get(), pos, state, false);
    }

    public static DefenseDeviceBlockEntity jammer(BlockPos pos, BlockState state) {
        return new DefenseDeviceBlockEntity(SinguloBlockEntities.JAMMER_TOWER.get(), pos, state, true);
    }

    public SinguloEnergyStorage energy() {
        return energy;
    }

    /** 工場モニター・Jade: 1回分の電力があれば稼働（待ち受け中）、なければ電力不足。 */
    @Override
    public io.github.genichimaruo.singulo.machine.MachineReport report() {
        var state = energy.getEnergyStored() >= (jammer ? JAMMER_FE : TURRET_FE)
                ? io.github.genichimaruo.singulo.machine.MachineReport.State.RUN
                : io.github.genichimaruo.singulo.machine.MachineReport.State.NO_POWER;
        return io.github.genichimaruo.singulo.machine.MachineReport.simple(state, getBlockState().getBlock().getName(),
                energy.getEnergyStored(), energy.getMaxEnergyStored());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DefenseDeviceBlockEntity be) {
        be.tick((ServerLevel) level, state);
    }

    private void tick(ServerLevel level, BlockState state) {
        int cost = jammer ? JAMMER_FE : TURRET_FE;
        boolean ready = energy.getEnergyStored() >= cost;
        if (state.hasProperty(AbstractMachineBlock.LIT) && state.getValue(AbstractMachineBlock.LIT) != ready) {
            level.setBlock(worldPosition, state.setValue(AbstractMachineBlock.LIT, ready), 3);
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (!ready) {
            return;
        }
        if (jammer) {
            pulse(level);
        } else {
            fire(level);
        }
    }

    /** 敵か（敵対モブ。護衛のアンドロイド・飼われた動物は除く）。 */
    public static boolean hostile(Mob m) {
        return m.isAlive() && m instanceof Enemy && !(m instanceof RuinAndroid a && a.isGuard())
                && !(m instanceof TamableAnimal t && t.isTame());
    }

    @Nullable
    private Mob aim(ServerLevel level) {
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, 0.7, 0);
        return level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(TURRET_RANGE),
                        m -> hostile(m) && m.distanceToSqr(eye) <= TURRET_RANGE * TURRET_RANGE && visible(level, eye, m))
                .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(eye))).orElse(null);
    }

    private boolean visible(ServerLevel level, Vec3 eye, Mob m) {
        Vec3 to = m.getEyePosition();
        var hit = level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, m));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(worldPosition);
    }

    private void fire(ServerLevel level) {
        Mob target = aim(level);
        if (target == null) {
            cooldown = 5;
            return;
        }
        energy.consume(TURRET_FE);
        cooldown = TURRET_INTERVAL;
        Vec3 eye = Vec3.atCenterOf(worldPosition).add(0, 0.7, 0);
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0);
        Vec3 step = to.subtract(eye);
        double len = step.length();
        step = step.normalize();
        for (double t = 0.6; t < len; t += 0.4) {
            Vec3 p = eye.add(step.scale(t));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
        level.sendParticles(ParticleTypes.FLASH, to.x, to.y, to.z, 1, 0, 0, 0, 0);
        level.playSound(null, worldPosition, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.7F, 2.0F);
        target.hurt(level.damageSources().magic(), TURRET_DAMAGE);
    }

    private void pulse(ServerLevel level) {
        Vec3 c = Vec3.atCenterOf(worldPosition);
        boolean any = !level.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(JAMMER_RADIUS),
                m -> (m instanceof RuinAndroid a && !a.isGuard() && !a.jammed() || m instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone d && !d.jammed())
                        && m.isAlive() && m.distanceToSqr(c) <= JAMMER_RADIUS * JAMMER_RADIUS).isEmpty();
        if (!any) {
            cooldown = 10;
            return;
        }
        energy.consume(JAMMER_FE);
        cooldown = JAMMER_INTERVAL;
        AndroidJam.jamFor(level, c, JAMMER_RADIUS, JAMMER_TICKS);
        level.playSound(null, worldPosition, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 0.6F, 1.8F);
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI * 2 / 48;
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x + Math.cos(a) * JAMMER_RADIUS, c.y, c.z + Math.sin(a) * JAMMER_RADIUS, 1, 0, 0.2, 0, 0);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("energy", energy.getEnergyStored());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        energy.setEnergy(tag.getInt("energy"));
    }
}
