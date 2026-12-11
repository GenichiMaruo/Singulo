package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.android.program.Library;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * プログラムを書く画面の手引き（0.24.0）: 関数の引数の名前と分類、メソッド、場所・物を受け取る引数、ひな形。
 * 関数の説明は {@code program.singulo.fn.<名前>}、ひな形の名前と説明は {@code gui.singulo.program.snippet.<id>.title / .desc}。
 */
final class ProgramHelp {
    enum Category { ACTION, QUERY, CONTROL, VALUE }

    record Fn(String name, List<String> params, Category category) {
        String signature() {
            return name + "(" + String.join(", ", params) + ")";
        }
    }

    /** ひな形。place はどこで動かすものか（{@link Library#ANDROID}・{@link Library#CONTROLLER}）。 */
    record Snippet(String id, String code, int place) {
        Snippet(String id, String code) {
            this(id, code, Library.ANDROID);
        }
    }

    static final Map<String, Fn> FUNCTIONS = new LinkedHashMap<>();
    /** 値のメソッド（{@code .} のあとの候補とヒント）。 */
    static final Map<String, Fn> METHODS = new LinkedHashMap<>();
    static final Set<String> KEYWORDS = Set.of("if", "elif", "else", "while", "for", "in", "def", "return", "break", "continue",
            "pass", "and", "or", "not", "True", "False", "None", "global", "is");
    /** 最初の引数に場所を受け取る関数。 */
    static final Set<String> PLACE_FIRST = Set.of("go", "take", "put", "use", "mine", "count_at", "block", "redstone", "point", "mobs",
            "machine", "set_power", "reactor", "set_reactor", "beacon", "order");
    /** モブの属性（{@code .} のあとの候補）。 */
    static final List<String> MOB_ATTRIBUTES = List.of("name", "type", "health", "max_health", "alive", "hostile", "baby", "named",
            "pos", "x", "y", "z");
    /** 知らせ（receive() の結果）の属性。 */
    static final List<String> MESSAGE_ATTRIBUTES = List.of("topic", "data", "sender");
    /** 絞り込みの言葉（mobs() の3番目、matches() の2番目の引数）。 */
    static final List<String> MOB_KINDS = List.of("hostile", "animal", "all");

    /** モブの絞り込みを受け取る引数か。 */
    static boolean filterArgument(String fn, int index) {
        return fn.equals("mobs") && index == 2 || fn.equals("matches") && index == 1;
    }

