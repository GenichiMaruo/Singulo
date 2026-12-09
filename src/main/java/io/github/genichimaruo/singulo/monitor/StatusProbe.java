package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.api.machine.MachineReports;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.PortBlockEntity;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 状態表示灯とホログラム看板（0.26.0）が、取り付けた先の装置の様子を読む。
 * <ul>
 *   <li>装置そのもの（{@link MachineReport.Source}: 機械・誘引ビーコン・制御ターミナルなど）</li>
 *   <li>マルチブロックのコントローラーと、つながっている搬入出ポート（形ができていなければ「未形成」の警告）</li>
 * </ul>
 * ほかの部品からコントローラーを探す（{@link Blueprints#controllerOf}）のは重いので、ここではしない。
 * 読み込まれていない場所は見ない（チャンクを読み込まない）。マルチブロックは、形を確かめる範囲がすべて読み込まれているときだけ見る。
 */
public final class StatusProbe {
    private StatusProbe() {}

    /** 表示灯・看板の4つの状態（と、何もつながっていない）。 */
    public enum Status implements StringRepresentable {
        NONE(0, 0), RUN(9, 3), IDLE(6, 2), STOP(4, 1), WARN(11, 4);

        private final int light;
        private final int signal;

        Status(int light, int signal) {
            this.light = light;
            this.signal = signal;
        }

        /** ブロックの明るさ。 */
        public int light() {
            return light;
        }

        /** コンパレーターへの信号（なし0・停止1・待機2・稼働3・警告4）。 */
        public int signal() {
            return signal;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** 装置の報告の状態を4つにまとめる。止まっていて手を入れたほうがよい状態（電力不足・満杯・未形成など）は警告。 */
        public static Status of(@Nullable MachineReport report) {
            if (report == null) return NONE;
            return switch (report.state()) {
                case RUN -> RUN;
                case IDLE -> IDLE;
                case OFF -> STOP;
                default -> WARN;
            };
        }
    }

    /** target の装置の報告。装置でない・読み込まれていない・確かめられないなら null。 */
    @Nullable
    public static MachineReport read(Level level, BlockPos target) {
        if (!level.isLoaded(target)) return null;
        BlockPos at = target;
        BlockState state = level.getBlockState(at);
        Blueprints.Kind kind = Blueprints.kindOf(state.getBlock());
        if (kind == null && level.getBlockEntity(at) instanceof PortBlockEntity port && port.controllerPos() != null) {
            at = port.controllerPos();
            if (!level.isLoaded(at)) return null;
            state = level.getBlockState(at);
            kind = Blueprints.kindOf(state.getBlock());
            if (kind == null) return null;
        }
        var source = MachineReports.source(level.getBlockEntity(at));
        if (kind != null) {
            if (!areaLoaded(level, at, (int) Math.ceil(Blueprints.menuReach(level, at)) - 8)) return null;
            if (Blueprints.formedSize(level, at, kind) == 0) {
                return MachineReport.simple(MachineReport.State.BROKEN, Component.translatable("gui.singulo.status.not_formed"), 0, 0);
            }
        }
        return source == null ? null : source.report();
    }

    /** at のまわり r ブロックのチャンクがすべて読み込まれているか。 */
    static boolean areaLoaded(Level level, BlockPos at, int r) {
        int minX = SectionPos.blockToSectionCoord(at.getX() - r), maxX = SectionPos.blockToSectionCoord(at.getX() + r);
        int minZ = SectionPos.blockToSectionCoord(at.getZ() - r), maxZ = SectionPos.blockToSectionCoord(at.getZ() + r);
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                if (!level.hasChunk(cx, cz)) return false;
            }
        }
        return true;
    }
}
