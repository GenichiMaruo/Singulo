package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.android.program.ProgramMemoryPool;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.MinecraftServer;

/** 全次元で共有するコード実行の上限。サーバースレッドでだけ使い、個体を保持しない。 */
final class ProgramServerBudget {
    private static final Map<MinecraftServer, ProgramServerBudget> SERVERS = new WeakHashMap<>();
    final Turns execution = new Turns(32);
    final Turns compilation = new Turns(2);
    final ProgramMemoryPool memory = new ProgramMemoryPool(ProgramMemoryPool.DEFAULT_LIMIT);

    static ProgramServerBudget get(MinecraftServer server) {
        return SERVERS.computeIfAbsent(server, ignored -> new ProgramServerBudget());
    }

    static final class Turns {
        private final int limit;
        private boolean started;
        private int tick, offered, granted, previousDemand, first;

        Turns(int limit) {
            this.limit = limit;
        }

        boolean tryAcquire(int currentTick) {
            if (!started || currentTick != tick) {
                previousDemand = started && currentTick == tick + 1 ? offered : 0;
                // 前の tick で入りきらなかったら、巡回順で次の個体から枠を配る。
                first = previousDemand > limit ? (int) (((long) first + limit) % previousDemand) : 0;
                tick = currentTick;
                started = true;
                offered = 0;
                granted = 0;
            }
            int index = offered++;
            if (granted >= limit || previousDemand > limit && index < previousDemand
                    && Math.floorMod(index - first, previousDemand) >= limit) {
                return false;
            }
            granted++;
            return true;
        }
    }
}
