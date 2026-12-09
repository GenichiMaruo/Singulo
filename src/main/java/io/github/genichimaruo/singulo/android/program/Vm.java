package io.github.genichimaruo.singulo.android.program;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * プログラムを動かす。{@link #run} は、決まった手数（budget）を使い切るか、アンドロイドの動き（{@link Library.Sig#action()}）を
 * 頼んで待つか、終わるか、誤りで止まるまで進む。動きを頼んだら、終わったときに {@link #resume} で結果を渡すと続きから動く。
 * 変数・リストはこの中だけに持つ（保存しない。ワールドを開き直すと、プログラムは最初から動く）。
 */
public final class Vm {
    /** host が「時間がかかるので、あとで結果を渡す」と返す印。 */
    public static final Object PENDING = new Object();
    /** 呼び出しの深さ・式の途中の値の数・変数の数の上限。 */
    public static final int MAX_FRAMES = 32, MAX_STACK = 256, MAX_VARIABLES = 256;
    // Retained strings (UTF-16 code units), list storage slots, objects and roots. Repeated aliases count once.
    static final int MAX_MEMORY = 131_072;
    private static final int MEMORY_CHECK_INTERVAL = 16_384;
    private static final int MAX_IDLE_RESERVATION_SLACK = 512;
    /** アンドロイドに頼む関数1回の手数。 */
    static final int HOST_COST = 10;
    public static final int TICK_BUDGET = 400;

    public enum State { RUNNING, WAITING, DONE, ERROR }

    /** アンドロイドの側（Library で host のもの）。 */
    public interface Host {
        /** 結果か {@link #PENDING}。誤りは ProgramError を投げる。 */
        Object call(String name, List<Object> args);

        /** 世界の物（モブ）の属性。 */
        default Object attribute(Object target, String name) {
            throw new ProgramError("no_attribute", Values.typeName(target), name);
        }
    }

    private record Frame(Code.Fn fn, int returnPc, Map<String, Object> locals, int stackBase) {}

    private Code code;
    private int finishedLine;
    private int imageReservation;
    private final int memoryLimit;
    private final ProgramMemoryPool pool;
    private final ArrayList<Object> stack = new ArrayList<>();
    private final Deque<Frame> frames = new ArrayDeque<>();
    private final Map<String, Object> globals = new HashMap<>();
    private final java.util.Random random;
    private int pc;
    private State state = State.RUNNING;
    private ProgramError error;
    private long steps;
    private int memoryUntilCheck;
    private int reserved;
    private int tracedSize;
    private int instructionGrowth;
    private final Values.Work work = new Values.Work();
    private boolean traceResult;
    private List<Object> waitingArgs = List.of();

    Vm(Code code, long seed) {
        this(code, seed, MAX_MEMORY);
    }

    Vm(Code code, long seed, int memoryLimit) {
        this(code, seed, memoryLimit, null, 0);
    }

    Vm(Code code, long seed, int memoryLimit, ProgramMemoryPool pool, int imageUnits) {
        this.code = code;
        this.memoryLimit = net.minecraft.util.Mth.clamp(memoryLimit, 1, MAX_MEMORY);
        this.pool = pool;
        this.memoryUntilCheck = Math.min(MEMORY_CHECK_INTERVAL, this.memoryLimit);
        this.random = new java.util.Random(seed);
        if (pool != null && !pool.tryReserve(imageUnits)) throw new ProgramError(1, "too_big");
        this.imageReservation = imageUnits;
    }

    public State state() {
        return state;
    }

    /** 誤りで止まったときの誤り。 */
    public ProgramError error() {
        return error;
    }

    /** 今の（次に動かす）文の行。 */
    public int line() {
        if (code == null) return finishedLine;
        int at = Math.max(0, Math.min(code.size() - 1, state == State.WAITING ? pc - 1 : pc));
        return code.line[at];
    }

    /** これまでに動かした手数。 */
    public long steps() {
        return steps;
    }

    /** 頼んだ動きの結果を渡して、続きから動けるようにする。 */
    public void resume(Object result) {
        if (state != State.WAITING) {
            return;
        }
        waitingArgs = List.of();
        try {
            push(result);
            checkMemory();
            state = State.RUNNING;
        } catch (ProgramError e) {
            fail(e);
        }
    }

    /** 外から止める（誤りとして）。 */
    public void fail(ProgramError e) {
        error = e.at(line());
        state = State.ERROR;
        clearMemory();
    }

    public State run(Host host, int budget) {
        if (state != State.RUNNING) {
            return state;
        }
        try {
            while (budget > 0) {
                instructionGrowth = 0;
                traceResult = false;
                work.reset();
                budget -= step(host);
                if (code == null) break; // A world callback removed the station or android during the instruction.
                budget -= work.extraSteps();
                steps++;
                memoryUntilCheck -= instructionGrowth;
                if (memoryUntilCheck <= 0 || traceResult || state == State.WAITING || state == State.DONE
                        || !reserve(reserved + instructionGrowth)) {
                    budget -= checkMemory() / 256;
                }
                if (state != State.RUNNING) {
                    break;
                }
            }
            if (pool != null && state == State.RUNNING && reserved - tracedSize > MAX_IDLE_RESERVATION_SLACK) checkMemory();
        } catch (ProgramError e) {
            if (code == null) return state;
            error = e.at(instructionLine());
            state = State.ERROR;
        } catch (ArithmeticException e) {
            // 組み込みの計算があふれた（ふつうは ProgramError にしているが、取りこぼしてもサーバーを止めない）
            if (code == null) return state;
            error = new ProgramError(instructionLine(), "overflow");
            state = State.ERROR;
        } catch (StackOverflowError | ClassCastException | IndexOutOfBoundsException | IllegalArgumentException e) {
            if (code == null) return state;
            error = new ProgramError(instructionLine(), "internal");
            state = State.ERROR;
        }
        if (state == State.ERROR || state == State.DONE) clearMemory();
        return state;
    }

    private int instructionLine() {
        return code.line[net.minecraft.util.Mth.clamp(pc - 1, 0, code.size() - 1)];
    }

    /** Abandon a running or suspended program and return its entire allowance. Safe to call twice. */
    public void close() {
        if (state != State.ERROR) state = State.DONE;
        clearMemory();
    }

    private void clearMemory() {
        if (code != null) {
            finishedLine = line();
            code = null;
        }
        stack.clear();
        frames.clear();
        globals.clear();
        waitingArgs = List.of();
        reserve(0);
        if (imageReservation != 0) {
            pool.release(imageReservation);
            imageReservation = 0;
        }
    }

    private Object pop() {
        return stack.remove(stack.size() - 1);
    }

    private void push(Object v) {
        if (stack.size() >= MAX_STACK) {
            throw new ProgramError("too_deep");
        }
        if (v instanceof String text) Values.checkString(text);
        stack.add(v);
        // One root and space for a fresh scalar, including single-character string indexing.
        instructionGrowth += 3;
    }

    /** Amortize tracing by the size of values produced, including capacity retained after list removals. */
    private void result(Object v) {
        push(v);
        instructionGrowth += weight(v);
        if (v instanceof Values.PList list) work.scan(list.items.size());
        if (v instanceof String text) work.scan(text.length() / 8);
        // A host or a conversion can introduce an entire graph in a single operation.
        traceResult = v instanceof Values.PList || v instanceof Values.Message || v instanceof Values.Mob || v instanceof Values.Info;
    }

    private boolean reserve(int amount) {
        if (amount > memoryLimit || pool != null && !pool.resize(reserved, amount)) return false;
        reserved = amount;
        return true;
    }

    private static int weight(Object v) {
        if (v instanceof Values.PList list) return 1 + list.storageSlots;
        if (v instanceof Values.Info info) return 1 + 2 * info.fields().size();
        if (v instanceof String text) return 1 + text.length();
        return 1;
    }

    private int checkMemory() {
        MemoryTrace trace = new MemoryTrace(memoryLimit);
        trace.roots(globals.values());
        trace.roots(stack);
        trace.roots(waitingArgs);
        for (Frame frame : frames) trace.roots(frame.locals.values());
        trace.finish();
        if (!reserve(trace.used)) throw new ProgramError("too_big");
        tracedSize = trace.used;
        // Don't retrace a large, mostly unchanged working set on every instruction as it approaches the limit.
        memoryUntilCheck = Math.min(MEMORY_CHECK_INTERVAL, memoryLimit);
        return trace.used;
    }

    private static final class MemoryTrace {
        final IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        final ArrayDeque<Object> pending = new ArrayDeque<>();
        final int limit;
        int used;

        MemoryTrace(int limit) {
            this.limit = limit;
        }

        void charge(int amount) {
            if (amount > limit - used) throw new ProgramError("too_big");
            used += amount;
        }

        void roots(java.util.Collection<?> roots) {
            charge(roots.size());
            for (Object value : roots) visit(value);
        }

        void visit(Object value) {
            if (value == null || seen.put(value, true) != null) return;
            charge(weight(value));
            if (value instanceof Values.PList || value instanceof Values.Message || value instanceof Values.Info) pending.push(value);
            if (value instanceof Values.Mob mob) visit(mob.type());
        }

        void finish() {
            while (!pending.isEmpty()) {
                Object next = pending.pop();
                if (next instanceof Values.PList list) {
                    for (Object value : list.items) visit(value);
                } else if (next instanceof Values.Info info) {
                    visit(info.type());
                    for (Object value : info.fields().values()) visit(value);
                } else if (next instanceof Values.Message message) {
                    visit(message.topic());
                    visit(message.sender());
                    visit(message.data());
                    visit(message.pos());
                }
            }
        }
    }

    private List<Object> popArgs(int n) {
        List<Object> args = new ArrayList<>(stack.subList(stack.size() - n, stack.size()));
        for (int i = 0; i < n; i++) {
            stack.remove(stack.size() - 1);
        }
        return args;
    }

    /** 1つの命令を動かし、使った手数を返す。 */
    private int step(Host host) {
        int at = pc++;
        int a = code.a[at], b = code.b[at];
        switch (code.op[at]) {
            case Code.CONST -> {
                push(code.consts[a]);
                instructionGrowth += weight(code.consts[a]);
            }
            case Code.LOAD -> push(load(code.names[a]));
            case Code.STORE -> store(code.names[a], pop(), b == 1);
            case Code.POP -> pop();
            case Code.BIN -> {
                Object r = pop(), l = pop();
                result(Values.binary(a, l, r, work));
            }
            case Code.NEG -> push(Values.negate(pop()));
            case Code.PLUS -> {
                Object v = pop();
                if (!Values.isNumber(v)) {
                    throw new ProgramError("bad_operand", "+", Values.typeName(v));
                }
                push(v instanceof Boolean ? Values.asLong(v) : v);
            }
            case Code.NOT -> push(!Values.truthy(pop()));
            case Code.JUMP -> pc = a;
            case Code.JF -> {
                if (!Values.truthy(pop())) {
                    pc = a;
                }
            }
            case Code.JF_KEEP -> {
                if (!Values.truthy(stack.get(stack.size() - 1))) {
                    pc = a;
                } else {
                    pop();
                }
            }
            case Code.JT_KEEP -> {
                if (Values.truthy(stack.get(stack.size() - 1))) {
                    pc = a;
                } else {
                    pop();
                }
            }
            case Code.CALL -> {
                return call(host, code.names[a], b);
            }
            case Code.METHOD -> {
                List<Object> args = popArgs(b);
                Object self = pop();
                result(Builtins.method(self, code.names[a], args, work));
            }
            case Code.ATTR -> {
                Object v = pop();
                if (v instanceof Values.Mob) {
                    result(host.attribute(v, code.names[a]));
                    return HOST_COST;
                }
                push(Builtins.attribute(v, code.names[a]));
            }
            case Code.INDEX -> {
                Object i = pop(), v = pop();
                push(Values.index(v, i));
            }
            case Code.SET_INDEX -> {
                Object v = pop(), i = pop(), target = pop();
                Values.setIndex(target, i, v);
            }
            case Code.DUP2 -> {
                Object y = stack.get(stack.size() - 1), x = stack.get(stack.size() - 2);
                push(x);
                push(y);
            }
            case Code.LIST -> result(new Values.PList(popArgs(a)));
            case Code.LEN -> push(Values.length(pop()));
            case Code.RET -> {
                Object v = pop();
                Frame f = frames.pop();
                while (stack.size() > f.stackBase) {
                    stack.remove(stack.size() - 1);
                }
                pc = f.returnPc;
                push(v);
            }
            case Code.HALT -> {
                pc = at;
                state = State.DONE;
            }
            default -> throw new ProgramError("internal");
        }
        return 1;
    }

    private int call(Host host, String name, int argc) {
        List<Object> args = popArgs(argc);
        Code.Fn fn = code.functions.get(name);
        if (fn != null) {
            if (frames.size() >= MAX_FRAMES) {
                throw new ProgramError("too_deep");
            }
            Map<String, Object> locals = new HashMap<>();
            for (int i = 0; i < fn.params().length; i++) {
                locals.put(fn.params()[i], args.get(i));
            }
            frames.push(new Frame(fn, pc, locals, stack.size()));
            pc = fn.entry();
            return 1;
        }
        Library.Sig sig = Library.FUNCTIONS.get(name);
        if (sig == null) {
            throw new ProgramError("unknown_function", name);
        }
        if (!sig.host()) {
            result(Builtins.call(name, args, random, work));
            return 1;
        }
        Object r = host.call(name, args);
        if (code == null) return HOST_COST;
        if (r == PENDING) {
            waitingArgs = args;
            state = State.WAITING;
        } else {
            result(r);
        }
        // A spatial or inventory query can inspect thousands of entries. Yield before the next one.
        return switch (name) {
            case "mobs", "send", "count_at", "machines", "machine", "power", "broadcast", "order", "beacon" -> TICK_BUDGET;
            default -> HOST_COST;
        };
    }

    private Object load(String name) {
        Frame f = frames.peek();
        if (f != null && f.locals.containsKey(name)) {
            return f.locals.get(name);
        }
        if (globals.containsKey(name)) {
            return globals.get(name);
        }
        throw new ProgramError("undefined", name);
    }

    private void store(String name, Object v, boolean global) {
        Frame f = frames.peek();
        Map<String, Object> scope = f == null || global ? globals : f.locals;
        if (!scope.containsKey(name) && scope.size() >= MAX_VARIABLES) {
            throw new ProgramError("too_big");
        }
        scope.put(name, v);
    }

    /** 変数を読む（試験用）。 */
    Object global(String name) {
        return globals.get(name);
    }

    /** 見張りに出す変数の行の数と、1行の長さの上限。 */
    public static final int WATCH_LINES = 16, WATCH_CHARS = 72;

    /**
     * 変数の見張り（0.26.0。書く画面の「変数」）: 関数の中ならその関数の変数（頭に「.」）、続けて外側の変数を、名前の順に
     * 「名前 = 値」で返す。行の数と長さは切り詰める（長いリストも、写さずに数だけ読む）。
     */
    public List<String> watch() {
        List<String> out = new ArrayList<>();
        if (code == null) return out;
        Frame f = frames.peek();
        if (f != null) watchScope(f.locals, ".", out);
        watchScope(globals, "", out);
        return out;
    }

    private static void watchScope(Map<String, Object> scope, String prefix, List<String> out) {
        List<String> names = new ArrayList<>(scope.keySet());
        java.util.Collections.sort(names);
        for (String name : names) {
            if (out.size() >= WATCH_LINES) return;
            Object v = scope.get(name);
            String text;
            if (v instanceof Values.PList list && list.items.size() > 8) {
                text = "[" + list.items.size() + " items]";
            } else if (v instanceof String s && s.length() > WATCH_CHARS) {
                text = Values.repr(s.substring(0, WATCH_CHARS));
            } else {
                text = Values.repr(v);
            }
            String line = prefix + name + " = " + text;
            out.add(line.length() > WATCH_CHARS ? line.substring(0, WATCH_CHARS - 1) + "…" : line);
        }
    }
}
