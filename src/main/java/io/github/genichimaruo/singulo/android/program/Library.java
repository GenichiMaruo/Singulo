package io.github.genichimaruo.singulo.android.program;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * プログラムで呼べる関数の一覧と、受け取る引数の数（訳すときに確かめる）。
 * host が true のものはアンドロイドか制御ターミナルが行う（{@link Vm.Host}）。action が true のものは時間がかかり、終わるまでプログラムが待つ。
 * where はどこで動かせるか（{@link #ANDROID}・{@link #CONTROLLER}。0.26.0）。ほかの所で呼ぶと、動かしたときに誤り not_here。
 */
public final class Library {
    /** 動かせる所（組み合わせる）。 */
    public static final int ANDROID = 1, CONTROLLER = 2, BOTH = ANDROID | CONTROLLER;

    /** max が -1 なら、いくつでも。 */
    public record Sig(int min, int max, boolean host, boolean action, int where) {
        boolean accepts(int n) {
            return n >= min && (max < 0 || n <= max);
        }

        public boolean availableIn(int place) {
            return (where & place) != 0;
        }
    }

    /** その所で呼べる関数か（値の計算はどこでも）。分からない名前は false。 */
    public static boolean available(String name, int place) {
        Sig sig = FUNCTIONS.get(name);
        return sig != null && sig.availableIn(place);
    }

    public static final Map<String, Sig> FUNCTIONS = new LinkedHashMap<>();

    static {
        // アンドロイドの動き（時間がかかる）
        action("go", 1, 1, ANDROID);
        action("take", 1, 3, ANDROID);
        action("put", 1, 3, ANDROID);
        action("use", 1, 1, ANDROID);
        action("mine", 1, 1, ANDROID);
        action("wait", 1, 1, BOTH);
        action("home", 0, 0, ANDROID);
        action("attack", 1, 3, ANDROID);
        action("lever", 2, 2, ANDROID);
        // アンドロイドと世界を調べる（すぐ終わる）
        host("say", 0, -1, BOTH);
        host("print", 0, -1, BOTH);
        host("count", 0, 1, ANDROID);
        host("count_at", 1, 2, BOTH);
        host("free_slots", 0, 0, ANDROID);
        host("block", 1, 1, BOTH);
        host("redstone", 1, 1, BOTH);
        host("here", 0, 0, BOTH);
        host("station", 0, 0, ANDROID);
        host("point", 1, 1, BOTH);
        host("points", 0, 0, BOTH);
        host("is_day", 0, 0, BOTH);
        host("time", 0, 0, BOTH);
        host("charge", 0, 0, ANDROID);
        host("health", 0, 0, ANDROID);
        host("raid_wave", 0, 0, BOTH);
        host("raid_core", 0, 0, BOTH);
        host("raid_next", 0, 0, BOTH);
        host("mobs", 1, 3, ANDROID);
        host("matches", 2, 2, ANDROID);
        host("distance", 2, 2, BOTH);
        host("auto_fight", 1, 1, ANDROID);
        host("send", 1, 3, ANDROID);
        host("receive", 0, 1, ANDROID);
        // 制御ターミナル（0.26.0）: 範囲の装置・電力・P リアクター・誘引ビーコンを調べ、信号・装置・注文・アンドロイドへの指令を出す
        host("machines", 0, 0, CONTROLLER);
        host("machine", 1, 1, CONTROLLER);
        host("power", 0, 0, CONTROLLER);
        host("set_power", 2, 2, CONTROLLER);
        host("reactor", 1, 1, CONTROLLER);
        host("set_reactor", 3, 3, CONTROLLER);
        host("beacon", 0, 1, CONTROLLER);
        host("emit", 2, 2, CONTROLLER);
        host("order", 3, 3, CONTROLLER);
        host("order_status", 1, 1, CONTROLLER);
        host("broadcast", 1, 3, CONTROLLER);
        // 0.27.0: 状態表示灯とホログラム看板を書く
        host("set_lamp", 2, 2, CONTROLLER);
        host("set_sign", 2, 4, CONTROLLER);
        // 値の計算
        pure("len", 1, 1);
        pure("range", 1, 3);
        pure("str", 0, 1);
        pure("int", 0, 1);
        pure("float", 0, 1);
        pure("bool", 0, 1);
        pure("abs", 1, 1);
        pure("min", 1, -1);
        pure("max", 1, -1);
        pure("round", 1, 2);
        pure("randint", 2, 2);
        pure("pos", 3, 3);
        pure("list", 0, 1);
        pure("sorted", 1, 1);
        pure("sum", 1, 1);
    }

    private Library() {}

    private static void action(String name, int min, int max, int where) {
        FUNCTIONS.put(name, new Sig(min, max, true, true, where));
    }

    private static void host(String name, int min, int max, int where) {
        FUNCTIONS.put(name, new Sig(min, max, true, false, where));
    }

    private static void pure(String name, int min, int max) {
        FUNCTIONS.put(name, new Sig(min, max, false, false, BOTH));
    }
}
