package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 残響の番人（研究棟のボス）。旧文明の記録を守り続ける警備ホログラム。
 * <ul>
 *   <li>宙に浮いて相手の周りを回り、追いかける光弾を撃つ（体力半分からは5発）</li>
 *   <li>しばらく見られていないと、相手の背後へ跳んで斬りつける（跳ぶ前に光が集まる）。体力半分からは続けて跳ぶ</li>
 *   <li>投影槍: 部屋の残響投影器が一斉に相手を狙い、狙いの線（前触れ）のあとで光の槍を撃つ</li>
 *   <li>投影陣: 相手の足元に光の陣を映し、少しあとで光の柱を立ち上げる（陣の外へ出れば当たらない）</li>
 *   <li>残っている投影器が多いほど実体が薄く、受けるダメージが小さい</li>
 *   <li>体力が半分を切ると、1撃で消える分身を2体呼び、自分も跳んで入れ替わる</li>
 *   <li>倒されると、投影が足元からほどけ、最後に胸の記録結晶が砕ける</li>
 * </ul>
 * 覚醒した個体（覚醒の残響核で呼ぶ攻略後の再戦）は、{@link RuinBoss} の強化に加えて、光弾が1発多く、分身が1体多い。
 * 本気になった瞬間に、壊された投影器を {@value #AWAKENED_REPROJECT} つまで映し直す（1戦に1回）。
 */
public class EchoSentinel extends RuinBoss {
    private static final EntityDataAccessor<Integer> PROJECTORS = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STRIKE = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> MINION = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.BOOLEAN);
    /** 投影槍: 狙いの残り tick、撃った光が残る tick、狙った場所。 */
    private static final EntityDataAccessor<Integer> LANCE = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LANCE_FLASH = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3fc> LANCE_AT = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.VECTOR3);
    /** 投影陣: 立ち上がるまでの残り tick、光の柱が残る tick、陣の中心。 */
    private static final EntityDataAccessor<Integer> CIRCLE = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CIRCLE_FLASH = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3fc> CIRCLE_AT = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> ROUGE_MEMORY_AWARDED = SynchedEntityData.defineId(EchoSentinel.class, EntityDataSerializers.BOOLEAN);

    public static final int EMERGE_TICKS = 100;
    public static final int DEATH_TICKS = 60;
    public static final int ROUGE_SLASH_TICK = 38;
    public static final int ROUGE_REVEAL_TICK = DEATH_TICKS * 9 / 10;
    public static final float KATANA_MEMORY_CHANCE = 0.25F;
    public static final float HEALTH = 320;
    /** 残っている投影器の数（0〜4）ごとの、受けるダメージの倍率。 */
    public static final float[] PROJECTION_FACTOR = {1.0F, 0.65F, 0.4F, 0.22F, 0.1F};
    /**
     * 技のダメージ（ハードモード）。光弾・槍・陣は魔法で、防具を貫く。通常は防具で減るダメージにして、元の値を少し上げる
     * （ダイヤの防具・エンチャントなしで、ぎりぎり勝てるくらい。受けるダメージはハードモードのおよそ3分の1）。
     */
    public static final float BOLT_DAMAGE = 5;
    public static final float BOLT_DAMAGE_NORMAL = 5;
    public static final float STRIKE_DAMAGE_NORMAL = 8;
    public static final float LANCE_DAMAGE_NORMAL = 6;
    public static final float CIRCLE_DAMAGE_NORMAL = 8;
    /** 通常の体力（ハードモードは HEALTH）。 */
    public static final float HEALTH_NORMAL = 240;

    /** いまの設定での体力。 */
    public static float health() {
        var config = io.github.genichimaruo.singulo.generated.ServerConfig.SENTINEL_HEALTH;
        double base = io.github.genichimaruo.singulo.generated.ServerConfig.SPEC.isLoaded() ? config.get() : HEALTH;
        return (float) BossScaling.baseHealth(base * (BossScaling.hardMode() ? 1.0 : (double) HEALTH_NORMAL / HEALTH));
    }
    static final int BOLT_INTERVAL = 36;
    /** 通常の強さで、激昂する前の光弾の間（前半も手を緩めない）。 */
    static final int BOLT_INTERVAL_CALM_NORMAL = 26;
    /** 激昂してから、斬ったあとに続けて回り込む割合（ハードモード / 通常）。 */
    static final float CHAIN_CHANCE = 0.7F;
    static final float CHAIN_CHANCE_NORMAL = 0.6F;
    public static final int BLINK_UNSEEN_TICKS = 24;
    static final int BLINK_COOLDOWN = 90;
    /** 体力半分からの、続けて跳ぶ回数（最初の1回のほかに）。 */
    static final int BLINK_CHAIN = 2;
    /** 背後へ跳んでから斬るまでの tick（光が集まる間に避けられる）。 */
    public static final int STRIKE_WINDUP = 12;
    public static final float STRIKE_DAMAGE = 8.5F;
    static final double STRIKE_RANGE = 3.5;
    /** 投影槍・投影陣のどちらかを使う間隔（体力半分からは短い）。 */
    static final int SKILL_INTERVAL = 70;
    static final int SKILL_INTERVAL_ENRAGED = 46;
    public static final int LANCE_WINDUP = 24;
    public static final float LANCE_DAMAGE = 6;
    public static final double LANCE_RANGE = 28;
    public static final int CIRCLE_WINDUP = 30;
    public static final float CIRCLE_DAMAGE = 7.5F;
    public static final double CIRCLE_RADIUS = 3.5;
    public static final double CIRCLE_RADIUS_ENRAGED = 4.5;
    static final int FLASH_TICKS = 8;
    public static final int MINIONS = 2;
    static final int MINION_INTERVAL = 400;
    public static final int MINION_LIFETIME = 600;
    /** 相手の周りを回る距離と高さ。 */
    static final double ORBIT = 6;
    static final double HOVER = 2.0;
    /**
     * 記録保管室の中で動ける広さ: 核から水平に ROOM_HALF ブロック（四角）、高さは核の上 1〜ROOM_TOP ブロック（足の位置）。
     * 部屋の内側は核から東西8・南北9ブロック、高さ11ブロック。体の幅と高さの分を引いてある。
     */
    public static final double ROOM_HALF = 6.5;
    static final double ROOM_TOP = 8.5;
    /** 部屋からこれ以上はみ出したら（押し出された・壁を壊されたなど）、核の上へ戻る。 */
    public static final double ROOM_SLACK = 1.5;
    /** 覚醒した個体が本気になったとき映し直す投影器の数。 */
    public static final int AWAKENED_REPROJECT = 2;

    private final List<BlockPos> projectors = new ArrayList<>();
    private int boltCooldown = BOLT_INTERVAL;
    private int blinkCooldown = BLINK_COOLDOWN;
    private int skillCooldown = SKILL_INTERVAL / 2;
    private boolean lanceNext = true;
    private int chain;
    private int minionCooldown;
    private int unseenTicks;
    private int life;
    private double orbitAngle;
    /** 覚醒した個体が投影器を映し直したか。 */
    private boolean reprojected;
    private boolean rolledRougeMemory;

    public EchoSentinel(EntityType<? extends EchoSentinel> type, Level level) {
        super(type, level, BossEvent.BossBarColor.BLUE);
        this.xpReward = 500;
        setNoGravity(true);
        orbitAngle = random.nextDouble() * Math.PI * 2;
        if (!level.isClientSide()) {
            // 読み込むときは、このあと保存した体力で上書きされる
            setEffectiveHealth(health());
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, HEALTH)
                .add(Attributes.ATTACK_DAMAGE, STRIKE_DAMAGE)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.6);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PROJECTORS, 0);
        builder.define(STRIKE, 0);
        builder.define(MINION, false);
        builder.define(LANCE, 0);
        builder.define(LANCE_FLASH, 0);
        builder.define(LANCE_AT, new Vector3f());
        builder.define(CIRCLE, 0);
        builder.define(CIRCLE_FLASH, 0);
        builder.define(CIRCLE_AT, new Vector3f());
        builder.define(ROUGE_MEMORY_AWARDED, false);
    }

    @Override
    public int emergeDuration() {
        return EMERGE_TICKS;
    }

    @Override
    public int deathDuration() {
        return DEATH_TICKS;
    }

    @Override
    public double spawnHeight() {
        return 1.0;
    }

    @Override
    public boolean isMinion() {
        return entityData.get(MINION);
    }

    /** 分身にする（体力1、ボスバーなし、しばらくで消える）。 */
    public void makeMinion() {
        entityData.set(MINION, true);
        setEffectiveHealth(1);
        xpReward = 0;
        bossBar.setVisible(false);
    }

    /** 体力が半分（覚醒した個体は 65%）を切ったか（技が増え、速くなる）。 */
    public boolean enraged() {
        return getHealth() <= getMaxHealth() * enrageFraction();
    }

    /** 呼ぶ分身の数。 */
    public int minionCount() {
        return MINIONS + (awakened() ? 1 : 0);
    }

    @Override
    protected String[][] awakenedRewards() {
        return new String[][] {{"overclock_chip", "1"}, {"sentinel_core", "2"}, {"crystal_memory", "2"}, {"echo_chapter", "1"}};
    }

    /** 覚醒戦の隠し報酬。抽選は撃破時に一度だけ行い、記録結晶が砕けるときにメモリが現れる。 */
    @Override
    protected void dropAwakenedBonus(ServerLevel level) {
        if (dead && !rolledRougeMemory) {
            rolledRougeMemory = true;
            entityData.set(ROUGE_MEMORY_AWARDED, random.nextFloat() < KATANA_MEMORY_CHANCE);
        }
    }

    public boolean rougeMemoryAwarded() {
        return entityData.get(ROUGE_MEMORY_AWARDED);
    }

    /** 姿を映している投影器の位置（封印核が渡す）。 */
    public void setProjectors(List<BlockPos> positions) {
        projectors.clear();
        projectors.addAll(positions);
        countProjectors();
    }

    /** 今も残っている投影器の数（描画にも使う）。 */
    public int projectorCount() {
        return entityData.get(PROJECTORS);
    }

    /** 背後へ跳んでから斬るまでの残り tick（0 なら構えていない）。 */
    public int strikeTicks() {
        return entityData.get(STRIKE);
    }

    /** 投影槍の狙いの残り tick（0 なら狙っていない）。 */
    public int lanceTicks() {
        return entityData.get(LANCE);
    }

    /** 投影槍を撃った光が残る tick。 */
    public int lanceFlash() {
        return entityData.get(LANCE_FLASH);
    }

    public Vec3 lanceTarget() {
        Vector3f v = new org.joml.Vector3f(entityData.get(LANCE_AT));
        return new Vec3(v.x, v.y, v.z);
    }

    /** 投影陣が立ち上がるまでの残り tick（0 なら映していない）。 */
    public int circleTicks() {
        return entityData.get(CIRCLE);
    }

    /** 投影陣の光の柱が残る tick。 */
    public int circleFlash() {
        return entityData.get(CIRCLE_FLASH);
    }

    public Vec3 circleCenter() {
        Vector3f v = new org.joml.Vector3f(entityData.get(CIRCLE_AT));
        return new Vec3(v.x, v.y, v.z);
    }

    public double circleRadius() {
        return enraged() ? CIRCLE_RADIUS_ENRAGED : CIRCLE_RADIUS;
    }

    private void countProjectors() {
        int n = 0;
        for (BlockPos p : projectors) {
            if (level().getBlockState(p).is(SinguloBlocks.ECHO_PROJECTOR.get())) {
                n++;
            }
        }
        entityData.set(PROJECTORS, Math.min(n, PROJECTION_FACTOR.length - 1));
    }

    /** 残っている投影器の位置。 */
    public List<BlockPos> intactProjectors() {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : projectors) {
            if (level().getBlockState(p).is(SinguloBlocks.ECHO_PROJECTOR.get())) {
                out.add(p);
            }
        }
        return out;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
    }

    // ------------------------------------------------------------------ 出現

    @Override
    protected void onEmergeTick(ServerLevel level, int t) {
        Vec3 c = position().add(0, 1.2, 0);
        // 部屋のあちこちから光の粒が集まり、姿を結ぶ
        for (int i = 0; i < 4; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            double r = 3 + random.nextDouble() * 3;
            level.sendParticles(ParticleTypes.END_ROD, c.x + Math.cos(a) * r, c.y + (random.nextDouble() - 0.3) * 3,
                    c.z + Math.sin(a) * r, 0, -Math.cos(a), 0, -Math.sin(a), 0.25);
        }
        if (t == 1) {
            playSound(SinguloSounds.get("echo_sentinel.emerge"), 2.0F, 1.0F);
        }
    }

    @Override
    protected void onEmerged(ServerLevel level) {
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), getX(), getY() + 1.2, getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.2, getZ(), 40, 0.4, 0.8, 0.4, 0.15);
        playSound(SinguloSounds.get("echo_sentinel.awake"), 2.5F, 1.0F);
    }

    // ------------------------------------------------------------------ 戦闘

    @Override
    protected void customServerAiStep(net.minecraft.server.level.ServerLevel aiLevel) {
        super.customServerAiStep(aiLevel);
        if (isDeadOrDying()) {
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (tickCount % 10 == 0 && !isMinion()) {
            countProjectors();
        }
        if (isMinion() && ++life > MINION_LIFETIME) {
            vanish(level);
            return;
        }
        tickFlashes();
        if (awakened() && !isMinion()) {
            tickAwakened(level);
        }
        keepInRoom(level);
        LivingEntity target = getTarget();
        drift(target);
        tickLance(level);
        tickCircle(level);
        if (target == null || !target.isAlive()) {
            return;
        }
        int strike = strikeTicks();
        if (strike > 0) {
            entityData.set(STRIKE, strike - 1);
            getLookControl().setLookAt(target);
            if (strike - 1 == 0) {
                strike(level, target);
            }
            return;
        }
        if (--boltCooldown <= 0) {
            shootBolts(target);
        }
        if (!isMinion() && --skillCooldown <= 0 && lanceTicks() == 0 && circleTicks() == 0 && targetInRoom(target)) {
            skillCooldown = pace(enraged() ? SKILL_INTERVAL_ENRAGED : SKILL_INTERVAL);
            if (lanceNext && projectorCount() > 0) {
                startLance(target);
            } else {
                startCircle(target);
            }
            lanceNext = !lanceNext;
        }
        unseenTicks = watchedBy(target) ? 0 : unseenTicks + 1;
        if (--blinkCooldown <= 0 && unseenTicks >= BLINK_UNSEEN_TICKS) {
            chain = 0;
            blinkBehind(level, target);
        }
        if (!isMinion() && enraged() && --minionCooldown <= 0) {
            summonEchoes(level, target);
        }
    }

    /** 覚醒した個体: 青紫の残光をまとい、本気になったとき壊された投影器を映し直す。 */
    private void tickAwakened(ServerLevel level) {
        if (tickCount % 4 == 0) {
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.2, getZ(), 2, 0.3, 0.6, 0.3, 0.01);
        }
        if (!reprojected && enraged()) {
            reprojected = true;
            int left = AWAKENED_REPROJECT;
            for (BlockPos p : projectors) {
                if (left > 0 && !level.getBlockState(p).is(SinguloBlocks.ECHO_PROJECTOR.get())) {
                    level.setBlock(p, SinguloBlocks.ECHO_PROJECTOR.get().defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
                    level.sendParticles(ParticleTypes.END_ROD, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 30, 0.3, 0.5, 0.3, 0.1);
                    level.playSound(null, p, SinguloSounds.get("echo_sentinel.summon"), SoundSource.HOSTILE, 1.5F, 0.8F);
                    left--;
                }
            }
            countProjectors();
        }
    }

    private void tickFlashes() {
        if (lanceFlash() > 0) {
            entityData.set(LANCE_FLASH, lanceFlash() - 1);
        }
        if (circleFlash() > 0) {
            entityData.set(CIRCLE_FLASH, circleFlash() - 1);
        }
    }

    /** 相手の周りを、少し高いところで回る（相手がいなければ核の上に戻る）。 */
    private void drift(@Nullable LivingEntity target) {
        Vec3 goal;
        if (target != null && target.isAlive()) {
            // 周回は速度だけで動かすため、移動制御が体を回してくれない。相手を向いたまま横へ流れる。
            double dx = target.getX() - getX(), dz = target.getZ() - getZ();
            if (dx * dx + dz * dz > 1.0e-6) {
                float wanted = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
                // 背後へ跳んだ直後も短い連撃の構え（8 tick）までに振り向ける速度。
                float yaw = Mth.approachDegrees(getYRot(), wanted, 30);
                setYRot(yaw);
                setYBodyRot(yaw);
                setYHeadRot(yaw);
            }
            orbitAngle += enraged() ? 0.04 : 0.025;
            goal = target.position().add(Math.cos(orbitAngle) * ORBIT, HOVER, Math.sin(orbitAngle) * ORBIT);
        } else if (home != null) {
            goal = Vec3.atBottomCenterOf(home).add(0, 1.0 + HOVER, 0);
        } else {
            return;
        }
        goal = insideRoom(goal);
        Vec3 v = goal.subtract(position()).scale(0.06);
        if (v.length() > 0.32) {
            v = v.normalize().scale(0.32);
        }
        setDeltaMovement(getDeltaMovement().scale(0.6).add(v.scale(0.4)));
    }

    /** 部屋の中に収めた位置（守る核がなければそのまま）。 */
    public Vec3 insideRoom(Vec3 p) {
        if (home == null) {
            return p;
        }
        double cx = home.getX() + 0.5;
        double cz = home.getZ() + 0.5;
        return new Vec3(Mth.clamp(p.x, cx - ROOM_HALF, cx + ROOM_HALF), Mth.clamp(p.y, home.getY() + 1.0, home.getY() + ROOM_TOP),
                Mth.clamp(p.z, cz - ROOM_HALF, cz + ROOM_HALF));
    }

    /**
     * 相手が記録保管室の中にいるか（守る核がなければ、いつも中とみなす）。部屋の外の相手には、床からの技（投影陣）と
     * 投影器の槍を使わない（部屋の内側は核から東西8・南北9ブロック、高さ11ブロック）。
     */
    public boolean targetInRoom(LivingEntity target) {
        if (home == null) {
            return true;
        }
        double dx = Math.abs(target.getX() - (home.getX() + 0.5));
        double dz = Math.abs(target.getZ() - (home.getZ() + 0.5));
        double dy = target.getY() - home.getY();
        return dx <= ROOM_HALF + 3 && dz <= ROOM_HALF + 3 && dy >= -1 && dy <= 12;
    }

    /** 槍と陣のダメージの種類: ハードモードは防具を貫く魔法、通常は防具で減る。 */
    private net.minecraft.world.damagesource.DamageSource magic() {
        return BossScaling.hardMode() ? damageSources().indirectMagic(this, this) : damageSources().mobAttack(this);
    }

    @Override
    public String combatState() {
        return super.combatState() + (enraged() ? " enraged" : "") + " projectors=" + projectorCount();
    }

    /** 部屋から大きくはみ出していたら、核の上へ跳んで戻る（部屋の外へは出ない）。 */
    private void keepInRoom(ServerLevel level) {
        if (home == null || insideRoom(position()).distanceTo(position()) <= ROOM_SLACK) {
            return;
        }
        Vec3 before = position();
        Vec3 back = Vec3.atBottomCenterOf(home).add(0, 1.0 + HOVER, 0);
        teleportTo(back.x, back.y, back.z);
        setDeltaMovement(Vec3.ZERO);
        level.sendParticles(ParticleTypes.END_ROD, before.x, before.y + 1.2, before.z, 20, 0.3, 0.8, 0.3, 0.1);
        level.sendParticles(ParticleTypes.END_ROD, back.x, back.y + 1.2, back.z, 20, 0.3, 0.8, 0.3, 0.1);
        level.playSound(null, before.x, before.y, before.z, SinguloSounds.get("echo_sentinel.blink"), SoundSource.HOSTILE, 1.5F, 0.9F);
        playSound(SinguloSounds.get("echo_sentinel.blink"), 1.5F, 1.1F);
    }

    /** 相手がこちらを見ているか（視線の先、約40度以内で、間に壁がない）。 */
    public boolean watchedBy(LivingEntity target) {
        Vec3 to = getEyePosition().subtract(target.getEyePosition()).normalize();
        return target.getViewVector(1).dot(to) > 0.75 && target.hasLineOfSight(this);
    }

    public void shootBolts(LivingEntity target) {
        int interval = BossScaling.hardMode() || enraged() ? BOLT_INTERVAL : BOLT_INTERVAL_CALM_NORMAL;
        boltCooldown = pace(interval + random.nextInt(16));
        if (!hasLineOfSight(target)) {
            return;
        }
        Vec3 from = position().add(0, getBbHeight() * 0.6, 0);
        boolean hard = BossScaling.hardMode();
        float base = hard ? BOLT_DAMAGE : BOLT_DAMAGE_NORMAL;
        float damage = isMinion() ? base / 2 : base;
        int n = (!isMinion() && enraged() ? 5 : 3) + (awakened() ? 1 : 0);
        for (int i = 0; i < n; i++) {
            double a = (i - (n - 1) / 2.0) * 0.5;
            Vec3 side = Vec3.directionFromRotation(0, getYRot() + 90).scale(Math.sin(a) * 0.8);
            HorizonBolt bolt = new HorizonBolt(level(), this).homing(target).style(0x7FE8FF, 0.7F, damage).armored(!hard);
            bolt.setPos(from.add(side));
            Vec3 d = target.getEyePosition().subtract(from).normalize().add(0, 0.25, 0).add(side.scale(0.5));
            bolt.shoot(d.x, d.y, d.z, 0.85F, 0);
            level().addFreshEntity(bolt);
        }
        playSound(SinguloSounds.get("echo_sentinel.bolt"), 1.5F, 1.0F);
    }

    /** 見られていない間に、相手の背後へ跳んで構える。 */
    public boolean blinkBehind(ServerLevel level, LivingEntity target) {
        blinkCooldown = pace(enraged() ? BLINK_COOLDOWN * 2 / 3 : BLINK_COOLDOWN);
        Vec3 look = target.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) {
            look = new Vec3(0, 0, 1);
        }
        // 続けて跳ぶときは、背後ではなく左右に回り込む
        double turn = chain == 0 ? 0 : (chain % 2 == 1 ? 1 : -1) * Math.PI / 2;
        Vec3 dir = look.normalize().yRot((float) turn);
        // 相手が部屋の外にいても、跳ぶ先は部屋の中
        Vec3 behind = insideRoom(target.position().subtract(dir.scale(2.5)).add(0, 0.5, 0));
        Vec3 before = position();
        if (!randomTeleport(behind.x, behind.y, behind.z, false)) {
            return false;
        }
        unseenTicks = 0;
        entityData.set(STRIKE, chain == 0 ? STRIKE_WINDUP : STRIKE_WINDUP * 2 / 3);
        setDeltaMovement(Vec3.ZERO);
        level.sendParticles(ParticleTypes.END_ROD, before.x, before.y + 1.2, before.z, 30, 0.3, 0.8, 0.3, 0.1);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.2, getZ(), 20, 0.3, 0.8, 0.3, 0.2);
        playSound(SinguloSounds.get("echo_sentinel.blink"), 1.5F, 1.0F);
        // 構えの音は斬るまでの長さに合わせる（続けて跳ぶときは短いので高く速く）
        playSound(SinguloSounds.get("echo_sentinel.strike_windup"), 1.5F, chain == 0 ? 1.0F : 1.5F);
        return true;
    }

    private void strike(ServerLevel level, LivingEntity target) {
        Vec3 dir = target.position().subtract(position()).multiply(1, 0, 1);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, getX() + dir.x * 0.5, getY() + 1.2, getZ() + dir.z * 0.5, 1, 0, 0, 0, 0);
        playSound(SinguloSounds.get("echo_sentinel.strike"), 1.5F, 1.0F);
        if (distanceTo(target) <= STRIKE_RANGE) {
            float base = BossScaling.hardMode() ? STRIKE_DAMAGE : STRIKE_DAMAGE_NORMAL;
            float damage = isMinion() ? base / 2 : base;
            if (hurtWith(chain == 0 ? "strike" : "strike_chain", target, damageSources().mobAttack(this), damage) && dir.lengthSqr() > 1e-4) {
                Vec3 k = dir.normalize();
                target.knockback(0.6, -k.x, -k.z);
            }
        }
        // 体力半分からは、続けて回り込んで斬る
        float chainChance = BossScaling.hardMode() ? CHAIN_CHANCE : CHAIN_CHANCE_NORMAL;
        if (!isMinion() && enraged() && chain < BLINK_CHAIN && random.nextFloat() < chainChance) {
            chain++;
            blinkBehind(level, target);
        }
    }

    // ------------------------------------------------------------------ 投影槍

    /** 残っている投影器が一斉に相手を狙う。狙う場所は始めたときの相手の胸（動けばよけられる）。 */
    public boolean startLance(LivingEntity target) {
        if (intactProjectors().isEmpty()) {
            return false;
        }
        entityData.set(LANCE, LANCE_WINDUP);
        Vec3 at = target.getBoundingBox().getCenter();
        entityData.set(LANCE_AT, new Vector3f((float) at.x, (float) at.y, (float) at.z));
        for (BlockPos p : intactProjectors()) {
            level().playSound(null, p, SinguloSounds.get("echo_sentinel.lance_aim"), SoundSource.HOSTILE, 1.0F, 1.0F);
        }
        return true;
    }

    private void tickLance(ServerLevel level) {
        int l = lanceTicks();
        if (l <= 0) {
            return;
        }
        entityData.set(LANCE, l - 1);
        if (l - 1 > 0) {
            return;
        }
        Vec3 at = lanceTarget();
        for (BlockPos p : intactProjectors()) {
            Vec3 lens = Vec3.atBottomCenterOf(p).add(0, 0.95, 0);
            Vec3 dir = at.subtract(lens).normalize();
            Vec3 from = lens.add(dir.scale(0.6));
            Vec3 to = lens.add(dir.scale(LANCE_RANGE));
            HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            Vec3 end = hit.getType() == HitResult.Type.MISS ? to : hit.getLocation();
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, end).inflate(0.8),
                    e -> e.isAlive() && !RuinGuards.isGuard(e))) {
                if (!e.getBoundingBox().inflate(0.3).clip(from, end).isEmpty()) {
                    hurtWith("lance", e, magic(), BossScaling.hardMode() ? LANCE_DAMAGE : LANCE_DAMAGE_NORMAL);
                }
            }
            for (int i = 0; i <= 16; i++) {
                Vec3 q = from.lerp(end, i / 16.0);
                level.sendParticles(ParticleTypes.END_ROD, q.x, q.y, q.z, 1, 0.02, 0.02, 0.02, 0.01);
            }
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 8, 0.1, 0.1, 0.1, 0.2);
            level.playSound(null, p, SinguloSounds.get("echo_sentinel.lance_fire"), SoundSource.HOSTILE, 1.2F, 1.0F);
        }
        entityData.set(LANCE_FLASH, FLASH_TICKS);
    }

    // ------------------------------------------------------------------ 投影陣

    /** 相手の足元に光の陣を映す。少しあとで光の柱が立ち上がる。 */
    public void startCircle(LivingEntity target) {
        entityData.set(CIRCLE, CIRCLE_WINDUP);
        Vec3 at = target.position();
        entityData.set(CIRCLE_AT, new Vector3f((float) at.x, (float) at.y, (float) at.z));
        level().playSound(null, at.x, at.y, at.z, SinguloSounds.get("echo_sentinel.circle_cast"), SoundSource.HOSTILE, 2.0F, 1.0F);
    }

    private void tickCircle(ServerLevel level) {
        int c = circleTicks();
        if (c <= 0) {
            return;
        }
        entityData.set(CIRCLE, c - 1);
        Vec3 at = circleCenter();
        double r = circleRadius();
        if (c % 4 == 0) {
            double a = random.nextDouble() * Math.PI * 2;
            level.sendParticles(ParticleTypes.END_ROD, at.x + Math.cos(a) * r, at.y + 0.1, at.z + Math.sin(a) * r, 1, 0, 0.02, 0, 0);
        }
        if (c - 1 > 0) {
            return;
        }
        if (home != null && !insideRoom(at).closerThan(at, ROOM_SLACK + 2)) {
            return;
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 1, r).expandTowards(0, 3, 0),
                e -> e.isAlive() && !RuinGuards.isGuard(e))) {
            double dx = e.getX() - at.x;
            double dz = e.getZ() - at.z;
            if (dx * dx + dz * dz <= r * r && hurtWith("circle", e, magic(), BossScaling.hardMode() ? CIRCLE_DAMAGE : CIRCLE_DAMAGE_NORMAL)) {
                e.setDeltaMovement(e.getDeltaMovement().add(0, 0.6, 0));
                e.hurtMarked = true;
            }
        }
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1.5, at.z, 60, r * 0.5, 1.5, r * 0.5, 0.05);
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), at.x, at.y + 0.5, at.z, 1, 0, 0, 0, 0);
        entityData.set(CIRCLE_FLASH, FLASH_TICKS);
        level.playSound(null, at.x, at.y, at.z, SinguloSounds.get("echo_sentinel.circle_erupt"), SoundSource.HOSTILE, 2.0F, 1.0F);
    }

    // ------------------------------------------------------------------ 分身

    /** 1撃で消える分身を呼び、自分も跳んで入れ替わる。 */
    public void summonEchoes(ServerLevel level, LivingEntity target) {
        minionCooldown = pace(MINION_INTERVAL);
        int count = minionCount();
        long alive = level.getEntitiesOfClass(EchoSentinel.class, getBoundingBox().inflate(32), EchoSentinel::isMinion).size();
        for (int i = (int) alive; i < count; i++) {
            EchoSentinel echo = SinguloEntities.ECHO_SENTINEL.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (echo == null) {
                continue;
            }
            echo.makeMinion();
            double a = orbitAngle + Math.PI * 2 * (i + 1) / (count + 1);
            Vec3 at = insideRoom(target.position().add(Math.cos(a) * ORBIT, HOVER, Math.sin(a) * ORBIT));
            echo.snapTo(at.x, at.y, at.z, getYRot(), 0);
            echo.orbitAngle = a;
            echo.setTarget(target);
            if (home != null) {
                // 分身も部屋から出ない
                echo.home = home;
                echo.setHomeTo(home, ARENA_RADIUS);
            }
            level.addFreshEntity(echo);
            level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), echo.getX(), echo.getY() + 1.2, echo.getZ(), 1, 0, 0, 0, 0);
        }
        orbitAngle += Math.PI * 2 / (count + 1) * (1 + random.nextInt(count));
        Vec3 swap = insideRoom(target.position().add(Math.cos(orbitAngle) * ORBIT, HOVER, Math.sin(orbitAngle) * ORBIT));
        randomTeleport(swap.x, swap.y, swap.z, false);
        level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), getX(), getY() + 1.2, getZ(), 1, 0, 0, 0, 0);
        playSound(SinguloSounds.get("echo_sentinel.summon"), 2.0F, 1.0F);
    }

    /** 分身が消える。 */
    private void vanish(ServerLevel level) {
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.2, getZ(), 20, 0.3, 0.6, 0.3, 0.08);
        playSound(SinguloSounds.get("echo_sentinel.echo_vanish"), 1.0F, 1.0F);
        discard();
    }

    /** 投影器が姿を映しているあいだは、受けるダメージが小さい。分身は何を受けても消える。 */
    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel damageLevel, net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (emergeTicks() > 0 || RuinGuards.friendlyFire(source)) {
            return super.hurtServer(damageLevel, source, amount);
        }
        if (isMinion()) {
            if (amount > 0 && !level().isClientSide() && !isInvulnerableTo(damageLevel, source)) {
                vanish((ServerLevel) level());
                return true;
            }
            return false;
        }
        boolean bypass = source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
        int n = projectorCount();
        float scaled = bypass ? amount : amount * PROJECTION_FACTOR[Mth.clamp(n, 0, PROJECTION_FACTOR.length - 1)];
        if (n > 0 && !bypass && level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.2, getZ(), 6 + n * 2, 0.4, 0.6, 0.4, 0.3);
        }
        return super.hurtServer(damageLevel, source, scaled);
    }

    // ------------------------------------------------------------------ 倒されたとき

    @Override
    public void die(DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (wasDead || !dead) return;
        entityData.set(LANCE, 0);
        entityData.set(CIRCLE, 0);
        entityData.set(STRIKE, 0);
        if (level() instanceof ServerLevel level && !isMinion()) {
            for (EchoSentinel echo : level.getEntitiesOfClass(EchoSentinel.class, getBoundingBox().inflate(40), EchoSentinel::isMinion)) {
                echo.vanish(level);
            }
            playSound(SinguloSounds.get("echo_sentinel.death_unravel"), 2.0F, 1.0F);
        }
    }

    /**
     * 倒されたときの演出: 投影がちらつきながら足元からほどけて光の粒になって昇り、
     * 投影器が火花を散らして消える。最後に、宙に残った胸の記録結晶にひびが走って砕け散る。
     */
    @Override
    protected void onDeathTick(ServerLevel level, int t) {
        Vec3 c = position();
        float k = (float) t / DEATH_TICKS;
        double front = 2.4 * Math.min(1, k / 0.75);
        boolean reveal = rougeMemoryAwarded();
        // 一閃を映す間は白い粒が残像の顔や胸を覆わないよう、手前で粒を引く。
        int unravelEnd = reveal ? ROUGE_SLASH_TICK - 8 : DEATH_TICKS * 3 / 4;
        if (t < unravelEnd && (!reveal || t % 3 == 0)) {
            for (int i = 0; i < (reveal ? 1 : 3); i++) {
                level.sendParticles(ParticleTypes.END_ROD, c.x + (random.nextDouble() - 0.5) * 0.8, c.y + front,
                        c.z + (random.nextDouble() - 0.5) * 0.8, 0, (random.nextDouble() - 0.5) * 0.1, 0.12, (random.nextDouble() - 0.5) * 0.1, 1);
            }
            if (t % (reveal ? 6 : 3) == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y + front, c.z, reveal ? 2 : 4, 0.4, 0.1, 0.4, 0.15);
            }
        }
        if (t == 2 || t == 20) {
            // 投影器が力を失い、火花を散らす
            for (BlockPos p : projectors) {
                if (level.getBlockState(p).is(SinguloBlocks.ECHO_PROJECTOR.get())) {
                    level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX() + 0.5, p.getY() + 1.0, p.getZ() + 0.5, 12, 0.2, 0.2, 0.2, 0.2);
                    level.playSound(null, p, SinguloSounds.get("echo_projector.power_down"), SoundSource.HOSTILE,
                            t == 2 ? 1.0F : 0.7F, t == 2 ? 1.0F : 0.75F);
                }
            }
        }
        if (t == ROUGE_SLASH_TICK && reveal) {
            playSound(SinguloSounds.get("android.katana_iai_release"), 1.3F, 1.0F);
        }
        if (t == ROUGE_REVEAL_TICK) {
            // 記録結晶が砕け散る
            Vec3 core = c.add(0, 1.57, 0);
            level.sendParticles(net.minecraft.core.particles.ColorParticleOption.create(net.minecraft.core.particles.ParticleTypes.FLASH, 0xFFFFFFFF), core.x, core.y, core.z, reveal ? 1 : 2, 0.1, 0.1, 0.1, 0);
            level.sendParticles(ParticleTypes.END_ROD, core.x, core.y, core.z, reveal ? 12 : 90, 0.1, 0.1, 0.1, 0.35);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, core.x, core.y, core.z, reveal ? 8 : 40, 0.2, 0.2, 0.2, 0.5);
            level.playSound(null, blockPosition(), SinguloSounds.get("echo_sentinel.death_shatter"), SoundSource.HOSTILE, 2.5F, 1.0F);
            if (reveal) {
                var drop = BossLoot.drop(this, core, PrototypeMemories.stack(AndroidKind.KATANA));
                if (drop != null) drop.setDeltaMovement(Vec3.ZERO);
            }
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;                                  // 体から鳴り続ける音は、クライアントの BossSounds が鳴らす
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SinguloSounds.get("echo_sentinel.hurt");
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput values) {
        CompoundTag tag = new CompoundTag();
        super.addAdditionalSaveData(values);
        tag.putBoolean("minion", isMinion());
        tag.putInt("life", life);
        tag.putBoolean("reprojected", reprojected);
        if (rolledRougeMemory) tag.putBoolean("rougeMemoryAwarded", rougeMemoryAwarded());
        ListTag list = new ListTag();
        for (BlockPos p : projectors) {
            list.add(io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(p));
        }
        tag.put("projectors", list);

        values.store(tag);
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput values) {
        CompoundTag tag = io.github.genichimaruo.singulo.compat.ValueIoCompat.read(values);
        super.readAdditionalSaveData(values);
        if (tag.getBooleanOr("minion", false)) {
            makeMinion();
        }
        life = tag.getIntOr("life", 0);
        reprojected = tag.getBooleanOr("reprojected", false);
        rolledRougeMemory = tag.getBoolean("rougeMemoryAwarded").isPresent();
        entityData.set(ROUGE_MEMORY_AWARDED, tag.getBooleanOr("rougeMemoryAwarded", false));
        projectors.clear();
        for (Tag t : tag.getListOrEmpty("projectors")) {
            CompoundTag c = new CompoundTag();
            c.put("p", t);
            io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(c, "p").ifPresent(projectors::add);
        }
    }
}
