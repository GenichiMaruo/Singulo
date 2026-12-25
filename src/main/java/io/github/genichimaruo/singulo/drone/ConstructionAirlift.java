package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.data.PackBalance;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 建設ステーションから作業階への短い便。機体確保から受取まではステーションの空輸枠に現物を預け、
 * 運び終えた分だけ踊り場で護衛の持ち物に移す。ドローンや網には箱の現物を作らない。
 * 途中で読み込み範囲を出たら空荷で帰すので、見えない飛行で壁や未読込の階を飛び越えない。
 */
public final class ConstructionAirlift {
    /** 保存済みの荷物と支払済みの便を復元する際の上限。新規の積載量は capacity() で決める。 */
    public static final int CAPACITY = 16_384;
    private static final int HANDOVER_TICKS = 6;
    private static final int SEARCH_INTERVAL = 20;
    private static final int RETRY_DELAY = 100;
    private static final int MAX_FLIGHT_TICKS = 600;

    @Nullable private DroneNetwork.Flight flight;
    private long nextCall, requested, started;
    private boolean carrying;
    private int dockTicks;

    /** 新規の1便に積める全品目の合計。ダブルハーフの材料2個を必ず一緒に運べるようにする。 */
    public static int capacity() {
        return io.github.genichimaruo.singulo.compat.Legacy.clamp(PackBalance.value(ServerConfig.CONSTRUCTION_FLIGHT_CAPACITY), 2, CAPACITY);
    }

    public boolean inFlight() {
        return flight != null;
    }

    /**
     * 建材を予約している間、建設ステーションから呼ぶ。landing は受け渡し場所の床。
     * 積み下ろしが済んだときに一度だけ true。機体がなければ作業員が自分で運べる。
     */
    public boolean tick(ServerLevel level, BlockPos source, @Nullable UUID owner, BlockPos landing) {
        long now = level.getGameTime();
        // 空輸を無効にしても、既に確保した便は受け渡しまで進める。
        if (flight == null && (now < nextCall || !PackBalance.value(ServerConfig.CONSTRUCTION_AIRLIFT))) return false;
        if (owner == null || source.equals(landing) || !LoadedChunks.at(level, source) || !LoadedChunks.at(level, landing)) {
            cancel(level);
            return false;
        }
        if (flight == null) {
            nextCall = now + SEARCH_INTERVAL;
            if (!level.isInWorldBounds(source.above()) || !level.isInWorldBounds(landing.above())
                    || !DroneRoute.clearAt(level, Vec3.atBottomCenterOf(source.above()))
                    || !DroneRoute.clearAt(level, Vec3.atBottomCenterOf(landing.above()))) return false;
            flight = DroneStationBlockEntity.call(level, source.immutable(), owner, landing.immutable());
            if (flight == null) return false;
            flight.airlift = this;
            flight.stage = DroneNetwork.CONSTRUCTION;
            DroneNetwork.get(level).changed(flight);
            started = now;
            carrying = false;
            dockTicks = 0;
        }
        requested = now;
        if (flight.airlift != this || !owner.equals(flight.owner) || !source.equals(flight.from) || !landing.equals(flight.to)
                || flight.station == null || DroneNetwork.get(level).flight(flight.id) != flight) {
            cancel(level);
            return false;
        }
        if (carrying && dockTicks >= HANDOVER_TICKS) {
            cancel(level);
            return true;
        }
        if (now - started > MAX_FLIGHT_TICKS) abort(DroneNetwork.get(level), now);
        return false;
    }

    boolean carrying() {
        return carrying;
    }

    boolean requested(long now) {
        return now - requested <= SEARCH_INTERVAL;
    }

    void dock(boolean there) {
        dockTicks = there ? dockTicks + 1 : 0;
        if (!carrying && dockTicks >= HANDOVER_TICKS) {
            carrying = true;
            dockTicks = 0;
        }
    }

    /** 中断・段の切り替え。すでに別の仕事へ回った機体には触れない。 */
    public void cancel(ServerLevel level) {
        if (flight != null) release(DroneNetwork.get(level), level.getGameTime());
    }

    void abort(DroneNetwork net, long now) {
        release(net, now);
        nextCall = now + RETRY_DELAY;
    }

    private void release(DroneNetwork net, long now) {
        DroneNetwork.Flight f = flight;
        flight = null;
        if (f != null && f.airlift == this) {
            f.airlift = null;
            if (net.flight(f.id) == f) net.advance(f, DroneNetwork.RETURN, now);
        }
    }
}
