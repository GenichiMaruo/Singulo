package io.github.genichimaruo.singulo.cable;

import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** 網を作り直すときだけ、各導線・配管にその周期の使用量を引き渡す。通常の転送は圧縮した区間単位で集計する。 */
public abstract class MeteredConduitBlockEntity extends CoveredConduitBlockEntity {
    private long lastPeriod = Long.MIN_VALUE;
    private long used;

    protected MeteredConduitBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public final long usedIn(long period) {
        return lastPeriod == period ? used : 0;
    }

    public final void rememberUsage(long period, long amount) {
        lastPeriod = period;
        used = amount;
    }

    /** 分岐を取り除いた後も、使用量の異なる部分をひとつの区間にまとめない。 */
    public final boolean usageBoundary(long period, Map<BlockPos, ? extends MeteredConduitBlockEntity> parts,
                                       List<BlockPos> neighbors) {
        long amount = usedIn(period);
        if (amount == 0) return false;
        for (var pos : neighbors) if (parts.get(pos).usedIn(period) != amount) return true;
        return false;
    }

    /** 両端の分岐は独立した容量を持つ。途中の各ブロックの使用量は等しい。 */
    public static long runUsage(long period, Map<BlockPos, ? extends MeteredConduitBlockEntity> parts, List<BlockPos> run) {
        return run.size() > 2 ? parts.get(run.get(1)).usedIn(period) : 0;
    }

    public static void rememberRun(long period, Map<BlockPos, ? extends MeteredConduitBlockEntity> parts,
                                   List<BlockPos> run, long amount) {
        for (int i = 1; i < run.size() - 1; i++) parts.get(run.get(i)).rememberUsage(period, amount);
    }
}
