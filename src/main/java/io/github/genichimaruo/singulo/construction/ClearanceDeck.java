package io.github.genichimaruo.singulo.construction;

import java.util.Iterator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * 整地の足場を上段から順に張る。進捗の原本は保存される撤去予定と床の所有権。
 * 再読込時は残りの最上段から走査し直すので、張り替えの途中でも未完成の床で作業しない。
 */
final class ClearanceDeck {
    private int top, bottom;
    private Iterator<BlockPos> remaining;
    private boolean ready;

    void reset() {
        remaining = null;
        ready = false;
    }

    int feet() { return ready ? bottom : Integer.MAX_VALUE; }

    boolean prepare(ServerLevel level, ConstructionPlan plan, ConstructionClearance queue, ConstructionStationBlockEntity station) {
        if (remaining == null || top != queue.top()) {
            top = bottom = queue.top();
            ready = false;
            // 真上が地山で塞がれた地下の切羽では、上を先に削りながら2マス分の通路を開く。
            // 通常の整地でも既設の屋根や残すべきブロックの直下は同じ。撤去範囲は広げない。
            if (top > plan.low.getY()) {
                // 切羽の真上が空でも、昇降口だけに天井があると最上段の高さへ出られない。
                var head = plan.shaft.atY(top + 1);
                if (!level.isEmptyBlock(head) || !level.isEmptyBlock(head.relative(plan.back))) bottom = top - 1;
                for (var p : queue.positions()) {
                    if (p.getY() != top) break;
                    if (!level.isEmptyBlock(p.above())) {
                        bottom = top - 1;
                        break;
                    }
                }
            }
            remaining = plan.floor(bottom - 1 - plan.low.getY()).iterator();
        }
        if (ready) return true;
        int placed = 0;
        while (remaining.hasNext()) {
            var pos = remaining.next().immutable();
            boolean empty = level.isEmptyBlock(pos);
            if (!station.layScaffold(level, pos, true)) {
                reset();
                return false;
            }
            if (empty && ++placed == 48) return false;
        }
        ready = station.switchScaffolds(level, bottom - 1);
        return ready;
    }
}