    static {
        fn(Category.ACTION, "go", "p");
        fn(Category.ACTION, "take", "p", "item", "n");
        fn(Category.ACTION, "put", "p", "item", "n");
        fn(Category.ACTION, "use", "p");
        fn(Category.ACTION, "lever", "p", "on");
        fn(Category.ACTION, "mine", "p");
        fn(Category.ACTION, "wait", "seconds");
        fn(Category.ACTION, "home");
        fn(Category.ACTION, "attack", "mob", "p", "r");
        fn(Category.ACTION, "auto_fight", "on");
        fn(Category.QUERY, "say", "...");
        fn(Category.QUERY, "count", "item");
        fn(Category.QUERY, "count_at", "p", "item");
        fn(Category.QUERY, "free_slots");
        fn(Category.QUERY, "block", "p");
        fn(Category.QUERY, "redstone", "p");
        fn(Category.QUERY, "here");
        fn(Category.QUERY, "station");
        fn(Category.QUERY, "point", "name");
        fn(Category.QUERY, "points");
        fn(Category.QUERY, "is_day");
        fn(Category.QUERY, "time");
        fn(Category.QUERY, "charge");
        fn(Category.QUERY, "health");
        fn(Category.QUERY, "raid_wave");
        fn(Category.QUERY, "raid_core");
        fn(Category.QUERY, "raid_next");
        fn(Category.QUERY, "mobs", "p", "r", "filter");
        fn(Category.QUERY, "matches", "mob", "filter");
        fn(Category.QUERY, "distance", "a", "b");
        fn(Category.QUERY, "send", "topic", "data", "r");
        fn(Category.QUERY, "receive", "topic");
        fn(Category.CONTROL, "machines");
        fn(Category.CONTROL, "machine", "p");
        fn(Category.CONTROL, "power");
        fn(Category.CONTROL, "set_power", "p", "on");
        fn(Category.CONTROL, "reactor", "p");
        fn(Category.CONTROL, "set_reactor", "p", "setting", "value");
        fn(Category.CONTROL, "beacon", "p");
        fn(Category.CONTROL, "emit", "side", "power");
        fn(Category.CONTROL, "order", "console", "item", "n");
        fn(Category.CONTROL, "order_status", "id");
        fn(Category.CONTROL, "broadcast", "topic", "data", "r");
        fn(Category.CONTROL, "set_lamp", "p", "status");
        fn(Category.CONTROL, "set_sign", "p", "text", "status", "line");
        fn(Category.VALUE, "pos", "x", "y", "z");
        fn(Category.VALUE, "range", "start", "stop", "step");
        fn(Category.VALUE, "len", "x");
        fn(Category.VALUE, "str", "x");
        fn(Category.VALUE, "int", "x");
        fn(Category.VALUE, "float", "x");
        fn(Category.VALUE, "bool", "x");
        fn(Category.VALUE, "abs", "x");
        fn(Category.VALUE, "min", "...");
        fn(Category.VALUE, "max", "...");
        fn(Category.VALUE, "round", "x", "digits");
        fn(Category.VALUE, "randint", "a", "b");
        fn(Category.VALUE, "list", "x");
        fn(Category.VALUE, "sorted", "x");
        fn(Category.VALUE, "sum", "x");
        method("append", "x");
        method("pop", "i");
        method("insert", "i", "x");
        method("remove", "x");
        method("index", "x");
        method("clear");
        method("upper");
        method("lower");
        method("strip");
        method("startswith", "s");
        method("endswith", "s");
        method("replace", "old", "new");
        method("split", "sep");
        method("join", "items");
        method("offset", "dx", "dy", "dz");
        for (String d : new String[] {"up", "down", "north", "south", "east", "west"}) {
            method(d, "n");
        }
        if (!FUNCTIONS.keySet().equals(Library.FUNCTIONS.keySet().stream().filter(n -> !n.equals("print"))
                .collect(java.util.stream.Collectors.toSet()))) {
            throw new IllegalStateException("ProgramHelp and Library disagree");
        }
    }

