package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.entity.EntityType;

/** アンドロイドの型（印刷台や設計メモリが、どの型を印刷するか）。並びの位置を保存に使うので、新しい型は最後に足す。 */
public enum AndroidKind {
    BLADE("blade", SinguloEntities.BLADE_ANDROID, Origin.RUIN, 1, 2),
    WHIP("whip", SinguloEntities.WHIP_ANDROID, Origin.RUIN, 1, 2),
    SABER("saber", SinguloEntities.SABER_ANDROID, Origin.RUIN, 1, 2),
    /** 地下アンドロイド研究所の試作機（遺構の印刷台からは出ない。設計メモリは研究所の統括AIが落とす）。 */
    AXE("axe", SinguloEntities.AXE_ANDROID, Origin.PROTOTYPE, 1, 2),
    BIT("bit", SinguloEntities.BIT_ANDROID, Origin.PROTOTYPE, 1, 2),
    /**
     * 射撃型（隠し型）。遺構の印刷台にも、ふつうの研究所の報酬にも出ない。設計メモリは覚醒したファウンドリの隠し報酬で、
     * スポーンエッグと設計メモリはクリエイティブタブにも JEI にも出さない。
     * 珍しい分、バックパックを内蔵し（運べる欄が最初から多い）、充電の満タンが1.5倍。その代わり、印刷の電力が3倍かかる。
     */
    GUNNER("gunner", SinguloEntities.GUNNER_ANDROID, Origin.HIDDEN, 3, 2),
    /**
     * 刀型（隠し型）。設計メモリは覚醒した残響の番人の隠し報酬。スポーンエッグと設計メモリは一覧に出さない。
     * バックパックを内蔵し、充電の満タンが1.5倍。印刷の電力は3倍。
     */
    KATANA("katana", SinguloEntities.KATANA_ANDROID, Origin.HIDDEN, 3, 2),
    /**
     * 放電型（隠し型）。設計メモリは覚醒したエルゴ球の大蛇の隠し報酬。スポーンエッグと設計メモリは一覧に出さない。
     * バックパックを内蔵し、充電の満タンが1.5倍。印刷の電力は3倍。
     */
    SPARK("spark", SinguloEntities.SPARK_ANDROID, Origin.HIDDEN, 3, 2),
    /**
     * 換装型（隠し型）。設計メモリは機体格納庫の保管庫（初めて開けたとき）と、覚醒した九尾の報酬。遺構の印刷台と研究所の試作機には出ない。
     * スポーンエッグと設計メモリは一覧に出さない。バックパックを内蔵し、充電の満タンが1.5倍。印刷の電力は3倍。
     */
    SHIFT("shift", SinguloEntities.SHIFT_ANDROID, Origin.HIDDEN, 3, 3),
    /**
     * 支援型（0.26.0）。設計メモリは拠点防衛戦の報酬（10波目以降で指揮官を倒すと、その防衛戦で1つ）。一覧にも JEI にも出す。
     * 戦わずに仲間を修理・給電し、障壁を張る。救護の背嚢がバックパックを兼ねる。印刷の電力は2倍。武器の改造は修理の量に効く。
     */
    MEDIC("medic", SinguloEntities.MEDIC_ANDROID, Origin.RAID, 2, 2),
    /**
     * 大鎌型。いちばん珍しい型で、設計は最後の記録者の光輪の中に眠っている（光輪から特異点封入台で必ず作れる）。
     * スポーンエッグと設計メモリは一覧に出さない。遺構の印刷台・研究所・拠点防衛戦の部隊のどれにも出ない（自分で作るまで姿を見せない）。
     * バックパックを内蔵し、充電の満タンが1.5倍。印刷の電力は3倍。
     */
    SCYTHE("scythe", SinguloEntities.SCYTHE_ANDROID, Origin.ARCHIVIST, 3, 2);

    /** どこで手に入る型か（遺構の印刷台・研究所の試作機・隠し・拠点防衛戦の報酬・最後の記録者の光輪）。並びの位置は保存に使わない。 */
    public enum Origin { RUIN, PROTOTYPE, HIDDEN, RAID, ARCHIVIST }

    public final String id;
    private final Supplier<? extends EntityType<? extends RuinAndroid>> type;
    public final Origin origin;
    /** 遺構の印刷台が印刷する型か。 */
    public final boolean ruinPrinted;
    /** 組立ステーションで印刷するときの電力の倍率。 */
    public final int printCost;
    /** 改良台で武器を改造できる回数（{@link AndroidUpgrades#WEAPON}）。効き目は型ごとに、その型のクラスが受け持つ。 */
    public final int weaponLevels;

    AndroidKind(String id, Supplier<? extends EntityType<? extends RuinAndroid>> type, Origin origin, int printCost, int weaponLevels) {
        this.weaponLevels = weaponLevels;
        this.id = id;
        this.type = type;
        this.origin = origin;
        this.printCost = printCost;
        this.ruinPrinted = origin == Origin.RUIN;
    }

    /** 遺構の印刷台が印刷する型。 */
    public static AndroidKind[] ruinKinds() {
        return java.util.Arrays.stream(values()).filter(k -> k.origin == Origin.RUIN).toArray(AndroidKind[]::new);
    }

    /** 隠し型（射撃・刀・放電・換装）。 */
    public static AndroidKind[] hiddenKinds() {
        return java.util.Arrays.stream(values()).filter(k -> k.origin == Origin.HIDDEN).toArray(AndroidKind[]::new);
    }

    /** 研究所の試作機の型。 */
    public static AndroidKind[] prototypes() {
        return java.util.Arrays.stream(values()).filter(k -> k.origin == Origin.PROTOTYPE).toArray(AndroidKind[]::new);
    }

    public EntityType<? extends RuinAndroid> type() {
        return type.get();
    }

    /** 愛称（ルミナ・ヴェルナ・ソレイユ・アルマ・ノクス・シエル・ルージュ・エクレール・ルナール・メリス・エクリプス）の翻訳キー。 */
    public String nicknameKey() {
        return "gui.singulo.android.nickname." + id;
    }

    /** この型の設計メモリのアイテムID（singulo:android_memory_blade など）。 */
    public String memoryId() {
        return "android_memory_" + id;
    }

    @Nullable
    public static AndroidKind byId(String id) {
        for (AndroidKind k : values()) {
            if (k.id.equals(id)) {
                return k;
            }
        }
        return null;
    }
}
