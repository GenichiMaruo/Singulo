package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.world.item.ItemStack;
import io.github.genichimaruo.singulo.android.work.ItemCount;
import io.github.genichimaruo.singulo.android.work.StorageAccess;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;

import io.github.genichimaruo.singulo.ruin.RuinGuards;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.EnumSet;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 遺構のアンドロイド（光刃型・鞭型・光剣型の共通部分）。印刷台の上で、下から積み上がるように印刷されて現れる。
 *
 * <p>充電（{@link #CHARGE_MAX}）を持ち、技を使うたびに減る（大技10回ほどで切れる）。0 になると攻撃をやめ（目の光が消える）、
 * 近くの印刷台へ戻って充電する（5秒で満タン）。近くに印刷台がなければ、昼の空の下では左手からソーラーパネルを広げて
 * 充電し（10秒）、夜や屋内では地面に座ってゆっくり充電する（14秒）。死ぬことはない。
 */
public abstract class RuinAndroid extends Monster implements io.github.genichimaruo.singulo.raid.Raider {
    private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 無重力の空間で、スラスターで飛んでいるか（手元でスラスターを描くため）。 */
    private static final EntityDataAccessor<Boolean> FLOATING = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> CHARGE = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 印刷の進み（0〜PRINT_TICKS。PRINT_TICKS で完成）。 */
    private static final EntityDataAccessor<Integer> PRINT = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);

    /** 共通の動き。型ごとの技は 10 から。 */
    public static final int STATE_IDLE = 0;
    public static final int STATE_LOW_POWER = 1;
    public static final int STATE_CHARGING = 2;
    /** 昼の空の下で、左手のソーラーパネルで充電している。 */
    public static final int STATE_SOLAR = 3;
    /** 夜や屋内で、地面に座って充電している。 */
    public static final int STATE_RESTING = 4;

    /** 充電の満タン。 */
    public static final int CHARGE_MAX = 2800;
    /** 1 tick に充電する量（印刷台: 5秒、ソーラー: 10秒、座って: 14秒で満タン）。 */
    public static final int RATE_DOCK = CHARGE_MAX / 100;
    public static final int RATE_SOLAR = CHARGE_MAX / 200;
    public static final int RATE_REST = CHARGE_MAX / 280;
    /** これより遠い印刷台へは戻らない（その場で充電する）。 */
    public static final double DOCK_RANGE = 32;
    /** 手が空いているとき、充電が減っていれば満タンにしに戻る、ステーションからの距離。 */
    static final double TOP_UP_RANGE = 24;
    /** 印刷にかかる tick。 */
    public static final int PRINT_TICKS = 60;
    /** 印刷台から離れていい距離（遺構のもの）。 */
    public static final int HOME_RADIUS = 18;

    /** 体力が減ってステーションへ戻っているところ（護衛）。 */
    public static final int STATE_RETREAT = 5;
    /** 追従中に、持ち主の無線充電器で充電しながらついて歩いている（護衛）。 */
    public static final int STATE_CHARGING_FOLLOW = 6;
    /** ソーラー充電が終わって、パネルをたたんでいる（{@link #FOLD_TICKS}）。 */
    public static final int STATE_SOLAR_FOLD = 7;
    /** 作業場所で物を作っている（作業の自動化）。 */
    public static final int STATE_CRAFTING = 8;
    /** 採掘の手順でブロックを掘っている（左手に光るツルハシ）。 */
    public static final int STATE_MINING = 9;
    /** 拠点の暮らし（{@link AndroidLife}）: 椅子・階段に座る、地面に座る、植木鉢・作物に手をかざす、床を掃く。 */
    public static final int STATE_SIT = 90, STATE_SIT_GROUND = 91, STATE_TEND = 92, STATE_SWEEP = 93;
    /** 拠点の暮らしの続き: 鼻歌と小さなダンス、動物をなでる、ホログラムを読む、じゃんけん、雪遊び。 */
    public static final int STATE_DANCE = 81, STATE_PET = 82, STATE_READ = 83, STATE_JANKEN = 84, STATE_SNOWPLAY = 85;
    /** ダンスのひと区切り（最後にくるっと1回転）と、じゃんけんの1回（出すまでと、次の掛け声まで）、雪玉を作って投げる1回と投げる時刻。 */
    public static final int DANCE_PHRASE = 120, DANCE_SPIN = 22, JANKEN_SHOW = 32, JANKEN_ROUND = 60, SNOW_ROUND = 64, SNOW_THROW = 46;
    /** 減った体力の自然な回復: この tick ごとに体力1、そのたびに充電をこれだけ使う。充電がこの割合を切っていれば回復しない。 */
    static final int REGEN_INTERVAL = 100, REGEN_COST = 15;
    static final float REGEN_MIN_CHARGE = 0.1F;
    /** 水上で、あお向けに浮かんで休みながら充電する（陸が近くになく、日が出ていないとき）。 */
    public static final int STATE_FLOAT_REST = 94;
    /** 水の底で、ひざを抱えて座って充電する（上に水面がない水の中。天井の下や水中の洞窟）。 */
    public static final int STATE_SEABED_REST = 95;
    /** 大鎌型の合技「四重皆既」に力を貸している（片手を黒い太陽へかざす。どの型でも使う）。 */
    public static final int STATE_ASSIST = 96;
    /** 合技に力を貸すのに使う充電。 */
    public static final int COST_ASSIST = 250;
    /** 水中（頭まで水に入っている）を動いている間、この tick ごとに充電を1減らす。 */
    static final int WATER_DRAIN_INTERVAL = 2;
    /** 水中で充電するとき、陸を探す範囲（横のブロック数）。 */
    static final int LAND_SEARCH = 12;
    /** 充電切れから、この tick たっても陸に上がれなければ、あきらめて水面で充電する。 */
    static final int LAND_GIVE_UP = 100;
    /** 水の中で動くときの、1 tick に足す速さの割合と、毎 tick 残る速さの割合（ふつうの水の中より、ずっと速く軽く動ける）。 */
    static final float SWIM_PUSH = 0.06F, SWIM_DRAG = 0.85F;           // ふつうは毎秒3ブロックほど（追従で急ぐときは、プレイヤーのダッシュ泳ぎにもついていける）

    /** 手の武器をしまっているか（作業台などで物を作っている間と、ダンスや雪遊びなど手を使う遊びの間、抱き枕を抱えている間。両手を使うので。クライアントでも見える）。 */
    public boolean weaponStowed() {
        return state() == STATE_CRAFTING || state() >= STATE_DANCE && state() <= STATE_SNOWPLAY || decorStyle(AndroidAccessoryItem.HAND).equals("sheep_pillow") && showsHeldDecor();
    }

    /** 拠点の暮らしの動きか。 */
    public static boolean lifeState(int state) {
        return state >= STATE_SIT && state <= STATE_SWEEP || state >= STATE_DANCE && state <= STATE_SNOWPLAY;
    }
    public static final int FOLD_TICKS = 20;
    /**
     * 無線充電器から ticks tick 分を speed 倍の速さで受け取る（満タンを超える分は充電器から取らない）。増えた充電の量を返す。
     */
    int receiveWireless(ItemStack charger, int ticks, int speed) {
        int rate = PackBalance.value(ServerConfig.PORTABLE_CHARGE_PER_TICK);
        int missing = maxCharge() - charge();
        if (rate <= 0 || missing <= 0 || ticks <= 0 || speed <= 0) return 0;
        var battery = AndroidChargerItem.energy(charger);
        long budget = Math.min(Integer.MAX_VALUE, (long) ticks * speed) * CHARGER_FE_PER_TICK;
        long available = Math.min(budget, battery.getEnergyStored());
        int units = (int) Math.min(missing, available * rate / CHARGER_FE_PER_TICK);
        if (units == 0) return 0;
        // 充電器がほぼ空でも、次の1単位に届かない残りの FE は充電器に残す。
        int paid = battery.extractEnergy((int) AndroidChargerItem.cost(units, rate), false);
        int added = (int) Math.min(units, (long) rate * paid / CHARGER_FE_PER_TICK);
        addCharge(added);
        return added;
    }

    /** 無線充電器から1 tick にもらう電力（満充電 PER_ANDROID を 100 tick、5秒で）。 */
    static final int CHARGER_FE_PER_TICK = AndroidChargerItem.PER_ANDROID / 100;

    /** 護衛の動き方（組立ステーションの設定）。 */
    public static final int MODE_GUARD = 0;
    public static final int MODE_WANDER = 1;
    public static final int MODE_FOLLOW = 2;
    /** 巡回: ステーションで決めた巡回路を回る（{@link AndroidPatrol}）。 */
    public static final int MODE_PATROL = 3;
    /** プログラム: ステーションのプログラムカードの通りに動く（{@link AndroidProgram}。0.24.0）。 */
    public static final int MODE_PROGRAM = 4;
    /** 護衛が敵を探す範囲（ステーションか持ち主から）。 */
    public static final double GUARD_RANGE = 14;
    public static final int WANDER_RADIUS = 16;
    /** ステーションの上が空くのを待つときの、ステーションからの距離。 */
    static final double WAIT_RADIUS = 2.6;
    /** 迎撃・待機のときに立つ場所（ステーションの上を空けておくため、横へずらす。アンドロイドごとに向きを変える）。 */
    // ------------------------------------------------------------------ 挨拶

    /** 仕草の残り（サーバー）と、そのあいだ向く相手。仕草が始まった時（クライアント）。 */
    private int gestureTicks;
    @Nullable
    private Entity gestureLook;
    private int clientGestureStart;
    /** 持ち主・許可証の人と、仲間が、最後にそばにいた時刻（保存しない）。 */
    private final java.util.Map<java.util.UUID, Long> lastClose = new java.util.HashMap<>();
    private final java.util.Map<java.util.UUID, Long> lastPeerClose = new java.util.HashMap<>();
    /** これだけ離れていた人がそばに来たら挨拶する（5分）。仲間は1分。そばに居続ける相手には繰り返さない。 */
    static final int AWAY_TICKS = 20 * 60 * 5, PEER_AWAY_TICKS = 20 * 60;

    public int gesture() {
        return entityData.get(GESTURE);
    }

    public int tool() {
        return entityData.get(TOOL);
    }

    void setTool(int tool) {
        if (entityData.get(TOOL) != tool) {
            entityData.set(TOOL, tool);
        }
    }

    /** 仕草が始まってからの時間（クライアント、tick）。 */
    public float gestureTime(float partialTick) {
        return tickCount - clientGestureStart + partialTick;
    }

    /** 仕草をする（look があれば、そのあいだそちらを向く）。 */
    public void gesture(int kind, @Nullable Entity look) {
        gesture(kind, look, gestureLength(kind));
    }

    void gesture(int kind, @Nullable Entity look, int duration) {
        entityData.set(GESTURE, GESTURE_NONE);
        entityData.set(GESTURE, kind);
        gestureTicks = kind == GESTURE_NONE ? 0 : duration;
        gestureLook = look;
    }

    /** 次に小さな仕草をしてよい時刻（tickCount）と、その間隔。近くの仲間が先に始めていれば、少し待つ。 */
    private int nextFidget;
    static final int FIDGET_MIN = 20 * 30, FIDGET_MAX = 20 * 90, FIDGET_YIELD = 20 * 5;

    /** 手が空いていて、その場に立っているか（追従中に持ち主が立ち止まったときも）。 */
    private boolean standingIdle() {
        return guard && printed() && active() && state() == STATE_IDLE && getTarget() == null && !busy() && !napping()
                && (life == null || !life.busy()) && !walking() && onGround() && !isPassenger() && !isInWater() && !weaponDrawn();
    }

    /** 戦いのあと、まだ武器を抜いているか（抜いている間は、小さな仕草をしない）。 */
    protected boolean weaponDrawn() {
        return false;
    }

    /** 毎 tick: 手が空いて立っていれば、ときどき小さな仕草をする。歩き出したり敵が来たりしたら、すぐにやめる。 */
    private void fidgets(ServerLevel level) {
        if (nextFidget == 0) {
            nextFidget = tickCount + FIDGET_MIN + random.nextInt(FIDGET_MAX - FIDGET_MIN);
        }
        if (fidgeting(gesture())) {
            if (!standingIdle()) gesture(GESTURE_NONE, null);
            return;
        }
        if (tickCount < nextFidget || isNoAi() || gestureTicks > 0 || !standingIdle()) {
            return;
        }
        if (!level.getEntitiesOfClass(RuinAndroid.class, getBoundingBox().inflate(6), a -> a != this && fidgeting(a.gesture())).isEmpty()) {
            nextFidget = tickCount + FIDGET_YIELD;
            return;
        }
        fidget(level);
    }

    /** その場の小さな仕草を1つ始める。手に装飾を持っていれば、手を使わない仕草だけ。夜はあくびが出やすい。 */
    void fidget(ServerLevel level) {
        nextFidget = tickCount + FIDGET_MIN + random.nextInt(FIDGET_MAX - FIDGET_MIN);
        int kind = GESTURE_TAP;
        if (decor(AndroidAccessoryItem.HAND).isEmpty()) {
            int roll = random.nextInt(level.isNight() ? 8 : 5);
            kind = roll >= 5 ? GESTURE_YAWN : GESTURE_STRETCH + roll;
        }
        gesture(kind, null);
    }

    /** 毎秒: 久しぶりにそばに来た持ち主へ手を振り、離れていた仲間とは小さく手を上げ合う。 */
    private void greetings(ServerLevel level) {
        if (!guard || !printed() || !active() || getTarget() != null || gestureTicks > 0 || napping()) {
            return;                                    // 昼寝中は、挨拶もしない
        }
        if (state() == STATE_JANKEN || state() == STATE_SNOWPLAY) {
            return;                                    // 仲間と遊んでいる最中は、終わってから
        }
        long now = level.getGameTime();
        for (Player p : level.players()) {
            if (p.isSpectator() || !mayOperate(p) || p.distanceToSqr(this) > 8 * 8) {
                continue;
            }
            Long seen = lastClose.put(p.getUUID(), now);
            if (seen == null || now - seen > AWAY_TICKS) {
                gesture(GESTURE_WAVE, p);
                chirp(level, null, 1.5F);
                // 留守のあいだに巡回で変わったことがあれば、一言知らせる
                Component report = seen == null ? null : patrol.report();
                if (report != null) {
                    p.displayClientMessage(report, true);
                }
                return;
            }
        }
        // そばにいる仲間は、挨拶できない間も「そばにいた」と覚える。集まりに加わったときの挨拶は、まとめて1回
        RuinAndroid met = null;
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, getBoundingBox().inflate(2.5),
                a -> a != this && a.isAlive() && a.guard && a.printed() && java.util.Objects.equals(a.owner, owner))) {
            Long last = lastPeerClose.put(a.getUUID(), now);
            a.lastPeerClose.put(getUUID(), now);
            if (met == null && (last == null || now - last > PEER_AWAY_TICKS)
                    && a.active() && a.getTarget() == null && a.gestureTicks <= 0 && !a.napping()) {
                met = a;
            }
        }
        if (met != null) {
            gesture(GESTURE_HELLO, met);
            met.gesture(GESTURE_HELLO, this);
            chirp(level, met, 1.2F);
        }
    }

    /** 作業中に襲ってきた相手を追う距離。 */
    static final double WORK_DEFEND_RANGE = 16;
    /** ステーションの上の番が、仲間に上を譲っているところ。 */
    private boolean yielding;
    private static final Vec3[] STAND_OFFSETS = {new Vec3(2, 0, 0), new Vec3(-2, 0, 0), new Vec3(0, 0, 2), new Vec3(0, 0, -2)};
    /** 迎撃モードで、上に乗れない2体目からが待つ所（ステーションの四方のすぐ横の床。上の面から1段下）。5体目からは一回り外側。 */
    private static final Vec3[] GUARD_SIDE_OFFSETS = {new Vec3(1, -1, 0), new Vec3(-1, -1, 0), new Vec3(0, -1, 1), new Vec3(0, -1, -1),
            new Vec3(1, -1, 1), new Vec3(-1, -1, -1), new Vec3(-1, -1, 1), new Vec3(1, -1, -1)};

    /** 充電器から電力をもらって、ついて歩いている持ち主（見た目のため。いなければ -1）。 */
    private static final EntityDataAccessor<Integer> CHARGER_LINK = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 護衛か（見た目と、右クリックで GUI を開けるかのため）。 */
    private static final EntityDataAccessor<Boolean> GUARD = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    /** 敵を見つけているか（GUI のひとこと）。 */
    private static final EntityDataAccessor<Boolean> ALERT = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);

    /** 持っているバッテリーアップグレードの数（見た目と、充電の満タンのため）。 */
    private static final EntityDataAccessor<Integer> BATTERIES = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** タンクの見た目: 流体の番号（+1。0 は空）と入っている割合（0〜100）を、タンクごとに1つの数にまとめる。-1 はタンクなし。 */
    private static final EntityDataAccessor<Integer> TANK_A = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 装飾（頭・首/背中・手・顔・腰・服。クライアントで描くため）。 */
    @SuppressWarnings("unchecked")
    private static final EntityDataAccessor<net.minecraft.world.item.ItemStack>[] DECOR = new EntityDataAccessor[] {
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.ITEM_STACK),
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.ITEM_STACK)};
    private static final EntityDataAccessor<Integer> TANK_B = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 化学物質のタンクの見た目: 「ID;割合（0〜100）」。空なら「;0」、化学物質のタンクがなければ「-」。 */
    @SuppressWarnings("unchecked")
    private static final EntityDataAccessor<String>[] CHEM = new EntityDataAccessor[] {
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.STRING),
            SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.STRING)};
    /** 巡回の記録（アンドロイドの画面の「記録」のページに出すため）。 */
    private static final EntityDataAccessor<CompoundTag> PATROL_LOG = SynchedEntityData.defineId(RuinAndroid.class,
            EntityDataSerializers.COMPOUND_TAG);
    /** 作業（自動化）を割り当てられているか（持ち物を取り出せなくするため、クライアントでも見る）。 */
    private static final EntityDataAccessor<Boolean> WORKING = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    /** 仕草（挨拶。{@link #GESTURE_WAVE} など。クライアントでも見える）。 */
    private static final EntityDataAccessor<Integer> GESTURE = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 昼寝している（目を閉じて、頭の上に Z）。 */
    private static final EntityDataAccessor<Boolean> NAPPING = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    public static final int GESTURE_NONE = 0, GESTURE_WAVE = 1, GESTURE_NOD = 2, GESTURE_TALK = 3, GESTURE_HELLO = 4;
    /** 手が空いているときの、その場の小さな仕草: 伸び・服を気にする・つま先トントン・あくび・自己点検（{@link #fidget}）。 */
    public static final int GESTURE_STRETCH = 5, GESTURE_FUSS = 6, GESTURE_TAP = 7, GESTURE_YAWN = 8, GESTURE_CHECK = 9;
    /** じゃんけんの手と勝ち負け、雪玉が当たったときの身じろぎ（20〜22 は射撃型が使う）。 */
    public static final int GESTURE_ROCK = 30, GESTURE_PAPER = 31, GESTURE_SCISSORS = 32, GESTURE_WIN = 33, GESTURE_LOSE = 34, GESTURE_SNOWED = 35;
    /** 採掘の姿勢で持つ道具（0: ツルハシ、1: 斧）。 */
    private static final EntityDataAccessor<Integer> TOOL = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    public static final int TOOL_PICKAXE = 0, TOOL_AXE = 1;
    /** 仕草の長さ（tick）。 */
    public static final int GESTURE_TICKS = 30;

    /** 仕草ごとの長さ（tick）。 */
    public static int gestureLength(int gesture) {
        return switch (gesture) {
            case GESTURE_STRETCH -> 70;
            case GESTURE_FUSS -> 90;
            case GESTURE_TAP, GESTURE_CHECK -> 80;
            case GESTURE_YAWN -> 54;
            case GESTURE_WIN, GESTURE_LOSE -> 40;
            case GESTURE_SNOWED -> 16;
            default -> GESTURE_TICKS;
        };
    }

    /** その場の小さな仕草か（歩き出したり、ほかのことを始めたりしたら、すぐにやめる）。 */
    public static boolean fidgeting(int gesture) {
        return gesture >= GESTURE_STRETCH && gesture <= GESTURE_CHECK;
    }
    /** 作業中に今していること（{@link #ACT_FETCH} など。クライアントでも見える）。 */
    private static final EntityDataAccessor<Integer> ACTIVITY = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 止まっている理由（{@link #STALL_NONE} など）。少しのあいだだけ出て、同じ理由が続く間は出し続ける。 */
    private static final EntityDataAccessor<Integer> STALL = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    public static final int STALL_NONE = 0, STALL_NO_POWER = 1, STALL_UNREACHABLE = 2, STALL_MISSING = 3, STALL_PROTECTED = 4,
            STALL_NO_TARGET = 5, STALL_FULL = 6;
    /** 止まっている理由の名前（翻訳キー gui.singulo.android.stall.〜）。 */
    public static final String[] STALL_KEYS = {"none", "no_power", "unreachable", "missing", "protected", "no_target", "full"};
    /** 理由を出し続ける長さ（この間に同じことが起きなければ消える）。 */
    private static final int STALL_SHOW_TICKS = 20 * 10;
    private int stallUntil;
    public static final int ACT_NONE = 0, ACT_FETCH = 1, ACT_CRAFT = 2, ACT_PROCESS = 3, ACT_MINE = 4, ACT_DELIVER = 5, ACT_RETURN = 6,
            ACT_WAIT = 7, ACT_CHARGE = 8, ACT_FIGHT = 9, ACT_FARM = 10, ACT_RANCH = 11, ACT_FELL = 12, ACT_USE = 13, ACT_FISH = 14,
            ACT_PLANT = 15;
    public static final String[] ACTIVITY_KEYS = {"none", "fetch", "craft", "process", "mine", "deliver", "return", "wait", "charge", "fight",
            "farm", "ranch", "fell", "use", "fish", "plant"};
    /** バックパックアップグレードを積んでいるか（見た目のため）。 */
    private static final EntityDataAccessor<Boolean> BACKPACK = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    /** 妨害で止まっているか（{@link io.github.genichimaruo.singulo.ruin.AndroidJam}）。目の光が消え、火花が散る。 */
    private static final EntityDataAccessor<Boolean> JAMMED = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    /** 防衛戦の指揮官か（背中に光の陣を出すため、クライアントへ送る）。 */
    private static final EntityDataAccessor<Boolean> RAID_BREAKER = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> RAID_COMMANDER = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BOOLEAN);
    /**
     * 防衛戦の見た目の印（0.27.0。手元で描くため。保存しない）: 破砕型・振り切りの構え・指揮官の吸い取り・増援の合図。
     * 吸い取っている間は、吸うシールド塔の位置を {@link #RAID_LINK} に入れる。
     */
    private static final EntityDataAccessor<Integer> RAID_FX = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> RAID_LINK = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.BLOCK_POS);
    public static final int RAID_FX_BREAKER = 1, RAID_FX_SHRUG = 2, RAID_FX_DRAIN = 4, RAID_FX_CALL = 8;
    /** 武器の改造の回数（{@link AndroidUpgrades#weapon}。鞭の長さ・ビットの数などの見た目のため、手元にも送る）。 */
    private static final EntityDataAccessor<Integer> WEAPON_LEVEL = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 改良の段数（0〜6。手元で装甲の縁の色と肩の印を描くため）。 */
    private static final EntityDataAccessor<Integer> UPGRADE_TIER = SynchedEntityData.defineId(RuinAndroid.class, EntityDataSerializers.INT);
    /** 止めたボスの UUID（保存する）と、そのボスが見つからなかった回数（読み込み直した直後は、ボスがまだ現れていないことがある）。 */
    @Nullable
    private java.util.UUID jammedBy;
    private int jamMissing;
    /** 携帯ジャマーで止まっている残りの tick（保存する）。ボスの妨害と違い、止まっている間も傷つき、狙われる。 */
    private int jamTicks;
    /** 印刷したメモリの改良（0.24.0。体力と走りの速さは属性の補正、基礎攻撃力は与えるダメージにかける）。 */
    private AndroidUpgrades upgrades = AndroidUpgrades.NONE;

    /**
     * 護衛の持ち物: 0 は自己修理キット（1スタック）、1 は装甲板（胸当てとして働く）、2 はバッテリーアップグレード（2個まで）、
     * 3 はバックパックアップグレード、4 は採掘アップグレード。5〜9 は運ぶ物を入れる持ち物（ホッパーと同じ5スロット）、
     * 10〜33 はバックパックの中（24スロット。バックパックを積んでいるときだけ使える）。
     */
    public static final int SLOT_REPAIR = 0, SLOT_PLATE = 1, SLOT_BATTERY = 2, SLOT_BACKPACK = 3, SLOT_MINING = 4;
    public static final int CARRY_START = 5, CARRY_SLOTS = 5, PACK_START = 10, PACK_SLOTS = 24;
    /** バックパックのティアごとの枠（縦2・3・4段 × 横6）。大型（と内蔵）は {@link #PACK_SLOTS} の全部。 */
    public static final int BACKPACK_SLOTS_BASIC = 12, BACKPACK_SLOTS_REINFORCED = 18;
    /** 伐採アップグレード・タンクアップグレードの枠（あとから足したので、持ち物のうしろ）。 */
    public static final int SLOT_FELLING = PACK_START + PACK_SLOTS, SLOT_TANK = SLOT_FELLING + 1;
    /**
     * 装飾の枠（{@link AndroidAccessoryItem#HEAD} などの番号の順）。服の枠だけは、武装モジュールの枠のうしろにある:
     * 部位から持ち物の位置へは {@link #decorSlot} を使う。
     */
    public static final int SLOT_DECOR = SLOT_TANK + 1, DECOR_SLOTS = AndroidAccessoryItem.PARTS;
    /** 武装モジュールの枠（0.23.0）。積んだモジュールは利き手の装備に写す。 */
    public static final int SLOT_WEAPON = SLOT_DECOR + AndroidAccessoryItem.OUTFIT;
    /** 服の枠（1.0.0。今ある持ち物の位置をずらさないよう、いちばんうしろに足した）。 */
    public static final int SLOT_OUTFIT = SLOT_WEAPON + 1;
    public static final int INVENTORY_SIZE = SLOT_OUTFIT + 1;

    /** 装飾の部位（{@link AndroidAccessoryItem#HEAD} など）の、持ち物の中の位置。 */
    public static int decorSlot(int part) {
        return part == AndroidAccessoryItem.OUTFIT ? SLOT_OUTFIT : SLOT_DECOR + part;
    }
    /** タンクアップグレードのタンクの数と、1つの容量（mB）。1つのタンクには1種類の流体。 */
    public static final int TANKS = 2, TANK_CAPACITY = 32000;
    /** バッテリーアップグレードは2個まで。1個につき充電の満タンが半分（CHARGE_MAX / 2）ずつ増える。 */
    public static final int MAX_BATTERIES = 2;
    /** 自己修理キット1つで直す体力の割合と、続けて使えるまでの tick。 */
    static final float REPAIR_FRACTION = 0.5F;
    static final int REPAIR_COOLDOWN = 60;

    @Nullable
    private GlobalPos homeAddress;
    /** 次元のない旧セーブのリンクを、読み込み済みのステーションで次に照合する tick。 */
    private int legacyHomeCheckAt = -1;
    @Nullable
    private List<CompletableFuture<LegacyHomeRead>> legacyHomeReads;
    /** 護衛（プレイヤーの組立ステーションで印刷された）か。護衛は敵対モブだけを狙い、プレイヤーには傷つけられない。 */
    private boolean guard;
    @Nullable
    private java.util.UUID owner;
    private int mode = MODE_GUARD;
    /** 紐づけた待機ドック（0.26.0。同じワールドの位置。なければ null）と、たどり着けずにあきらめたあとの待ち時間。 */
    @Nullable
    private BlockPos standbyDock;
    private int standbyCooldown;
    /** 体力がこの割合（%）を下回ったら、ステーションへ戻る。 */
    private int retreatPercent = 30;
    /** 追従中に戦うか（false なら、ついていくだけ）。 */
    private boolean escort = true;
    /** アンドロイドの画面で切り替えたが、まだステーションに伝えていない（ステーションが読み込まれていない）。 */
    private boolean escortPending;
    /** ステーションの許可証に登録された人（持ち主のほかに画面を開け、持ち主がいないときはこの人たちに追従する）。 */
    private final java.util.Set<java.util.UUID> members = new java.util.LinkedHashSet<>();
    /** 追従する人（許可証に登録された人から選ぶ。null は持ち主）。 */
    @Nullable
    private java.util.UUID leader;
    private final AndroidCargoInventory inventory = new AndroidCargoInventory();
    /** 作業（自動化）に割り当ててよいか（アンドロイドの画面で切り替える）。 */
    private boolean workEnabled = true;
    /** 床に落ちている物を拾うか（0.21.0。アンドロイドの画面で切り替える）。 */
    private boolean collect = true;
    /** 拾った物の預け先（{@link #STORE_CHEST} チェスト類を優先・{@link #STORE_WORK} 作業指令台と資材口を優先・{@link #STORE_OFF} 預けない）。 */
    private int store = STORE_CHEST;
    /** 拾った物を持っているか（預けに行くきっかけ）と、最後に拾った時刻。 */
    private boolean collected;
    private int lastCollect;
    /** 割り当てられた作業の、作業指令台と注文（なければ null と -1）。 */
    @Nullable
    private BlockPos workConsole;
    @Nullable private UUID workConsoleIdentity;
    private int workOrder = -1;
    @Nullable private UUID escrowRequest;
    @Nullable private UUID escrowOwner;
    @Nullable private String escrowDimension;
    @Nullable public ServerLevel escrowLevel() {
        if (!(level() instanceof ServerLevel current) || escrowDimension==null) return null;
        var id=net.minecraft.resources.ResourceLocation.tryParse(escrowDimension);
        return id==null ? null : current.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,id));
    }

    @Nullable public UUID escrowRequest() { return escrowRequest; }
    /** Bind before the first extraction, never overwrite another order's cargo ownership. */
    public void bindEscrow(UUID request) {
        if (!(level() instanceof ServerLevel server) || !server.getServer().isSameThread())
            throw new IllegalStateException("Escrow binding requires the server thread");
        if (escrowRequest != null && !escrowRequest.equals(request))
            throw new IllegalStateException("Worker already bound to escrow");
        var entry=io.github.genichimaruo.singulo.android.work.AndroidEscrowData.get(server).find(request);
        if (entry==null || !getUUID().equals(entry.worker)) throw new IllegalStateException("Unknown escrow worker");
        if (escrowRequest!=null && !server.dimension().location().toString().equals(escrowDimension))
            throw new IllegalStateException("Escrow dimension mismatch");
        escrowRequest=request; escrowOwner=entry.owner; escrowDimension=server.dimension().location().toString();
    }

    public void bindEscrow(UUID request, UUID actor) {
        if (!(level() instanceof ServerLevel server)) throw new IllegalStateException("Server only");
        var e=io.github.genichimaruo.singulo.android.work.AndroidEscrowData.get(server).find(request);
        if (e==null || !actor.equals(e.owner)) throw new IllegalStateException("Escrow owner mismatch");
        bindEscrow(request);
    }
    @Nullable public UUID escrowOwner() { return escrowOwner; }
    /** Recover actual cargo only; never synthesize consumed ingredients or share private leftovers. */
    public boolean recoverEscrowCargo() {
        if (escrowRequest==null) return true;
        if (movingCargo()) return false;
        if (!(level() instanceof ServerLevel server) || !server.getServer().isSameThread()) return false;
        var custodyLevel=escrowLevel();
        var data=io.github.genichimaruo.singulo.android.work.AndroidEscrowData.get(custodyLevel==null?server:custodyLevel);
        var entry=custodyLevel==null?null:data.find(escrowRequest);
        if (entry==null || data.quarantined(escrowRequest) || !java.util.Objects.equals(escrowOwner,entry.owner) || !getUUID().equals(entry.worker)) {
            // Unknown owners remain forensic-only; never infer a new refund recipient.
            var cargo=new java.util.ArrayList<ItemStack>();
            for (int slot:workSlots()) if(!inventory.getItem(slot).isEmpty()) cargo.add(inventory.getItem(slot).copy());
            var fluidCargo=tankFluids();
            for (var fluid:fluidCargo) cargo.add(io.github.genichimaruo.singulo.android.work.FluidSamples.of(fluid));
            if (!data.quarantineCargo(escrowRequest,escrowOwner,getUUID(),cargo)) return false;
            for (int slot:workSlots()) inventory.setItem(slot,ItemStack.EMPTY);
            for (var fluid:fluidCargo) drainTanks(fluid,fluid.getAmount(),false);
            escrowRequest=null; escrowOwner=null; escrowDimension=null; return true;
        }
        if (entry.state==io.github.genichimaruo.singulo.android.work.AndroidEscrowData.State.RUNNING)
            data.markTerminal(entry,io.github.genichimaruo.singulo.api.android.AndroidOrders.State.CANCELLED,entry.delivered);
        if (LoadedChunks.blockEntity(custodyLevel, entry.console) instanceof WorkConsoleBlockEntity c) {
            c.cancelEscrow(entry);
        }
        for (int slot:workSlots()) {
            var stack=inventory.getItem(slot);
            if (stack.isEmpty()) continue;
            var rest=data.returnCargo(entry,stack.copy());
            inventory.setItem(slot,rest);
            if (!rest.isEmpty()) return false;
        }
        var fluids=data.fluidHandler(entry,false);
        for (var held:new java.util.ArrayList<>(liquids())) {
            var f=io.github.genichimaruo.singulo.android.work.FluidSamples.fluid(held.getKey());
            if (f.isEmpty()) continue;   // chemicals never enter private custody
            int moved=fluids.fill(io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(f, (int)Math.min(Integer.MAX_VALUE,held.getValue())),
                    net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            drainLiquid(held.getKey(),moved,false);
            if (moved<held.getValue()) return false;
        }
        data.workerReturned(entry,getUUID());
        escrowRequest=null; escrowOwner=null; escrowDimension=null;
        return true;
    }
    /** 作業の途中も保存し、再読込・転送後に同じ所から続ける。 */
    private AndroidWorkGoal workGoal;
    /** 建設の指示はステーションから受け取り、受領済みの建材は護衛の持ち物に入れる。 */
    private AndroidConstructionGoal construction;
    /** 露天採掘。掘った物はステーションに直接入るので、護衛の持ち物には触れない。 */
    private AndroidMiningGoal mining;
    private final AndroidReturn homeward = new AndroidReturn(this);
    /** 今進めている作業（作業指令台に毎秒知らせる）。 */
    @Nullable
    io.github.genichimaruo.singulo.android.work.WorkJob workJob;
    /**
     * 作業を始めたときに、持ち物・バックパックの中に入っていた物の場所（ビット。持ち物 0〜4、バックパック 5〜28）。
     * 持ち主が入れておいた物なので、作業では使わず（空いている場所だけ使う）、資材置き場へも戻さない。
     */
    private int personal;
    private final List<ItemCount> personalLiquids = new ArrayList<>();

    /** An ordinary order using this worker's preloaded tanks keeps the balance on the worker. */
    public void retainTanksForWork() {
        personalLiquids.clear();
        for (var held : liquids()) personalLiquids.add(new ItemCount(held.getKey(), held.getValue()));
    }

    public boolean usesPersonalTanks() {
        return !personalLiquids.isEmpty();
    }

    public long personalLiquid(ItemStack sample) {
        return Math.min(liquidAmount(sample), ItemCount.get(personalLiquids,
                io.github.genichimaruo.singulo.android.work.FluidSamples.key(sample)));
    }

    public void consumeWorkLiquid(ItemStack sample, long amount) {
        long used = drainLiquid(sample, amount, false);
        if (personalLiquids.isEmpty()) return;
        ItemStack key = io.github.genichimaruo.singulo.android.work.FluidSamples.key(sample);
        for (ItemCount held : personalLiquids) {
            if (held.matches(key)) held.count = Math.max(0, held.count - used);
        }
    }
    private int repairCooldown;
    /** ステーションが遠すぎて戻れなかったとき、しばらく戻ろうとしない（tick）。 */
    private int retreatCooldown;
    /** 解体中（印刷を逆にたどって消えていく）。 */
    private boolean dismantling;
    @Nullable private CargoTransfer cargoTransfer;

    /**
     * 倉庫が受け取り・取り出しの途中で別の搬送や解体を呼ぶことがある。
     * 同じ個体の搬送は重ねず、確定した個数と作業の進捗を反映してから持ち物を引き渡す。
     */
    @Nullable
    public CargoTransfer beginCargoTransfer() {
        if (cargoTransfer != null || dismantling || !isAlive()) return null;
        return cargoTransfer = new CargoTransfer();
    }

    public final class CargoTransfer implements AutoCloseable {
        private boolean dismantleRequested;
        private boolean dropInventory;
        private boolean reportDeath;

        private CargoTransfer() {}

        int insert(net.minecraftforge.items.IItemHandler target, int slot, long limit) {
            if (cargoTransfer != this || dismantleRequested || !isAlive() || limit <= 0) return 0;
            ItemStack stack = inventory.getItem(slot);
            int give = (int) Math.min(stack.getCount(), limit);
            if (give <= 0) return 0;
            ItemStack rest = net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(target, stack.copyWithCount(give), false);
            int moved = give - rest.getCount();
            if (moved > 0) inventory.removeItem(slot, moved);
            return moved;
        }

        @Override
        public void close() {
            if (cargoTransfer != this) return;
            if (workGoal.updating() && (dismantleRequested || dropInventory || reportDeath)) return;
            cargoTransfer = null;
            if (level() instanceof ServerLevel level && (dropInventory || reportDeath)) {
                if (dropInventory) releaseInventory(level);
                if (reportDeath) notifyStation(level);
            } else if (dismantleRequested) {
                dismantle();
            }
        }
    }

    boolean movingCargo() {
        return cargoTransfer != null;
    }

    void finishWorkTransfers() {
        if (cargoTransfer != null) cargoTransfer.close();
    }

    public boolean dismantling() {
        return dismantling;
    }
    /** 今の動きを始めてからの tick（サーバー）。 */
    protected int stateTicks;
    /** クライアント: 今の動きが始まった時刻（見た目のため）。 */
    private int clientStateStart;
    private int clientPrevState;

    protected RuinAndroid(EntityType<? extends RuinAndroid> type, Level level) {
        super(type, level);
        this.xpReward = 8;
        setPersistenceRequired();
        this.moveControl = new AndroidPathing.Move(this);   // 透過ガラスの中で跳ねない
        setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.WATER, 0);    // 水の中も自由に動ける
        setDropChance(net.minecraft.world.entity.EquipmentSlot.CHEST, 0);
        setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0);
        // 装甲板は胸当ての装備として働かせる（防御の値とエンチャントが効く）。アップグレードは見た目と充電の満タンに出す
        inventory.addListener(c -> {
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, inventory.getItem(SLOT_PLATE).copy());
            // 武装モジュールは利き手の装備として持つ（剣のエンチャントのドロップ増加などが、ふつうの仕組みで効く）
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, inventory.getItem(SLOT_WEAPON).copy());
            if (!level().isClientSide) {
                net.minecraft.world.item.ItemStack battery = inventory.getItem(SLOT_BATTERY);
                int previousBatteries = batteries();
                entityData.set(BATTERIES, isBatteryUpgrade(battery) ? Math.min(MAX_BATTERIES, battery.getCount()) : 0);
                entityData.set(BACKPACK, isBackpackUpgrade(inventory.getItem(SLOT_BACKPACK)));
                syncTanks();
                for (int i = 0; i < DECOR_SLOTS; i++) {
                    net.minecraft.world.item.ItemStack d = inventory.getItem(decorSlot(i));
                    if (!net.minecraft.world.item.ItemStack.matches(d, entityData.get(DECOR[i]))) {
                        entityData.set(DECOR[i], d.copy());
                    }
                }
                if (previousBatteries > batteries() && charge() > maxCharge()) {
                    setCharge(maxCharge());
                }
            }
        });
    }

    private static boolean isItem(net.minecraft.world.item.ItemStack stack, String id) {
        return !stack.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(io.github.genichimaruo.singulo.Singulo.id(id));
    }

    public static boolean isBatteryUpgrade(net.minecraft.world.item.ItemStack stack) {
        return isItem(stack, "android_battery_upgrade");
    }

    public static boolean isBackpackUpgrade(net.minecraft.world.item.ItemStack stack) {
        return backpackSlots(stack) > 0;
    }

    /** バックパックアップグレードで使えるバックパックの枠の数（ティアごと。バックパックでなければ 0）。 */
    public static int backpackSlots(net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        return backpackSize(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    static int backpackSize(ResourceLocation id) {
        if (!io.github.genichimaruo.singulo.Singulo.MODID.equals(id.getNamespace())) return 0;
        return switch (id.getPath()) {
            case "android_backpack_upgrade" -> BACKPACK_SLOTS_BASIC;
            case "android_reinforced_backpack_upgrade" -> BACKPACK_SLOTS_REINFORCED;
            case "android_large_backpack_upgrade" -> PACK_SLOTS;
            default -> 0;
        };
    }

    public static boolean isMiningUpgrade(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof AndroidMiningUpgradeItem;
    }

    public static boolean isFellingUpgrade(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof AndroidFellingUpgradeItem;
    }

    public static boolean isFishingUpgrade(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof AndroidFishingUpgradeItem;
    }

    public static boolean isFarmingUpgrade(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof AndroidFarmingUpgradeItem;
    }

    /** 道具の枠（2つ）に積めるアップグレード: 採掘・伐採・釣り・農業。どちらの枠にも入る（同じ道具は1つまで）。 */
    public static boolean isToolUpgrade(net.minecraft.world.item.ItemStack stack) {
        return isMiningUpgrade(stack) || isFellingUpgrade(stack) || isFishingUpgrade(stack) || isFarmingUpgrade(stack);
    }

    /** 道具の枠の2つ（{@link #SLOT_MINING} と {@link #SLOT_FELLING}。名前は最初に入れていた道具のなごり）。 */
    public static final int[] TOOL_SLOTS = {SLOT_MINING, SLOT_FELLING};

    /** 道具の枠に積んだ、kind に合うアップグレード（なければ空）。 */
    public net.minecraft.world.item.ItemStack tool(java.util.function.Predicate<net.minecraft.world.item.ItemStack> kind) {
        for (int slot : TOOL_SLOTS) {
            net.minecraft.world.item.ItemStack s = inventory.getItem(slot);
            if (kind.test(s)) {
                return s;
            }
        }
        return net.minecraft.world.item.ItemStack.EMPTY;
    }

    /** 手に持つ装飾を見せるか: 待機していて（戦い・作業・充電をしていない）、挨拶の仕草もしていない。 */
    public boolean showsHeldDecor() {
        int s = state();
        boolean calm = (s == STATE_IDLE || s == STATE_SIT || s == STATE_SIT_GROUND) && !napping();     // 座って本を読む、など（昼寝中はしまう）
        return printed() && calm && !isWorking() && !entityData.get(ALERT) && (gesture() == GESTURE_NONE || gesture() == GESTURE_TAP)
                && !decor(AndroidAccessoryItem.HAND).isEmpty();
    }

    /** 昼寝しているか（クライアントでも見える）。 */
    public boolean napping() {
        return entityData.get(NAPPING);
    }

    /** クライアント: 眠り込んでいるか（まぶたを閉じ、頭を垂らす）。片付けてから眠る型は、昼寝に入ってから少し遅れる。 */
    public boolean dozing() {
        return napping();
    }

    private float napLids, napLidsO;

    /** Fraction of the eye covered by the eyelid, including the transition into and out of a nap. */
    public float eyelidClosure(float partialTick) {
        int period = 70 + Math.floorMod(getId() * 37, 50);
        float phase = Math.floorMod(tickCount + getId() * 13, period) + partialTick;
        float blink = Mth.clamp(Math.min(phase, 4 - phase), 0, 1);
        float closed = Math.max(blink, Mth.lerp(partialTick, napLidsO, napLids));
        if (gesture() == GESTURE_YAWN || gesture() == GESTURE_SNOWED) {
            // あくびの山と、雪玉が当たった瞬間に目をつぶる
            float t = gestureTime(partialTick), end = gestureLength(gesture());
            closed = Math.max(closed, Mth.clamp(Math.min(t / (end * 0.25F), (end - t) / (end * 0.35F)), 0, 1));
        } else if (gesture() == GESTURE_STRETCH) {
            float t = gestureTime(partialTick);
            closed = Math.max(closed, Mth.clamp(Math.min((t - 14) / 4, (46 - t) / 4), 0, 1));
        }
        return closed * closed * (3 - 2 * closed);
    }

    void setNapping(boolean napping) {
        if (napping() != napping) {
            entityData.set(NAPPING, napping);
        }
    }

    /** 拠点の暮らし（サーバー）。 */
    @Nullable
    AndroidLife life;

    /** すぐに次の暮らしを始めてよいことにする（テスト用。ふだんは 15〜45 秒おき）。 */
    public void lifeNow() {
        if (life != null) {
            life.hurry();
        }
    }

    /** 次の暮らしを決めて、すぐに始めてよいことにする（テスト・撮影用。{@link AndroidLife.Kind} の名前）。 */
    public void lifeNow(String kind) {
        if (life != null) {
            life.hurry(AndroidLife.Kind.valueOf(kind));
        }
    }

    /** 拠点の暮らしの様子（テストの説明用）。 */
    public String lifeState() {
        return life == null ? "-" : life.describe();
    }

    /** 着けている装飾（part: {@link AndroidAccessoryItem#HEAD} など。クライアントでも見える）。 */
    public net.minecraft.world.item.ItemStack decor(int part) {
        return entityData.get(DECOR[part]);
    }

    /** 試着の見本に着せる（仕立て台の画面だけが使う、ワールドにいないクライアントの個体）。 */
    public void wearSample(int part, net.minecraft.world.item.ItemStack stack) {
        entityData.set(DECOR[part], stack);
    }

    /** 着けている装飾の見た目の種類（{@link AndroidAccessoryItem#style}。着けていなければ空の文字）。 */
    public String decorStyle(int part) {
        return decor(part).getItem() instanceof AndroidAccessoryItem acc ? acc.style() : "";
    }

    /** タンクの欄に積める物か（タンク・ガスタンク・ガス・液体のアップグレード）。 */
    public static boolean isTankUpgrade(net.minecraft.world.item.ItemStack stack) {
        return isItem(stack, "android_tank_upgrade") || isItem(stack, "android_gas_tank_upgrade") || isItem(stack, "android_dual_tank_upgrade");
    }

    /**
     * 積んだアップグレードの、液体のタンク1つの大きさ: タンク 32,000、ガス・液体 16,000（化学物質と分けるので半分）、ほかは 0。
     */
    public static int fluidCapacity(net.minecraft.world.item.ItemStack upgrade) {
        return isItem(upgrade, "android_tank_upgrade") ? PackBalance.value(ServerConfig.ANDROID_TANK_CAPACITY)
                : isItem(upgrade, "android_dual_tank_upgrade") ? PackBalance.value(ServerConfig.ANDROID_DUAL_TANK_CAPACITY) : 0;
    }

    /** 化学物質（Mekanism）のタンク1つの大きさ: ガスタンク 32,000、ガス・液体 16,000。Mekanism がなければ 0（使えない）。 */
    public static int chemCapacity(net.minecraft.world.item.ItemStack upgrade) {
        if (!io.github.genichimaruo.singulo.android.work.Chemicals.present()) {
            return 0;
        }
        return isItem(upgrade, "android_gas_tank_upgrade") ? PackBalance.value(ServerConfig.ANDROID_TANK_CAPACITY)
                : isItem(upgrade, "android_dual_tank_upgrade") ? PackBalance.value(ServerConfig.ANDROID_DUAL_TANK_CAPACITY) : 0;
    }

    public int fluidCapacity() {
        return fluidCapacity(inventory.getItem(SLOT_TANK));
    }

    public int chemCapacity() {
        return chemCapacity(inventory.getItem(SLOT_TANK));
    }

    // ------------------------------------------------------------------ タンク（流体）

    /** タンクアップグレードのタンク（積んでいなければ使えない）。 */
    private final net.minecraftforge.fluids.capability.templates.FluidTank[] tanks = {
            new net.minecraftforge.fluids.capability.templates.FluidTank(TANK_CAPACITY),
            new net.minecraftforge.fluids.capability.templates.FluidTank(TANK_CAPACITY)};

    /** 液体のタンクを積んでいるか（タンクの大きさも、積んだアップグレードに合わせる）。 */
    public boolean hasTank() {
        int cap = fluidCapacity();
        for (var t : tanks) {
            if (t.getCapacity() != cap && cap > 0) {
                t.setCapacity(cap);
            }
        }
        return cap > 0;
    }

    /** 化学物質のタンクを積んでいるか。 */
    public boolean hasChemTank() {
        return chemCapacity() > 0;
    }

    // ------------------------------------------------------------------ タンク（化学物質。Mekanism）

    /** 化学物質のタンク: 中身の ID（空なら ""）と量。Mekanism の型は使わない（{@link io.github.genichimaruo.singulo.android.work.Chemicals}）。 */
    private final String[] chemIds = {"", ""};
    private final long[] chemAmounts = new long[TANKS];

    /** この化学物質が、タンクにいくつあるか。 */
    public long chemAmount(String id) {
        long n = 0;
        for (int i = 0; i < TANKS; i++) {
            if (chemIds[i].equals(id)) {
                n += chemAmounts[i];
            }
        }
        return n;
    }

    /** あと、この化学物質をどれだけ入れられるか。 */
    public long chemSpace(String id) {
        int cap = chemCapacity();
        long n = 0;
        for (int i = 0; cap > 0 && i < TANKS; i++) {
            if (chemIds[i].isEmpty() || chemIds[i].equals(id)) {
                n += Math.max(0, cap - chemAmounts[i]);
            }
        }
        return n;
    }

    /** 化学物質をタンクに入れる（同じ物のタンクから、そのあと空のタンク）。入った量。 */
    public long fillChem(String id, long amount, boolean simulate) {
        int cap = chemCapacity();
        if (cap <= 0 || id.isEmpty() || amount <= 0) {
            return 0;
        }
        long left = amount;
        boolean[] used = new boolean[TANKS];
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < TANKS && left > 0; i++) {
                boolean same = chemIds[i].equals(id);
                boolean empty = chemIds[i].isEmpty() && !used[i];
                if (pass == 0 ? !same : !empty) {
                    continue;
                }
                long put = Math.min(cap - chemAmounts[i], left);
                if (put <= 0) {
                    continue;
                }
                used[i] = true;
                if (!simulate) {
                    chemIds[i] = id;
                    chemAmounts[i] += put;
                }
                left -= put;
            }
        }
        if (!simulate) {
            syncTanks();
        }
        return amount - left;
    }

    /** 化学物質をタンクから出す（最大 amount）。出た量。 */
    public long drainChem(String id, long amount, boolean simulate) {
        long got = 0;
        for (int i = 0; i < TANKS && got < amount; i++) {
            if (!chemIds[i].equals(id) || chemIds[i].isEmpty()) {
                continue;
            }
            long take = Math.min(chemAmounts[i], amount - got);
            got += take;
            if (!simulate) {
                chemAmounts[i] -= take;
                if (chemAmounts[i] <= 0) {
                    chemAmounts[i] = 0;
                    chemIds[i] = "";
                }
            }
        }
        if (!simulate && got > 0) {
            syncTanks();
        }
        return got;
    }

    /** 化学物質のタンクの中身（ID → 量）。 */
    public java.util.Map<String, Long> chemicals() {
        java.util.Map<String, Long> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < TANKS; i++) {
            if (!chemIds[i].isEmpty() && chemAmounts[i] > 0) {
                out.merge(chemIds[i], chemAmounts[i], Long::sum);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ 液体・化学物質を、見本（流体の見本・化学物質の見本）で扱う

    /** 見本の流体・化学物質が、タンクにいくつあるか。 */
    public long liquidAmount(net.minecraft.world.item.ItemStack sample) {
        if (io.github.genichimaruo.singulo.android.work.ChemicalSamples.is(sample)) {
            return chemAmount(io.github.genichimaruo.singulo.android.work.ChemicalSamples.id(sample));
        }
        return totalTankAmount(io.github.genichimaruo.singulo.android.work.FluidSamples.fluid(sample));
    }

    /** 見本の流体・化学物質を、あとどれだけ入れられるか。 */
    public long liquidSpace(net.minecraft.world.item.ItemStack sample) {
        if (io.github.genichimaruo.singulo.android.work.ChemicalSamples.is(sample)) {
            return chemSpace(io.github.genichimaruo.singulo.android.work.ChemicalSamples.id(sample));
        }
        return totalTankSpace(io.github.genichimaruo.singulo.android.work.FluidSamples.fluid(sample));
    }

    /** 見本の流体・化学物質を amount 入れる。入った量。 */
    public long fillLiquid(net.minecraft.world.item.ItemStack sample, long amount, boolean simulate) {
        if (io.github.genichimaruo.singulo.android.work.ChemicalSamples.is(sample)) {
            return fillChem(io.github.genichimaruo.singulo.android.work.ChemicalSamples.id(sample), amount, simulate);
        }
        var f = io.github.genichimaruo.singulo.android.work.FluidSamples.fluid(sample);
        return fillTanks(f, amount, simulate);
    }

    /** 見本の流体・化学物質を最大 amount 出す。出た量。 */
    public long drainLiquid(net.minecraft.world.item.ItemStack sample, long amount, boolean simulate) {
        if (io.github.genichimaruo.singulo.android.work.ChemicalSamples.is(sample)) {
            return drainChem(io.github.genichimaruo.singulo.android.work.ChemicalSamples.id(sample), amount, simulate);
        }
        var f = io.github.genichimaruo.singulo.android.work.FluidSamples.fluid(sample);
        return drainTankAmount(f, amount, simulate);
    }

    /** タンクの中身すべて（流体と化学物質の、量1の見本 → 量）。 */
    public java.util.List<java.util.Map.Entry<net.minecraft.world.item.ItemStack, Long>> liquids() {
        List<ItemCount> amounts = new ArrayList<>();
        for (var f : tankFluids()) {
            ItemCount.add(amounts, io.github.genichimaruo.singulo.android.work.FluidSamples.of(io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(f, 1)), f.getAmount());
        }
        for (var e : chemicals().entrySet()) {
            ItemCount.add(amounts, io.github.genichimaruo.singulo.android.work.ChemicalSamples.of(e.getKey(), 1), e.getValue());
        }
        return amounts.stream().map(c -> java.util.Map.entry(c.item, c.count)).toList();
    }

    /** タンクが空か（タンクアップグレードを外せるか）。化学物質のタンクも見る。 */
    public boolean tanksEmpty() {
        for (var t : tanks) {
            if (!t.isEmpty()) {
                return false;
            }
        }
        for (String id : chemIds) {
            if (!id.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** タンクの中身。 */
    public java.util.List<net.minecraftforge.fluids.FluidStack> tankFluids() {
        java.util.List<net.minecraftforge.fluids.FluidStack> out = new java.util.ArrayList<>();
        for (var t : tanks) {
            if (!t.isEmpty()) {
                out.add(t.getFluid().copy());
            }
        }
        return out;
    }

    /** この流体が、タンクにいくつあるか（mB）。 */
    public int tankAmount(net.minecraftforge.fluids.FluidStack like) {
        return (int) Math.min(Integer.MAX_VALUE, totalTankAmount(like));
    }

    private long totalTankAmount(net.minecraftforge.fluids.FluidStack like) {
        long n = 0;
        for (var t : tanks) {
            if (io.github.genichimaruo.singulo.compat.Legacy.sameFluid(t.getFluid(), like)) {
                n += t.getFluidAmount();
            }
        }
        return n;
    }

    /** あと、この流体をどれだけ入れられるか（同じ流体のタンクの空きと、空のタンク）。 */
    public int tankSpace(net.minecraftforge.fluids.FluidStack like) {
        return (int) Math.min(Integer.MAX_VALUE, totalTankSpace(like));
    }

    private long totalTankSpace(net.minecraftforge.fluids.FluidStack like) {
        if (!hasTank()) {
            return 0;
        }
        long n = 0;
        for (var t : tanks) {
            if (t.isEmpty() || io.github.genichimaruo.singulo.compat.Legacy.sameFluid(t.getFluid(), like)) {
                n += Math.max(0, t.getSpace());
            }
        }
        return n;
    }

    /** タンクに入れる（同じ流体のタンクから、そのあと空のタンク）。入った量。 */
    public int fillTanks(net.minecraftforge.fluids.FluidStack fluid, boolean simulate) {
        return (int) fillTanks(fluid, fluid.getAmount(), simulate);
    }

    private long fillTanks(net.minecraftforge.fluids.FluidStack fluid, long amount, boolean simulate) {
        if (!hasTank() || fluid.isEmpty() || amount <= 0) {
            return 0;
        }
        var action = simulate ? net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE
                : net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        long left = amount;
        int[] planned = new int[TANKS];
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < TANKS && left > 0; i++) {
                var t = tanks[i];
                boolean same = io.github.genichimaruo.singulo.compat.Legacy.sameFluid(t.getFluid(), fluid);
                boolean empty = t.isEmpty() && planned[i] == 0;
                if (pass == 0 ? !same : !empty) {
                    continue;
                }
                int room = t.getCapacity() - t.getFluidAmount() - planned[i];
                int put = (int) Math.min(room, left);
                if (put <= 0) {
                    continue;
                }
                if (simulate) {
                    planned[i] += put;
                } else {
                    t.fill(io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(fluid, put), action);
                }
                left -= put;
            }
        }
        if (!simulate) {
            syncTanks();
        }
        return amount - left;
    }

    /** タンクから出す（この流体を最大 amount）。出した流体。 */
    public net.minecraftforge.fluids.FluidStack drainTanks(net.minecraftforge.fluids.FluidStack like, int amount, boolean simulate) {
        int got = (int) drainTankAmount(like, amount, simulate);
        return got == 0 ? net.minecraftforge.fluids.FluidStack.EMPTY : io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(like, got);
    }

    private long drainTankAmount(net.minecraftforge.fluids.FluidStack like, long amount, boolean simulate) {
        if (like.isEmpty() || amount <= 0) return 0;
        var action = simulate ? net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE
                : net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        long got = 0;
        for (var t : tanks) {
            if (got >= amount || !io.github.genichimaruo.singulo.compat.Legacy.sameFluid(t.getFluid(), like)) {
                continue;
            }
            got += t.drain((int) Math.min(Integer.MAX_VALUE, amount - got), action).getAmount();
        }
        if (!simulate && got > 0) {
            syncTanks();
        }
        return got;
    }

    /**
     * 画面から: カーソルで持っている入れ物（バケツなど）を、タンク i に使う。中身があればタンクへ入れ（空か、同じ流体のタンクだけ）、
     * 空の入れ物ならタンクから汲む。作業中は使えない（作業の素材なので）。使えたら true。
     */
    public boolean useTankContainer(Player player, int i) {
        if (!hasTank() || i < 0 || i >= TANKS || isWorking()) {
            return false;
        }
        net.minecraft.world.item.ItemStack carried = player.containerMenu.getCarried();
        if (carried.isEmpty()) {
            return false;
        }
        var handler = net.minecraftforge.fluids.FluidUtil.getFluidHandler(carried.copyWithCount(1)).orElse(null);
        if (handler == null) {
            return false;
        }
        var tank = tanks[i];
        var exec = net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE;
        var contained = handler.drain(Integer.MAX_VALUE, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE);
        boolean filled = false, emptied = false;
        if (!contained.isEmpty() && (tank.isEmpty() || io.github.genichimaruo.singulo.compat.Legacy.sameFluid(tank.getFluid(), contained))) {
            var got = handler.drain(Math.min(Math.max(0, tank.getSpace()), contained.getAmount()), exec);     // バケツは1杯分入るときだけ
            if (!got.isEmpty()) {
                tank.fill(got, exec);
                emptied = true;
            }
        } else if (contained.isEmpty() && !tank.isEmpty()) {
            int put = handler.fill(tank.getFluid().copy(), exec);
            if (put > 0) {
                tank.drain(put, exec);
                filled = true;
            }
        }
        if (!filled && !emptied) {
            return false;
        }
        net.minecraft.world.item.ItemStack result = handler.getContainer();
        if (carried.getCount() == 1) {
            player.containerMenu.setCarried(result);
        } else {
            carried.shrink(1);
            if (!player.getInventory().add(result)) {
                player.drop(result, false);
            }
        }
        playSound(emptied ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUCKET_FILL, 0.6F, 1.0F);
        syncTanks();
        return true;
    }

    /**
     * 画面から: カーソルで持っている化学物質の入れ物（Mekanism のケミカルタンクなど）を、化学物質のタンク i に使う。
     * 中身があればタンクへ入れ（空か、同じ物のタンクだけ）、空ならタンクから汲む。作業中は使えない。
     */
    public boolean useChemContainer(Player player, int i) {
        int cap = chemCapacity();
        if (cap <= 0 || i < 0 || i >= TANKS || isWorking()) {
            return false;
        }
        net.minecraft.world.item.ItemStack carried = player.containerMenu.getCarried();
        net.minecraft.world.item.ItemStack one = carried.copyWithCount(1);
        var store = io.github.genichimaruo.singulo.android.work.Chemicals.itemStore(one);
        if (store == null) {
            return false;
        }
        var inside = io.github.genichimaruo.singulo.android.work.Chemicals.contained(one);
        boolean moved = false;
        if (inside != null && (chemIds[i].isEmpty() || chemIds[i].equals(inside.getKey()))) {
            long got = store.extract(inside.getKey(), Math.min(Math.max(0, cap - chemAmounts[i]), inside.getValue()), false);
            if (got > 0) {
                chemIds[i] = inside.getKey();
                chemAmounts[i] += got;
                moved = true;
            }
        } else if (!chemIds[i].isEmpty()) {
            long put = store.insert(chemIds[i], chemAmounts[i], false);
            if (put > 0) {
                chemAmounts[i] -= put;
                if (chemAmounts[i] <= 0) {
                    chemAmounts[i] = 0;
                    chemIds[i] = "";
                }
                moved = true;
            }
        }
        if (!moved) {
            return false;
        }
        if (carried.getCount() == 1) {
            player.containerMenu.setCarried(one);
        } else {
            carried.shrink(1);
            if (!player.getInventory().add(one)) {
                player.drop(one, false);
            }
        }
        playSound(SoundEvents.BUCKET_FILL_POWDER_SNOW, 0.5F, 1.4F);
        syncTanks();
        return true;
    }

    /** 画面から: 化学物質のタンク i の中身を捨てる。作業中はできない。 */
    public boolean clearChem(int i) {
        if (chemCapacity() <= 0 || i < 0 || i >= TANKS || isWorking() || chemIds[i].isEmpty()) {
            return false;
        }
        chemIds[i] = "";
        chemAmounts[i] = 0;
        playSound(SoundEvents.FIRE_EXTINGUISH, 0.3F, 1.6F);
        syncTanks();
        return true;
    }

    /** 画面から: タンク i の中身を捨てる。作業中はできない。 */
    public boolean clearTank(int i) {
        if (!hasTank() || i < 0 || i >= TANKS || isWorking() || tanks[i].isEmpty()) {
            return false;
        }
        tanks[i].setFluid(net.minecraftforge.fluids.FluidStack.EMPTY);
        playSound(SoundEvents.BUCKET_EMPTY, 0.5F, 0.8F);
        syncTanks();
        return true;
    }

    /** タンクの見た目を、クライアントへ知らせる。 */
    private void syncTanks() {
        if (level().isClientSide) {
            return;
        }
        boolean on = hasTank();
        int cap = Math.max(1, fluidCapacity());
        int chemCap = chemCapacity();
        for (int i = 0; i < TANKS; i++) {
            int v = -1;
            if (on) {
                var f = tanks[i].getFluid();
                v = f.isEmpty() ? 0 : (net.minecraft.core.registries.BuiltInRegistries.FLUID.getId(f.getFluid()) + 1) << 8
                        | io.github.genichimaruo.singulo.compat.Legacy.clamp(f.getAmount() * 100L / cap, 1, 100);
            }
            entityData.set(i == 0 ? TANK_A : TANK_B, v);
            entityData.set(CHEM[i], chemCap <= 0 ? "-"
                    : chemIds[i] + ";" + (chemIds[i].isEmpty() ? 0 : io.github.genichimaruo.singulo.compat.Legacy.clamp(Math.min(chemCap, chemAmounts[i]) * 100 / chemCap, 1, 100)));
        }
    }

    /** 化学物質のタンク i の入っている割合（クライアント。0〜1、化学物質のタンクがなければ -1）。 */
    public float chemFill(int i) {
        String v = entityData.get(CHEM[i]);
        int sep = v.indexOf(';');
        if (sep < 0) {
            return -1;
        }
        try {
            return Integer.parseInt(v.substring(sep + 1)) / 100F;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 化学物質のタンク i の中身の ID（クライアント。空なら ""）。 */
    public String chemId(int i) {
        String v = entityData.get(CHEM[i]);
        int sep = v.indexOf(';');
        return sep < 0 ? "" : v.substring(0, sep);
    }

    int storedFluid(int room) { return tanks[room].getFluidAmount(); }

    int storedChemical(int room) { return (int) Math.min(Integer.MAX_VALUE, chemAmounts[room]); }

    /** 液体のタンク1つの大きさ（クライアント。画面の数字のため）。 */
    public int clientFluidCapacity() {
        return fluidCapacity();
    }

    /** タンク i の入っている割合（クライアント。0〜1、タンクアップグレードがなければ -1）。 */
    public float tankFill(int i) {
        int v = entityData.get(i == 0 ? TANK_A : TANK_B);
        return v < 0 ? -1 : (v & 0xFF) / 100F;
    }

    /** タンク i の流体（クライアント。空なら null）。 */
    @Nullable
    public net.minecraft.world.level.material.Fluid tankFluid(int i) {
        int v = entityData.get(i == 0 ? TANK_A : TANK_B);
        if (v <= 0 || (v >> 8) == 0) {
            return null;
        }
        return net.minecraft.core.registries.BuiltInRegistries.FLUID.byId((v >> 8) - 1);
    }

    /** 伐採アップグレードを積んでいるか。 */
    public boolean canFell() {
        return !tool(RuinAndroid::isFellingUpgrade).isEmpty();
    }

    /** 釣りアップグレードを積んでいるか。 */
    public boolean canFish() {
        return !tool(RuinAndroid::isFishingUpgrade).isEmpty();
    }

    /** 農業アップグレードを積んでいるか。 */
    public boolean canFarm() {
        return !tool(RuinAndroid::isFarmingUpgrade).isEmpty();
    }

    /** 積んでいるバッテリーアップグレードの数（クライアントでも見える）。 */
    public int batteries() {
        return entityData.get(BATTERIES);
    }

    /** バックパックアップグレードを積んでいるか（クライアントでも見える）。 */
    public boolean hasBackpack() {
        return entityData.get(BACKPACK);
    }

    /** 採掘アップグレードを積んでいるか。 */
    public boolean canMine() {
        return !tool(RuinAndroid::isMiningUpgrade).isEmpty();
    }

    /** 充電の満タン（バッテリーアップグレード1個につき +50%。内蔵のバッテリーも同じだけ）。 */
    public int maxCharge() {
        return (int) Math.min(Integer.MAX_VALUE, (long) PackBalance.value(ServerConfig.ANDROID_BATTERY_CAPACITY)
                * (2 + batteries() + builtInBatteries()) / 2);
    }

    /** 護衛が敵を探す範囲（ステーションか持ち主から。型によって広い）。 */
    public double guardRange() {
        return GUARD_RANGE;
    }

    /** 作業（作る・掘る・収穫・家畜の世話）にかかる時間。型によって速い。 */
    public int workTicks(int ticks) {
        return ticks;
    }

    /** 体に内蔵しているバッテリーの数（アップグレードとは別に、充電の満タンを増やす）。 */
    public int builtInBatteries() {
        return 0;
    }

    /** バックパックを内蔵しているか（アップグレードなしでも、バックパックの欄が使える）。 */
    public boolean builtInPack() {
        return false;
    }

    /** バックパックの欄が使えるか（バックパックアップグレードを積んでいるか、内蔵しているか）。 */
    public boolean packOpen() {
        return packSlots() > 0;
    }

    /** 使えるバックパックの枠の数（内蔵なら全部。アップグレードならそのティアの数。旧版で入れた先の枠の物は、作業には使わない）。 */
    public int packSlots() {
        return builtInPack() ? PACK_SLOTS : backpackSlots(inventory.getItem(SLOT_BACKPACK));
    }

    /** 作業（自動化）に割り当ててよいか。 */
    public boolean workEnabled() {
        return workEnabled;
    }

    public void setWorkEnabled(boolean enabled) {
        this.workEnabled = enabled;
    }

    /** 露天採掘を新しく請け負えるアンドロイド。掘った物はステーションに直接入るので、持ち物の空きは要らない。 */
    public boolean canMine(@Nullable UUID builder) {
        return mining != null && builder != null && builder.equals(owner) && idleGuard() && isAlive() && workEnabled
                && mode != MODE_PROGRAM && workConsole == null && escrowRequest == null
                && !dismantling && !jammed() && !isPassenger() && !isVehicle() && !isNoAi();
    }

    /** 建設を新しく請け負える護衛。作業指令台の担当やプログラムを横取りしない。 */
    public boolean canBuild(@Nullable UUID builder) {
        return construction != null && canMine(builder) && freeCarry() > 0;
    }

    public boolean assignConstruction(BlockPos station) {
        if (constructionStation() != null) return station.equals(constructionStation());
        if (!canBuild(owner)) return false;
        personal = personalSlots();
        construction.assign(station);
        entityData.set(WORKING, true);
        setActivity(ACT_WAIT);
        return true;
    }

    /** 露天採掘の担当にする。gate は採掘場への出入り口で、終わったらここへ戻る。 */
    public boolean assignMining(BlockPos station, BlockPos gate) {
        if (miningStation() != null) return station.equals(miningStation());
        if (!canMine(owner)) return false;
        homeward.depart();
        mining.assign(station, gate);
        entityData.set(WORKING, true);
        setActivity(ACT_WAIT);
        return true;
    }

    @Nullable
    public BlockPos miningStation() {
        return mining == null ? null : mining.station();
    }

    /** 露天採掘の昇降路に乗っているか。 */
    public boolean ridingPitLift() {
        return mining != null && mining.riding();
    }

    /** その場で担当を外す。採掘場の中で外すと歩いて出られないので、ふつうは AndroidMiningGoal が外へ出てから呼ぶ。 */
    public void clearMining() {
        if (miningStation() == null) return;
        boolean restoreFlight = mining.flying() && isNoAi() && level() instanceof ServerLevel;
        mining.release();
        if (restoreFlight) updateFlight();
        entityData.set(WORKING, false);
        setActivity(ACT_NONE);
    }

    /** 採掘の帰り道。 */
    AndroidReturn homeward() {
        return homeward;
    }

    /** 採掘に使う道具。採掘アップグレードを積んでいれば、そのエンチャントが効く。 */
    public net.minecraft.world.item.ItemStack pitTool() {
        var tool = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_PICKAXE);
        net.minecraft.world.item.enchantment.EnchantmentHelper.setEnchantments(net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantments(tool(RuinAndroid::isMiningUpgrade)), tool);
        return tool;
    }

    /**
     * 作業ステーションからの無線給電。availableFe の範囲で ticks 分を充電し、使った FE を返す。待機ドックと同じ半分の速さ・半分の電力で、
     * 1回で入る分の電力が足りなければ受け取らない。
     */
    public int receiveSiteCharge(int availableFe, int ticks) {
        int rate = PackBalance.value(ServerConfig.DOCK_CHARGE_PER_TICK) / 2;
        int missing = maxCharge() - charge();
        if (rate <= 0 || missing <= 0 || ticks <= 0 || !isAlive() || !printed() || charging(state())) return 0;
        long gain = Math.min(missing, (long) rate * ticks);
        int fe = (int) Math.min(Integer.MAX_VALUE, io.github.genichimaruo.singulo.compat.Legacy.ceilDiv(gain * (AndroidStationBlockEntity.FE_PER_CHARGE_TICK / 2), (long) rate));
        if (fe > availableFe) return 0;
        addCharge(gain);
        return fe;
    }

    @Nullable
    public BlockPos constructionStation() {
        return construction == null ? null : construction.station();
    }

    /** 受け取った建材だけを数える。私物と同じ品でも混ぜず、参照を外に渡さない。 */
    public List<ItemStack> constructionCargo() {
        if (constructionStation() == null) return List.of();
        List<ItemStack> cargo = new ArrayList<>();
        for (int slot : workSlots()) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) cargo.add(stack.copy());
        }
        return cargo;
    }

    private boolean canLoadConstruction() {
        return constructionStation() != null && isAlive() && guard && !dismantling && workEnabled
                && mode != MODE_PROGRAM;
    }

    /** 空き枠と同じ建材の端数に追加できる個数。私物のスタックには重ねない。 */
    public int constructionCapacity(ItemStack stack) {
        return canLoadConstruction() && !stack.isEmpty() ? inventory.room(workSlots(), stack) : 0;
    }

    /** 建材に使える未使用の枠。端数の余地は含めない。 */
    public int constructionFreeSlots() {
        if (!canLoadConstruction()) return 0;
        int free = 0;
        for (int slot : workSlots()) if (inventory.getItem(slot).isEmpty()) free++;
        return free;
    }

    public boolean fitsConstruction(List<ItemStack> stacks) {
        return canLoadConstruction() && inventory.fits(workSlots(), stacks);
    }

    /** 一度に受け取る分をまとめて試してから積む。渡した側のスタックには触れない。 */
    public boolean loadConstruction(List<ItemStack> stacks) {
        if (!fitsConstruction(stacks)) return false;
        int[] slots = workSlots();
        for (ItemStack stack : stacks) inventory.insertCargo(slots, stack, false);
        return true;
    }

    public boolean takeConstruction(ItemStack stack) {
        return constructionStation() != null && !stack.isEmpty() && takeFromCarry(stack, stack.getCount());
    }

    public void clearConstruction() {
        clearConstruction(dismantling || !isAlive());
    }

    private void clearConstruction(boolean losingInventory) {
        BlockPos pos = constructionStation();
        if (pos == null) return;
        if (level() instanceof ServerLevel server) {
            if (LoadedChunks.blockEntity(server, pos) instanceof ConstructionStationBlockEntity builder
                    && !builder.isRemoved()) builder.recoverCargo(this, true);
            // 回収先がなくても、倒れたり解体されたりする護衛の建材は地面に落とさない。
            if (losingInventory && owner != null && pos.equals(constructionStation())) {
                for (int slot : workSlots()) {
                    if (!inventory.getItem(slot).isEmpty()) {
                        PendingConstructionCargo.get(server.getServer()).keep(owner, inventory.removeItemNoUpdate(slot));
                    }
                }
            }
        }
        // 建設ステーションがなくなったときは持ち物に残し、次の注文では私物として保護する。
        resetConstruction();
    }

    private void resetConstruction() {
        if (constructionStation() == null) return;
        // AI 無効時は customServerAiStep が来ないので、飛行中の担当解除だけここで重力を戻す。
        boolean restoreFlight = construction.inLift() && isNoAi() && level() instanceof ServerLevel;
        construction.release();
        if (restoreFlight) updateFlight();
        personal = 0;
        entityData.set(WORKING, false);
        setActivity(ACT_NONE);
    }

    public boolean collects() {
        return collect;
    }

    public void setCollect(boolean collect) {
        this.collect = collect;
    }

    public int storeMode() {
        return store;
    }

    /** 預け先を次へ（チェスト優先 → 作業優先 → 預けない）。 */
    public void cycleStoreMode() {
        store = (store + 1) % 3;
        if (stashPickupsOnly) {
            stashTarget = null;
        }
        collected = hasPickups();
    }

    /** 作業開始時に既に使われている持ち物・バックパックの枠は私物として取り分ける。 */
    private int personalSlots() {
        int mask = 0;
        int[] all = allCarrySlots();
        for (int i = 0; i < all.length; i++) {
            if (!inventory.getItem(all[i]).isEmpty()) {
                mask |= 1 << i;
            }
        }
        return mask;
    }

    /** 作業指令台の注文を割り当てる（作業中は戦わず、持ち物を取り出せない）。 */
    public void assignWork(BlockPos console, int order) {
        assignWork(console, order, null);
    }

    public void assignWork(BlockPos console, int order, @Nullable UUID identity) {
        if (constructionStation() != null || miningStation() != null) return;
        if (escrowRequest != null && (!console.equals(workConsole) || order != workOrder)) return;
        this.workConsole = console.immutable();
        this.workConsoleIdentity = identity;
        this.workOrder = order;
        this.workJob = null;
        workGoal.loadWork(new CompoundTag());
        personal = personalSlots();
        entityData.set(WORKING, true);
        setTarget(null);
    }

    /** 同じ作業指令台の、受け持つほかの注文へ移る（手が空いているとき。持ち主の物の区別はそのまま）。 */
    public void switchOrder(int order) {
        if (escrowRequest != null && order != workOrder) return;
        this.workOrder = order;
    }

    /** 死亡後の転送・再印刷でも、持ち主の物と作業用の物を区別して復元する。 */
    public CompoundTag saveWorkState() {
        CompoundTag t = workGoal.saveWork();
        if (workConsoleIdentity != null) t.putUUID("work_console_identity", workConsoleIdentity);
        t.putInt("personal", personal);
        if (usesPersonalTanks()) {
            var balances = new net.minecraft.nbt.ListTag();
            for (ItemCount held : personalLiquids) balances.add(held.save(level().registryAccess()));
            t.put("personal_liquids", balances);
        }
        if (escrowRequest != null) t.putUUID("escrow_request",escrowRequest);
        if (escrowOwner != null) t.putUUID("escrow_owner",escrowOwner);
        if (escrowDimension != null) t.putString("escrow_dimension",escrowDimension);
        saveTanks(t);
        return t;
    }

    private void saveTanks(CompoundTag tag) {
        var fluids = new net.minecraft.nbt.ListTag();
        for (var tank : tanks) {
            fluids.add(tank.writeToNBT(new CompoundTag()));
        }
        tag.put("tanks", fluids);
        tag.put("chem_tanks", saveChems());
    }

    private net.minecraft.nbt.ListTag saveChems() {
        var chemicals = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < TANKS; i++) {
            CompoundTag c = new CompoundTag();
            c.putString("id", chemIds[i]);
            c.putLong("amount", chemAmounts[i]);
            chemicals.add(c);
        }
        return chemicals;
    }

    private void loadTanks(CompoundTag tag) {
        var fluids = tag.getList("tanks", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < TANKS; i++) {
            tanks[i].setFluid(net.minecraftforge.fluids.FluidStack.EMPTY);
            if (i < fluids.size()) {
                tanks[i].readFromNBT(fluids.getCompound(i));
            }
        }
        loadChems(tag.getList("chem_tanks", net.minecraft.nbt.Tag.TAG_COMPOUND));
        syncTanks();
    }

    private void loadChems(net.minecraft.nbt.ListTag chemicals) {
        for (int i = 0; i < TANKS; i++) {
            CompoundTag c = i < chemicals.size() ? chemicals.getCompound(i) : new CompoundTag();
            chemIds[i] = c.getString("id");
            chemAmounts[i] = chemIds[i].isEmpty() ? 0 : Math.max(0, c.getLong("amount"));
        }
    }

    public void restoreWorkState(CompoundTag t) {
        workConsoleIdentity = t.hasUUID("work_console_identity") ? t.getUUID("work_console_identity") : null;
        if (t.hasUUID("escrow_request")) escrowRequest=t.getUUID("escrow_request");
        if (t.hasUUID("escrow_owner")) escrowOwner=t.getUUID("escrow_owner");
        if (t.contains("escrow_dimension")) escrowDimension=t.getString("escrow_dimension");
        personal = t.getInt("personal");
        personalLiquids.clear();
        for (var element : t.getList("personal_liquids", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var held = ItemCount.load((CompoundTag) element, level().registryAccess());
            if (io.github.genichimaruo.singulo.android.work.FluidSamples.liquid(held.item) && held.count >= 0) personalLiquids.add(held);
        }
        workGoal.loadWork(t);
        var fluids = t.getList("tanks", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < TANKS; i++) {
            tanks[i].setFluid(net.minecraftforge.fluids.FluidStack.EMPTY);
            if (i < fluids.size()) {
                tanks[i].readFromNBT(fluids.getCompound(i));
            }
        }
        loadChems(t.getList("chem_tanks", net.minecraft.nbt.Tag.TAG_COMPOUND));
        syncTanks();
    }

    /** 作業をやめる（元の動き方に戻る）。 */
    public void clearWork() {
        if (constructionStation() != null || miningStation() != null) return;
        if (escrowRequest != null && !recoverEscrowCargo()) return;
        workGoal.loadWork(new CompoundTag());
        this.workConsole = null;
        this.workConsoleIdentity = null;
        this.workOrder = -1;
        this.workJob = null;
        this.personal = 0;
        personalLiquids.clear();
        entityData.set(WORKING, false);
        entityData.set(ACTIVITY, ACT_NONE);
        if (state() == STATE_CRAFTING || state() == STATE_MINING) {
            setState(STATE_IDLE);
        }
    }

    @Nullable
    public BlockPos workConsole() {
        return workConsole;
    }

    /** 再印刷で担当者のUUIDが変わっても、元の指令台だけで続きを引き受ける。旧記録は従来どおり位置で判定する。 */
    public boolean worksFor(WorkConsoleBlockEntity console) {
        return console.getLevel() == level() && !console.isRemoved() && console.getBlockPos().equals(workConsole)
                && (workConsoleIdentity == null || console.escrowConsoleIdentity().equals(workConsoleIdentity));
    }

    public int workOrder() {
        return workOrder;
    }

    /** 作業中か（クライアントでも見える）。 */
    public boolean isWorking() {
        return entityData.get(WORKING);
    }

    /** 止まっている理由を出す（{@link #STALL_SHOW_TICKS} のあいだ。同じことが起きるたびに延びる）。サーバーで呼ぶ。 */
    public void setStall(int reason) {
        entityData.set(STALL, reason);
        stallUntil = tickCount + STALL_SHOW_TICKS;
    }

    /** 今出している、止まっている理由（なければ {@link #STALL_NONE}。クライアントでも見える）。 */
    public int stall() {
        return entityData.get(STALL);
    }

    void setActivity(int activity) {
        if (entityData.get(ACTIVITY) != activity) {
            entityData.set(ACTIVITY, activity);
        }
    }

    /** 作業中に今していること（充電に戻っている間は充電、戦っている間は戦い）。作業中でなければ {@link #ACT_NONE}。 */
    public int activity() {
        if (!isWorking()) {
            return ACT_NONE;
        }
        int s = state();
        if (s == STATE_LOW_POWER || s == STATE_RETREAT || charging(s)) {
            return ACT_CHARGE;
        }
        if (getTarget() != null || entityData.get(ALERT)) {
            return ACT_FIGHT;
        }
        return entityData.get(ACTIVITY);
    }

    /**
     * 持ち物とバックパックの中を並べ替える: 同じ物はまとめ（スタックの上限まで）、物の ID の順に前から詰める（作業中はしない）。
     */
    public boolean sortCarry() {
        if (isWorking()) {
            return false;
        }
        int[] slots = allCarrySlots();
        compactCarry(slots);
        record Cargo(ItemStack stack, int pickups) {}
        java.util.List<Cargo> items = new java.util.ArrayList<>();
        for (int slot : slots) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                items.add(new Cargo(stack, inventory.pickups(slot)));
            }
        }
        items.sort(java.util.Comparator.comparing((Cargo c) -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(c.stack().getItem()).toString())
                .thenComparing(c -> c.stack().getHoverName().getString()));
        for (int i = 0; i < slots.length; i++) {
            if (i < items.size()) {
                Cargo cargo = items.get(i);
                inventory.setItem(slots[i], cargo.stack());
                inventory.setPickups(slots[i], cargo.pickups());
            } else {
                inventory.setItem(slots[i], ItemStack.EMPTY);
            }
        }
        return true;
    }

    /** 拾った物の預け先: チェスト類を優先・作業指令台と資材口を優先・預けない。 */
    public static final int STORE_CHEST = 0, STORE_WORK = 1, STORE_OFF = 2;
    /** 落ちている物を拾いに行く範囲（ブロック）と、最後に拾ってから預けに行くまで（tick）。 */
    static final double COLLECT_RANGE = 8;
    static final int STORE_AFTER = 60;
    /** 1つの物を拾いに行く時間の上限（tick）と、たどり着けなかった物をあきらめておく時間（tick）。 */
    static final int COLLECT_GIVE_UP = 200, COLLECT_IGNORE = 600;
    /** たどり着けなかった物（ItemEntity の UUID → あきらめるのをやめる時刻）。 */
    private final java.util.Map<java.util.UUID, Integer> ignoredItems = new java.util.HashMap<>();

    /** 拾ってよい物か: 置かれてすぐでない・プレイヤーが投げた物でない・持ち物かバックパックに入る。 */
    private boolean collectable(net.minecraft.world.entity.item.ItemEntity e) {
        if (!e.isAlive() || e.hasPickUpDelay() || e.getItem().isEmpty() || e.getOwner() instanceof Player) {
            return false;
        }
        Integer until = ignoredItems.get(e.getUUID());
        if (until != null) {
            if (tickCount < until) {
                return false;
            }
            ignoredItems.remove(e.getUUID());
        }
        return canCarry(e.getItem());
    }

    /** 持ち物とバックパックに、この物が少しでも入るか。 */
    private boolean canCarry(net.minecraft.world.item.ItemStack stack) {
        for (int slot : allCarrySlots()) {
            net.minecraft.world.item.ItemStack s = inventory.getItem(slot);
            if (s.isEmpty() || net.minecraft.world.item.ItemStack.isSameItemSameTags(s, stack) && s.getCount() < s.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    /** 持ち物とバックパックへ入れる（同じ物に重ね、残りを空いた枠へ。入りきらなかった分を返す）。 */
    private net.minecraft.world.item.ItemStack carry(net.minecraft.world.item.ItemStack stack) {
        net.minecraft.world.item.ItemStack rest = stack.copy();
        int[] slots = allCarrySlots();
        for (int slot : slots) {
            net.minecraft.world.item.ItemStack s = inventory.getItem(slot);
            if (!rest.isEmpty() && !s.isEmpty() && net.minecraft.world.item.ItemStack.isSameItemSameTags(s, rest)) {
                int n = Math.min(rest.getCount(), s.getMaxStackSize() - s.getCount());
                inventory.growCargo(slot, n, n);
                rest.shrink(n);
            }
        }
        for (int slot : slots) {
            if (!rest.isEmpty() && inventory.getItem(slot).isEmpty()) {
                inventory.setItem(slot, rest);
                inventory.setPickups(slot, rest.getCount());
                rest = net.minecraft.world.item.ItemStack.EMPTY;
            }
        }
        inventory.setChanged();
        return rest;
    }

    /** 護衛として手が空いているか（戦い・作業・預けに行く途中・戻る・充電でない）。 */
    private boolean idleGuard() {
        return guard && printed() && active() && getTarget() == null && !isWorking() && stashTarget == null
                && state() != STATE_RETREAT && !charging(state());
    }

    /** 落ちている物を拾いに行く（設定でオンのとき）。拾い終えて少したったら、預け先へ預けに行く（{@link #maybeStore}）。 */
    private final class CollectGoal extends net.minecraft.world.entity.ai.goal.Goal {
        @Nullable
        private net.minecraft.world.entity.item.ItemEntity item;
        /** 今の物を拾いに行ってからの時間（たどり着けなければ、あきらめる）。 */
        private int ticks;
        /**
         * 落ちている物を探すまでの待ち（canUse の呼ばれた回数）。canUse は 2 tick に1回、それもエンティティの番号で決まる偶数・奇数の
         * tick にしか呼ばれないので、tickCount で間引くと、番号によっては一度も探さない。
         */
        private int scanWait;

        CollectGoal() {
            setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (!collect || !idleGuard() || --scanWait > 0) {
                return false;
            }
            scanWait = 5;                                   // 約10 tick ごとに探す
            item = null;
            double best = Double.MAX_VALUE;
            for (var e : level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, getBoundingBox().inflate(COLLECT_RANGE),
                    RuinAndroid.this::collectable)) {
                double d = e.distanceToSqr(RuinAndroid.this);
                if (d < best) {
                    best = d;
                    item = e;
                }
            }
            ticks = 0;
            return item != null;
        }

        @Override
        public boolean canContinueToUse() {
            return collect && item != null && collectable(item) && idleGuard() && ticks < COLLECT_GIVE_UP
                    && item.distanceToSqr(RuinAndroid.this) < (COLLECT_RANGE + 4) * (COLLECT_RANGE + 4);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            if (item != null && ticks >= COLLECT_GIVE_UP) {
                ignoredItems.put(item.getUUID(), tickCount + COLLECT_IGNORE);   // たどり着けない物は、しばらくあきらめる
                ignoredItems.values().removeIf(t -> t < tickCount);
            }
            item = null;
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (item == null) {
                return;
            }
            ticks++;
            getLookControl().setLookAt(item);
            if (item.distanceToSqr(RuinAndroid.this) > 1.6 * 1.6) {
                if (tickCount % 10 == 0 || getNavigation().isDone()) {
                    getNavigation().moveTo(item, 1.0);
                }
                return;
            }
            net.minecraft.world.item.ItemStack stack = item.getItem();
            int before = stack.getCount();
            net.minecraft.world.item.ItemStack rest = carry(stack);
            if (rest.getCount() < before) {
                take(item, before - rest.getCount());
                playSound(net.minecraft.sounds.SoundEvents.ITEM_PICKUP, 0.3F, 1.4F);
                collected = true;
                lastCollect = tickCount;
            }
            if (rest.isEmpty()) {
                item.discard();
            } else {
                item.setItem(rest);
            }
            item = null;
        }
    }

    /** 拾った物を持っていて、近くにもう拾う物がない（か持ち物がいっぱい）なら、預け先へ預けに行く（1秒ごと）。 */
    private void maybeStore() {
        if (!collected || store == STORE_OFF || !idleGuard() || tickCount % 20 != 0) {
            return;
        }
        boolean full = true;
        for (int slot : allCarrySlots()) {
            full &= !inventory.getItem(slot).isEmpty();
        }
        if (!full && tickCount - lastCollect < STORE_AFTER) {
            return;
        }
        collected = false;                          // 預け先がなければ、次に拾うまで探さない
        if (!hasPickups()) {
            return;
        }
        BlockPos depot = findDepot(true);
        if (depot != null) {
            stashTarget = depot;
            stashPickupsOnly = true;
            stashTicks = STASH_TICKS;
        }
    }

    private boolean hasPickups() {
        for (int slot : allCarrySlots()) {
            if (inventory.pickups(slot) > 0) return true;
        }
        return false;
    }

    /** 預け先の種類: 0 預けられない、1 チェスト類、2 作業指令台・資材口。 */
    private int depotKind(BlockPos p) {
        var be = LoadedChunks.blockEntity(level(), p);
        if (be == null) {
            return 0;
        }
        if (be instanceof io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity
                || be instanceof WorkConsoleBlockEntity) {
            return 2;
        }
        // まだ開けていない戦利品の箱（遺構・村など）には入れない
        if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity r && r.saveWithoutMetadata().contains("LootTable", net.minecraft.nbt.Tag.TAG_STRING)) {
            return 0;
        }
        // 片側からの試し入れでも両方の中身が開かれる。反対側の未開封の戦利品も守る。
        var state = be.getBlockState();
        if (state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
                && state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
            var adjacent = p.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(state));
            if (!(LoadedChunks.blockEntity(level(), adjacent) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity other)
                    || other.saveWithoutMetadata().contains("LootTable", net.minecraft.nbt.Tag.TAG_STRING)) return 0;
        }
        boolean box = be instanceof net.minecraft.world.level.block.entity.ChestBlockEntity
                || be instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity
                || be instanceof net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
        if (!box) {
            // ほかの MOD の箱: ブロックの名前に箱らしい言葉があるもの
            String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath();
            box = path.contains("chest") || path.contains("barrel") || path.contains("crate");
        }
        return box ? 1 : 0;
    }

    /** 自動なら設定した種類を優先し、手動なら種類に関係なく最寄りに預ける。 */
    @Nullable
    private BlockPos findDepot(boolean pickupsOnly) {
        var center = blockPosition();
        int preferred = pickupsOnly ? (store == STORE_WORK ? 2 : 1) : 0;
        BlockPos best = null;
        boolean preferredFound = false;
        int minX = center.getX() - STASH_RANGE, maxX = center.getX() + STASH_RANGE;
        int minZ = center.getZ() - STASH_RANGE, maxZ = center.getZ() + STASH_RANGE;
        int low = Math.max(level().getMinBuildHeight(), center.getY() - STASH_HEIGHT);
        int high = Math.min(level().getMaxBuildHeight() - 1, center.getY() + STASH_HEIGHT);
        if (low > high) return null;
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4; z++) {
                var chunk = LoadedChunks.get(level(), x, z);
                if (chunk == null || !hasContainers(chunk, low, high)) continue;
                // 生成待ちの保存データも含む座標の写し。権限の確認中に箱を交換しても反復を壊さない。
                for (var p : chunk.getBlockEntitiesPos()) {
                    if (p.getX() < minX || p.getX() > maxX || p.getZ() < minZ || p.getZ() > maxZ
                            || p.getY() < low || p.getY() > high) continue;
                    int kind = depotKind(p);
                    if (kind == 0) continue;
                    boolean priority = kind == preferred;
                    if (best != null && (priority != preferredFound ? !priority : !closer(p, best, center))) continue;
                    if (pickupsOnly ? accepts(p, true) : stashable(p)) {
                        best = p.immutable();
                        preferredFound = priority;
                    }
                }
            }
        }
        return best;
    }

    /** 候補がない高さでは、チャンク全体のブロックエンティティ一覧を作らない。 */
    private static boolean hasContainers(net.minecraft.world.level.chunk.LevelChunk chunk, int low, int high) {
        for (int i = chunk.getSectionIndex(low); i <= chunk.getSectionIndex(high); i++) {
            var section = chunk.getSection(i);
            if (!section.hasOnlyAir() && section.maybeHas(net.minecraft.world.level.block.state.BlockState::hasBlockEntity)) return true;
        }
        return false;
    }

    /** 同距離なら従来の betweenClosed（x、y、z の順に進む）で先に出会う方。 */
    private static boolean closer(BlockPos pos, BlockPos best, BlockPos center) {
        double d = pos.distSqr(center), previous = best.distSqr(center);
        if (d != previous) return d < previous;
        if (pos.getZ() != best.getZ()) return pos.getZ() < best.getZ();
        if (pos.getY() != best.getY()) return pos.getY() < best.getY();
        return pos.getX() < best.getX();
    }

    /** 預けに行く箱を探す範囲（横・上下、ブロック）と、たどり着くまで待つ時間（tick）。 */
    static final int STASH_RANGE = 12, STASH_HEIGHT = 4, STASH_TICKS = 20 * 30;
    /** 預けに行く箱（なければ null）と、残りの時間。 */
    @Nullable
    private BlockPos stashTarget;
    private int stashTicks;
    private boolean stashPickupsOnly;

    /**
     * 持ち物とバックパックの中を、近くの箱（チェスト・樽・シュルカーボックス・資材口など、入れられる所）へ預けに行く。
     * 行けなければ理由を返す（行くなら null）。
     */
    @Nullable
    public net.minecraft.network.chat.Component requestStash() {
        if (isWorking()) {
            return net.minecraft.network.chat.Component.translatable("gui.singulo.android.stash.working");
        }
        boolean any = false;
        for (int slot : allCarrySlots()) {
            any |= !inventory.getItem(slot).isEmpty();
        }
        if (!any) {
            return net.minecraft.network.chat.Component.translatable("gui.singulo.android.stash.empty");
        }
        BlockPos best = findDepot(false);
        if (best == null) {
            return net.minecraft.network.chat.Component.translatable("gui.singulo.android.stash.none");
        }
        stashTarget = best;
        stashPickupsOnly = false;
        stashTicks = STASH_TICKS;
        return null;
    }

    /** 預ける箱にしてよい所か（入れ物のブロック・作業指令台・資材口で、物を入れられる）。かまどなどの装置には入れない。 */
    private boolean stashable(BlockPos p) {
        return accepts(p, false);
    }

    /** 持ち物の何かを、そこへ入れられるか。 */
    private boolean accepts(BlockPos p, boolean pickupsOnly) {
        for (var handler : stashStorages(p)) {
            for (int slot : allCarrySlots()) {
                var cargo = stashOffer(slot, pickupsOnly);
                if (!cargo.isEmpty() && net.minecraftforge.items.ItemHandlerHelper.insertItemStacked(handler, cargo, true).getCount() < cargo.getCount()) {
                    return true;
                }
            }
        }
        return false;
    }

    private ItemStack stashOffer(int slot, boolean pickupsOnly) {
        ItemStack stack = inventory.getItem(slot);
        return pickupsOnly ? stack.copyWithCount(inventory.pickups(slot)) : stack.copy();
    }

    private List<net.minecraftforge.items.IItemHandler> stashStorages(BlockPos pos) {
        // 探したときから到着までに、種類や許可が変わることがある。試し入れでも両側を確認する。
        if (!(level() instanceof ServerLevel server) || depotKind(pos) == 0
                || !StorageAccess.allowed(server, pos, program.actor(server))) return List.of();
        var box = server.getBlockEntity(pos);
        if (box instanceof io.github.genichimaruo.singulo.android.work.SupplyPortBlockEntity port) {
            var out = new ArrayList<net.minecraftforge.items.IItemHandler>();
            port.storages(server, new java.util.HashSet<>(), out);
            return out;
        }
        if (box instanceof WorkConsoleBlockEntity console) {
            return console.storages();                    // 指令台の隣とリンクした資材口の倉庫
        }
        var handler = io.github.genichimaruo.singulo.compat.Capabilities.get(server, io.github.genichimaruo.singulo.compat.Capabilities.ItemHandler.BLOCK, pos, null);
        return handler == null ? List.of() : List.of(handler);
    }

    /** 箱へ預けに行く（ほかの動きより先。戦い・作業・充電が始まったらやめる）。 */
    private final class StashGoal extends net.minecraft.world.entity.ai.goal.Goal {
        StashGoal() {
            setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return stashTarget != null && guard && active() && getTarget() == null && !isWorking();
        }

        @Override
        public boolean canContinueToUse() {
            return canUse() && stashTicks > 0;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void stop() {
            stashTarget = null;
            stashPickupsOnly = false;
            getNavigation().stop();
        }

        @Override
        public void tick() {
            BlockPos at = stashTarget;
            if (at == null) {
                return;
            }
            stashTicks--;
            getLookControl().setLookAt(Vec3.atCenterOf(at));
            if (Vec3.atCenterOf(at).distanceToSqr(position().add(0, 0.5, 0)) > 2.6 * 2.6) {
                if (tickCount % 10 == 0 || getNavigation().isDone()) {
                    getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.0);
                }
                return;
            }
            getNavigation().stop();
            try (var transfer = beginCargoTransfer()) {
                if (transfer == null) return;
                var handlers = stashStorages(at);
                if (!handlers.isEmpty()) {
                    for (int slot : allCarrySlots()) {
                        int left = stashPickupsOnly ? inventory.pickups(slot) : inventory.getItem(slot).getCount();
                        for (var handler : handlers) {
                            if (left <= 0) break;
                            left -= transfer.insert(handler, slot, left);
                        }
                    }
                    playSound(net.minecraft.sounds.SoundEvents.CHEST_CLOSE, 0.5F, 1.3F);
                    gesture(GESTURE_NOD, null);
                }
            }
            stashTarget = null;                        // 入りきらなかった物は、持ったまま
        }
    }

    /** 枠番号だけを共有する。中身は持ち物から毎回読む。 */
    private static final int[][] CARRY_BY_PACK = java.util.stream.IntStream.rangeClosed(0, PACK_SLOTS)
            .mapToObj(extra -> slotsForMask((1 << (CARRY_SLOTS + extra)) - 1)).toArray(int[][]::new);

    private static int[] slotsForMask(int mask) {
        int[] slots = new int[Integer.bitCount(mask)];
        for (int i = 0; mask != 0; i++, mask &= mask - 1) {
            int index = Integer.numberOfTrailingZeros(mask);
            slots[i] = index < CARRY_SLOTS ? CARRY_START + index : PACK_START + index - CARRY_SLOTS;
        }
        return slots;
    }

    private int[] allCarrySlots() {
        return CARRY_BY_PACK[packSlots()];
    }

    private int lastWorkMask;
    @Nullable private int[] lastWorkSlots;

    /** 個人用の枠を除いた並びは個体ごとに直近の一組だけ保持する。装備と作業開始時の私物に追従。 */
    private int[] workSlots() {
        int[] all = allCarrySlots();
        if (personal == 0) return all;
        int mask = ((1 << all.length) - 1) & ~personal;
        if (lastWorkSlots == null || lastWorkMask != mask) {
            lastWorkMask = mask;
            lastWorkSlots = slotsForMask(mask);
        }
        return lastWorkSlots;
    }

    /** 呼び出し側が並べ替えても持ち物の順番は変わらない。 */
    public int[] carrySlots() {
        return workSlots().clone();
    }

    /** 持ち物とバックパックの空いているスロットの数（作業に使える場所。作業を始める前の見積もり）。 */
    public int freeCarry() {
        int n = 0;
        for (int slot : allCarrySlots()) {
            if (inventory.getItem(slot).isEmpty()) {
                n++;
            }
        }
        return n;
    }

    public int carryCapacity() {
        return workSlots().length;
    }

    public boolean carryEmpty() {
        for (int slot : workSlots()) {
            if (!inventory.getItem(slot).isEmpty()) {
                return false;
            }
        }
        return tanksEmpty() || usesPersonalTanks() && liquids().stream().allMatch(e -> e.getValue() <= personalLiquid(e.getKey()));
    }

    /** 持ち物に入れる（同じ物に重ねてから、空きへ）。入りきらなかった分を返す。 */
    public ItemStack addToCarry(ItemStack stack) {
        int[] slots = workSlots();
        compactCarry(slots);
        return inventory.insertCargo(slots, stack, false);
    }

    /** 持ち物から、見本と同じ物を count 個取り出す（足りなければ取らずに false）。 */
    public boolean fitsInCarry(Iterable<ItemStack> items) {
        int[] slots = workSlots();
        compactCarry(slots);
        return inventory.fits(slots, items);
    }

    int carryRoom(ItemStack item) {
        return inventory.room(workSlots(), item);
    }

    public boolean takeFromCarry(net.minecraft.world.item.ItemStack like, int count) {
        int have = 0;
        for (int slot : workSlots()) {
            if (net.minecraft.world.item.ItemStack.isSameItemSameTags(inventory.getItem(slot), like)) {
                have += inventory.getItem(slot).getCount();
            }
        }
        if (have < count) {
            return false;
        }
        for (int slot : workSlots()) {
            net.minecraft.world.item.ItemStack s = inventory.getItem(slot);
            if (count > 0 && net.minecraft.world.item.ItemStack.isSameItemSameTags(s, like)) {
                int take = Math.min(count, s.getCount());
                s.shrink(take);
                count -= take;
            }
        }
        compactCarry();
        inventory.setChanged();
        return true;
    }

    /**
     * 作業の持ち物で、同じ物の半端なスタックを前のスロットへまとめる（素材を使うと、いくつものスロットに少しずつ残るため）。
     * 作業の計画は、同じ物は同じスタックにまとまるとして枠を数えるので、まとめないと、できた物が入りきらなくなる。
     */
    public void compactCarry() {
        compactCarry(workSlots());
    }

    private void compactCarry(int[] slots) {
        boolean changed = false;
        for (int i = 0; i < slots.length; i++) {
            net.minecraft.world.item.ItemStack into = inventory.getItem(slots[i]);
            if (into.isEmpty() || into.getCount() >= into.getMaxStackSize()) {
                continue;
            }
            for (int j = i + 1; j < slots.length && into.getCount() < into.getMaxStackSize(); j++) {
                net.minecraft.world.item.ItemStack from = inventory.getItem(slots[j]);
                if (!from.isEmpty() && net.minecraft.world.item.ItemStack.isSameItemSameTags(into, from)) {
                    int move = Math.min(from.getCount(), into.getMaxStackSize() - into.getCount());
                    int fromPickups = inventory.pickups(slots[j]);
                    int movedPickups = Math.min(move, fromPickups);
                    inventory.growCargo(slots[i], move, movedPickups);
                    from.shrink(move);
                    inventory.setPickups(slots[j], fromPickups - movedPickups);
                    changed = true;
                }
            }
        }
        if (changed) {
            inventory.setChanged();
        }
    }

    /** 護衛の持ち物（GUI のスロット）。 */
    public net.minecraft.world.SimpleContainer inventory() {
        return inventory;
    }

    public static boolean isRepairKit(net.minecraft.world.item.ItemStack stack) {
        return isItem(stack, "android_repair_kit");
    }

    public static boolean isArmorPlate(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof AndroidArmorPlateItem;
    }

    public static boolean isWeaponModule(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof AndroidWeaponModuleItem;
    }

    /** 積んでいる武装モジュールの種類（なければ null）。 */
    @Nullable
    public AndroidWeaponModuleItem.Kind weaponModule() {
        return getMainHandItem().getItem() instanceof AndroidWeaponModuleItem m ? m.kind() : null;
    }

    /**
     * 連撃モジュール: 技の待ち時間を3 tick に1回、余分に1つ減らす（待ち時間 ×0.75）。型ごとの戦いの目標が、待ち時間を減らす所で呼ぶ。
     */
    protected boolean rapidCooldown() {
        return tickCount % 3 == 0 && weaponModule() == AndroidWeaponModuleItem.Kind.RAPID;
    }

    /** 自己修理キットを1つ使って、体力を半分直す。使えたら true。 */
    private boolean useRepairKit(ServerLevel level) {
        if (repairCooldown > 0 || !isRepairKit(inventory.getItem(SLOT_REPAIR))) {
            return false;
        }
        inventory.removeItem(SLOT_REPAIR, 1);
        heal(getMaxHealth() * REPAIR_FRACTION);
        repairCooldown = REPAIR_COOLDOWN;
        sparks(level, position().add(0, 1.0, 0), 14, 0.4);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.2, getZ(), 6, 0.3, 0.4, 0.3, 0);
        playSound(SoundEvents.SMITHING_TABLE_USE, 0.8F, 1.5F);
        return true;
    }

    /** 持ち主（か、ステーションの許可証に登録された人）が右クリックすると、持ち物と様子の GUI を開く。 */
    @Override
    protected net.minecraft.world.InteractionResult mobInteract(Player player, net.minecraft.world.InteractionHand hand) {
        if (dismantling) return net.minecraft.world.InteractionResult.FAIL;
        if (!entityData.get(GUARD) || player.isShiftKeyDown()) {
            return super.mobInteract(player, hand);
        }
        if (player instanceof net.minecraft.server.level.ServerPlayer sp && mayOperate(player)) {
            net.minecraftforge.network.NetworkHooks.openScreen(sp, new net.minecraft.world.SimpleMenuProvider((id, inv, p) -> new AndroidMenu(id, inv, this), getDisplayName()),
                    buf -> buf.writeVarInt(getId()));
        }
        return net.minecraft.world.InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** 護衛の預かり物は装備として扱う。戦利品を無効にしても、転送や持ち物の回収はできる。 */
    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        if (raider() && !guard) {
            // Raid equipment is loaned. Recovered blocks are handled separately by die().
            inventory.clearContent();
            return;
        }
        if (!guard) {
            if (cargoTransfer != null) cargoTransfer.dropInventory = true;
            else releaseInventory((ServerLevel) level());
        }
    }

    /**
     * 持ち物（自己修理キット・装甲板・アップグレード・運んでいる物）を手放す。ステーションに転送アップグレードがあれば、ステーションへ転送して
     * 次に印刷するアンドロイドに持たせる。なければその場に落とす。
     */
    void releaseInventory(ServerLevel level) {
        clearConstruction(true);
        clearMining();
        if (escrowRequest != null) {
            if (!recoverEscrowCargo()) return;
            clearWork();
        }
        AndroidStationBlockEntity station = homeStation(level);
        if (station != null && !station.hasTransfer()) {
            station = null;
        }
        boolean sent = false;
        if (station != null && (workConsole != null || !tanksEmpty())
                && station.keepWork(getUUID(), workConsole, workOrder, saveWorkState())) {
            for (var tank : tanks) tank.setFluid(net.minecraftforge.fluids.FluidStack.EMPTY);
            java.util.Arrays.fill(chemIds, "");
            java.util.Arrays.fill(chemAmounts, 0L);
        }
        if (station == null && workConsole != null) {
            PendingAndroidLosses.worker(level, workConsole, getUUID(), workOrder, workConsoleIdentity);
        }
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            net.minecraft.world.item.ItemStack stack = inventory.removeItemNoUpdate(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (station != null) {
                stack = station.keep(getUUID(), i, stack);
                sent = true;
            }
            if (!stack.isEmpty()) {
                spawnAtLocation(stack);
            }
        }
        if (sent) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, getX(), getY() + 0.8, getZ(), 20, 0.3, 0.5, 0.3, 0.2);
            playSound(SoundEvents.ENDERMAN_TELEPORT, 0.5F, 1.6F);
        }
    }

    /**
     * 0.17 までは頭の枠にメガネ、背中/腰の枠に腰リボンを着けていた。0.18.0 で顔と腰の枠に分けたので、
     * 枠に合わない装飾は、その装飾の枠が空いていればそこへ移す（空いていなければそのまま。外せば手で着け直せる）。
     */
    private void moveDecorToItsPart() {
        for (int i = 0; i < DECOR_SLOTS; i++) {
            net.minecraft.world.item.ItemStack d = inventory.getItem(decorSlot(i));
            if (d.getItem() instanceof AndroidAccessoryItem acc && acc.part() != i && inventory.getItem(decorSlot(acc.part())).isEmpty()) {
                inventory.setItem(decorSlot(acc.part()), d);
                inventory.setItem(decorSlot(i), net.minecraft.world.item.ItemStack.EMPTY);
            }
        }
    }

    /** 持ち物を読み込む。0.6.0 までの保存（位置なしの並び）は、自己修理キットと装甲板をそれぞれの場所へ戻す。 */
    private void loadInventory(CompoundTag tag) {
        inventory.clearContent();
        if (tag.contains("items")) {
            net.minecraft.core.NonNullList<net.minecraft.world.item.ItemStack> items = net.minecraft.core.NonNullList.withSize(INVENTORY_SIZE,
                    net.minecraft.world.item.ItemStack.EMPTY);
            net.minecraft.world.ContainerHelper.loadAllItems(tag.getCompound("items"), items);
            for (int i = 0; i < INVENTORY_SIZE; i++) {
                inventory.setItem(i, items.get(i));
            }
            moveDecorToItsPart();
            return;
        }
        for (net.minecraft.nbt.Tag t : tag.getList("inventory", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            java.util.Optional.of(net.minecraft.world.item.ItemStack.of((CompoundTag) t)).filter(stack -> !stack.isEmpty()).ifPresent(stack ->
                    inventory.setItem(isArmorPlate(stack) ? SLOT_PLATE : SLOT_REPAIR, stack));
        }
    }

    /** 目の高さ。1.20.1 には種類ごとの指定がなく、そのままだと背の85%（顔より少し低い）になる。 */
    @Override
    protected float getStandingEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions dimensions) {
        return dimensions.height * (1.46F / 1.65F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 30)
                .add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FLYING_SPEED, 0.4)               // 無重力の空間で飛ぶときの速さ
                .add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.FOLLOW_RANGE, 24)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.3)
                .add(net.minecraftforge.common.ForgeMod.STEP_HEIGHT_ADDITION.get(), 0.4);
    }

    /** 光の色（目・刃・印刷の光）。型ごとに違う。 */
    public abstract int accent();

    public abstract AndroidKind kind();

    /** 呼び名: 付けた名前があればそれ、なければ型の愛称（ルミナなど）。 */
    public net.minecraft.network.chat.Component nickname() {
        return hasCustomName() ? getCustomName() : net.minecraft.network.chat.Component.translatable(kind().nicknameKey());
    }

    /** 名前を付け直す（空なら愛称に戻す）。ステーションにも覚えさせる（印刷し直しても同じ名前）。 */
    public void rename(String name) {
        String n = name == null ? "" : name.strip();
        if (n.length() > 32) {
            n = n.substring(0, 32);
        }
        setCustomName(n.isEmpty() ? null : net.minecraft.network.chat.Component.literal(n));
        if (legacyHomeCheckAt < 0 && level() instanceof ServerLevel level) {
            AndroidStationBlockEntity station = homeStation(level);
            if (station != null) station.rememberName(getUUID(), n);
        }
    }

    /** 敵を見つけているか（GUI のひとことのため）。 */
    public boolean alert() {
        return entityData.get(ALERT);
    }

    /**
     * 解体する（護衛の GUI のボタン）。持ち物をその場に落とし、印刷を逆にたどるように上から消えていく。
     * 消えたらステーションに知らせ、ステーションはすぐに新しく印刷する（キットがあれば）。
     */
    public void dismantle() {
        if (dismantling || !guard || !printed()) {
            return;
        }
        if (cargoTransfer != null) {
            cargoTransfer.dismantleRequested = true;
            return;
        }
        if (escrowRequest != null) {
            if (!recoverEscrowCargo()) return;
            clearWork();
        }
        dismantling = true;
        if (level() instanceof ServerLevel level) {
            releaseInventory(level);
        }
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.item.ItemStack.EMPTY);
        setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
        setTarget(null);
        getNavigation().stop();
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.power_down"), 0.9F, 1.4F);
    }

    /** ステーションを失う（身寄りのないアンドロイドになり、新しいステーションでリンクし直せる）。 */
    void loseStation() {
        if (guard) {
            setHome(null);
            if (program != null) program.configure("", java.util.List.of());
        }
    }

    /** ステーションを失った護衛か（新しいステーションでリンクし直せる）。 */
    public boolean orphan() {
        return guard && homeAddress == null;
    }

    boolean canReceivePortableRepairs(java.util.UUID printerOwner) {
        return isAlive() && !dismantling && orphan() && printerOwner.equals(owner);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(STATE, STATE_IDLE);
        entityData.define(CHARGE, PackBalance.value(ServerConfig.ANDROID_BATTERY_CAPACITY));
        entityData.define(PRINT, PRINT_TICKS);
        entityData.define(CHARGER_LINK, -1);
        entityData.define(GUARD, false);
        entityData.define(ALERT, false);
        entityData.define(BATTERIES, 0);
        entityData.define(TANK_A, -1);
        entityData.define(RAID_FX, 0);
        entityData.define(RAID_LINK, BlockPos.ZERO);
        for (EntityDataAccessor<net.minecraft.world.item.ItemStack> d : DECOR) {
            entityData.define(d, net.minecraft.world.item.ItemStack.EMPTY);
        }
        entityData.define(TANK_B, -1);
        for (EntityDataAccessor<String> c : CHEM) {
            entityData.define(c, "-");
        }
        entityData.define(PATROL_LOG, new CompoundTag());
        entityData.define(JAMMED, false);
        entityData.define(WEAPON_LEVEL, 0);
        entityData.define(UPGRADE_TIER, 0);
        entityData.define(BACKPACK, false);
        entityData.define(FLOATING, false);
        entityData.define(WORKING, false);
        entityData.define(ACTIVITY, ACT_NONE);
        entityData.define(STALL, STALL_NONE);
        entityData.define(GESTURE, GESTURE_NONE);
        entityData.define(NAPPING, false);
        entityData.define(RAID_COMMANDER, false);
        entityData.define(RAID_BREAKER, false);
        entityData.define(TOOL, TOOL_PICKAXE);
    }

    // ------------------------------------------------------------------ 護衛（プレイヤーのアンドロイド）

    /** 組立ステーションで印刷した護衛にする。 */
    /** 印刷したメモリの改良。 */
    public AndroidUpgrades upgrades() {
        return upgrades;
    }

    /** 武器の改造の回数（0 は改造していない。手元でも分かる）。 */
    public int weaponLevel() {
        return entityData.get(WEAPON_LEVEL);
    }

    /** 改良の段数（0 は改良していない。手元でも分かる）。 */
    public int upgradeTier() {
        return entityData.get(UPGRADE_TIER);
    }

    /** メモリの改良を写す（印刷するとき）。体力は満タンにする。 */
    public void applyUpgrades(AndroidUpgrades upgrades) {
        this.upgrades = upgrades;
        entityData.set(WEAPON_LEVEL, upgrades.weapon());
        entityData.set(UPGRADE_TIER, upgrades.tier());
        upgrades.applyAttributes(this);
        setHealth(getMaxHealth());
    }

    public void makeGuard(@Nullable java.util.UUID owner, BlockPos station, int mode, int retreatPercent) {
        this.guard = true;
        entityData.set(GUARD, true);
        this.owner = owner;
        setHome(station);
        configure(mode, retreatPercent);
        setTarget(null);
    }

    /** 巡回（巡回路・記録）。 */
    final AndroidPatrol patrol = new AndroidPatrol(this);
    /** 動き方「プログラム」（0.24.0）。 */
    AndroidProgram program;
    /** 仲間に呼ばれて迎え撃つ相手（片付いたら、元の持ち場へ戻る）。 */
    @Nullable
    private LivingEntity assistTarget;
    /** 巡回中に戦い始めた相手（仲間を呼ぶのは、相手が変わったときだけ）。 */
    @Nullable
    private LivingEntity engaged;

    // ------------------------------------------------------------------ 経路（必須経由地点・進入禁止ゾーン）

    /** 経路の決まり: 作業は作業指令台から、巡回はステーションから受け取る。 */
    private java.util.List<io.github.genichimaruo.singulo.android.work.PathRule> workRules = java.util.List.of(),
            patrolRules = java.util.List.of();
    /** 今の移動の行き先と、通る経由地点の決まり（なければ null）、もう通ったか、最後に {@link #moveVia} した時刻。 */
    @Nullable
    private Vec3 viaGoal;
    @Nullable
    private io.github.genichimaruo.singulo.android.work.PathRule viaRule;
    private boolean viaPassed;
    private int viaTick;
    /** 今の移動で避ける進入禁止ゾーン（出発した所・行き先を含むゾーンは除いたもの）。 */
    private java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> avoidZones = java.util.List.of();

    public void setWorkRules(java.util.List<io.github.genichimaruo.singulo.android.work.PathRule> rules) {
        workRules = rules;
    }

    public void setPatrolRules(java.util.List<io.github.genichimaruo.singulo.android.work.PathRule> rules) {
        patrolRules = rules;
    }

    public java.util.List<io.github.genichimaruo.singulo.android.work.PathRule> workRules() {
        return workRules;
    }

    public java.util.List<io.github.genichimaruo.singulo.android.work.PathRule> patrolRules() {
        return patrolRules;
    }

    /**
     * 経路の決まりに従って goal へ向かう（毎 tick 呼ぶ）。対象範囲の中と外を行き来する移動なら、まず経由地点へ寄り、
     * そのあいだ進入禁止ゾーンを避ける。repath なら経路を探し直す（経由地点を通ったときも探し直す）。経由地点を今通ったら true。
     */
    public boolean moveVia(Vec3 goal, double speed, java.util.List<io.github.genichimaruo.singulo.android.work.PathRule> rules, boolean repath) {
        viaTick = tickCount;
        if (viaGoal == null || viaGoal.distanceToSqr(goal) > 1) {
            // 新しい移動: 対象範囲をまたぐ決まりのうち、経由地点が一番近いもの
            viaGoal = goal;
            viaPassed = false;
            viaRule = null;
            for (var r : rules) {
                if (r.crosses(position(), goal) && (viaRule == null || r.stand().distanceToSqr(position()) < viaRule.stand().distanceToSqr(position()))) {
                    viaRule = r;
                }
            }
            java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> zones = new java.util.ArrayList<>();
            if (viaRule != null) {
                for (var z : viaRule.zones()) {
                    boolean exempt = io.github.genichimaruo.singulo.android.work.PathRule.inside(z, getX(), getY(), getZ())
                            || io.github.genichimaruo.singulo.android.work.PathRule.inside(z, goal.x, goal.y, goal.z);
                    if (!exempt) {
                        zones.add(z);
                    }
                }
            }
            avoidZones = java.util.List.copyOf(zones);
            repath = true;
        }
        boolean passed = false;
        Vec3 dest = goal;
        if (viaRule != null && !viaPassed) {
            Vec3 w = viaRule.stand();
            Vec3 d = w.subtract(position());
            if (d.horizontalDistance() < 1.5 && Math.abs(d.y) < 2) {
                viaPassed = true;                  // 経由地点を通った: 行き先へ
                passed = true;
                repath = true;
            } else {
                dest = w;
            }
        }
        if (repath || getNavigation().isDone()) {
            getNavigation().moveTo(dest.x, dest.y, dest.z, speed);
        }
        return passed;
    }

    /** 経路探しで、このブロックに入ってはいけないか（今の移動で避ける進入禁止ゾーンの中）。 */
    boolean forbidden(int x, int y, int z) {
        java.util.List<net.minecraft.world.level.levelgen.structure.BoundingBox> zones = avoidZones;
        if (zones == null) {
            return false;
        }
        for (int i = 0; i < zones.size(); i++) {
            if (io.github.genichimaruo.singulo.android.work.PathRule.inside(zones.get(i), x + 0.5, y, z + 0.5)) {
                return true;
            }
        }
        return false;
    }

    /** 経路探しで、進入禁止ゾーンを通れないところとして扱う。 */
    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new AndroidPathing.Ground(this, level) {
            @Override
            protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int maxVisitedNodes) {
                this.nodeEvaluator = new net.minecraft.world.level.pathfinder.WalkNodeEvaluator() {
                    @Override
                    public net.minecraft.world.level.pathfinder.BlockPathTypes getBlockPathType(
                            net.minecraft.world.level.BlockGetter level, int x, int y, int z) {
                        return super.getBlockPathType(AndroidPathing.view(level), x, y, z);
                    }

                    @Override
                    protected double getFloorLevel(BlockPos pos) {
                        double glass = AndroidPathing.floorLevel(this.level, pos, this.mob);
                        return Double.isNaN(glass) ? super.getFloorLevel(pos) : glass;
                    }

                    @Override
                    public net.minecraft.world.level.pathfinder.BlockPathTypes getBlockPathType(
                            net.minecraft.world.level.BlockGetter context, int x, int y, int z, net.minecraft.world.entity.Mob mob) {
                        return mob instanceof RuinAndroid a && (a.forbidden(x, y, z)
                                || a.mining != null && a.mining.offSite(x, y, z)
                                || a.construction != null && a.construction.outsideDeck(x, z)
                                || a.getNavigation() instanceof AndroidPathing.Ground ground && ground.avoidsPeer(x, y, z)) ? net.minecraft.world.level.pathfinder.BlockPathTypes.BLOCKED
                                : super.getBlockPathType(context, x, y, z, mob);
                    }
                };
                this.nodeEvaluator.setCanPassDoors(true);
                return new net.minecraft.world.level.pathfinder.PathFinder(this.nodeEvaluator, maxVisitedNodes);
            }
        };
    }

    /** ステーションの巡回の設定を受け取る。 */
    public void setPatrol(java.util.List<BlockPos> route, boolean backAndForth, boolean nightOnly, int dwellTicks) {
        patrol.configure(route, backAndForth, nightOnly, dwellTicks);
    }

    /** ステーションのプログラムと、名前の付いた場所を受け取る（変わったら最初から動かす）。 */
    void setProgram(String source, java.util.List<AndroidProgram.Point> points) {
        setProgram(source, points, false);
    }

    void setProgram(String source, java.util.List<AndroidProgram.Point> points, boolean restartRequested) {
        if (program != null) {
            program.configure(source, points, restartRequested);
        }
    }

    /** プログラムを最初から動かし直す（ステーションの「もう一度」）。 */
    void restartProgram() {
        if (program != null) {
            program.restart();
        }
    }

    /** プログラムの様子（{@link AndroidProgram#P_RUNNING} など）と、今の行、画面に出す一言。 */
    int programStatus() {
        return mode != MODE_PROGRAM || program == null ? AndroidProgram.P_NONE : program.status(!active() || getTarget() != null);
    }

    int programLine() {
        return program == null ? 0 : program.line();
    }

    String programMessage() {
        return mode != MODE_PROGRAM || program == null ? "" : program.message();
    }

    java.util.List<String> programWatch() {
        return program == null ? java.util.List.of() : program.variables();
    }

    String programLog() {
        return mode != MODE_PROGRAM || program == null ? "" : program.log();
    }

    /** ステーションの許可証に登録された人（プログラムが、その人の飼っている動物を攻撃しないため）。 */
    boolean programMember(java.util.UUID id) {
        return members.contains(id);
    }

    /** 自分で敵を探す・打たれて仕返しするか（プログラムの auto_fight(False) なら、しない）。 */
    private boolean fightsOnItsOwn() {
        return mode != MODE_PROGRAM || program == null || program.autoFight();
    }

    /** 手がふさがっているか（作業指令台の作業中か、合技に呼ばれているか、プログラムを動かしている）。暇なときの充電・修理・暮らしをしない。 */
    boolean busy() {
        return isWorking() || assisting != null && assisting.gathersAssist(this) || mode == MODE_PROGRAM && program != null && program.runnable();
    }

    /** 仲間に呼ばれた: その相手を迎え撃つ（持ち場から離れていても）。 */
    public void assist(LivingEntity target) {
        assistTarget = target;
        setTarget(target);
    }

    /** 巡回の記録が変わった: クライアントへ送る。 */
    void syncPatrolLog() {
        entityData.set(PATROL_LOG, patrol.logTag());
    }

    /** 巡回の記録（新しい順。クライアントでも読める）。 */
    public java.util.List<AndroidPatrol.Entry> patrolLog() {
        return AndroidPatrol.readLog(entityData.get(PATROL_LOG));
    }

    /** 倒した相手を、記録に残す（追従中は除く）。 */
    @Override
    public boolean killedEntity(ServerLevel level, LivingEntity killed) {
        if (guard && mode != MODE_FOLLOW && killed != this) {
            patrol.onKill(level, killed);
        }
        return super.killedEntity(level, killed);
    }

    /** ステーションの設定を受け取る。 */
    public void configure(int mode, int retreatPercent) {
        this.mode = Mth.clamp(mode, MODE_GUARD, MODE_PROGRAM);
        this.retreatPercent = Mth.clamp(retreatPercent, 0, 90);
        BlockPos home = home();
        if (home != null) {
            if (this.mode == MODE_WANDER) {
                restrictTo(home, WANDER_RADIUS);
            } else if (this.mode == MODE_FOLLOW || this.mode == MODE_PATROL || this.mode == MODE_PROGRAM) {
                clearRestriction();
            } else {
                restrictTo(home, 4);
            }
        }
    }

    public boolean isGuard() {
        return level().isClientSide ? entityData.get(GUARD) : guard;
    }

    /** 廃アンドロイド工場の製造ラインが印刷した個体（何も落とさず、経験値もない）と、そのうちの試作機（体力はそのまま）。 */
    private boolean factoryMade, prototype;
    /**
     * 遺構・研究所の印刷台が印刷した個体か。この個体だけが、プレイヤーに倒されると部品を少し落とす（{@link #FACILITY_LOOT}）。
     * スポーンエッグやコマンド、ほかの mod で出した個体には付かない（保存される）。
     */
    private boolean facilitySpawned;
    public static final net.minecraft.resources.ResourceLocation FACILITY_LOOT = io.github.genichimaruo.singulo.Singulo.id("entities/facility_android");

    // ------------------------------------------------------------------ 防衛戦（0.25.0）

    /** 防衛戦で誘引ビーコンへ降りてきた個体なら、そのビーコン（なければ null）。保存する。 */
    @Nullable
    private GlobalPos raidBeacon;
    /** どの防衛戦の個体か（ビーコンの今の防衛戦と違えば、終わった戦いの残り）。 */
    private long raidSession;
    /** 与えるダメージの倍率（段階と波で決まる。io.github.genichimaruo.singulo.raid.RaidEvents が掛ける）。 */
    private float raidAttack = 1;
    /** 最後に、受け持つ目標へ進展があったとき（ダメージを与えた・ビーコンを叩いた。保存しない）。 */
    private long raidProgressAt;
    /** 防衛戦の部隊が仕返しする距離と、仕返しをやめてビーコンへ戻る距離。 */
    static final double RAID_RETALIATE = 5, RAID_LEASH = 8;
    /** 破砕型か（保存する。大きさと遅さは属性の補正として保存される）。 */
    private static final UUID RAID_BRACING = io.github.genichimaruo.singulo.compat.Legacy.uuid(io.github.genichimaruo.singulo.Singulo.id("raid_bracing"));
    /** 架橋係か（足場のない所にホログラムの足場を置く。保存する）。 */
    private boolean raidBuilder;
    private int raidTactic;

    public void setRaidTactic(int tactic) { raidTactic = tactic; }
    public boolean raidTactic(int tactic) { return raidTactic == tactic; }

    public void raidMining(boolean mining) {
        if (mining) setState(STATE_MINING);
        else if (state() == STATE_MINING) setState(STATE_IDLE);
    }
    /** 壊して持ち去った物（倒されると取り返される。保存する）。 */
    private final java.util.List<ItemStack> raidLoot = new java.util.ArrayList<>();
    /** 破砕型が受けた妨害の数と、振り切りの構え（予告のあと、次の一撃まで妨害を受けない）。保存しない。 */
    private int raidDisruptions;
    private boolean raidShrugging;
    /** 護衛: 防衛戦の部隊を迎え撃つか（オフなら、今の作業・持ち場を続け、打ってきた相手にだけ応じる）。保存する。 */
    private boolean raidIntercept = true;

    /** 破砕型にする（ビーコンが降ろすとき）。 */
    public void setRaidBreaker(boolean breaker) {
        entityData.set(RAID_BREAKER, breaker);
        setRaidFx(RAID_FX_BREAKER, breaker);
        var resistance = getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        if (resistance == null) return;
        if (breaker && resistance.getModifier(RAID_BRACING) == null) {
            resistance.addPermanentModifier(new AttributeModifier(RAID_BRACING, "raid bracing", 0.85, AttributeModifier.Operation.ADDITION));
        } else if (!breaker) {
            resistance.removeModifier(RAID_BRACING);
        }
    }

    /** 1.20.1 has no vanilla SCALE attribute. Mirror the later raid multiplier on both sides. */
    public float raidScale() {
        return raidBreaker() ? 1 + (float) io.github.genichimaruo.singulo.raid.RaidWaves.BREAKER_SCALE : 1;
    }

    @Override
    public float getScale() {
        return super.getScale() * raidScale();
    }

    @Override
    public boolean raidBreaker() {
        return entityData.get(RAID_BREAKER);
    }

    /** 架橋係にする（ビーコンが降ろすとき）。 */
    public void setRaidBuilder(boolean builder) {
        raidBuilder = builder;
    }

    @Override
    public boolean raidBuilder() {
        return raidBuilder;
    }

    @Override
    public java.util.List<ItemStack> raidLoot() {
        return raidLoot;
    }

    @Override
    public net.minecraft.world.entity.Mob raidSelf() {
        return this;
    }

    /** 振り切りの構えか（破砕型が妨害を何度も受けたあと。次の一撃まで妨害を受けない）。 */
    public boolean raidShrugging() {
        return raidShrugging;
    }

    /** 振り切りの一撃を振り終えた。 */
    public void endRaidShrug() {
        raidShrugging = false;
        raidDisruptions = 0;
        setRaidFx(RAID_FX_SHRUG, false);
    }

    private void setRaidFx(int bit, boolean on) {
        int fx = entityData.get(RAID_FX);
        int next = on ? fx | bit : fx & ~bit;
        if (next != fx) entityData.set(RAID_FX, next);
    }

    /** 防衛戦の見た目の印（{@link #RAID_FX_BREAKER} など。手元でも読める）。 */
    public boolean raidFx(int bit) {
        return (entityData.get(RAID_FX) & bit) != 0;
    }

    /** 指揮官がシールド塔を吸っている（tower はドームの中心のブロック）・やめた（null）。手元で光の線を描くため。 */
    public void setRaidDrain(@Nullable BlockPos tower) {
        if (tower != null && !tower.equals(entityData.get(RAID_LINK))) entityData.set(RAID_LINK, tower);
        setRaidFx(RAID_FX_DRAIN, tower != null);
    }

    /** 吸っているシールドのドームの中心のブロック（{@link #RAID_FX_DRAIN} のときだけ意味がある）。 */
    public BlockPos raidLink() {
        return entityData.get(RAID_LINK);
    }

    /** 指揮官が増援の合図をしている。手元で光の輪を描くため。 */
    public void setRaidCalling(boolean calling) {
        setRaidFx(RAID_FX_CALL, calling);
    }

    /** 手元: 増援の合図を始めた時刻（tickCount。合図をしていなければ -1）。 */
    public int clientCallStart = -1;

    /**
     * 防衛戦の部隊が妨害（ジャマー・重力井戸）を受けようとしている。受けないなら true。
     * 破砕型は {@link io.github.genichimaruo.singulo.raid.RaidBreach#SHRUG_AFTER} 回受けると、振り切りの構えになる。
     */
    public boolean raidResistsDisruption() {
        if (!raider() || !raidBreaker()) {
            return false;
        }
        if (raidShrugging) {
            return true;
        }
        if (++raidDisruptions >= io.github.genichimaruo.singulo.raid.RaidBreach.SHRUG_AFTER) {
            raidShrugging = true;                       // この妨害は受け、次の一撃は予告のあとで振り切る
            setRaidFx(RAID_FX_SHRUG, true);
        }
        return false;
    }

    public boolean raidIntercept() {
        return raidIntercept;
    }

    public void setRaidIntercept(boolean on) {
        raidIntercept = on;
    }

    /** 防衛戦の部隊に加える（降下ポッドから出るとき）。 */
    public void joinRaid(GlobalPos beacon, long session, float attack, boolean commander) {
        raidBeacon = beacon;
        raidSession = session;
        raidAttack = attack;
        entityData.set(RAID_COMMANDER, commander);
        raidProgressAt = level().getGameTime();
    }

    /** 防衛戦の部隊の個体か。 */
    public boolean raider() {
        return raidBeacon != null;
    }

    @Nullable
    public GlobalPos raidBeacon() {
        return raidBeacon;
    }

    public long raidSession() {
        return raidSession;
    }

    public float raidAttack() {
        return raidAttack;
    }

    /** 防衛戦の指揮官か（クライアントでも読める）。 */
    public boolean raidCommander() {
        return entityData.get(RAID_COMMANDER);
    }

    public long raidProgressAt() {
        return raidProgressAt;
    }

    /** 受け持つ目標へ進展があった（進めない敵の判定を戻す）。 */
    public void noteRaidProgress() {
        raidProgressAt = level().getGameTime();
    }

    /** 印刷台が印刷した印を付ける。 */
    public void markFacilitySpawned() {
        facilitySpawned = true;
    }

    public boolean facilitySpawned() {
        return facilitySpawned;
    }

    @Override
    protected net.minecraft.resources.ResourceLocation getDefaultLootTable() {
        return facilitySpawned ? FACILITY_LOOT : super.getDefaultLootTable();
    }

    /** 工場で印刷された個体にする。量産型（prototype でない）は体力が半分。 */
    public void makeFactoryMade(boolean prototype) {
        this.factoryMade = true;
        this.prototype = prototype;
        xpReward = 0;
        if (!prototype) {
            var max = getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            max.setBaseValue(max.getBaseValue() * 0.5);
            setHealth(getMaxHealth());
        }
    }

    public boolean factoryMade() {
        return factoryMade;
    }

    public boolean prototype() {
        return prototype;
    }

    /** 工場で印刷された個体は何も落とさない。 */
    @Override
    protected void dropFromLootTable(DamageSource source, boolean recentlyHit) {
        if (!factoryMade) {
            super.dropFromLootTable(source, recentlyHit);
        }
    }

    @Nullable
    public java.util.UUID owner() {
        return owner;
    }

    public int mode() {
        return mode;
    }

    /** 追従中に戦うか（ステーションの設定）。 */
    public void setEscort(boolean escort) {
        this.escort = escort;
        if (!escort && mode == MODE_FOLLOW) {
            setTarget(null);
        }
    }

    public boolean escort() {
        return escort;
    }

    /** アンドロイドの画面で切り替えたのを、まだステーションに伝えていないか（その間はステーションの設定で上書きしない）。 */
    public boolean escortPending() {
        return escortPending;
    }

    /** アンドロイドの画面から、追従中に戦うかを切り替える。ステーションの設定も同じにする（読み込まれていなければ、あとで）。 */
    public void chooseEscort(boolean escort) {
        setEscort(escort);
        escortPending = true;
        pushEscort();
    }

    /** 切り替えた設定を、ステーションに伝える（読み込まれていれば）。 */
    private void pushEscort() {
        BlockPos home = home();
        if (escortPending && home != null && LoadedChunks.blockEntity(level(), home) instanceof AndroidStationBlockEntity station && station.manages(getUUID())) {
            station.setEscort(escort);
            escortPending = false;
        }
    }

    /** ステーションの許可証に登録された人を受け取る。 */
    public void setMembers(java.util.List<java.util.UUID> ids) {
        members.clear();
        members.addAll(ids);
    }

    /** 追従する人を受け取る（null は持ち主）。 */
    public void setLeader(@Nullable java.util.UUID leader) {
        this.leader = leader;
    }

    /** この人が画面を開けるか（持ち主か、許可証に登録された人か、持ち主と同じチームの人。持ち主がいなければだれでも）。 */
    public boolean mayOperate(Player player) {
        return owner == null || owner.equals(player.getUUID()) || members.contains(player.getUUID())
                || io.github.genichimaruo.singulo.item.TeamSharing.sameTeam(level(), owner, player);
    }

    /**
     * ついていく相手: ステーションで選んだ人（許可証に登録された人。同じ世界にいれば）、次に持ち主。
     * どちらもいなければ、許可証に登録された人のうち一番近い人。
     */
    @Nullable
    public Player ownerPlayer() {
        Player chosen = leader != null && members.contains(leader) ? level().getPlayerByUUID(leader) : null;
        if (chosen != null && !chosen.isSpectator()) {
            return chosen;
        }
        Player p = owner == null ? null : level().getPlayerByUUID(owner);
        if (p != null) {
            return p;
        }
        Player best = null;
        for (java.util.UUID id : members) {
            Player m = level().getPlayerByUUID(id);
            if (m != null && !m.isSpectator() && (best == null || m.distanceToSqr(this) < best.distanceToSqr(this))) {
                best = m;
            }
        }
        return best;
    }

    /** 新しいステーションにつなぎ直す（身寄りのないアンドロイドのリンク）。持ち物はそのまま。 */
    public void link(BlockPos station, int mode, int retreatPercent) {
        setHome(station);
        configure(mode, retreatPercent);
    }

    /** ステーションへ呼び戻す（GUI のボタン）。 */
    public void recall() {
        if (printed() && state() != STATE_RETREAT && !charging(state())) {
            setTarget(null);
            setState(STATE_RETREAT);
            homeward.depart();                         // 歩いて戻れない所にいれば、転送で戻す
        }
    }

    /** 敵を探す中心（迎撃・徘徊はステーション、追従は持ち主）。 */
    @Nullable
    Vec3 guardAnchor() {
        if (mode == MODE_PATROL) {
            return position();                     // 巡回中は、今いる所のまわり
        }
        if (mode == MODE_FOLLOW) {
            Player p = ownerPlayer();
            if (p != null) {
                return p.position();
            }
        }
        BlockPos home = home();
        return home == null ? null : Vec3.atBottomCenterOf(home.above());
    }

    /** 護衛が戦う相手か（敵対モブ。ボス・護衛のアンドロイド・飼われた動物は除く。範囲は見ない）。 */
    static boolean hostileToGuards(LivingEntity e) {
        return e instanceof net.minecraft.world.entity.monster.Enemy && !(e instanceof RuinAndroid a && a.isGuard()) && !isBoss(e)
                && !(e instanceof net.minecraft.world.entity.TamableAnimal);
    }

    /**
     * 許可証に載っていない人か（ステーションの許可証にだれかが登録されているときだけ。持ち主と登録者、クリエイティブ・観戦は除く）。
     * 護衛は、こういう人を敵とみなして攻撃する（打たれれば仕返しし、ダメージも受ける）。許可証がなければ、だれも当たらない。
     */
    public boolean intruder(LivingEntity e) {
        return guard && !members.isEmpty() && e instanceof Player p && !p.isCreative() && !p.isSpectator()
                && !p.getUUID().equals(owner) && !members.contains(p.getUUID());
    }

    /** この護衛が戦う相手か（敵対モブと、許可証に載っていない人。範囲は見ない）。 */
    boolean hostile(LivingEntity e) {
        return hostileToGuards(e) || intruder(e) || bossHunter() && isBoss(e);
    }

    /**
     * 対番人モジュールを積んだ護衛か。積んだ護衛だけがボス（取り巻きも含む）と戦う: ボスを狙い、技を当て、ボスの攻撃も受ける。
     * ボスの側はアンドロイドを狙わない（{@link #onChangeTarget}）。積んでいない護衛は、これまでどおりボスと互いに敵対しない。
     */
    public boolean bossHunter() {
        return guard && weaponModule() == AndroidWeaponModuleItem.Kind.WARDEN;
    }

    /**
     * 技（斬撃・光柱・斬撃波・衝撃波）を当ててよい相手か。護衛の技は {@link #hostileToGuards} の相手と、技を出した護衛の
     * 許可証に載っていない人（{@link #intruder}）だけに当たり、
     * 遺構のアンドロイドの技は守り手（遺構のアンドロイド・ドローン・ボス）とその味方以外に当たる。
     * owner は技を出したアンドロイド（もういなければ null。そのときも guardSide で決める）。
     */
    public static boolean canHit(boolean guardSide, @Nullable Entity owner, LivingEntity e) {
        if (!e.isAlive() || e == owner || e instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return false;
        }
        if (guardSide) {
            if (owner instanceof RuinAndroid a && a.mode == MODE_PROGRAM && a.program != null && !a.program.autoFight()) {
                return a.program.isAttackTarget(e);      // auto_fight(False): 技は attack の相手にだけ当てる（範囲の技で、ほかのモブを巻き込まない）
            }
            return hostileToGuards(e) || owner instanceof RuinAndroid a && (a.intruder(e) || a.bossHunter() && isBoss(e)
                    || a.program != null && a.program.isAttackTarget(e));
        }
        return !RuinGuards.isGuard(e) && !(owner != null && owner.isAlliedTo(e));
    }

    /** このアンドロイドの技を当ててよい相手か。 */
    boolean canHit(LivingEntity e) {
        return canHit(guard, this, e);
    }

    /** テスト用: {@link #guardTargets}。 */
    public boolean guardTargetsForTest(LivingEntity e) {
        return guardTargets(e);
    }

    /** 護衛が狙う相手か（敵対モブと、許可証に載っていない人。護衛のアンドロイドと飼われた動物は除く）。 */
    boolean guardTargets(LivingEntity e) {
        if (mode == MODE_PROGRAM && program != null) {
            if (program.isAttackTarget(e)) {
                return e.isAlive();                    // プログラムの attack の相手（敵でなくても、範囲は AndroidProgram が見る）
            }
            if (!program.autoFight()) {
                return false;                          // auto_fight(False): 自分では戦わない
            }
        }
        if (e instanceof io.github.genichimaruo.singulo.raid.Raider r && r.raider()) {
            if (raidIntercept && mode != MODE_PROGRAM) {
                GlobalPos b = r.raidBeacon();
                Vec3 center = Vec3.atCenterOf(b.pos());
                double radius = io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.PARTICIPATION;
                return e.isAlive() && b.dimension().equals(level().dimension()) && distanceToSqr(center) <= radius * radius
                        && e.distanceToSqr(center) <= radius * radius;
            }
            if (!e.isAlive() || e.distanceToSqr(this) >= WORK_DEFEND_RANGE * WORK_DEFEND_RANGE) return false;
            if (e == getLastHurtByMob()) return true;
            Player defended = owner == null ? null : level().getPlayerByUUID(owner);
            return defended != null && e == defended.getLastHurtByMob();
        }
        if (e == assistTarget && e.isAlive() && e.distanceToSqr(this) < AndroidPatrol.CALL_RANGE * AndroidPatrol.CALL_RANGE) {
            return true;                           // 仲間に呼ばれた相手
        }
        if (isWorking()) {
            // 作業中は、自分を襲ってきた相手だけ迎え撃つ（近くにいる間）。片付けたら作業に戻る
            return hostile(e) && e == getLastHurtByMob() && e.isAlive() && e.distanceToSqr(this) < WORK_DEFEND_RANGE * WORK_DEFEND_RANGE;
        }
        if (!hostile(e) || mode == MODE_FOLLOW && !escort) {
            return false;
        }
        Vec3 anchor = guardAnchor();
        return anchor == null || e.position().distanceToSqr(anchor) < guardRange() * guardRange();
    }

    /**
     * 村のゴーレムや、飼われた動物が護衛のアンドロイドを狙おうとしたら止める（アンドロイドは敵対モブの扱いなので、
     * ゴーレムが狙ってしまうため）。
     */
    public static void onChangeTarget(net.minecraftforge.event.entity.living.LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof RuinAndroid a && a.isGuard()
                && (event.getEntity() instanceof net.minecraft.world.entity.animal.AbstractGolem
                || event.getEntity() instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame() || isBoss(event.getEntity()))) {
            event.setCanceled(true);
        }
    }

    /** この作品のボス（番人・ウォーデンなど）。護衛のアンドロイドとは互いに敵対しない（対番人モジュールを積んだ護衛だけは戦う）。 */
    public static boolean isBoss(@Nullable Entity e) {
        return e instanceof io.github.genichimaruo.singulo.ruin.RuinBoss || e instanceof io.github.genichimaruo.singulo.ruin.HorizonWarden;
    }

    /** 充電器でつながっている持ち主（クライアントでも見える）。 */
    @Nullable
    public Entity chargerLink() {
        int id = entityData.get(CHARGER_LINK);
        return id < 0 ? null : level().getEntity(id);
    }

    /**
     * 技の光（斬撃の軌跡・衝撃波・鞭・ビットなど）が、本体からどこまで届くか（ブロック）。0 は届かない。
     * 描画するかを決める箱をこの分だけ広げる（本体が画面の外でも、画面に入っている技の光は描く）。当たり判定は変えない。
     */
    protected double moveReach() {
        return 0;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        AABB box = super.getBoundingBoxForCulling();
        double r = moveReach();
        return r > 0 ? box.inflate(r, 1.5, r) : box;
    }

    // ------------------------------------------------------------------ 状態

    public int state() {
        return entityData.get(STATE);
    }

    protected void setState(int state) {
        if (state() != state) {
            entityData.set(STATE, state);
        }
        stateTicks = 0;
    }

    public int charge() {
        return entityData.get(CHARGE);
    }

    public float chargeFraction() {
        return Math.min(1, charge() / (float) maxCharge());
    }

    private void addCharge(long amount) {
        if (amount > 0 && charge() < maxCharge()) setCharge((int) Math.min(maxCharge(), charge() + amount));
    }

    protected void setCharge(int charge) {
        entityData.set(CHARGE, Mth.clamp(charge, 0, maxCharge()));
    }

    /**
     * 充電を cost 使う。0 になったら充電切れ（戻る）。足りなければ使わずに false を返し、充電切れとして充電しに行く
     * （大技に足りない残りのまま、技を出せずに立ち尽くさないように）。
     */
    protected boolean spend(int cost) {
        if (charge() < cost) {
            if (active()) {
                powerDown();
            }
            return false;
        }
        entityData.set(CHARGE, charge() - cost);
        if (charge() <= 0) {
            powerDown();
        }
        return true;
    }

    /** 充電切れ: 攻撃をやめて、印刷台へ戻る。 */
    protected void powerDown() {
        setCharge(0);
        setState(STATE_LOW_POWER);
        getNavigation().stop();
        if (isInWater() && hasWaterSurface()) {
            playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.ring_inflate"), 0.8F, 1.0F);     // 浮き輪をふくらませて浮かび上がる
        }
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.power_down"), 0.8F, 1.6F);
    }

    /** 攻撃できるか（充電があり、印刷が終わり、戻り・充電中でない）。 */
    public boolean active() {
        int s = state();
        return printed() && s != STATE_LOW_POWER && s != STATE_RETREAT && s != STATE_SOLAR_FOLD && !charging(s);
    }

    /** 充電中の状態か（印刷台・ソーラー・座って・充電器）。 */
    public static boolean charging(int state) {
        return state == STATE_CHARGING || state == STATE_SOLAR || state == STATE_RESTING || state == STATE_CHARGING_FOLLOW
                || state == STATE_FLOAT_REST || state == STATE_SEABED_REST;
    }

    /** 水の中では息をしない（空気が減らず、おぼれない）。 */
    @Override
    protected int decreaseAirSupply(int air) {
        return air;
    }

    /** 水の流れに押し流されない（自分で動く）。 */
    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    protected Vec3 maybeBackOffFromEdge(Vec3 motion, MoverType type) {
        var move = super.maybeBackOffFromEdge(motion, type);
        return construction == null ? move : construction.stayOnFloor(move, type);
    }

    /** 水の中で自由に動いている間は、水の重さで遅くならず、宙を飛ぶように軽く速く動く。 */
    @Override
    public void travel(Vec3 input) {
        if (construction != null) input = construction.beforeTravel(input);
        if (mining != null) input = mining.beforeTravel(input);
        if (isControlledByLocalInstance() && isInWater() && isNoGravity()) {
            moveRelative(SWIM_PUSH, input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(SWIM_DRAG));
            calculateEntityAnimation(false);
            return;
        }
        super.travel(input);
    }

    public boolean printed() {
        return entityData.get(PRINT) >= PRINT_TICKS;
    }

    /** 印刷の進み（0〜1）。 */
    public float printProgress(float partialTick) {
        int p = entityData.get(PRINT);
        return p >= PRINT_TICKS ? 1 : Math.min(1, (p + partialTick) / PRINT_TICKS);
    }

    /** 印刷を始める（印刷台から出すとき）。 */
    public void startPrinting() {
        entityData.set(PRINT, 0);
    }

    /** 印刷を ticks だけ進めておく（工場式印刷ユニット）。 */
    public void skipPrinting(int ticks) {
        entityData.set(PRINT, Mth.clamp(entityData.get(PRINT) + ticks, 0, PRINT_TICKS - 1));
    }

    /** スポーンエッグやコマンドで出したときも、印刷されて現れる。 */
    @Override
    public net.minecraft.world.entity.SpawnGroupData finalizeSpawn(net.minecraft.world.level.ServerLevelAccessor level,
                                                                   net.minecraft.world.DifficultyInstance difficulty,
                                                                   net.minecraft.world.entity.MobSpawnType reason,
                                                                   @Nullable net.minecraft.world.entity.SpawnGroupData data, @Nullable CompoundTag spawnTag) {
        startPrinting();
        return super.finalizeSpawn(level, difficulty, reason, data, spawnTag);
    }

    /** この次元で移動・充電に使える座標。別次元にいる間も元のステーションとのリンクは残す。 */
    @Nullable
    public BlockPos home() {
        return legacyHomeCheckAt < 0 && homeAddress != null && homeAddress.dimension().equals(level().dimension()) ? homeAddress.pos() : null;
    }

    public void setHome(@Nullable BlockPos home) {
        setHomeAddress(home == null ? null : GlobalPos.of(level().dimension(), home.immutable()));
    }

    private void setHomeAddress(@Nullable GlobalPos address) {
        legacyHomeCheckAt = -1;
        legacyHomeReads = null;
        homeAddress = address;
        BlockPos home = home();
        if (home != null) {
            restrictTo(home, HOME_RADIUS);
        } else {
            clearRestriction();
        }
    }

    private void loadHome(CompoundTag tag) {
        BlockPos pos = io.github.genichimaruo.singulo.compat.Legacy.readBlockPos(tag, "home").orElse(null);
        if (pos == null) {
            setHome(null);
            return;
        }
        if (tag.contains("home_dimension")) {
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("home_dimension"));
            if (dimension != null) {
                setHomeAddress(GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), pos));
                return;
            }
        }
        setHome(pos);
        if (guard) {
            legacyHomeCheckAt = 0;
            clearRestriction();
        }
    }

    private boolean resolveLoadedLegacyHome(ServerLevel current) {
        BlockPos pos = homeAddress.pos();
        if (current.isLoaded(pos) && recognizeLegacyStation(current, pos)) return true;
        for (ServerLevel other : current.getServer().getAllLevels()) {
            if (other != current && other.isLoaded(pos) && recognizeLegacyStation(other, pos)) return true;
        }
        return false;
    }

    private record LegacyHomeRead(ServerLevel level, boolean registered, boolean failed) {}

    /** 旧保存の座標を各次元で一度照合する。通常 tick はディスクを待たず、読み取り中もリンクを保留する。 */
    private void resolveLegacyHome(ServerLevel current, boolean waitForDisk) {
        BlockPos pos = homeAddress.pos();
        // 読み込み途中の同じ座標を撤去済みと見なさない。死亡・解体時の装備転送だけは従来どおり照合を終える。
        if (!waitForDisk) {
            for (var level : current.getServer().getAllLevels()) {
                if (level.isLoaded(pos) && !LoadedChunks.at(level, pos)) {
                    legacyHomeCheckAt = tickCount + 20;
                    return;
                }
            }
        }
        if (legacyHomeReads == null) {
            if (resolveLoadedLegacyHome(current)) return;
            legacyHomeReads = new ArrayList<>();
            UUID id = getUUID();
            ChunkPos chunk = new ChunkPos(pos);
            for (ServerLevel level : current.getServer().getAllLevels()) {
                if (level.isOutsideBuildHeight(pos) || level.isLoaded(pos)) continue;
                legacyHomeReads.add(level.getChunkSource().chunkMap.read(chunk)
                        .thenApply(saved -> new LegacyHomeRead(level, saved.isPresent() && savedStationManages(saved.get(), pos, id), false))
                        .exceptionally(failure -> {
                            io.github.genichimaruo.singulo.Singulo.LOGGER.warn("Could not read legacy android station at {} in {}", pos, level.dimension(), failure);
                            return new LegacyHomeRead(level, false, true);
                        }));
            }
        }
        if (!waitForDisk && legacyHomeReads.stream().anyMatch(read -> !read.isDone())) return;
        // 読み取り中にロードされたチャンクの、現在の組立ステーションを優先する。
        if (resolveLoadedLegacyHome(current)) return;
        boolean unreadable = false;
        for (var read : legacyHomeReads) {
            LegacyHomeRead result = waitForDisk ? read.join() : read.getNow(null);
            if (result.level().isLoaded(pos)) continue;
            if (result.registered()) {
                setHomeAddress(GlobalPos.of(result.level().dimension(), pos));
                configure(mode, retreatPercent);
                return;
            }
            unreadable |= result.failed();
        }
        if (unreadable) {
            // I/O エラーを撤去と見なさない。同じ読み取りを繰り返さず、ロードされたときだけ再照合する。
            legacyHomeCheckAt = tickCount + 200 + Math.floorMod(getId(), 20);
        } else {
            loseStation();
        }
    }

    private static boolean savedStationManages(CompoundTag chunk, BlockPos pos, UUID id) {
        for (var tag : chunk.getList("block_entities", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            if (tag instanceof CompoundTag be && "singulo:android_station".equals(be.getString("id")) && pos.equals(BlockEntity.getPosFromTag(be))) {
                for (int slot = 0; slot < AndroidStationBlockEntity.MAX_UNITS; slot++) {
                    if (id.equals(AndroidStationBlockEntity.savedUnit(be, slot))) return true;
                }
            }
        }
        return false;
    }

    private boolean recognizeLegacyStation(ServerLevel level, BlockPos pos) {
        if (registeredStation(level, pos) == null) return false;
        setHomeAddress(GlobalPos.of(level.dimension(), pos));
        configure(mode, retreatPercent);
        return true;
    }

    @Nullable
    private AndroidStationBlockEntity registeredStation(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof AndroidStationBlockEntity station && station.manages(getUUID()) ? station : null;
    }

    @Nullable
    private AndroidStationBlockEntity homeStation(ServerLevel current) {
        if (!guard || homeAddress == null) return null;
        if (legacyHomeCheckAt >= 0) {
            resolveLegacyHome(current, true);
            if (homeAddress == null || legacyHomeCheckAt >= 0) return null;
        }
        ServerLevel level = current.getServer().getLevel(homeAddress.dimension());
        return level == null ? null : registeredStation(level, homeAddress.pos());
    }

    /** Exact client frame time in ticks, including for long-lived companions. */
    public double animationAge(float partialTick) {
        return (double) tickCount + partialTick;
    }

    /** クライアント: 今の動きを始めてからの時間（tick、小数）。 */
    public float stateTime(float partialTick) {
        return tickCount - clientStateStart + partialTick;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (RAID_BREAKER.equals(key)) refreshDimensions();
        if (NAPPING.equals(key) && level().isClientSide && tickCount == 0) {
            napLidsO = napLids = napping() ? 1 : 0;
        }
        if (GESTURE.equals(key) && level().isClientSide) {
            clientGestureStart = tickCount;
        }
        if (RAID_FX.equals(key) && level().isClientSide) {
            boolean calling = raidFx(RAID_FX_CALL);
            if (calling && clientCallStart < 0) clientCallStart = tickCount;
            else if (!calling) clientCallStart = -1;
        }
        if (STATE.equals(key) && level().isClientSide) {
            int s = state();
            if (s != clientPrevState) {
                clientPrevState = s;
                clientStateStart = tickCount;
            }
        }
    }

    // ------------------------------------------------------------------ 行動

    @Override
    protected void registerGoals() {
        // 水の中は自由に泳ぐので、浮かび続けるのは溶岩の中だけ
        goalSelector.addGoal(0, new FloatGoal(this) {
            @Override
            public boolean canUse() {
                return isInLava() && super.canUse();
            }
        });
        goalSelector.addGoal(1, new PowerGoal());
        goalSelector.addGoal(1, new AssistGoal());
        workGoal = new AndroidWorkGoal(this);
        goalSelector.addGoal(2, workGoal);
        construction = new AndroidConstructionGoal(this);
        goalSelector.addGoal(2, construction);
        mining = new AndroidMiningGoal(this);
        goalSelector.addGoal(2, mining);
        program = new AndroidProgram(this);            // 親のコンストラクタから呼ばれるので、ここで作る（フィールドの初期化より先）
        goalSelector.addGoal(2, program.new ProgramGoal());
        registerCombat();
        life = new AndroidLife(this);
        goalSelector.addGoal(3, new StashGoal());
        goalSelector.addGoal(3, new CollectGoal());
        goalSelector.addGoal(4, life);
        goalSelector.addGoal(4, new StandbyGoal());     // 待機ドック: 手の空いた護衛はドックへ戻って待つ（0.26.0）
        goalSelector.addGoal(5, new GuardGoal());
        goalSelector.addGoal(3, new io.github.genichimaruo.singulo.raid.RaidCommanderGoal(this));
        goalSelector.addGoal(4, new io.github.genichimaruo.singulo.raid.RaidBridgeGoal(this));
        goalSelector.addGoal(1, new io.github.genichimaruo.singulo.raid.RaidBreachGoal(this));
        goalSelector.addGoal(3, new io.github.genichimaruo.singulo.raid.RaidChargeGoal(this));
        goalSelector.addGoal(5, new io.github.genichimaruo.singulo.raid.RaidAssaultGoal(this));
        goalSelector.addGoal(6, new io.github.genichimaruo.singulo.compat.LegacyConstructors.StrollGoal(this, 0.7) {
            @Override
            public boolean canUse() {
                return (!guard || mode == MODE_WANDER) && super.canUse();
            }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        // 遺構のものはプレイヤーを、護衛は敵対モブと、許可証に載っていない人を狙う。
        // 護衛は、許可証に載っている人（許可証がなければ、だれでも）に打たれても仕返ししない
        targetSelector.addGoal(1, new io.github.genichimaruo.singulo.compat.LegacyConstructors.RetaliationGoal(this) {
            @Override
            public boolean canUse() {
                return super.canUse() && fightsOnItsOwn() && !(guard && (getLastHurtByMob() instanceof Player p && !intruder(p)
                        || getLastHurtByMob() instanceof RuinAndroid a && a.isGuard()))
                        && (!raider() || getLastHurtByMob() != null && distanceToSqr(getLastHurtByMob()) <= RAID_RETALIATE * RAID_RETALIATE);
            }
        });
        // 防衛戦の部隊は自分からは狙わない（ビーコンが第一の目標。すぐそばで打ってきた相手にだけ仕返しする）
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> !raider() && (!guard || fightsOnItsOwn() && guardTargets(p))));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.Mob.class, 5, true, false,
                e -> guard && fightsOnItsOwn() && guardTargets(e)));
    }

    /** 型ごとの戦い方（優先度 2〜5）。 */
    protected abstract void registerCombat();

    @Override
    public void tick() {
        if (legacyHomeCheckAt >= 0 && tickCount >= legacyHomeCheckAt && level() instanceof ServerLevel current) {
            resolveLegacyHome(current, false);
        }
        if (raidBeacon != null && (tickCount + getId()) % 40 == 0 && level() instanceof ServerLevel current
                && !io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.stillRaiding(current, this)) {
            io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.withdraw(current, this);   // 終わった防衛戦の残り: 引き上げる
            return;
        }
        if (raidBeacon != null && getTarget() != null && distanceToSqr(getTarget()) > RAID_LEASH * RAID_LEASH) {
            setTarget(null);                            // 仕返しの相手が離れたら、ビーコンへ戻る
        }
        // プログラム等の AI が持ち物を操作する前に、建材の返却と担当の解除を済ませる。
        if (constructionStation() != null && (!workEnabled || mode == MODE_PROGRAM || dismantling || !guard
                || !construction.validStation())) clearConstruction();
        // 採掘場の底で担当を外すと歩いて出られない。解体以外では、AndroidMiningGoal が外へ出てから終える。
        if (miningStation() != null && (dismantling || !guard)) clearMining();
        super.tick();
        if (level().isClientSide) {
            napLidsO = napLids;
            napLids = Mth.approach(napLids, dozing() ? 1 : 0, .5F);
            tickThrusters();
            return;
        }
        stateTicks++;
        if (entityData.get(STALL) != STALL_NONE && tickCount > stallUntil) {
            entityData.set(STALL, STALL_NONE);
        }
        if (dismantling) {
            // 印刷を逆にたどって、上から消えていく
            int p = entityData.get(PRINT);
            if (p > 0) {
                entityData.set(PRINT, p - 1);
                if (p % 6 == 0) {
                    playSound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.4F, 2.0F - p / (float) PRINT_TICKS);
                }
            } else {
                AndroidStationBlockEntity station = homeStation((ServerLevel) level());
                if (station != null) {
                    station.onAndroidDismantled(getUUID());
                }
                discard();
            }
            return;
        }
        if (jammedBy != null || jamTicks > 0) {
            tickJammed((ServerLevel) level());
            return;
        }
        if (repairCooldown > 0) {
            repairCooldown--;
        }
        if (retreatCooldown > 0) {
            retreatCooldown--;
        }
        if (isUnderWater() && active() && tickCount % WATER_DRAIN_INTERVAL == 0
                && new Vec3(getX() - xo, getY() - yo, getZ() - zo).lengthSqr() > 0.01 * 0.01) {
            spend(1);                                     // 水中を泳いでいる間は、水をかいて進むのに充電を使う（止まっていれば減らない）
        }
        entityData.set(ALERT, getTarget() != null && active());
        if (printed() && state() != STATE_LOW_POWER && getHealth() < getMaxHealth() && tickCount % REGEN_INTERVAL == 0
                && charge() > maxCharge() * REGEN_MIN_CHARGE + REGEN_COST) {
            // 減った体力は、充電を少しずつ使いながら、ゆっくり直る（充電が少ないときは、充電を残すために直さない）
            entityData.set(CHARGE, charge() - REGEN_COST);
            heal(1);
        }
        BlockPos home = home();
        if (guard && legacyHomeCheckAt < 0 && homeAddress != null && tickCount % 20 == 0) {
            ServerLevel origin = ((ServerLevel) level()).getServer().getLevel(homeAddress.dimension());
            if (origin != null && LoadedChunks.at(origin, homeAddress.pos())) {
                AndroidStationBlockEntity station = registeredStation(origin, homeAddress.pos());
                if (station == null) {
                    // 元のステーションが壊された。同じ座標に置き直したステーションはこの UUID を知らない。
                    loseStation();
                    home = null;
                } else if (home != null) {
                    pushEscort();
                    station.reportHealth(getUUID(), getHealth() / getMaxHealth());
                    station.refill(this);
                }
            }
        }
        if (guard && printed() && active() && getHealth() < getMaxHealth() * retreatPercent / 100F
                && !useRepairKit((ServerLevel) level()) && home != null && repairCooldown <= 0 && retreatCooldown <= 0) {
            // 体力が減ったら（自己修理キットがなければ）、戦いをやめてステーションへ戻る
            setTarget(null);
            setState(STATE_RETREAT);
            playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.power_down"), 0.7F, 1.3F);
        }
        if (guard && printed() && charging(state()) && state() != STATE_CHARGING && getHealth() < getMaxHealth() * retreatPercent / 100F) {
            // 充電中（ステーションの上を除く。ステーションは体力も直す）でも、体力が減ったら自己修理キットを使う
            useRepairKit((ServerLevel) level());
        }
        if (guard && printed() && active() && mode != MODE_FOLLOW && getTarget() == null && !busy() && home != null
                && retreatCooldown <= 0 && tickCount % 20 == 7 && getHealth() < getMaxHealth()
                && tickCount - getLastHurtByMobTimestamp() > 100 && LoadedChunks.blockEntity(level(), home) instanceof AndroidStationBlockEntity) {
            // 傷ついていて、手が空いている（戦っていない・作業していない）: ステーションへ戻って直す
            setState(STATE_RETREAT);
        }
        if (guard && printed() && active() && mode != MODE_FOLLOW && getTarget() == null && !busy() && home != null
                && retreatCooldown <= 0 && tickCount % 20 == 13 && charge() < maxCharge()
                && tickCount - getLastHurtByMobTimestamp() > 100
                && Vec3.atBottomCenterOf(home.above()).distanceToSqr(position()) < TOP_UP_RANGE * TOP_UP_RANGE
                && LoadedChunks.blockEntity(level(), home) instanceof AndroidStationBlockEntity
                && (standbyDock == null || standbyDock((ServerLevel) level()) == null)) {
            // 手が空いていて、ステーションの近くにいて、充電が減っている: 満タンにしに戻る（暇なときは満タンを目指す）。
            // 待機ドックと紐づいていれば、ドックで充電しながら待つ（傷ついたとき・充電切れのときは、これまでどおりステーションへ）
            setState(STATE_RETREAT);
        }
        homeward.tick((ServerLevel) level());
        if (program != null) {
            program.watch();                           // プログラムの attack: 相手が倒れたか・範囲を出たか
        }
        if (guard && getTarget() != null && !guardTargets(getTarget())) {
            setTarget(null);
        }
        if (getTarget() == null) {
            assistTarget = null;
        }
        if (viaGoal != null && tickCount - viaTick > 40) {
            // 経路に従った移動が終わった（着いた・ほかの動きになった）: 進入禁止ゾーンを避けるのをやめる
            viaGoal = null;
            viaRule = null;
            avoidZones = java.util.List.of();
        }
        if (guard && mode == MODE_PATROL && printed() && active() && level() instanceof ServerLevel pl) {
            // 巡回中: 戦い始めたら仲間を呼び、毎秒、敵の群れ・ボスを探して警報を出す
            LivingEntity t = getTarget();
            if (t != null && t != engaged) {
                patrol.engage(pl, t);
            }
            engaged = t;
            if (tickCount % 20 == 3 && patrol.active(pl)) {
                patrol.scan(pl);
            }
        }
        if (gestureTicks > 0) {
            if (gestureLook != null && gestureLook.isAlive()) {
                getLookControl().setLookAt(gestureLook, 60, 60);
            }
            if (--gestureTicks == 0) {
                entityData.set(GESTURE, GESTURE_NONE);
                gestureLook = null;
            }
        } else if (tickCount % 20 == 11) {
            greetings((ServerLevel) level());
        }
        fidgets((ServerLevel) level());
        // 作業中は、作業指令台に毎秒知らせる（充電で作業の手を止めている間も、作業を取り上げられないように）
        if (workJob != null && workJob.jobId() >= 0 && tickCount % 20 == 0 && workConsole != null
                && LoadedChunks.blockEntity(level(), workConsole) instanceof WorkConsoleBlockEntity c
                && !c.heartbeat(this, workJob)) {
            workJob = null;
        }
        if (state() != STATE_CHARGING_FOLLOW && entityData.get(CHARGER_LINK) >= 0) {
            entityData.set(CHARGER_LINK, -1);
        }
        int p = entityData.get(PRINT);
        if (p < PRINT_TICKS) {
            entityData.set(PRINT, p + 1);
            setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
            if (p + 1 == PRINT_TICKS) {
                if (guard && owner != null && level() instanceof ServerLevel server) {
                    io.github.genichimaruo.singulo.registry.PendingMilestones.award(server.getServer(), owner, "android_printed");
                }
                playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charged"), 0.8F, 1.8F);
            } else if (p % 6 == 0) {
                playSound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.4F, 1.4F + p / (float) PRINT_TICKS);
            }
        }
    }

    // ------------------------------------------------------------------ 妨害

    /** 妨害で止まっているか（手元でも分かる）。 */
    public boolean jammed() {
        return level().isClientSide ? entityData.get(JAMMED) : jammedBy != null || jamTicks > 0;
    }

    /** ボスの妨害で止まっているか（傷つかず、狙われない）。携帯ジャマーで止まっているだけなら偽。 */
    private boolean bossJammed() {
        return jammedBy != null;
    }

    /** 携帯ジャマー: ticks のあいだ止める（もっと長く止まっていれば、そのまま）。戦い・作業をやめ、狙いを外す。 */
    public void jamFor(int ticks) {
        if (raider()) {
            if (raidResistsDisruption()) {
                return;
            }
            if (raidCommander()) {
                ticks = Math.max(1, ticks / 3);          // 指揮官には効きにくい
            }
        }
        if (!jammed()) {
            playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.power_down"), 0.8F, 0.7F);
        }
        jamTicks = Math.max(jamTicks, ticks);
        entityData.set(JAMMED, true);
        setTarget(null);
        getNavigation().stop();
        setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
    }

    @Nullable
    public java.util.UUID jammedBy() {
        return jammedBy;
    }

    /** 妨害で止める（source が倒されるか、いなくなるまで）。戦い・作業・プログラムをやめ、狙いを外す。 */
    public void jam(java.util.UUID source) {
        if (!jammed()) {
            playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.power_down"), 0.8F, 0.7F);
        }
        jammedBy = source;
        jamMissing = 0;
        entityData.set(JAMMED, true);
        setTarget(null);
        getNavigation().stop();
        setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
    }

    /** 妨害を解く。 */
    public void unjam() {
        if (jammedBy == null) {
            return;
        }
        jammedBy = null;
        jamMissing = 0;
        if (jamTicks > 0) {
            return;                                        // 携帯ジャマーの時間が残っていれば、それが切れるまで止まったまま
        }
        entityData.set(JAMMED, false);
        playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charged"), 0.8F, 1.2F);
    }

    /** 止まっている間: 動かず、火花を散らす。止めたボスがいなくなったら、携帯ジャマーの時間が切れたら動き出す。 */
    private void tickJammed(ServerLevel level) {
        getNavigation().stop();
        setTarget(null);
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (jamTicks > 0 && --jamTicks == 0 && jammedBy == null) {
            entityData.set(JAMMED, false);
            playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charged"), 0.8F, 1.2F);
            return;
        }
        if (jammedBy != null && tickCount % 20 == 0) {
            Entity source = level.getEntity(jammedBy);
            boolean present = source instanceof LivingEntity l && l.isAlive();
            jamMissing = present ? 0 : jamMissing + 1;
            if (jamMissing >= 3) {
                unjam();
                return;
            }
        }
        if (tickCount % 9 == 0) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.ELECTRIC_SPARK, getX(), getY() + getBbHeight() * 0.85, getZ(),
                    2, 0.2, 0.15, 0.2, 0.08);
        }
    }

    /**
     * 止まっている間は、考えも動きもしない（狙い・作業・プログラムの goal を回さない）。防衛戦の運び手のドローンにぶら下げられて
     * いる間も同じ（降ろされてから動く）。
     */
    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || jammed() || getVehicle() instanceof io.github.genichimaruo.singulo.ruin.SecurityDrone;
    }

    /** 止まっている間は、ほかのモブから敵として狙われない。 */
    @Override
    public boolean canBeSeenAsEnemy() {
        return !bossJammed() && super.canBeSeenAsEnemy();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        updateFlight();
        if (!printed()) {
            getNavigation().stop();
        }
        maybeStore();                                   // 拾った物を預けに行く（設定の預け先へ）
    }

    // ------------------------------------------------------------------ 無重力の中を飛ぶ

    /** 地上の経路探しと動き（無重力に入ったとき、飛ぶものと入れ替える）。 */
    @Nullable
    private net.minecraft.world.entity.ai.navigation.PathNavigation groundNavigation, flightNavigation;
    @Nullable
    private net.minecraft.world.entity.ai.control.MoveControl groundMove, flightMove;
    private boolean floating;
    /** 水の中を泳いでいるか（入るのとやめるのに差をつけて、岸で切り替わり続けないようにする）と、水から出てからの tick。 */
    private boolean swimming;
    private int dryTicks;
    /** スラスターの開き具合（0: たたんでいる、1: 開いて噴いている。手元だけ）。 */
    private float thrusterOpen, thrusterOpenO;
    private float restTilt, restTiltO, flightPitch, flightPitchO, flightRoll, flightRollO;
    private Vec3 flightStep = Vec3.ZERO, flightStepO = Vec3.ZERO;

    /** Client movement in blocks per tick, shared by both sets of exhaust nozzles. */
    public Vec3 flightStep(float partialTick) {
        return flightStepO.lerp(flightStep, partialTick);
    }

    public float bodyPitch(float partialTick) {
        float rest = restTilt(partialTick);
        return Mth.lerp(rest, Mth.lerp(partialTick, flightPitchO, flightPitch), 84 + 2 * Mth.sin((tickCount + partialTick) * .07F));
    }

    public float bodyRoll(float partialTick) {
        return Mth.lerp(restTilt(partialTick), Mth.lerp(partialTick, flightRollO, flightRoll), 4 * Mth.sin((tickCount + partialTick) * .05F));
    }

    private float restTilt(float partialTick) {
        float t = Mth.lerp(partialTick, restTiltO, restTilt);
        return t * t * (3 - 2 * t);
    }
    /** 浮き輪のふくらみ具合（0〜1。水の中で充電が切れたり、水上で充電している間に出す。手元だけ）。 */
    private float ringOpen, ringOpenO;

    /** 浮き輪のふくらみ具合（0〜1）。 */
    public float ringOpen(float partialTick) {
        return Mth.lerp(partialTick, ringOpenO, ringOpen);
    }
    /** 動いてから、スラスターを開いたままにする残りの tick（止まるたびにすぐたたまないように。手元だけ）。 */
    private int thrusterHold;

    /** 無重力の空間で、宙を飛んで動いているか（手元でも分かる）。 */
    public boolean floating() {
        return level().isClientSide ? entityData.get(FLOATING) : floating;
    }

    /** スラスターの開き具合（0〜1。たたむ・開くのに 6 tick）。 */
    public float thrusterOpen(float partialTick) {
        return Mth.lerp(partialTick, thrusterOpenO, thrusterOpen);
    }

    /**
     * 手元: 宙や水の中で動いている間だけスラスターを開く（止まって0.5秒たつか、充電中・充電切れならたたむ）。
     * 噴いている間はノズルの後ろへ、薄い排気の粒（水中では泡）を少し残す。
     */
    private void tickThrusters() {
        // 浮き輪: 水の中で充電切れ・充電中（水上）の間だけ、ぱっとふくらませる（5 tick）。浮かび上がる間は泡を出す
        ringOpenO = ringOpen;
        int st = state();
        boolean ring = isInWater() && (st == STATE_LOW_POWER || charging(st) && st != STATE_CHARGING && st != STATE_SEABED_REST)
                && hasWaterSurface();
        if (st == STATE_SEABED_REST && tickCount % 30 == Math.floorMod(getId(), 30)) {
            // 水の底で休んでいる間: ときどき口もとから泡がのぼる
            level().addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE, getX(), getY() + 0.9, getZ(), 0, 0.08, 0);
        }
        ringOpen = Mth.clamp(ringOpen + (ring ? 1F : -1F) / 5, 0, 1);
        if (ringOpen > 0.5F && getY() - yo > 0.1) {
            for (int i = 0; i < 2; i++) {
                level().addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE, getX() + (random.nextDouble() - 0.5) * 0.8, getY() + 0.5,
                        getZ() + (random.nextDouble() - 0.5) * 0.8, 0, 0.1, 0);
            }
        }
        thrusterOpenO = thrusterOpen;
        flightStepO = flightStep;
        flightStep = position().subtract(xo, yo, zo);
        double moved = flightStep.lengthSqr();
        thrusterHold = moved > 0.015 * 0.015 ? 10 : Math.max(0, thrusterHold - 1);
        boolean thrust = entityData.get(FLOATING) && thrusterHold > 0 && !charging(state()) && state() != STATE_LOW_POWER;
        thrusterOpen = Mth.clamp(thrusterOpen + (thrust ? 1F : -1F) / 6, 0, 1);
        restTiltO = restTilt;
        restTilt = Mth.clamp(restTilt + (st == STATE_FLOAT_REST ? 1F / 14 : -1F / 10), 0, 1);
        flightPitchO = flightPitch;
        flightRollO = flightRoll;
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        double dx = flightStep.x, dz = flightStep.z;
        double forward = -dx * Mth.sin(yaw) + dz * Mth.cos(yaw);
        double strafe = dx * Mth.cos(yaw) + dz * Mth.sin(yaw);
        flightPitch = -(float) Mth.clamp(70 * forward, -10, 18) * thrusterOpen;
        flightRoll = (float) Mth.clamp(50 * strafe, -10, 10) * thrusterOpen;
        if (thrusterOpen < 1 || tickCount % 3 != 0) {
            return;
        }
        double speed = Math.sqrt(moved);
        if (speed < 0.02 && random.nextInt(3) != 0) {
            return;                                       // 止まって浮いている間は、たまにだけ
        }
        double backX = Mth.sin(yaw) * 0.22, backZ = -Mth.cos(yaw) * 0.22;   // 体の後ろ
        double sideX = Mth.cos(yaw) * 0.24, sideZ = Mth.sin(yaw) * 0.24;   // バックパックの左右の主ノズルの先
        int c = accent();
        var dust = new net.minecraft.core.particles.DustParticleOptions(
                new org.joml.Vector3f(((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F), 0.45F);
        boolean water = isInWater();
        for (int side = -1; side <= 1; side += 2) {
            level().addParticle(water ? net.minecraft.core.particles.ParticleTypes.BUBBLE : dust, getX() + backX + side * sideX,
                    getY() + (this instanceof GunnerAndroid ? 0.95 : 0.7), getZ() + backZ + side * sideZ, backX * 0.2, water ? 0.02 : -0.04, backZ * 0.2);
        }
    }

    /**
     * 無重力ブロックの上の無重力の空間と、水の中にいる間は、上下にも自由に動いて、行きたい場所へまっすぐ向かう（重力の属性は変えず、
     * 落ちないようにするだけ。経路探しと動きを飛ぶものに替える）。外へ出ると、ふつうに歩く。
     */
    private void updateFlight() {
        // 泳ぐのは、水が腰まで来てから。やめるのは、水が足首より下になって少したってから（岸で毎 tick 切り替わって、上下に震えないように）
        double depth = getFluidHeight(net.minecraft.tags.FluidTags.WATER);
        if (swimming ? depth < 0.15 : depth > 0.6) {
            if (!swimming || ++dryTicks >= 6) {
                swimming = !swimming;
                dryTicks = 0;
            }
        } else {
            dryTicks = 0;
        }
        boolean zero = io.github.genichimaruo.singulo.gravity.ZeroGravity.inZone(level(), getX(), getY(), getZ())
                || swimming || construction.inLift() || mining.flying();
        if (isNoGravity() != zero) {
            setNoGravity(zero);                           // 保存されていた浮き方も、今いる場所に合わせる
        }
        if (zero) {
            resetFallDistance();
        }
        if (zero == floating) {
            return;
        }
        floating = zero;
        entityData.set(FLOATING, zero);
        getNavigation().stop();
        if (zero) {
            if (flightNavigation == null) {
                groundNavigation = navigation;
                groundMove = moveControl;
                flightNavigation = createFlightNavigation(level());
                flightMove = new net.minecraft.world.entity.ai.control.FlyingMoveControl(this, 20, true);
            }
            navigation = flightNavigation;
            moveControl = flightMove;
            setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        } else if (groundNavigation != null) {
            navigation = groundNavigation;
            moveControl = groundMove;
        }
    }

    /**
     * 飛ぶときの経路探し。整地中の現場や無重力の空間の外へは、足もとに床のある所だけ出る。
     * 進入禁止ゾーンは地上と同じく避ける。
     */
    private net.minecraft.world.entity.ai.navigation.PathNavigation createFlightNavigation(Level level) {
        // Explicit constructor parameters avoid duplicate names from legacy mapping metadata.
        class AndroidFlightNavigation extends net.minecraft.world.entity.ai.navigation.FlyingPathNavigation {
            AndroidFlightNavigation(net.minecraft.world.entity.Mob flyingMob, Level flyingLevel) {
                super(flyingMob, flyingLevel);
            }
            /**
             * 行き先まで、間にブロックがなければ、道の点（ブロックの格子に沿った階段のような道）をたどらずに、行き先へまっすぐ向かう
             * （点ごとに曲がって、左右にふらふら動かないように）。
             */
            @Override
            public void tick() {
                super.tick();
                net.minecraft.world.level.pathfinder.Path path = getPath();
                if (path == null || path.isDone()) {
                    return;
                }
                Vec3 end = Vec3.atBottomCenterOf(path.getEndNode().asBlockPos());
                if (mob.position().distanceToSqr(end) < 0.5 * 0.5) {
                    path.setNextNodeIndex(path.getNodeCount());   // 着いた（途中の点を飛ばしても、道を終わりにする）
                    return;
                }
                if (clearTo(end)) {
                    mob.getMoveControl().setWantedPosition(end.x, end.y, end.z, speedModifier);
                }
            }

            /** 体の高さの下・中・上の3本の線が、どれもブロックに当たらずに行き先へ届くか。 */
            private boolean clearTo(Vec3 end) {
                float h = mob.getBbHeight();
                for (float k : new float[] {0.1F, 0.5F, 0.9F}) {
                    Vec3 from = mob.position().add(0, h * k, 0), to = end.add(0, h * k, 0);
                    if (level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                            net.minecraft.world.level.ClipContext.Fluid.NONE, mob)).getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int maxVisitedNodes) {
                this.nodeEvaluator = new net.minecraft.world.level.pathfinder.FlyNodeEvaluator() {
                    @Override
                    public net.minecraft.world.level.pathfinder.BlockPathTypes getBlockPathType(
                            net.minecraft.world.level.BlockGetter level, int x, int y, int z) {
                        return super.getBlockPathType(AndroidPathing.view(level), x, y, z);
                    }

                    @Override
                    protected double getFloorLevel(BlockPos pos) {
                        double glass = AndroidPathing.floorLevel(this.level, pos, this.mob);
                        return Double.isNaN(glass) ? super.getFloorLevel(pos) : glass;
                    }

                    @Override
                    public net.minecraft.world.level.pathfinder.BlockPathTypes getBlockPathType(
                            net.minecraft.world.level.BlockGetter context, int x, int y, int z, net.minecraft.world.entity.Mob mob) {
                        return mob instanceof RuinAndroid a && (a.forbidden(x, y, z) || !a.flyable(x, y, z)
                                || a.mining != null && a.mining.offSite(x, y, z)
                                || a.construction != null && a.construction.outsideDeck(x, z))
                                ? net.minecraft.world.level.pathfinder.BlockPathTypes.BLOCKED : super.getBlockPathType(context, x, y, z, mob);
                    }
                };
                this.nodeEvaluator.setCanPassDoors(true);
                return new net.minecraft.world.level.pathfinder.PathFinder(this.nodeEvaluator, maxVisitedNodes);
            }
        }
        var nav = new AndroidFlightNavigation(this, level);
        nav.setCanPassDoors(true);
        nav.setCanFloat(true);
        return nav;
    }

    // ------------------------------------------------------------------ 水の上で充電する

    /** 充電切れのとき、充電器を持った持ち主のそばへ行く距離（追従中でなくても、この距離にいれば行く）。 */
    static final double CHARGER_NEAR = 24;
    /** 水の中で充電切れになったとき、上がる陸の場所（なければ null）。 */
    @Nullable
    private BlockPos landTarget;
    /** 今の充電切れで、陸へ行くのをあきらめたか（まっすぐに近い道がなかった）。 */
    private boolean landGaveUp;

    /** 水面に浮かぶときの足の高さ（いる場所の水の、いちばん上の面から少し沈める。水の中でなければ今の高さ）。 */
    public double floatY() {
        BlockPos.MutableBlockPos p = blockPosition().mutable();
        if (!level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) {
            return getY();
        }
        while (p.getY() < level().getMaxBuildHeight() && level().getFluidState(p.above()).is(net.minecraft.tags.FluidTags.WATER)) {
            p.move(net.minecraft.core.Direction.UP);
        }
        return p.getY() + 0.9 - 0.8;
    }

    /** 上に水面があるか（真上へたどって、水が空気で終わるか。天井や、どこまでも水なら false）。 */
    public boolean hasWaterSurface() {
        BlockPos.MutableBlockPos p = blockPosition().mutable();
        for (int i = 0; i < 96 && p.getY() < level().getMaxBuildHeight(); i++) {
            p.move(net.minecraft.core.Direction.UP);
            if (!level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) {
                return !AndroidPathing.blocks(level(), p, this);         // 透過ガラスのふたは抜けられる
            }
        }
        return false;
    }

    /** 水面に浮かんだまま止まる（ゆっくり上下に揺れる）。 */
    void holdAtSurface() {
        double target = floatY() + 0.03 * Math.sin(tickCount * 0.08);
        double dy = Mth.clamp((target - getY()) * 0.2, -0.06, 0.06);
        Vec3 v = getDeltaMovement();
        setDeltaMovement(v.x * 0.5, dy, v.z * 0.5);
    }

    /** 飛んで通ってよい場所か。整地の飛行範囲は作業中の機体に限る。 */
    boolean flyable(int x, int y, int z) {
        if (construction != null && construction.clearanceAir(x, y, z)) return true;
        if (io.github.genichimaruo.singulo.gravity.ZeroGravity.inZone(level(), x + 0.5, y, z + 0.5)
                || level().getFluidState(new BlockPos(x, y, z)).is(net.minecraft.tags.FluidTags.WATER)) {
            return true;
        }
        return AndroidPathing.blocks(level(), new BlockPos(x, y - 1, z), this);   // 透過ガラスは床にならない
    }

    @Override
    public void push(Entity other) {
        if (other instanceof RuinAndroid peer && isAlliedTo(peer) && peer.isAlliedTo(this)
                && getTarget() != peer && peer.getTarget() != this) {
            boolean moving = walking(), peerMoving = peer.walking();
            if (moving || peerMoving) {
                // 止まっている仲間を優先する。互いに歩いている場合も、同じ1体だけが道を譲る。
                RuinAndroid yielding = moving && (!peerMoving || getUUID().compareTo(peer.getUUID()) < 0) ? this : peer;
                RuinAndroid blocker = yielding == this ? peer : this;
                if (yielding.getNavigation() instanceof AndroidPathing.Ground ground
                        && (!moving || !peerMoving || yielding.hasPassingSpace(blocker))) {
                    ground.yieldTo(blocker);
                }
                // 迂回できない幅の通路でも、互いを押し戻さずにすれ違う。
                return;
            }
            // 工事の受け渡し口や昇降路は1マス。待機・昇降中の仲間を足場から押し出さない。
            if (constructionStation() != null && constructionStation().equals(peer.constructionStation())) return;
            if (miningStation() != null && miningStation().equals(peer.miningStation())) return;
        }
        // 防衛戦の橋は1マス幅。後から来る部隊が、前の仲間を空中の足場から押し落とさない。
        if (raidBeacon != null && other instanceof RuinAndroid peer && peer.raidSession == raidSession && raidBeacon.equals(peer.raidBeacon)
                && (onHologram() || peer.onHologram())) return;
        super.push(other);
    }

    /** Moving allies may share a lane when there is no clear lateral foot/shoulder cell. */
    private boolean hasPassingSpace(RuinAndroid peer) {
        Vec3 delta = peer.position().subtract(position());
        Direction side = Math.abs(delta.x) >= Math.abs(delta.z) ? Direction.NORTH : Direction.WEST;
        BlockPos feet = blockPosition();
        for (Direction candidate : new Direction[]{side, side.getOpposite()}) {
            BlockPos at = feet.relative(candidate);
            if (!AndroidPathing.blocks(level(), at, this) && !AndroidPathing.blocks(level(), at.above(), this)
                    && AndroidPathing.blocks(level(), at.below(), this)) return true;
        }
        return false;
    }

    private boolean onHologram() {
        return level().getBlockState(getOnPos()).is(io.github.genichimaruo.singulo.registry.SinguloBlocks.RAID_HOLOGRAM.get());
    }

    private boolean walking() {
        // 持ち場に寄る最後の数歩は、経路を終えてから MoveControl で直接歩く。
        return !getNavigation().isDone() || getMoveControl().hasWanted() || zza != 0 || xxa != 0;
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        if (guard) {
            // 護衛はプレイヤー（許可証に載っていない人は除く）とほかの護衛の味方
            return other instanceof Player p && !intruder(p) || other instanceof RuinAndroid a && a.isGuard()
                    || other instanceof net.minecraft.world.entity.animal.AbstractGolem
                    || other instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame() || super.isAlliedTo(other);
        }
        return RuinGuards.isGuard(other) || super.isAlliedTo(other);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return super.hurt(source, amount);
        }
        if (!printed() || dismantling || bossJammed()) {
            return false;                                // ボスの妨害で止まっている間も傷つかない（携帯ジャマーでは傷つく）
        }
        Entity by = source.getEntity();
        if (guard ? by instanceof Player p && !intruder(p) || by instanceof RuinAndroid a && a.isGuard() || isBoss(by) && !bossHunter()
                || by instanceof net.minecraft.world.entity.animal.AbstractGolem : RuinGuards.isGuard(by)) {
            return false;
        }
        // ボスの叩きつけ・投げ飛ばしの落下も受けない（落下のダメージには、誰の技かが付かないので、近くにボスがいるかで見る）
        if (guard && !bossHunter() && source.is(net.minecraft.tags.DamageTypeTags.IS_FALL)
                && !level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(48), RuinAndroid::isBoss).isEmpty()) {
            return false;
        }
        return super.hurt(source, amount);
    }

    /** 護衛は平和な難易度でも消えない。 */
    @Override
    protected boolean shouldDespawnInPeaceful() {
        return !guard;
    }

    /** 護衛が倒れたら、ステーションに知らせる（キットがあれば印刷し直す）。護衛は経験値を落とさない。 */
    @Override
    public void die(DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (!wasDead && dead && raidBeacon != null && level() instanceof ServerLevel raidLevel) {
            io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.onDeath(raidLevel, this, source);   // 取り返し・指揮官の報酬はすぐ
        }
        if (!wasDead && dead && level() instanceof ServerLevel level) {
            // Forge skips dropCustomDeathLoot entirely when doMobLoot is disabled.
            if (cargoTransfer != null) {
                if (guard) cargoTransfer.dropInventory = true;
                cargoTransfer.reportDeath = true;
            } else {
                if (guard) releaseInventory(level);
                notifyStation(level);
            }
        }
    }

    private void notifyStation(ServerLevel level) {
        AndroidStationBlockEntity station = homeStation(level);
        if (station != null) station.onAndroidDied(getUUID());
    }

    /** 遺構のアンドロイドがいなくなったら、印刷台に知らせる（倒されたか、ただ消えたか）。読み込みが外れただけなら知らせない。 */
    @Override
    public void remove(RemovalReason reason) {
        if (program != null && level() instanceof ServerLevel) program.configure("", java.util.List.of());
        if (reason.shouldDestroy()) clearConstruction(true);
        if (reason.shouldDestroy()) clearMining();
        if (reason.shouldDestroy() && level() instanceof ServerLevel && life != null) {
            life.dropHeld();
        }
        super.remove(reason);
        BlockPos home = home();
        if (!guard && home != null && reason.shouldDestroy() && level() instanceof ServerLevel level) {
            PendingAndroidLosses.facility(level, home, getUUID(), reason == RemovalReason.KILLED);
        }
        if (raidBeacon != null && reason.shouldDestroy() && level() instanceof ServerLevel level) {
            io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity.forget(level, this, reason == RemovalReason.KILLED);
        }
    }

    @Override
    public boolean shouldDropExperience() {
        return !guard && super.shouldDropExperience();
    }

    /** 前方 arcDeg 度・距離 reach の扇の中の相手に当てる（技の当たり判定）。当たった数を返す。 */
    protected int sweep(double reach, double arcDeg, float damage, double knockback) {
        if (!(level() instanceof ServerLevel)) {
            return 0;
        }
        Vec3 look = Vec3.directionFromRotation(0, yBodyRot);
        int hits = 0;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach), this::canHit)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            double dist = to.length();
            if (dist > reach + e.getBbWidth() / 2) {
                continue;
            }
            if (arcDeg < 360 && dist > 0.6) {
                double cos = to.normalize().dot(look);
                if (cos < Math.cos(Math.toRadians(arcDeg / 2))) {
                    continue;
                }
            }
            if (e.hurt(damageSources().mobAttack(this), damage)) {
                hits++;
                Vec3 push = (dist > 0.01 ? to.normalize() : look).scale(knockback);
                e.setDeltaMovement(e.getDeltaMovement().add(push.x, 0.2 + knockback * 0.2, push.z));
                e.hurtMarked = true;
            }
        }
        return hits;
    }

    /** 光の粒（型の色）。 */
    protected void sparks(ServerLevel level, Vec3 at, int count, double spread) {
        int c = accent();
        level.sendParticles(new DustParticleOptions(new Vector3f(((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F), 0.8F),
                at.x, at.y, at.z, count, spread, spread, spread, 0);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ALLAY_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ALLAY_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 0.7F;
    }

    @Override
    public float getVoicePitch() {
        return 1.25F;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("facility_spawned", facilitySpawned);
        if (standbyDock != null) tag.putLong("standby_dock", standbyDock.asLong());
        if (raidBeacon != null) {
            CompoundTag raid = new CompoundTag();
            raid.put("pos", NbtUtils.writeBlockPos(raidBeacon.pos()));
            raid.putString("dimension", raidBeacon.dimension().location().toString());
            raid.putLong("session", raidSession);
            raid.putFloat("attack", raidAttack);
            raid.putBoolean("commander", raidCommander());
            raid.putBoolean("breaker", raidBreaker());
            raid.putBoolean("builder", raidBuilder);
            raid.putInt("tactic", raidTactic);
            if (!raidLoot.isEmpty()) {
                net.minecraft.nbt.ListTag loot = new net.minecraft.nbt.ListTag();
                for (ItemStack st : raidLoot) {
                    if (!st.isEmpty()) loot.add(st.save(new CompoundTag()));
                }
                raid.put("loot", loot);
            }
            tag.put("raid", raid);
        }
        tag.putBoolean("raid_intercept", raidIntercept);
        if (jammedBy != null) {
            tag.putUUID("jammed_by", jammedBy);
        }
        if (jamTicks > 0) {
            tag.putInt("jam_ticks", jamTicks);
        }
        if (!upgrades.isNone()) {
            tag.put("upgrades", upgrades.save());
        }
        tag.putInt("charge", charge());
        tag.putInt("print", entityData.get(PRINT));
        if (homeAddress != null) {
            tag.put("home", NbtUtils.writeBlockPos(homeAddress.pos()));
            if (legacyHomeCheckAt < 0) tag.putString("home_dimension", homeAddress.dimension().location().toString());
        }
        if (factoryMade) {
            tag.putBoolean("factory_made", true);
            tag.putBoolean("prototype", prototype);
        }
        net.minecraft.core.NonNullList<net.minecraft.world.item.ItemStack> items = net.minecraft.core.NonNullList.withSize(INVENTORY_SIZE,
                net.minecraft.world.item.ItemStack.EMPTY);
        for (int i = 0; i < INVENTORY_SIZE; i++) {
            items.set(i, inventory.getItem(i));
        }
        tag.put("items", net.minecraft.world.ContainerHelper.saveAllItems(new CompoundTag(), items));
        if (hasPickups()) tag.putIntArray("pickups", inventory.savePickups());
        net.minecraft.nbt.ListTag tl = new net.minecraft.nbt.ListTag();
        for (var t : tanks) {
            tl.add(t.writeToNBT(new CompoundTag()));
        }
        tag.put("tanks", tl);
        tag.put("chem_tanks", saveChems());
        tag.putBoolean("work", workEnabled);
        tag.putBoolean("collect", collect);
        tag.putInt("store", store);
        if (escrowRequest != null) {
            tag.putUUID("escrow_request",escrowRequest);
            tag.putInt("work_personal",personal);
        }
        if (escrowOwner != null) tag.putUUID("escrow_owner",escrowOwner);
        if (escrowDimension != null) tag.putString("escrow_dimension",escrowDimension);
        if (construction != null) construction.save(tag);
        if (mining != null) mining.save(tag);
        if (homeward.away()) tag.putBoolean("mining_return", true);
        if (constructionStation() != null) tag.putInt("construction_personal", personal);
        if (workConsole != null) {
            tag.put("work_console", NbtUtils.writeBlockPos(workConsole));
            tag.putInt("work_order", workOrder);
            tag.putInt("work_personal", personal);
            tag.put("work_state", saveWorkState());
        }
        if (guard) {
            tag.putBoolean("guard", true);
            tag.putBoolean("dismantling", dismantling);
            if (owner != null) {
                tag.putUUID("owner", owner);
            }
            tag.putInt("mode", mode);
            tag.putInt("retreat", retreatPercent);
            tag.put("patrol", patrol.save());
            if (life != null) {
                tag.put("life", life.save());
            }
            tag.putBoolean("escort", escort);
            tag.putBoolean("escort_pending", escortPending);
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            for (java.util.UUID id : members) {
                list.add(NbtUtils.createUUID(id));
            }
            tag.put("members", list);
            if (leader != null) {
                tag.putUUID("leader", leader);
            }
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        facilitySpawned = tag.getBoolean("facility_spawned");
        standbyDock = tag.contains("standby_dock", net.minecraft.nbt.Tag.TAG_LONG) ? BlockPos.of(tag.getLong("standby_dock")) : null;
        raidBeacon = null;
        if (tag.contains("raid", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            CompoundTag raid = tag.getCompound("raid");
            ResourceLocation dimension = ResourceLocation.tryParse(raid.getString("dimension"));
            BlockPos pos = io.github.genichimaruo.singulo.compat.Legacy.readBlockPos(raid, "pos").orElse(null);
            if (dimension != null && pos != null) {
                raidBeacon = GlobalPos.of(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dimension), pos);
                raidSession = raid.getLong("session");
                raidAttack = Math.max(0, raid.getFloat("attack"));
                entityData.set(RAID_COMMANDER, raid.getBoolean("commander"));
                setRaidBreaker(raid.getBoolean("breaker"));
                raidBuilder = raid.getBoolean("builder");
                raidTactic = raid.getInt("tactic");
                raidLoot.clear();
                net.minecraft.nbt.ListTag loot = raid.getList("loot", net.minecraft.nbt.Tag.TAG_COMPOUND);
                for (int i = 0; i < loot.size(); i++) {
                    ItemStack stack = ItemStack.of(loot.getCompound(i));
                    if (!stack.isEmpty()) raidLoot.add(stack);
                }
            }
        }
        raidIntercept = !tag.contains("raid_intercept") || tag.getBoolean("raid_intercept");
        jammedBy = tag.hasUUID("jammed_by") ? tag.getUUID("jammed_by") : null;
        jamMissing = 0;
        jamTicks = Math.max(0, tag.getInt("jam_ticks"));
        upgrades = AndroidUpgrades.load(tag.getCompound("upgrades"));   // 体力と速さの補正は属性と一緒に保存されている
        entityData.set(WEAPON_LEVEL, upgrades.weapon());
        entityData.set(UPGRADE_TIER, upgrades.tier());
        entityData.set(JAMMED, jammedBy != null || jamTicks > 0);

        if (tag.contains("print")) {
            entityData.set(PRINT, Mth.clamp(tag.getInt("print"), 0, PRINT_TICKS));
        }
        io.github.genichimaruo.singulo.compat.Legacy.readBlockPos(tag, "home").ifPresent(this::setHome);
        guard = tag.getBoolean("guard");
        loadHome(tag);
        dismantling = tag.getBoolean("dismantling");
        factoryMade = tag.getBoolean("factory_made");
        prototype = tag.getBoolean("prototype");
        if (factoryMade) {
            xpReward = 0;
        }
        entityData.set(GUARD, guard);
        loadInventory(tag);
        inventory.loadPickups(tag.getIntArray("pickups"));
        collected = hasPickups();
        lastCollect = tickCount;
        net.minecraft.nbt.ListTag tl = tag.getList("tanks", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = 0; i < TANKS; i++) {
            tanks[i].setFluid(net.minecraftforge.fluids.FluidStack.EMPTY);
            if (i < tl.size()) {
                tanks[i].readFromNBT(tl.getCompound(i));
            }
        }
        loadChems(tag.getList("chem_tanks", net.minecraft.nbt.Tag.TAG_COMPOUND));
        syncTanks();
        workEnabled = !tag.contains("work") || tag.getBoolean("work");
        collect = !tag.contains("collect") || tag.getBoolean("collect");
        store = tag.contains("store") ? Math.floorMod(tag.getInt("store"), 3) : STORE_CHEST;
        // Forget the previous assignment before reading the new state.
        resetConstruction();
        clearMining();
        io.github.genichimaruo.singulo.compat.Legacy.readBlockPos(tag, "work_console").ifPresentOrElse(p -> {
            assignWork(p, tag.getInt("work_order"));
            personal = tag.getInt("work_personal");          // 作業を始めたときの持ち主の物の場所（読み込み直しても変えない）
            if (tag.contains("work_state")) {
                restoreWorkState(tag.getCompound("work_state"));
            }
        }, this::clearWork);
        if (tag.hasUUID("escrow_request")) {
            escrowRequest=tag.getUUID("escrow_request");
            personal=tag.getInt("work_personal");
        }
        if (tag.hasUUID("escrow_owner")) escrowOwner=tag.getUUID("escrow_owner");
        if (tag.contains("escrow_dimension")) escrowDimension=tag.getString("escrow_dimension");
        if (construction != null && guard && workConsole == null && escrowRequest == null && construction.load(tag)) {
            personal = tag.contains("construction_personal") ? tag.getInt("construction_personal") : personalSlots();
            entityData.set(WORKING, true);
            setActivity(ACT_WAIT);
        }
        if (tag.getBoolean("mining_return")) homeward.depart();
        else homeward.arrive();
        if (mining != null && guard && workConsole == null && escrowRequest == null && constructionStation() == null && mining.load(tag)) {
            entityData.set(WORKING, true);
            setActivity(ACT_WAIT);
        }
        if (tag.contains("charge")) {
            entityData.set(CHARGE, Math.max(0, tag.getInt("charge")));
        }
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        if (guard) {
            configure(tag.getInt("mode"), tag.contains("retreat") ? tag.getInt("retreat") : 30);
            escort = !tag.contains("escort") || tag.getBoolean("escort");
            escortPending = tag.getBoolean("escort_pending");
            members.clear();
            for (net.minecraft.nbt.Tag t : tag.getList("members", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) {
                if (t instanceof net.minecraft.nbt.IntArrayTag id && id.size() == 4) members.add(NbtUtils.loadUUID(id));
            }
            leader = tag.hasUUID("leader") ? tag.getUUID("leader") : null;
            patrol.load(tag.getCompound("patrol"));
            if (life != null) {
                life.load(tag.getCompound("life"));
            }
            syncPatrolLog();
        }
        if (charge() <= 0) {
            setState(STATE_LOW_POWER);
        }
    }

    /** Test the android's complete body with its own collision context, including glass walls and slabs. */
    boolean safeFollowLanding(Vec3 at) {
        var box = getBoundingBox().move(at.subtract(position()));
        if (!LoadedChunks.between(level(), BlockPos.containing(box.minX, box.minY - 1, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ)) || !level().getWorldBorder().isWithinBounds(box)
                || !level().noCollision(this, box)) return false;
        return level().getFluidState(BlockPos.containing(at)).is(net.minecraft.tags.FluidTags.WATER)
                || level().getBlockCollisions(this, box.move(0, -0.125, 0)).iterator().hasNext();
    }

    private boolean followTeleport(Player player) {
        Vec3 back = player.position().subtract(player.getLookAngle().multiply(1, 0, 1).normalize().scale(2));
        for (int dy : new int[]{0, 1, -1}) {
            for (int i = 0; i < 9; i++) {
                Vec3 at = i == 0 ? back.add(0, dy, 0) : player.position().add(
                        2 * Math.cos(i * Math.PI / 4), dy, 2 * Math.sin(i * Math.PI / 4));
                if (safeFollowLanding(at)) {
                    teleportTo(at.x, at.y, at.z);
                    getNavigation().stop();
                    return true;
                }
            }
        }
        return false;
    }

    /** 護衛の追従と待機。 */
    private final class GuardGoal extends Goal {
        GuardGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return guard && active() && getTarget() == null && mode != MODE_WANDER;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (mode == MODE_PATROL && level() instanceof ServerLevel pl && patrol.tick(pl)) {
                return;                            // 巡回路を回っている（巡回しないとき（夜だけ・巡回路なし）は、ステーションのそばで待つ）
            }
            BlockPos home = home();
            if (mode == MODE_FOLLOW) {
                Player p = ownerPlayer();
                if (p == null) {
                    return;
                }
                double d = distanceTo(p);
                boolean swim = isInWater() || p.isInWater();
                if (d > 24 && (p.onGround() || p.isInWater()) && tickCount % 5 == 0 && followTeleport(p)) {
                    // 離れすぎたら、持ち主のそばへ跳ぶ（ペットと同じ。泳いでいる持ち主のそばの水の中へも）
                    return;
                } else if (d > 4) {
                    // 水の中では、離れるほど速く泳いで追いつく（持ち主はすぐ動くので、道も早めに引き直す）
                    if (getNavigation().isDone() || tickCount % (swim ? 5 : 10) == 0) {
                        getNavigation().moveTo(p, swim ? (d > 8 ? 2.0 : 1.5) : d > 10 ? 1.2 : 1.0);
                    }
                } else {
                    getNavigation().stop();
                }
            } else if (home != null && level() instanceof ServerLevel level) {
                // ステーションのそばで待つ。待っている仲間のうち1体（番）はステーションの上に立つ。
                // ほかの仲間が充電・修理に戻ってくるとき、ステーションが印刷したいときは、番が横へどいて譲る
                Vec3 dock = Vec3.atBottomCenterOf(home.above());
                boolean onDock = onDock(dock);
                RuinAndroid needer = dockNeeder(level);
                boolean keeper = mode == MODE_GUARD && dockKeeper(level) == RuinAndroid.this;
                boolean yield = keeper && (needer != null || level.getBlockEntity(home) instanceof AndroidStationBlockEntity s && s.wantsTop());
                if (keeper && yield && !yielding) {
                    // 「どうぞ」: 戻ってくる仲間の方を向いて知らせる（昼寝していたら、起きてから）
                    setNapping(false);
                    chirp(level, needer, 1.7F);
                }
                yielding = keeper && yield;
                if (keeper && !yield) {
                    Vec3 dv = dock.subtract(position()).multiply(1, 0, 1);
                    if (!onDock) {
                        if (tickCount % 10 == 0) {
                            approachDock(dock, 0.9);
                        }
                        setNapping(false);
                    } else {
                        // 上に着いた: 中央に寄って止まる
                        getNavigation().stop();
                        if (dv.length() > 0.05) {
                            setDeltaMovement(dv.x * 0.3, getDeltaMovement().y, dv.z * 0.3);
                        }
                        standNap(level);
                    }
                    return;
                }
                if (mode == MODE_GUARD) {
                    // 迎撃モードの2体目から: ステーションのすぐ横（四方の1マス）に、仲間と重ならないよう1体ずつ並んで待つ
                    Vec3 spot = dock.add(GUARD_SIDE_OFFSETS[sideSlot(level) % GUARD_SIDE_OFFSETS.length]);
                    Vec3 dv = spot.subtract(position()).multiply(1, 0, 1);
                    if (dv.length() > 1.5 || onDock || Math.abs(getY() - spot.y) > 0.5) {
                        if (getNavigation().isDone() || tickCount % 20 == 0) {
                            getNavigation().moveTo(spot.x, spot.y, spot.z, 0.9);
                        }
                        setNapping(false);
                    } else if (dv.length() > 0.3) {
                        // 道のりの探索は1マスほど手前で「着いた」とするので、最後は自分で持ち場の真ん中へ歩く
                        getNavigation().stop();
                        getMoveControl().setWantedPosition(spot.x, getY(), spot.z, 0.7);
                        setNapping(false);
                    } else {
                        getNavigation().stop();
                        standNap(level);
                    }
                    return;
                }
                Vec3 spot = dock.add(STAND_OFFSETS[Math.floorMod(getUUID().hashCode(), STAND_OFFSETS.length)]);
                if ((spot.distanceToSqr(position()) > 3 * 3 || onDock) && (getNavigation().isDone() || tickCount % 20 == 0)) {
                    getNavigation().moveTo(spot.x, spot.y, spot.z, 0.9);
                }
            }
        }

        @Override
        public void stop() {
            setNapping(false);
        }

        /** 迎撃モードで持ち場に着いて待っている間: 夜はその場で立ったまま昼寝する（昼は起きている）。 */
        private void standNap(ServerLevel level) {
            setNapping(mode == MODE_GUARD && state() == STATE_IDLE && level.isNight());
        }

        /** ステーションの横で待つ順番（上の番を除いた、待っている仲間の UUID の順）。自分が数えられていなければ UUID で決める。 */
        private int sideSlot(ServerLevel level) {
            RuinAndroid keeper = dockKeeper(level);
            java.util.List<RuinAndroid> peers = idlePeers(level).stream().filter(a -> a != keeper)
                    .sorted(java.util.Comparator.comparing(Entity::getUUID)).toList();
            int i = peers.indexOf(RuinAndroid.this);
            return i >= 0 ? i : Math.floorMod(getUUID().hashCode(), GUARD_SIDE_OFFSETS.length);
        }
    }

    /** 同じステーションの護衛で、迎撃モードで手が空いて待っている仲間（自分も含む）。 */
    private java.util.List<RuinAndroid> idlePeers(ServerLevel level) {
        Vec3 dock = Vec3.atBottomCenterOf(homeAddress.pos().above());
        return level.getEntitiesOfClass(RuinAndroid.class, new AABB(dock, dock).inflate(16),
                a -> a.isAlive() && a.guard && homeAddress.equals(a.homeAddress) && a.mode == MODE_GUARD && a.printed() && a.active()
                        && a.getTarget() == null && !a.isWorking() && a.state() == STATE_IDLE);
    }

    private void approachDock(Vec3 dock, double speed) {
        var navigation = getNavigation();
        // In 1.20.1 moveTo(x,y,z) permits a goal one block away, including the adjacent platform.
        var exact = navigation.createPath(BlockPos.containing(dock), 0);
        if (exact != null && exact.canReach()) {
            Vec3 relative = dock.subtract(position());
            // Legacy navigation can finish the last node while only a corner of the guard is on the dock.
            // Once its feet overlap the top face, walk to the center to enter the charging area.
            double overlapLimit = 0.5 + getBbWidth() / 2.0;
            if (Math.abs(relative.x) < overlapLimit && Math.abs(relative.z) < overlapLimit && Math.abs(relative.y) < 0.125) {
                getMoveControl().setWantedPosition(dock.x, dock.y, dock.z, speed);
            } else {
                navigation.moveTo(exact, speed);
            }
        } else if (navigation.isDone()) {
            navigation.moveTo(dock.x, dock.y, dock.z, speed);
        }
        // On legacy clients synchronized allies can overlap before vanilla calls push, so check the nearby path here.
        // A path made just now needs it too: the next call comes only after the guard has walked into the ally.
        if (navigation instanceof AndroidPathing.Ground ground && !ground.isDone()) {
            for (RuinAndroid peer : level().getEntitiesOfClass(RuinAndroid.class, getBoundingBox().inflate(2, 0.8, 2),
                    peer -> peer != this && isAlliedTo(peer) && peer.isAlliedTo(this) && !peer.walking())) {
                ground.yieldTo(peer);
            }
        }
    }

    private boolean onDock(Vec3 dock) {
        return Math.abs(getX() - dock.x) < 0.5 && Math.abs(getZ() - dock.z) < 0.5
                && Math.abs(getY() - dock.y) < (floating ? 0.5 : 0.125);
    }

    /** ステーションの上で待つ番: 今上にいる仲間がいればその仲間（入れ替わらないように）、いなければ UUID の一番小さい仲間。 */
    @Nullable
    private RuinAndroid dockKeeper(ServerLevel level) {
        Vec3 dock = Vec3.atBottomCenterOf(homeAddress.pos().above());
        RuinAndroid best = null;
        for (RuinAndroid a : idlePeers(level)) {
            if (a.onDock(dock)) {
                return a;
            }
            if (best == null || a.getUUID().compareTo(best.getUUID()) < 0) {
                best = a;
            }
        }
        return best;
    }

    /** ステーションの上を使いたい仲間（充電・修理に戻ってくる、上で充電・印刷中）。いなければ null。 */
    @Nullable
    private RuinAndroid dockNeeder(ServerLevel level) {
        Vec3 dock = Vec3.atBottomCenterOf(homeAddress.pos().above());
        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, new AABB(dock, dock).inflate(32),
                a -> a != this && a.isAlive() && a.guard && homeAddress.equals(a.homeAddress))) {
            int s = a.state();
            if (!a.printed() || s == STATE_LOW_POWER || s == STATE_RETREAT || s == STATE_CHARGING) {
                return a;
            }
        }
        return null;
    }

    /** 仲間に知らせる（短い電子音と音符。相手がいれば、互いに向き合う）。 */
    void chirp(ServerLevel level, @Nullable RuinAndroid other, float pitch) {
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, pitch);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.NOTE, getX(), getY() + getBbHeight() + 0.4, getZ(), 1, 0, 0, 0,
                pitch / 2);
        if (other != null) {
            getLookControl().setLookAt(other, 60, 60);
            other.getLookControl().setLookAt(this, 60, 60);
        }
    }

    /**
     * 充電切れのとき: 印刷台の上へ歩いて戻り（ゆっくり）、着いたら充電する。満タンになったら戦いに戻る。
     * 印刷台がない（または遠すぎる）ときは、その場で充電する。
     */
    /** 紐づけた待機ドック（0.26.0。なければ null）。 */
    @Nullable
    public BlockPos standbyDock() {
        return standbyDock;
    }

    public void setStandbyDock(@Nullable BlockPos pos) {
        standbyDock = pos == null ? null : pos.immutable();
        standbyCooldown = 0;
    }

    /** たどり着けずにあきらめるまでの tick と、あきらめたあと次に戻ろうとするまでの tick。 */
    static final int STANDBY_GIVE_UP = 600, STANDBY_COOLDOWN = 1200;

    /** 待機ドックへ戻ってよいか: 持ち場で待つ護衛で、戦っていない・仕事がない・充電や修理に戻っていない・最近打たれていない。 */
    boolean standbyFree() {
        // 夜の立ち寝は GuardGoal.stop() で解除する。ここで眠りを除外すると、有効なドックがあっても朝まで起きられない。
        return standbyDock != null && guard && printed() && active() && mode == MODE_GUARD && getTarget() == null && !busy()
                && state() == STATE_IDLE && standbyCooldown <= 0 && tickCount - getLastHurtByMobTimestamp() > 100;
    }

    /** 紐づけたドック（読み込まれていて、この体と紐づいていて、持ち場の範囲にある。ドックが壊された・ほかの体と紐づけ直されたら紐づけを消す）。 */
    @Nullable
    StandbyDockBlockEntity standbyDock(ServerLevel level) {
        if (standbyDock == null || !LoadedChunks.at(level, standbyDock)) return null;
        if (level.getBlockEntity(standbyDock) instanceof StandbyDockBlockEntity d && getUUID().equals(d.linked())) {
            Vec3 anchor = guardAnchor();
            return anchor == null || anchor.distanceToSqr(d.stand()) <= guardRange() * guardRange() ? d : null;
        }
        standbyDock = null;
        return null;
    }

    /**
     * 待機ドック（0.26.0）: 手の空いた護衛は紐づけたドックへ戻り、台の上の中心で、ドックの向きを向いて立つ（持ち場の番やまわりを見回すのはやめる）。
     * ドックに電力があれば、ステーションの半分の速さで充電する。敵が来る・仕事ができる・充電や修理に戻るときは、ほかの動きに譲る。
     * たどり着けなければ {@link #STANDBY_GIVE_UP} tick であきらめ、しばらく戻ろうとしない。
     */
    private final class StandbyGoal extends Goal {
        private int travel;

        StandbyGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (standbyCooldown > 0) {
                standbyCooldown -= 2;                     // 目標の選び直しは2 tick ごと
                return false;
            }
            return tickCount % 20 < 2 && standbyFree() && level() instanceof ServerLevel level && standbyDock(level) != null;
        }

        @Override
        public boolean canContinueToUse() {
            return standbyFree() && (tickCount % 20 >= 2 || level() instanceof ServerLevel level && standbyDock(level) != null);
        }

        @Override
        public void start() {
            travel = 0;
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (!(level() instanceof ServerLevel level) || standbyDock == null
                    || !(LoadedChunks.blockEntity(level, standbyDock) instanceof StandbyDockBlockEntity dock)) {
                return;
            }
            Vec3 c = dock.stand();
            boolean on = Math.abs(getX() - c.x) < 0.5 && Math.abs(getZ() - c.z) < 0.5 && Math.abs(getY() - c.y) < 0.3;
            if (!on) {
                if (++travel > STANDBY_GIVE_UP) {
                    standbyCooldown = STANDBY_COOLDOWN;
                    return;
                }
                if (travel % 10 == 1) {
                    getNavigation().moveTo(c.x, c.y, c.z, 0.8);
                }
                return;
            }
            travel = 0;
            getNavigation().stop();
            Vec3 dv = c.subtract(position()).multiply(1, 0, 1);
            if (dv.length() > 0.04) {
                setDeltaMovement(dv.x * 0.3, getDeltaMovement().y, dv.z * 0.3);
            } else {
                setPos(c.x, getY(), c.z);
            }
            net.minecraft.core.Direction facing = dock.getBlockState().getValue(StandbyDockBlock.FACING);
            float yaw = facing.toYRot();
            setYRot(yaw);
            setYBodyRot(yaw);
            setYHeadRot(yaw);
            getLookControl().setLookAt(c.x + facing.getStepX() * 4, getEyeY(), c.z + facing.getStepZ() * 4);
            int rate = PackBalance.value(ServerConfig.DOCK_CHARGE_PER_TICK) / 2;
            if (rate > 0 && charge() < maxCharge() && dock.drawCharge(AndroidStationBlockEntity.FE_PER_CHARGE_TICK / 2)) {
                addCharge(rate);
                if (tickCount % 40 == 0) {
                    sparks(level, position().add(0, 0.2, 0), 2, 0.3);
                }
            }
        }
    }

    /** 力を貸している相手（合技を呼びかけた大鎌型）。保存しない: 読み込み直したら、合技はなかったことになる。 */
    @Nullable
    private ScytheAndroid assisting;

    /** 合技に力を貸せるか: 戦えるか手の空いた護衛で、充電が足り、作業・昼寝・プログラムの最中でない。 */
    boolean canAssist() {
        return isAlive() && guard && active() && !isWorking() && !napping() && mode != MODE_PROGRAM && !isPassenger() && charge() > COST_ASSIST
                && (assisting == null || !assisting.gathersAssist(this)) && (state() == STATE_IDLE || getTarget() != null && getTarget().isAlive());
    }

    void assist(ScytheAndroid leader) {
        assisting = leader;
    }

    /** 力を貸す構えに入っているか。 */
    boolean assists(ScytheAndroid leader) {
        return isAlive() && assisting == leader && state() == STATE_ASSIST;
    }

    /** 合技に力を貸す。今の技を出し切ってから構え、合技が終わるか取りやめになったら、すぐ元の行動へ戻る。 */
    private final class AssistGoal extends Goal {
        AssistGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return assisting != null && active() && state() == STATE_IDLE && assisting.gathersAssist(RuinAndroid.this);
        }

        @Override
        public boolean canContinueToUse() {
            return assisting != null && state() == STATE_ASSIST && assisting.gathersAssist(RuinAndroid.this);
        }

        @Override
        public void start() {
            getNavigation().stop();
            setState(STATE_ASSIST);
        }

        @Override
        public void stop() {
            assisting = null;
            if (state() == STATE_ASSIST) setState(STATE_IDLE);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            Vec3 at = assisting.assistFocus();
            getNavigation().stop();
            getLookControl().setLookAt(at.x, at.y, at.z, 30, 60);
            float yaw = Mth.approachDegrees(yBodyRot, (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90, 20);
            setYRot(yaw);
            yBodyRot = yaw;
        }
    }

    private final class PowerGoal extends Goal {
        PowerGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            // 採掘場の底からは歩いて帰れない。先に AndroidMiningGoal で外へ出る。
            if (printed() && mining.mustClimb()) return false;
            return !printed() || state() == STATE_LOW_POWER || state() == STATE_RETREAT || state() == STATE_SOLAR_FOLD
                    || charging(state());
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (!printed() || !(level() instanceof ServerLevel level)) {
                return;
            }
            BlockPos home = home();
            if (state() == STATE_LOW_POWER) {
                // 充電器を持った持ち主のほうがステーションより近いか、ステーションが遠すぎれば、持ち主のそばで充電する
                // （追従中は遠くの持ち主へも、ほかのときは近くにいれば）
                Player p = nearbyOwner();
                double dock = home == null ? Double.MAX_VALUE : Math.sqrt(Vec3.atBottomCenterOf(home.above()).distanceToSqr(position()));
                boolean near = guard && mode == MODE_FOLLOW || p != null && distanceTo(p) < CHARGER_NEAR;
                if (p != null && near && (dock > DOCK_RANGE || distanceTo(p) < dock) && !AndroidChargerItem.find(p).isEmpty()) {
                    setState(STATE_CHARGING_FOLLOW);
                    return;
                }
            }
            if (state() == STATE_CHARGING_FOLLOW) {
                followCharge(level);
                return;
            }
            if (state() == STATE_SOLAR_FOLD) {
                getNavigation().stop();
                if (stateTicks >= FOLD_TICKS) {
                    setState(STATE_IDLE);
                }
                return;
            }
            if (state() == STATE_LOW_POWER && isInWater() && getY() < floatY() - 0.6 && hasWaterSurface()) {
                // 水の中で充電切れ: 浮き輪を出して、まず一気に水面まで浮かび上がる
                getNavigation().stop();
                Vec3 v = getDeltaMovement();
                setDeltaMovement(v.x * 0.5, 0.3, v.z * 0.5);
                return;
            }
            if (state() == STATE_LOW_POWER || state() == STATE_RETREAT) {
                BlockPos h = home;
                Vec3 dock = h == null ? null : Vec3.atBottomCenterOf(h.above());
                if (state() == STATE_RETREAT && dock != null && dock.distanceToSqr(position()) > 96 * 96) {
                    // 遠すぎる（別の場所にいる）ときは戻らず、しばらく（30秒）戻ろうとしない
                    retreatCooldown = 600;
                    setState(STATE_IDLE);
                    return;
                }
                // 充電切れで、ステーション（印刷台）が遠すぎれば戻らずにその場で充電する。体力で戻るときは遠くからでも戻る
                double range = state() == STATE_RETREAT ? 96 : DOCK_RANGE;
                // ステーションの上でほかのアンドロイドが充電中なら、そばで待って、どいたら交代で乗る（待つ間は座り込まない）
                boolean taken = guard && h != null && dockTaken(level, h);
                if (dock == null || PackBalance.value(ServerConfig.DOCK_CHARGE_PER_TICK) == 0 && state() == STATE_LOW_POWER
                        || dock.distanceToSqr(position()) > range * range || stateTicks > (guard ? 1200 : 400) && !taken) {
                    if (isInWater()) {
                        chargeFromWater(level);                   // 水の中: 陸へ上がるか、水面で充電する
                        return;
                    }
                    getNavigation().stop();
                    setState(sunlit(level) ? STATE_SOLAR : STATE_RESTING);
                    playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charge_start"), 0.6F, 1.2F);
                    return;
                }
                if (taken && dock.distanceToSqr(position()) < WAIT_RADIUS * WAIT_RADIUS) {
                    getNavigation().stop();
                    getLookControl().setLookAt(dock.x, dock.y + 1, dock.z);
                    return;
                }
                if (!taken && onDock(dock)) {
                    getNavigation().stop();
                    setState(STATE_CHARGING);
                    playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charge_start"), 0.6F, 1.4F);
                    // 「ありがとう」: 譲ってくれた仲間がそばにいれば、そちらを向いて返す
                    if (guard) {
                        for (RuinAndroid a : level.getEntitiesOfClass(RuinAndroid.class, getBoundingBox().inflate(4),
                                a -> a != RuinAndroid.this && a.isAlive() && a.guard && h.equals(a.home()) && a.yielding)) {
                            chirp(level, a, 1.3F);
                            break;
                        }
                    }
                    return;
                }
                if (stateTicks % 10 == 1) {
                    approachDock(dock, 0.75);
                }
            } else if (charging(state())) {
                getNavigation().stop();
                int s = state();
                if (s == STATE_SEABED_REST) {
                    Vec3 v = getDeltaMovement();
                    setDeltaMovement(v.x * 0.5, -0.05, v.z * 0.5);  // 水の底に座ったまま
                } else if (isInWater() && s != STATE_CHARGING_FOLLOW && s != STATE_CHARGING) {
                    holdAtSurface();                              // 水上で充電中: 水面に浮かんだまま
                }
                if (s == STATE_CHARGING && home != null) {
                    // ステーション（印刷台）の真上の中心へ寄る
                    Vec3 c = Vec3.atBottomCenterOf(home.above());
                    if (!onDock(c)) {
                        setState(charge() == 0 ? STATE_LOW_POWER : STATE_RETREAT);
                        return;
                    }
                    Vec3 dv = c.subtract(position()).multiply(1, 0, 1);
                    if (dv.length() > 0.04) {
                        setDeltaMovement(dv.x * 0.3, getDeltaMovement().y, dv.z * 0.3);
                    } else {
                        setPos(c.x, getY(), c.z);
                    }
                }
                // 外で充電中に日が沈んだり屋根の下に入ったら座る（水上ならあお向けに浮かぶ）。休んでいて日が出たらパネルを広げる
                if (s != STATE_CHARGING && s != STATE_CHARGING_FOLLOW && stateTicks % 40 == 0) {
                    boolean sun = sunlit(level);
                    if (s == STATE_SOLAR && !sun) {
                        s = isInWater() ? STATE_FLOAT_REST : STATE_RESTING;
                        setState(s);
                    } else if ((s == STATE_RESTING || s == STATE_FLOAT_REST) && sun) {
                        setState(STATE_SOLAR);
                        s = STATE_SOLAR;
                    }
                }
                int rate = PackBalance.value(s == STATE_CHARGING ? ServerConfig.DOCK_CHARGE_PER_TICK
                        : s == STATE_SOLAR ? ServerConfig.SOLAR_CHARGE_PER_TICK : ServerConfig.REST_CHARGE_PER_TICK);
                if (s == STATE_CHARGING && guard && stateTicks % 10 == 0 && home != null
                        && level.getBlockEntity(home) instanceof AndroidStationBlockEntity dock) {
                    dock.refill(RuinAndroid.this);
                }
                if (s == STATE_CHARGING && rate == 0 && charge() < maxCharge() && (!guard || getHealth() >= getMaxHealth())) {
                    setState(STATE_LOW_POWER);
                    return;
                }
                if (s == STATE_CHARGING && guard && !(home != null && level.getBlockEntity(home) instanceof AndroidStationBlockEntity)) {
                    // ステーションがなくなった（壊された・持ち場を外れた）: その場で自分で充電する（ステーションの上で止まったままにしない）
                    setState(sunlit(level) ? STATE_SOLAR : STATE_RESTING);
                    return;
                }
                if (s == STATE_CHARGING && guard && (rate > 0 || getHealth() < getMaxHealth())) {
                    // 護衛はステーションの電力で充電し、体力も直す（電力が足りなければ待つ）
                    if (!(level.getBlockEntity(home) instanceof AndroidStationBlockEntity station
                            && station.drawCharge(AndroidStationBlockEntity.FE_PER_CHARGE_TICK))) {
                        rate = 0;
                        setStall(STALL_NO_POWER);           // ステーションの電力が足りず、充電が進まない
                    } else if (stateTicks % (station.hasPrintUnit() ? 2 : 4) == 0 && getHealth() < getMaxHealth()) {
                        heal(1);                     // 工場式印刷ユニットがあれば2倍速く直す
                    }
                }
                addCharge(rate);
                if (stateTicks % 8 == 0) {
                    sparks(level, position().add(0, s == STATE_SOLAR ? 2.2 : 0.2, 0), 2, 0.3);
                }
                boolean healed = !(guard && s == STATE_CHARGING) || getHealth() >= getMaxHealth();
                if (charge() >= maxCharge() && healed) {
                    // ソーラーのときは、パネルをたたんでから戦いに戻る
                    setState(s == STATE_SOLAR ? STATE_SOLAR_FOLD : STATE_IDLE);
                    playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charged"), 0.7F, 1.9F);
                }
            }
        }

        /**
         * 水の中で充電切れ: 近くに陸があれば陸へ上がる（上がったら、ふつうにその場で充電する）。なければ水面で充電する。
         * 陸があっても、しばらく（{@link #LAND_GIVE_UP} tick）上がれなければ、あきらめて水面で充電する。
         */
        private void chargeFromWater(ServerLevel level) {
            if (!hasWaterSurface()) {
                // 上に水面がない（天井の下・水中の洞窟）: 浮き輪は出さず、底まで沈んで座って充電する
                getNavigation().stop();
                if (!onGround()) {
                    Vec3 v = getDeltaMovement();
                    setDeltaMovement(v.x * 0.5, -0.15, v.z * 0.5);
                    return;
                }
                setState(STATE_SEABED_REST);
                playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charge_start"), 0.6F, 1.0F);
                return;
            }
            if (stateTicks <= 1) {
                landGaveUp = false;
            }
            if (stateTicks > LAND_GIVE_UP || landGaveUp) {
                landTarget = null;                        // 陸へ行けない（道がない・遠回り）: 水面で充電する
            } else if (landTarget == null || stateTicks % 40 == 1) {
                landTarget = findLand(level);
                if (landTarget != null && !nearlyStraight(landTarget)) {
                    landTarget = null;                    // まっすぐに近い道で行けない陸は、目指さずにあきらめる
                    landGaveUp = true;
                }
            }
            if (landTarget != null) {
                if (stateTicks % 10 == 1) {
                    getNavigation().moveTo(landTarget.getX() + 0.5, landTarget.getY(), landTarget.getZ() + 0.5, 0.75);
                }
                return;
            }
            getNavigation().stop();
            if (getY() < floatY() - 0.15) {
                setDeltaMovement(getDeltaMovement().multiply(0.5, 0, 0.5).add(0, 0.12, 0));   // 水面へ浮かび上がる
                return;
            }
            setState(sunlit(level) ? STATE_SOLAR : STATE_FLOAT_REST);
            playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charge_start"), 0.6F, 1.2F);
        }

        /** その陸へ、まっすぐに近い道で行けるか（道があり、着けて、道のりがまっすぐの距離の1.5倍＋2マスまで）。 */
        private boolean nearlyStraight(BlockPos target) {
            net.minecraft.world.level.pathfinder.Path path = getNavigation().createPath(target, 0);
            if (path == null || !path.canReach()) {
                return false;
            }
            double length = 0;
            for (int i = 1; i < path.getNodeCount(); i++) {
                length += Math.sqrt(path.getNode(i).distanceToSqr(path.getNode(i - 1)));
            }
            return length <= Math.sqrt(target.distToCenterSqr(position())) * 1.5 + 2;
        }

        /** 近くの陸の、立てる場所（水でなく、上の2マスが空いていて、足もとが固い）。一番近いもの（なければ null）。 */
        @Nullable
        private BlockPos findLand(ServerLevel level) {
            int top = (int) Math.floor(floatY()) + 1;
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int dx = -LAND_SEARCH; dx <= LAND_SEARCH; dx++) {
                for (int dz = -LAND_SEARCH; dz <= LAND_SEARCH; dz++) {
                    for (int y = top + 2; y >= top - 2; y--) {
                        p.set(getBlockX() + dx, y, getBlockZ() + dz);
                        if (standable(level, p)) {
                            double d = p.distToCenterSqr(position());
                            if (d < bestDist) {
                                bestDist = d;
                                best = p.immutable();
                            }
                            break;
                        }
                    }
                }
            }
            return best;
        }

        private boolean standable(ServerLevel level, BlockPos p) {
            BlockPos below = p.below();
            return level.getFluidState(p).isEmpty() && !AndroidPathing.blocks(level, p, RuinAndroid.this)
                    && !AndroidPathing.blocks(level, p.above(), RuinAndroid.this) && level.getFluidState(below).isEmpty()
                    && AndroidPathing.blocks(level, below, RuinAndroid.this);
        }

        /** ステーションの上で、ほかのアンドロイドが充電・印刷されているか。 */
        private boolean dockTaken(ServerLevel level, BlockPos station) {
            Vec3 dock = Vec3.atBottomCenterOf(station.above());
            return !level.getEntitiesOfClass(RuinAndroid.class, new AABB(dock, dock).inflate(0.9, 1, 0.9),
                    a -> a != RuinAndroid.this && a.isAlive() && (charging(a.state()) || !a.printed()) && a.onDock(dock)).isEmpty();
        }

        @Nullable
        private Player nearbyOwner() {
            Player p = ownerPlayer();
            return p != null && p.isAlive() && p.distanceToSqr(RuinAndroid.this) < 64 * 64 ? p : null;
        }

        /** 持ち主のそばへ寄って、ついて歩きながら充電器から充電する（5秒で満タン）。 */
        private void followCharge(ServerLevel level) {
            Player p = nearbyOwner();
            ItemStack charger = p == null ? ItemStack.EMPTY : AndroidChargerItem.find(p);
            if (p == null || charger.isEmpty()) {
                // 充電器が切れた・持ち主がいない: ふつうの充電切れに戻る
                setState(STATE_LOW_POWER);
                return;
            }
            entityData.set(CHARGER_LINK, p.getId());
            double d = distanceTo(p);
            AndroidChargerItem.Tier tier = AndroidChargerItem.tierOf(charger);
            // 上の段の充電器ほど、離れたまま充電できる（寄っていくのは届く所まで）
            if (d > Math.max(2.5, tier.range - 1.5)) {
                if (stateTicks % 5 == 0) {
                    getNavigation().moveTo(p, 1.15);
                }
            } else {
                getNavigation().stop();
                getLookControl().setLookAt(p, 30, 30);
            }
            if (d < tier.range) {
                receiveWireless(charger, 1, tier.speed);
                if (stateTicks % 8 == 0) {
                    sparks(level, position().add(0, 1.0, 0), 2, 0.25);
                }
            }
            if (charge() >= maxCharge()) {
                setState(STATE_IDLE);
                playSound(io.github.genichimaruo.singulo.registry.SinguloSounds.get("android.charged"), 0.7F, 1.9F);
            }
        }

        /** 昼で、空が見えていて、雨でないか（ソーラーで充電できるか）。 */
        private boolean sunlit(ServerLevel level) {
            return PackBalance.value(ServerConfig.SOLAR_CHARGE_PER_TICK) > 0 && level.isDay() && !level.isRaining() && level.canSeeSky(blockPosition().above());
        }
    }
}