    /** ひな形（場所は p1〜p3。書いてから、ステーションの場所に合わせて名前を変える）。 */
    static final List<Snippet> SNIPPETS = List.of(
            new Snippet("carry", """
                    while True:
                        if count_at("p1") > 0:
                            take("p1")
                            put("p2")
                        wait(5)
                    """),
            new Snippet("furnace", """
                    while True:
                        take("p1", "raw_iron", 16)
                        put("p2", "raw_iron")
                        take("p2", "iron_ingot")
                        put("p3", "iron_ingot")
                        wait(10)
                    """),
            new Snippet("dig", """
                    top = point("p1")
                    for dy in range(5):
                        if not mine(top.down(dy)):
                            say("stopped at", dy)
                            break
                    home()
                    put("p2")
                    """),
            new Snippet("day", """
                    while True:
                        if is_day():
                            go("p1")
                            wait(10)
                        else:
                            home()
                            wait(30)
                    """),
            new Snippet("guard", """
                    post = point("p1")
                    auto_fight(False)
                    while True:
                        go(post.up())
                        for m in mobs(post, 5):
                            attack(m, post, 5)
                        wait(0.5)
                    """),
            new Snippet("team", """
                    post = point("p1")
                    auto_fight(False)
                    while True:
                        go(post.up())
                        enemies = mobs(post, 8, "hostile")
                        if enemies:
                            send("enemy", enemies[0], 32)
                            attack(enemies[0], post, 12)
                        else:
                            msg = receive("enemy")
                            if msg and msg.data.alive:
                                attack(msg.data, msg.pos, 12)
                        wait(0.5)
                    """),
            new Snippet("alarm", """
                    while True:
                        if mobs("p1", 10, "hostile"):
                            lever("p2", True)
                        else:
                            lever("p2", False)
                        wait(1)
                    """),
            new Snippet("signal", """
                    while True:
                        if redstone("p1") > 0:
                            use("p2")
                            wait(2)
                        wait(0.5)
                    """),
            new Snippet("function", """
                    def move(item, n):
                        got = take("p1", item, n)
                        put("p2", item)
                        return got

                    say("moved", move("cobblestone", 64))
                    """),
            // 0.26.0: 公式のひな形（制御ターミナルと、ターミナルの指令を受けるアンドロイド）
            new Snippet("defense_link", """
                    while True:
                        b = beacon()
                        if b and b.active:
                            if b.core < 50:
                                emit("back", 15)
                                broadcast("defend", b.pos)
                            else:
                                emit("back", 8)
                        else:
                            emit("back", 0)
                        wait(2)
                    """, Library.CONTROLLER),
            new Snippet("intercept", """
                    route = points()
                    i = 0
                    auto_fight(False)
                    while True:
                        msg = receive("defend")
                        if msg:
                            go(msg.data)
                            for m in mobs(msg.data, 12, "hostile"):
                                attack(m, msg.data, 16)
                        elif route:
                            go(point(route[i % len(route)]).up())
                            for m in mobs(here(), 6, "hostile"):
                                attack(m, here(), 8)
                            i += 1
                        wait(0.5)
                    """, Library.ANDROID),
            new Snippet("stock", """
                    LOW = 32
                    while True:
                        n = count_at("p1", "iron_ingot")
                        if n < LOW:
                            id = order("p2", "iron_ingot", LOW)
                            if id:
                                say("ordered", id)
                                while order_status(id) == "running":
                                    wait(5)
                        emit("front", min(15, n // 8))
                        wait(10)
                    """, Library.CONTROLLER),
            new Snippet("reactor", """
                    while True:
                        r = reactor("p1")
                        if r:
                            pw = power()
                            if pw.percent > 90:
                                set_reactor("p1", "harvest", True)
                            elif pw.percent < 30:
                                set_reactor("p1", "harvest", False)
                            if r.mass > 4000:
                                emit("all", 15)
                            else:
                                emit("all", 0)
                        wait(5)
                    """, Library.CONTROLLER),
            new Snippet("stalled", """
                    while True:
                        bad = 0
                        for m in machines():
                            if m.stalled:
                                bad += 1
                        emit("all", min(15, bad))
                        wait(5)
                    """, Library.CONTROLLER),
            // 0.27.0: 看板と状態表示灯で、電力と止まった装置を見せる（p1 に看板、p2 に表示灯）
            new Snippet("dashboard", """
                    while True:
                        pw = power()
                        bad = 0
                        for m in machines():
                            if m.stalled:
                                bad += 1
                        if bad > 0:
                            set_sign("p1", "Factory", "warn", str(bad) + " stalled")
                            set_lamp("p2", "warn")
                        elif pw.percent < 20:
                            set_sign("p1", "Factory", "idle", "FE " + str(pw.percent) + "%")
                            set_lamp("p2", "idle")
                        else:
                            set_sign("p1", "Factory", "run", "FE " + str(pw.percent) + "%")
                            set_lamp("p2", "run")
                        wait(2)
                    """, Library.CONTROLLER));

    private ProgramHelp() {}

    private static void fn(Category category, String name, String... params) {
        FUNCTIONS.put(name, new Fn(name, List.of(params), category));
    }

    private static void method(String name, String... params) {
        METHODS.put(name, new Fn(name, List.of(params), Category.VALUE));
    }

    /** 場所を受け取る引数か。 */
    static boolean placeArgument(String fn, int index) {
        return index == 0 && PLACE_FIRST.contains(fn) || fn.equals("attack") && index == 1 || fn.equals("distance");
    }

    /** 物を受け取る引数か。 */
    static boolean itemArgument(String fn, int index) {
        return switch (fn) {
            case "take", "put", "count_at", "order" -> index == 1;
            case "count" -> index == 0;
            default -> false;
        };
    }

    /** 分類ごとの関数（一覧の並び）。 */
    static List<Fn> of(Category category) {
        List<Fn> out = new ArrayList<>();
        for (Fn f : FUNCTIONS.values()) {
            if (f.category() == category) {
                out.add(f);
            }
        }
        return out;
    }
}
