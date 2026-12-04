package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 防衛戦の指揮官の技（0.25.0）。
 * <ul>
 *   <li>シールド: ビーコンを覆うシールドがあれば、縁の外（{@link #DRAIN_RANGE} ブロック以内）で立ち止まり、光の線で塔の電力を吸う
 *       （{@link #DRAIN_PER_TICK} FE/t）。吸う間は動かないので、外へ打って出て倒す。電力が尽きると、{@link #OVERLOAD_TICKS} tick 守りが切れる</li>
 *   <li>増援: シールドがなければ、ときどき立ち止まって側面へ増援を呼ぶ。合図（{@link #CALL_TICKS} tick）の間に倒すか、
 *       最大体力の {@link #STAGGER} 以上のダメージを与えて怯ませれば止まる。止められなければ、予告した方向に増援のポッドが落ちる</li>
 * </ul>
 */
public class RaidCommanderGoal extends Goal {
    static final double DRAIN_RANGE = 6;
    public static final int DRAIN_PER_TICK = 40_000;
    public static final int OVERLOAD_TICKS = 400;
    public static final int CALL_TICKS = 100, CALL_FIRST = 300, CALL_EVERY = 600;
    public static final float STAGGER = 0.15F;
    /** 増援を呼べる、ビーコンからの距離。 */
    static final double CALL_RANGE = 72;

    private final RuinAndroid android;
    @Nullable
    private ShieldTowerBlockEntity shield;
    /** 増援の合図: 始めた時刻（-1 なら呼んでいない）、そのときの体力、方向。 */
    private long callStart = -1;
    private float callHealth;
    private float callDir;
    private long nextCall = -1;

    public RaidCommanderGoal(RuinAndroid android) {
        this.android = android;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!android.raider() || !android.raidCommander() || !android.active() || android.getTarget() != null
                || !(android.level() instanceof ServerLevel level)) {
            return false;
        }
        LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null) {
            return false;
        }
        shield = drainable(level, beacon);
        if (shield != null) {
            return true;
        }
        long now = level.getGameTime();
        if (nextCall < 0) {
            nextCall = now + CALL_FIRST;
        }
        return now >= nextCall && android.distanceToSqr(Vec3.atCenterOf(beacon.getBlockPos())) < CALL_RANGE * CALL_RANGE;
    }

    /** 吸える塔（ビーコンを覆い、電力が残っていて、自分が縁の外のすぐそばにいる）。 */
    @Nullable
    private ShieldTowerBlockEntity drainable(ServerLevel level, LureBeaconBlockEntity beacon) {
        double r = ShieldTowerBlockEntity.radius();
        for (ShieldTowerBlockEntity s : ShieldTowerBlockEntity.covering(level, Vec3.atCenterOf(beacon.getBlockPos()), 4)) {
            double d = Math.sqrt(android.position().distanceToSqr(s.domeCenter()));
            if (d > r - 1 && d < r + DRAIN_RANGE && s.energy().getEnergyStored() > 0) {
                return s;
            }
        }
        return null;
    }

    @Override
    public void start() {
        android.getNavigation().stop();
        if (shield == null && android.level() instanceof ServerLevel level) {
            LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
            if (beacon == null) return;
            // 側面: ビーコンから見た自分の方向から、左右どちらかへ90度
            Vec3 c = Vec3.atCenterOf(beacon.getBlockPos());
            float own = (float) (Mth.atan2(-(android.getX() - c.x), android.getZ() - c.z) * Mth.RAD_TO_DEG);
            callDir = Mth.wrapDegrees(own + (android.getRandom().nextBoolean() ? 90 : -90));
            callStart = level.getGameTime();
            callHealth = android.getHealth();
            level.playSound(null, android.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 2.0F, 0.7F);
            tellNear(level, beacon, Component.translatable("gui.singulo.lure_beacon.calling",
                    Component.translatable("gui.singulo.lure_beacon.dir." + RaidWaves.compass(callDir))).withStyle(ChatFormatting.RED));
        } else if (shield != null && android.level() instanceof ServerLevel level) {
            level.playSound(null, android.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.0F, 0.5F);
            LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
            if (beacon != null) {
                tellNear(level, beacon, Component.translatable("gui.singulo.lure_beacon.draining").withStyle(ChatFormatting.RED));
            }
        }
    }

    @Override
    public boolean canContinueToUse() {
        if (!android.raider() || !android.active() || android.getTarget() != null || !(android.level() instanceof ServerLevel level)) {
            return false;
        }
        if (shield != null) {
            return !shield.isRemoved() && shield.protectionLevel() >= 4 && shield.energy().getEnergyStored() > 0;
        }
        return callStart >= 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        if (callStart >= 0 && android.level() instanceof ServerLevel level) {
            nextCall = level.getGameTime() + CALL_EVERY;   // 止められた・中断した
        }
        callStart = -1;
        shield = null;
    }

    @Override
    public void tick() {
        if (!(android.level() instanceof ServerLevel level)) {
            return;
        }
        android.getNavigation().stop();
        LureBeaconBlockEntity beacon = LureBeaconBlockEntity.beaconOf(level, android, true);
        if (beacon == null) {
            callStart = -1;
            shield = null;
            return;
        }
        if (shield != null) {
            drain(level, beacon, shield);
        } else if (callStart >= 0) {
            call(level, beacon);
        }
    }

    /** 塔の電力を吸う。尽きたら、しばらく守りを切る。 */
    private void drain(ServerLevel level, LureBeaconBlockEntity beacon, ShieldTowerBlockEntity s) {
        Vec3 center = s.domeCenter();
        android.getLookControl().setLookAt(center.x, center.y, center.z);
        var energy = s.energy();
        int left = Math.max(0, energy.getEnergyStored() - DRAIN_PER_TICK);
        energy.setEnergy(left);
        s.setChanged();
        if (android.tickCount % 3 == 0) {
            // 光の線: 胸から、ドームの縁（塔の方向）まで
            Vec3 from = android.position().add(0, android.getBbHeight() * 0.6, 0);
            Vec3 toward = center.subtract(from);
            double len = Math.max(0, toward.length() - ShieldTowerBlockEntity.radius());
            Vec3 step = toward.normalize();
            var dust = new DustParticleOptions(new Vector3f(1.0F, 0.3F, 0.4F), 1.2F);
            for (double t = 0; t <= len; t += 0.5) {
                Vec3 p = from.add(step.scale(t));
                level.sendParticles(dust, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
        if (left == 0) {
            s.overload(level.getGameTime() + OVERLOAD_TICKS);
            level.playSound(null, s.getBlockPos(), SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 3.0F, 0.5F);
            tellNear(level, beacon, Component.translatable("gui.singulo.lure_beacon.shield_down", OVERLOAD_TICKS / 20)
                    .withStyle(ChatFormatting.RED));
            android.noteRaidProgress();
            shield = null;
        }
    }

    /** 増援の合図。怯ませる（大きなダメージ）と止まる。合図が終われば、ビーコンへ増援を頼む。 */
    private void call(ServerLevel level, LureBeaconBlockEntity beacon) {
        long t = level.getGameTime() - callStart;
        if (callHealth - android.getHealth() >= android.getMaxHealth() * STAGGER) {
            level.playSound(null, android.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 1.5F, 0.7F);
            tellNear(level, beacon, Component.translatable("gui.singulo.lure_beacon.call_stopped").withStyle(ChatFormatting.GREEN));
            callStart = -1;                            // stop() で次の合図を遅らせる
            return;
        }
        if (t % 5 == 0) {
            double r = 1.2 + t / (double) CALL_TICKS;
            for (int i = 0; i < 12; i++) {
                double a = i * Mth.TWO_PI / 12 + t * 0.1;
                level.sendParticles(ParticleTypes.WITCH, android.getX() + Math.cos(a) * r, android.getY() + 0.2, android.getZ() + Math.sin(a) * r,
                        1, 0, 0.05, 0, 0);
            }
        }
        if (t >= CALL_TICKS) {
            beacon.reinforce(level, callDir, RaidWaves.reinforcements(beacon.stage()));
            callStart = -1;
        }
    }

    private static void tellNear(ServerLevel level, LureBeaconBlockEntity beacon, Component message) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(beacon.getBlockPos()).inflate(LureBeaconBlockEntity.PARTICIPATION))) {
            p.displayClientMessage(message, false);
        }
    }
}
