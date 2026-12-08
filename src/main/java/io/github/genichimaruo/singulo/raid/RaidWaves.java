package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * 防衛戦（0.25.0）の波の決まり。ワールドに触れない計算だけを置く（GameTest で確かめる）。
 * <ul>
 *   <li>段階（2〜5）は起動に使った誘引触媒で決まり、1波目の数と、体力・攻撃の基準になる</li>
 *   <li>数で押す: 1波目から群れで来て、波ごとに {@link #PER_WAVE} 体ずつ増え、体力と攻撃は波ごとに {@link #GROWTH_PER_WAVE} ずつ足す（複利にしない）</li>
 *   <li>波は一定の時間ごとに来る（前の波の敵が残っていても）。同時に出ている数には上限があり（近くの人が1人増えるごとに増える）、
 *       超えた分は降りてこない（指揮官だけは必ず来る）</li>
 *   <li>来る方向は 1〜3波は1方向、4〜8波は2方向、9波から3方向</li>
 *   <li>指揮官は {@link #COMMANDER_EVERY} 波ごと</li>
 *   <li>破砕型（大きく速い斧型。守りをほぼ何でも壊す）は2波目から混ざる</li>
 *   <li>警備ドローン: 運び手（アンドロイドを1体ぶら下げて、区画の縁まで運んで降ろす。そのあとは狩り手になる）は2波目から、
 *       狩り手（ビーコンのそばのプレイヤーと守りのアンドロイドを撃つ。いなければビーコンを撃つ）は3波目から</li>
 *   <li>隠し型（射撃・刀・放電・換装）は段階4の {@link #HIDDEN_FROM_STAGE4} 波目、段階5の {@link #HIDDEN_FROM_STAGE5} 波目から少しずつ混ざる</li>
 * </ul>
 * 難しさは数値より、組み合わせと方向で上げる（docs/0.25.0/base-defense.md）。
 */
public final class RaidWaves {
    private RaidWaves() {}

    private static final AndroidKind[] RUIN_KINDS = AndroidKind.ruinKinds();
    private static final AndroidKind[] HIDDEN_KINDS = AndroidKind.hiddenKinds();

    public static final int MIN_STAGE = 2, MAX_STAGE = 5;
    /** 体力と攻撃が1波ごとに増える割合（1波目に足していく。複利にしない）。 */
    public static final double GROWTH_PER_WAVE = 0.12;
    /** 指揮官が来る間隔（波）。 */
    public static final int COMMANDER_EVERY = 5;
    /** 同時に出ていてよい数（1人のとき）と、参加者が1人増えるごとに足す数の既定（設定で変えられる）。 */
    public static final int CONCURRENT_BASE = 64, CONCURRENT_PER_PLAYER = 8;
    /** 1波ごとに増える数。 */
    public static final int PER_WAVE = 5;
    /** 指揮官の体力と攻撃の倍率（その波のふつうの敵に対して）。 */
    public static final double COMMANDER_HEALTH = 3.0, COMMANDER_ATTACK = 1.5;
    /** 部隊の役（降りてくる1体ごと）。 */
    public static final int ROLE_NORMAL = 0, ROLE_COMMANDER = 1, ROLE_BREAKER = 2, ROLE_DRONE = 3, ROLE_BUILDER = 4,
            ROLE_RUNNER = 5, ROLE_ARMORED = 6, ROLE_TUNNELER = 7, ROLE_CLIMBER = 8, ROLE_CHARGER = 9, ROLE_CARRIER = 10;
    /** 破砕型の体力と攻撃の倍率、大きさ（足す値）と速さ（掛ける割合。大きな歩幅で、ふつうの型より速く詰めてくる）。 */
    public static final double BREAKER_HEALTH = 2.5, BREAKER_ATTACK = 1.5, BREAKER_SCALE = 0.35, BREAKER_SPEED = 0.15;
    /** 高脅威の誘引触媒の防衛戦で、部隊の体力と攻撃に掛ける倍率（報酬は loot_table raid/threat_N で増える）。 */
    public static final double THREAT_HEALTH = 1.25, THREAT_ATTACK = 1.15;
    /** 星界の防衛戦（0.26.0）で、高脅威の上にさらに掛ける体力・攻撃の倍率。 */
    public static final double STELLAR_HEALTH = 1.3, STELLAR_ATTACK = 1.2;
    /** 隠し型が混ざり始める波（段階4・5。ほかの段階には出ない）。 */
    public static final int HIDDEN_FROM_STAGE4 = 10, HIDDEN_FROM_STAGE5 = 6;
    /** 指揮官の増援の数（段階に足す）。 */
    public static final int REINFORCE_BASE = 3;

    /** n 波目の破砕型の数（2波目から。3波ごとに1体増え、4体まで）。 */
    public static int breakers(int wave) {
        return wave < 2 ? 0 : Math.min(4, 1 + (wave - 2) / 3);
    }

    /** n 波目の架橋係の数（1波目から1体。4波ごとに1体増え、3体まで）。 */
    public static int builders(int wave) {
        return wave < 1 ? 0 : Math.min(3, 1 + (wave - 1) / 4);
    }

    /** n 波目の狩り手の警備ドローンの数（3波目から。2波ごとに1機増え、4機まで）。 */
    public static int drones(int wave) {
        return wave < 3 ? 0 : Math.min(4, 1 + (wave - 3) / 2);
    }

    /** n 波目の運び手の警備ドローンの数（2波目から。3波ごとに1機増え、4機まで）。1機がアンドロイドを1体運ぶ。 */
    public static int carriers(int wave) {
        return wave < 2 ? 0 : Math.min(4, 1 + (wave - 2) / 3);
    }

    /**
     * n 波目の i 体目の役。指揮官は最後の1体。始めから順に、破砕型・架橋係・運び手・狩り手（同時に出る数の上限で削られるのは、
     * 後ろの番号のふつうの型から。特別な役は先に来る）。
     */
    public static int role(int stage, int wave, int index) {
        if (commander(stage, wave, index)) {
            return ROLE_COMMANDER;
        }
        int total = count(stage, wave) - (commanderWave(wave) ? 1 : 0);
        int b = Math.min(breakers(wave), total);
        int u = Math.min(builders(wave), total - b);
        int c = Math.min(carriers(wave), total - b - u);
        int d = Math.min(drones(wave), total - b - u - c);
        if (index < b) {
            return ROLE_BREAKER;
        }
        if (index < b + u) {
            return ROLE_BUILDER;
        }
        if (index < b + u + c) return ROLE_CARRIER;
        if (index < b + u + c + d) return ROLE_DRONE;
        int slot = index - b - u - c - d;
        int runners = wave < 3 ? 0 : Math.min(7, 1 + (wave - 3) / 2);
        if (slot < runners) return ROLE_RUNNER;
        slot -= runners;
        int armored = wave < 4 ? 0 : Math.min(8, 1 + (wave - 4) / 2);
        if (slot < armored) return ROLE_ARMORED;
        slot -= armored;
        if (wave >= 4 && slot == 0) return ROLE_TUNNELER;
        if (wave >= 5 && slot == 1) return ROLE_CLIMBER;
        if (wave >= 6 && slot == 2) return ROLE_CHARGER;
        return ROLE_NORMAL;
    }

    /** 警備ドローンの強さ（段階2: 1、段階3〜4: 2、段階5: 3）。 */
    public static int droneTier(int stage) {
        int s = clampStage(stage);
        return s <= 2 ? 1 : s <= 4 ? 2 : 3;
    }

    /** 指揮官が呼ぶ増援の数。 */
    public static int reinforcements(int stage) {
        return REINFORCE_BASE + clampStage(stage);
    }

    /** 段階ごとの1波目の数。 */
    public static int baseCount(int stage) {
        return switch (clampStage(stage)) {
            case 2 -> 8;
            case 3 -> 10;
            case 4 -> 12;
            default -> 14;
        };
    }

    /** n 波目（1〜）に降りてくる敵の数（指揮官を含む）。 */
    public static int count(int stage, int wave) {
        long total = baseCount(stage) + PER_WAVE * Math.max(0L, (long) wave - 1) + (commanderWave(wave) ? 1 : 0);
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    public static boolean commanderWave(int wave) {
        return wave > 0 && wave % COMMANDER_EVERY == 0;
    }

    /** 段階ごとの体力の倍率（遺構のアンドロイドのもとの体力に掛ける）。群れで来るので、1体ずつは遺構の守りより弱い。 */
    static double stageHealth(int stage) {
        return switch (clampStage(stage)) {
            case 2 -> 0.6;
            case 3 -> 0.9;
            case 4 -> 1.3;
            default -> 1.8;
        };
    }

    /** 段階ごとの攻撃の倍率。 */
    static double stageAttack(int stage) {
        return switch (clampStage(stage)) {
            case 2 -> 0.7;
            case 3 -> 0.9;
            case 4 -> 1.2;
            default -> 1.5;
        };
    }

    /** その波の体力の倍率（参加者の人数を含む）。 */
    public static double healthFactor(int stage, int wave, int players) {
        double perPlayer = io.github.genichimaruo.singulo.ruin.BossScaling.healthPerPlayer();
        return stageHealth(stage) * growth(wave) * (1 + perPlayer * (Math.max(1, players) - 1)) * strength();
    }

    /** その波の攻撃の倍率。 */
    public static double attackFactor(int stage, int wave) {
        return stageAttack(stage) * growth(wave) * strength();
    }

    static double growth(int wave) {
        return 1 + GROWTH_PER_WAVE * Math.max(0, wave - 1);
    }

    /** 設定 raidStrengthMultiplier。 */
    static double strength() {
        return ServerConfig.SPEC.isLoaded() ? ServerConfig.RAID_STRENGTH_MULTIPLIER.get() : 1.0;
    }

    /**
     * 防衛戦の間、ビーコンのまわり（{@link LureBeaconBlockEntity#DEVICE_RANGE}）で割増なしに動かせる粒子ビーム砲台の数。
     * 護衛のアンドロイド（段階 N で 2N+4 体）が主力で、砲台はその不足を補う想定（docs/0.25.0/base-defense.md）。
     */
    public static int turretAllowance(int stage) {
        return switch (clampStage(stage)) {
            case 2 -> 2;
            case 3 -> 3;
            case 4 -> 4;
            default -> 6;
        };
    }

    /** 防衛戦の間、割増なしに動かせる待ち伏せジャマー塔の数。 */
    public static int jammerAllowance(int stage) {
        return clampStage(stage) >= 5 ? 2 : 1;
    }

    /** 防衛戦の間、割増なしに動かせる対空レーザー塔の数（0.26.0。ドローンは2波目から来て、深い段階ほど多い）。 */
    public static int antiAirAllowance(int stage) {
        return clampStage(stage) >= 4 ? 2 : 1;
    }

    /** 割増なしの数を excess 台超えたときの、消費電力の倍率（1台超えるごとに設定 raidDevicePowerGrowth 倍。既定1.2倍）。 */
    public static double crowding(int excess) {
        if (excess <= 0) return 1;
        double growth = ServerConfig.SPEC.isLoaded() ? ServerConfig.RAID_DEVICE_POWER_GROWTH.get() : 1.2;
        return Math.pow(growth, excess);
    }

    /** 同時に出ていてよい数（設定 raidConcurrentLimit と raidConcurrentPerPlayer。既定は {@link #CONCURRENT_BASE} と {@link #CONCURRENT_PER_PLAYER}）。 */
    public static int concurrent(int players) {
        boolean loaded = ServerConfig.SPEC.isLoaded();
        int base = loaded ? ServerConfig.RAID_CONCURRENT_LIMIT.get() : CONCURRENT_BASE;
        int perPlayer = loaded ? ServerConfig.RAID_CONCURRENT_PER_PLAYER.get() : CONCURRENT_PER_PLAYER;
        return base + perPlayer * (Math.max(1, players) - 1);
    }

    /** n 波目の来る方向の数。 */
    public static int directionCount(int wave) {
        return wave <= 3 ? 1 : wave <= 8 ? 2 : 3;
    }

    /**
     * n 波目の来る方向（度。0 が南、90 が西。Minecraft の向きと同じ）。方向どうしは少なくとも 60 度離す。
     * 波の開始時に決め、予告と降下位置に同じ方向を使う。
     */
    public static List<Float> directions(int wave, RandomSource random) {
        return directions(wave, random, false);
    }

    /** 来る方向。星界の防衛戦は、どの波ももう1方向から来る。 */
    public static List<Float> directions(int wave, RandomSource random, boolean stellar) {
        int n = directionCount(wave) + (stellar ? 1 : 0);
        List<Float> out = new ArrayList<>();
        float base = random.nextFloat() * 360;
        for (int i = 0; i < n; i++) {
            float spread = 360F / n;
            // 等分した扇の中で、まん中から ±(扇の幅/2 - 30) 度だけずらす（隣とは 60 度以上離れる）
            float jitter = (random.nextFloat() * 2 - 1) * Math.max(0, spread / 2 - 30);
            out.add(Mth.wrapDegrees(base + spread * i + jitter));
        }
        return out;
    }

    /**
     * n 波目の i 体目（0〜）の型。ふつうは遺構の印刷台が印刷する型で、1波目は順に、そのあとはでたらめに選ぶ。
     * 段階4・5の深い波では、{@link #hiddenChance} の割合で隠し型（射撃・刀・放電・換装）が混ざる。
     */
    public static AndroidKind kind(int stage, int wave, int index, RandomSource random) {
        if (wave <= 1) {
            return RUIN_KINDS[index % RUIN_KINDS.length];
        }
        double hidden = hiddenChance(stage, wave);
        if (hidden > 0 && !commander(stage, wave, index) && random.nextDouble() < hidden) {
            return HIDDEN_KINDS[random.nextInt(HIDDEN_KINDS.length)];
        }
        return RUIN_KINDS[random.nextInt(RUIN_KINDS.length)];
    }

    /** 隠し型が混ざり始める波（段階4: {@link #HIDDEN_FROM_STAGE4}、段階5: {@link #HIDDEN_FROM_STAGE5}。ほかの段階は出ない）。 */
    public static int hiddenFrom(int stage) {
        return switch (clampStage(stage)) {
            case 4 -> HIDDEN_FROM_STAGE4;
            case 5 -> HIDDEN_FROM_STAGE5;
            default -> Integer.MAX_VALUE;
        };
    }

    /** 1体が隠し型になる割合: 混ざり始める波で 5%、そこから1波ごとに 3% ずつ増え、35% まで。 */
    public static double hiddenChance(int stage, int wave) {
        int from = hiddenFrom(stage);
        return from == Integer.MAX_VALUE || wave < from ? 0 : Math.min(0.35, 0.05 + 0.03 * (wave - from));
    }

    /** n 波目の i 体目が指揮官か（指揮官の波の最後の1体）。 */
    public static boolean commander(int stage, int wave, int index) {
        return commanderWave(wave) && index == count(stage, wave) - 1;
    }

    /** 報酬を引く回数の伸びが止まる波（これより深くても、1波あたりの回数は増えない。指揮官の波の上乗せは続く）。 */
    public static final int REWARD_GROWTH_UNTIL = 15;

    /**
     * n 波目を守り切ったときに出す報酬（段階の報酬表を引く回数。近くの人数を掛ける）。{@link #REWARD_GROWTH_UNTIL} 波までは深い波ほど
     * 多く、指揮官の波で大きく増える（20波までで95回、30波までで約160回）。
     */
    public static int rewardRolls(int wave) {
        return 1 + Math.min(wave, REWARD_GROWTH_UNTIL) / 3 + (commanderWave(wave) ? 3 : 0);
    }

    public static int clampStage(int stage) {
        return Mth.clamp(stage, MIN_STAGE, MAX_STAGE);
    }

    /** 方向（度）の、8方位の名前の番号（0: 南、1: 南西 … 7: 南東）。 */
    public static int compass(float degrees) {
        return Math.floorMod(Math.round(Mth.wrapDegrees(degrees) / 45F), 8);
    }
}
