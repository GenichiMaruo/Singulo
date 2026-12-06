package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import java.lang.reflect.Field;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 撮影用の時計。撮る間は、ゲーム（クライアントもサーバーも）が見る時刻（Util.timeSource）を、書いたフレームの数で
 * 決まる時刻にすり替え、1 フレームに 1/60 秒ずつ進める。カメラ・アンドロイド・粒・ブラックホールの渦が、どれも
 * 同じ 1/60 秒の刻みで動く（描くのが速くても遅くても、動画の中の動きは変わらない）。サーバーは時刻が来た tick を
 * 回し、撮影係は、その tick が終わってから次のフレームを描く。
 *
 * <p>撮らない間はふつうの時計（実時間）で進む。つかんだ時と放した時に時刻が戻らないよう、ずれを足して続ける。
 */
@EventBusSubscriber(modid = Singulo.MODID)
final class TrailerClock {
    private static final long MS = 1_000_000L;
    private static final long TICK = 50 * MS;
    private static volatile boolean locked;
    private static volatile long virtual;
    private static volatile long offset;
    private static long base;
    private static int steps;
    private static volatile int ticksStarted;
    private static volatile int ticksDone;
    /** サーバーの tick の最中か（サーバーのスレッドと、その tick を始めた実時刻）。 */
    private static volatile boolean inTick;
    private static volatile Thread serverThread;
    private static volatile long tickStartReal;
    private static Field nextTick;
    private static Field delayedTick;
    /** 時計をつかんだときに終わっていたサーバーの tick の数（ここから 3 フレームに 1 つずつ増える）。 */
    private static int serverBase;
    private static boolean installed;
    /** サーバーを待ちきれなかった回数（ふつうは 0）。 */
    static int stalls;

    private TrailerClock() { }

    static void install() {
        if (installed) {
            return;
        }
        installed = true;
        Util.timeSource = TrailerClock::now;
        try {
            nextTick = MinecraftServer.class.getDeclaredField("nextTickTimeNanos");
            nextTick.setAccessible(true);
            delayedTick = MinecraftServer.class.getDeclaredField("delayedTasksMaxNextTickTimeNanos");
            delayedTick.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD cannot see the server tick schedule; frames will not wait for it", ex);
            nextTick = null;
        }
    }

    private static long now() {
        if (!locked) {
            return System.nanoTime() + offset;
        }
        // サーバーの tick の中では、その tick に使った実時間を足して見せる。「時間が残っている間」回すループ
        // （チャンクを捨てる処理など）が、止まった時計では終わらなくなるため。tick の予定と待ちは止まった時計のまま
        if (inTick && Thread.currentThread() == serverThread) {
            return virtual + (System.nanoTime() - tickStartReal);
        }
        return virtual;
    }

    static boolean locked() {
        return locked;
    }

    /**
     * 時計をつかむ。今の時刻のすぐ後のちょうどのミリ秒を始め（base）にし、サーバーの tick とクライアントの tick の
     * 予定を、どちらも base から 50 ミリ秒ごと（3 フレームごと）にそろえる。こうすると、tick のあるフレームでは
     * サーバーが先に tick を回して知らせを送り、クライアントがそれを受け取ってから自分の tick を回して描く。
     * 残りの 2 フレームは tick のちょうど 1/3・2/3 の所を描く。場面を建てた重さでたまったサーバーの遅れも、ここで捨てる。
     */
    static void lock(MinecraftServer server, Object clientTimer) {
        long n = now();
        base = (n / MS + 1) * MS;
        steps = 0;
        virtual = base;
        locked = true;
        stalls = 0;
        long firstTick = base + TICK;
        if (nextTick != null && server != null) {
            // サーバーの予定は、サーバーのスレッドで（tick と tick の間に）書きかえる
            server.submit(() -> {
                try {
                    nextTick.setLong(server, firstTick);
                    if (delayedTick != null) {
                        delayedTick.setLong(server, firstTick);
                    }
                } catch (IllegalAccessException ex) {
                    Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD cannot align the server tick", ex);
                }
            }).join();
        }
        serverBase = ticksDone;                                     // 予定を書きかえた後は、base + 50 ms まで tick しない
        try {
            // クライアントの時計: 前に見た時刻を base に、tick の端数を 0 にする（ほんの少しだけ足して、
            // 3 フレーム目の足し算が 1 にわずかに届かず tick が 1 フレーム遅れる、ということがないように）
            Field last = clientTimer.getClass().getDeclaredField("lastMs");
            Field residual = clientTimer.getClass().getDeclaredField("deltaTickResidual");
            last.setAccessible(true);
            residual.setAccessible(true);
            last.setLong(clientTimer, base / MS);
            residual.setFloat(clientTimer, 1e-3f);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD cannot align the client tick", ex);
        }
    }

    static int steps() {
        return steps;
    }

    static int serverTicks() {
        return ticksDone;
    }

    /** 今のフレームが tick のあるフレームか（base から 3 フレームごと）。 */
    static boolean tickFrame() {
        return steps % 3 == 0;
    }

    /** 1 フレーム（1/60 秒）進める。ミリ秒にそろえる（クライアントの時計はミリ秒で数える）。 */
    static void step(int fps) {
        steps++;
        virtual = base + Math.round(steps * 1000.0 / fps) * MS;
    }

    /** 時計を放す。ここから実時間で、続きの時刻を数える。 */
    static void unlock() {
        offset = virtual - System.nanoTime();
        locked = false;
    }

    /** 今の時刻までに来る tick（つかんでから steps / 3 個）を、サーバーがすべて回し終えるまで待つ（3 秒まで）。 */
    static void awaitServer(MinecraftServer server) {
        if (nextTick == null || server == null) {
            return;
        }
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (System.nanoTime() < deadline) {
            try {
                if (ticksDone >= serverBase + steps / 3 && ticksStarted == ticksDone) {
                    if (tickFrame()) {
                        // tick の知らせ（実体の位置・時刻など）が、クライアントに届いて処理待ちに並ぶまで少し待つ
                        LockSupport.parkNanos(2_000_000L);
                    }
                    return;
                }
            } catch (RuntimeException ex) {
                nextTick = null;
                return;
            }
            LockSupport.parkNanos(20_000L);
        }
        stalls++;
        if (stalls <= 5) {
            long next = -1;
            try {
                next = nextTick.getLong(server);
            } catch (IllegalAccessException ignored) {
                // 下の行で -1 と出る
            }
            Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD server did not catch up: ticks started {} done {}, next tick {} ms after the clock, server thread {}",
                    ticksStarted, ticksDone, (next - virtual) / 1e6, serverThreadState(server));
        }
    }

    private static String serverThreadState(MinecraftServer server) {
        Thread t = server.getRunningThread();
        StringBuilder b = new StringBuilder(t.getState().toString());
        StackTraceElement[] stack = t.getStackTrace();
        for (int i = 0; i < Math.min(14, stack.length); i++) {
            b.append(System.lineSeparator()).append("    at ").append(stack[i]);
        }
        return b.toString();
    }

    @SubscribeEvent
    static void serverTickStart(ServerTickEvent.Pre event) {
        serverThread = Thread.currentThread();
        tickStartReal = System.nanoTime();
        inTick = true;
        ticksStarted++;
    }

    @SubscribeEvent
    static void serverTickEnd(ServerTickEvent.Post event) {
        inTick = false;
        ticksDone++;
    }
}
