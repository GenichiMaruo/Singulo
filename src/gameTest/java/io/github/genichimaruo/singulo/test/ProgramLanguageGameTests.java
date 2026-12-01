package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramError;
import io.github.genichimaruo.singulo.android.program.Values;
import io.github.genichimaruo.singulo.android.program.Vm;
import java.util.ArrayList;
import java.util.List;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** アンドロイドのプログラム（0.24.0）の言語: 訳す・動かす・誤りの行・手数の上限・動きを待つ。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ProgramLanguageGameTests {
    private static final String EMPTY = "empty";

    private ProgramLanguageGameTests() {}

    /** say / print の出力を集めるだけの host（wait は待つ）。 */
    private static final class Recorder implements Vm.Host {
        final List<String> out = new ArrayList<>();


        @Override
        public Object call(String name, List<Object> args) {
            switch (name) {
                case "say", "print" -> {
                    out.add(String.join(" ", args.stream().map(Values::str).toList()));
                    return null;
                }
                case "wait" -> {

                    return Vm.PENDING;
                }
                default -> throw new ProgramError("unknown_function", name);
            }
        }
    }

    private static List<String> run(GameTestHelper helper, String source) {
        Recorder host = new Recorder();
        Vm vm = Program.compile(source).start(1);
        for (int i = 0; i < 1000 && vm.state() == Vm.State.RUNNING; i++) {
            vm.run(host, 500);
        }
        if (vm.state() == Vm.State.ERROR) {
            throw new AssertionError("動かしている途中で誤り: " + vm.error().line() + " " + vm.error().key());
        }
        helper.assertTrue(vm.state() == Vm.State.DONE, "終わらない: " + vm.state());
        return host.out;
    }

    private static void expect(GameTestHelper helper, String source, String... lines) {
        List<String> out = run(helper, source);
        helper.assertTrue(out.equals(List.of(lines)), "出力が違う: " + out + " / 期待 " + List.of(lines));
    }

    @GameTest(template = EMPTY)
    public static void programArithmeticAndText(GameTestHelper helper) {
        expect(helper, """
                x = 7
                y = 2
                print(x + y, x - y, x * y, x / y, x // y, x % y, x ** y)
                print(-7 // 2, -7 % 2, 2 ** -1, 1 + 2.5)
                s = "ab" * 3
                print(s, len(s), s.upper(), "b" in s, s[1], s[-1])
                print(str(10) + "!", int("42") + 1, round(2.6), abs(-3))
                print(True + 1, not 0, None is None, 3 != 3.0)
                """,
                "9 5 14 3.5 3 1 49",
                "-4 1 0.5 3.5",
                "ababab 6 ABABAB True b b",
                "10! 43 3 3",
                "2 True True False");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void programControlFlowAndFunctions(GameTestHelper helper) {
        expect(helper, """
                def fib(n):
                    if n < 2:
                        return n
                    return fib(n - 1) + fib(n - 2)

                total = 0
                for i in range(10):
                    if i == 3:
                        continue
                    if i == 8:
                        break
                    total += i
                print(total, fib(10))

                n = 0
                while True:
                    n += 1
                    if n >= 5: break
                print(n)

                items = [3, 1, 2]
                items.append(5)
                items[0] = 9
                items[1] += 10
                print(items, sorted(items), sum(items), max(items), min(4, 2, 8))

                def bump():
                    global counter
                    counter += 1
                counter = 0
                bump()
                bump()
                print(counter)

                p = pos(1, 64, -2)
                print(p, p.y, p.up(2), p.north().x)
                if 1 > 2:
                    print("no")
                elif 2 > 1 and not False:
                    print("elif")
                else:
                    print("else")
                """,
                "25 55",
                "5",
                "[9, 11, 2, 5] [2, 5, 9, 11] 27 11 2",
                "2",
                "pos(1, 64, -2) 64 pos(1, 66, -2) 1",
                "elif");
        helper.succeed();
    }

    private static void compileError(GameTestHelper helper, String source, int line, String key) {
        ProgramError e = Program.check(source);
        helper.assertTrue(e != null, "誤りにならない: " + source);
        helper.assertTrue(e.line() == line && e.key().equals(key), "誤りが違う: " + e.line() + " " + e.key() + " / 期待 " + line + " " + key);
    }

    @GameTest(template = EMPTY)
    public static void programCompileErrorsPointAtTheLine(GameTestHelper helper) {
        compileError(helper, "x = 1\nif x\n    pass\n", 2, "expected");
        compileError(helper, "x = 1\n  y = 2\n", 2, "unexpected_indent");
        compileError(helper, "if True:\npass\n", 2, "expected_indent");
        compileError(helper, "for i in range(3):\n        pass\n    pass\n", 3, "dedent");
        compileError(helper, "say('hi)\n", 1, "unterminated_string");
        compileError(helper, "x = 1\nexplode()\n", 2, "unknown_function");
        compileError(helper, "go()\n", 1, "arg_count");
        compileError(helper, "break\n", 1, "outside_loop");
        compileError(helper, "return 1\n", 1, "outside_function");
        compileError(helper, "x = (1 +\n2\n", 2, "unclosed");
        compileError(helper, "while True:\n    def f():\n        pass\n", 2, "nested_def");
        compileError(helper, "import os\n", 1, "unsupported");
        helper.assertTrue(Program.check("# comment only\n\n") == null, "コメントだけの文が誤りになる");
        helper.succeed();
    }

    private static void runtimeError(GameTestHelper helper, String source, int line, String key) {
        Vm vm = Program.compile(source).start(1);
        vm.run(new Recorder(), 10_000);
        helper.assertTrue(vm.state() == Vm.State.ERROR, "誤りで止まらない: " + source);
        helper.assertTrue(vm.error().line() == line && vm.error().key().equals(key),
                "誤りが違う: " + vm.error().line() + " " + vm.error().key() + " / 期待 " + line + " " + key);
    }

    @GameTest(template = EMPTY)
    public static void programRuntimeErrorsStopAtTheLine(GameTestHelper helper) {
        runtimeError(helper, "x = 1\ny = x / 0\n", 2, "div_zero");
        runtimeError(helper, "print(1)\nprint(nothing)\n", 2, "undefined");
        runtimeError(helper, "a = [1]\nb = a[3]\n", 2, "index_range");
        runtimeError(helper, "x = 'a' - 1\n", 1, "bad_operands");
        runtimeError(helper, "def f(n):\n    return f(n + 1)\nf(0)\n", 2, "too_deep");
        runtimeError(helper, "a = []\nwhile True:\n    a.append(1)\n", 3, "too_big");
        runtimeError(helper, "x = 9223372036854775807\nx += 1\n", 2, "overflow");
        helper.succeed();
    }

    /**
     * 意地悪な書き方でも、サーバーやクライアントを止めず、誤りとして止まる（0.24.0 のレビュー）: 大きな指数のべき乗、
     * あふれる繰り返し、最小の整数の符号反転と絶対値、とても広い range、深い入れ子の式。
     */
    @GameTest(template = EMPTY)
    public static void programHostileInputsFailSafely(GameTestHelper helper) {
        expect(helper, """
                high = 9223372036854775807
                low = -high - 1
                print(randint(high, high) == high, randint(low, low) == low, randint(low, high) != low)
                """, "True True True");
        expect(helper, """
                print((-1) ** (10 ** 18), 1 ** (10 ** 18), 0 ** (10 ** 18), 2 ** 62, (-3) ** 3, 7 ** 0)
                """,
                "1 1 0 4611686018427387904 -27 1");
        runtimeError(helper, "x = 2 ** 64\n", 1, "overflow");
        runtimeError(helper, "x = 3 ** (10 ** 18)\n", 1, "overflow");
        runtimeError(helper, "a = [1, 2] * (2 ** 62)\n", 1, "too_big");
        runtimeError(helper, "s = 'abc' * (2 ** 62 + 2 ** 30)\n", 1, "too_big");
        runtimeError(helper, "m = -9223372036854775807 - 1\ny = -m\n", 2, "overflow");
        runtimeError(helper, "m = -9223372036854775807 - 1\ny = abs(m)\n", 2, "overflow");
        runtimeError(helper, "n = len(range(-2 ** 62, 2 ** 62))\n", 1, "overflow");
        expect(helper, "print(len(range(10)), len(range(10, 0, -3)), len('ab' * 3), len([0] * 1024))\n", "10 4 6 1024");
        compileError(helper, "x = " + "(".repeat(5000) + "1" + ")".repeat(5000) + "\n", 1, "too_nested");
        compileError(helper, "x = " + "-".repeat(5000) + "1\n", 1, "too_nested");
        helper.assertTrue(Program.check("x = " + "(".repeat(50) + "1" + ")".repeat(50) + "\n") == null, "ふつうの深さの入れ子まで誤りになる");
        helper.succeed();
    }

    /** 動きを頼むと待ち、結果を渡すと続く。終わらないループも、手数を使い切ればそこで返る。 */
    @GameTest(template = EMPTY)
    public static void programWaitsForActionsAndYieldsEachTick(GameTestHelper helper) {
        Recorder host = new Recorder();
        Vm vm = Program.compile("print('a')\nwait(1)\nprint('b')\n").start(1);
        helper.assertTrue(vm.run(host, 500) == Vm.State.WAITING && vm.line() == 2, "動きを待たない");
        helper.assertTrue(vm.run(host, 500) == Vm.State.WAITING, "待っている間に先へ進む");
        vm.resume(null);
        helper.assertTrue(vm.run(host, 500) == Vm.State.DONE && host.out.equals(List.of("a", "b")), "続きから動かない: " + host.out);

        Vm loop = Program.compile("n = 0\nwhile True:\n    n += 1\n").start(1);
        helper.assertTrue(loop.run(host, 200) == Vm.State.RUNNING && loop.steps() <= 200, "手数を使い切っても返らない");
        int[] scans = {0};
        Vm survey = Program.compile("mobs('p1')\nmobs('p1')\n").start(1);
        Vm.Host scanner = (name, args) -> { scans[0]++; return null; };
        survey.run(scanner, Vm.TICK_BUDGET);
        helper.assertTrue(scans[0] == 1, "1体が同じ tick に繰り返し探索した");
        survey.run(scanner, Vm.TICK_BUDGET);
        helper.assertTrue(scans[0] == 2, "次の tick に探索を再開しなかった");
        helper.succeed();
    }
}
