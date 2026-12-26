package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.List;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * コントローラがつないでいる搬入出ポートの一覧。形を確かめるたびに付け直し、コントローラが壊されたら外す。
 * チャンクの読み込み解除のときは外さない（隣のチャンクのポートに触ると、解除中のチャンクを読み込み直してしまう）。
 */
public final class PortLinks {
    private List<BlockPos> ports = List.of();
    @Nullable
    private BlockPos owner;
    private boolean chunkUnloading;

    /** 見つかったポートにつなぎ直す（形成できていなければ空の一覧を渡す）。変わったら true。 */
    public boolean update(Level level, BlockPos controller, List<BlockPos> found) {
        if (found.equals(ports) && (ports.isEmpty() || controller.equals(owner))) {
            // 同じ位置でも、ポートを壊して置き直すと新しいポートはつながっていない。つながっていないものだけ付け直す
            for (BlockPos p : found) {
                if (LoadedChunks.at(level, p) && level.getBlockEntity(p) instanceof PortBlockEntity port && !controller.equals(port.controllerPos())) {
                    port.link(controller);
                }
            }
            return false;
        }
        unlink(level);
        owner = controller.immutable();
        ports = found.stream().map(BlockPos::immutable).toList();
        for (BlockPos p : ports) {
            if (LoadedChunks.at(level, p) && level.getBlockEntity(p) instanceof PortBlockEntity port) port.link(owner);
        }
        return true;
    }

    public List<BlockPos> ports() {
        return ports;
    }

    /** BlockEntity.onChunkUnloaded から呼ぶ。 */
    public void onChunkUnloaded() {
        chunkUnloading = true;
    }

    /** BlockEntity.setRemoved から呼ぶ。 */
    public void onRemoved(@Nullable Level level) {
        if (level != null && !chunkUnloading) {
            unlink(level);
        }
    }

    private void unlink(Level level) {
        if (owner == null) return;
        for (BlockPos p : ports) {
            // 組み直した際に別のコントローラへ付け替わっていたら、古い接続の後始末で切らない。
            if (LoadedChunks.at(level, p) && level.getBlockEntity(p) instanceof PortBlockEntity port
                    && owner.equals(port.controllerPos())) port.link(null);
        }
    }
}
