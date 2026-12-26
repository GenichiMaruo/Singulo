package io.github.genichimaruo.singulo.camera;

import java.util.Arrays;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** 撮影用の初期設定も、監視カメラの操作盤と同じ経路で同期する。 */
public final class Mv2Feeds {
    private Mv2Feeds() {}

    public static void aim(ServerLevel level, BlockPos camera, int yaw, int pitch) {
        ((CameraBlockEntity) level.getBlockEntity(camera)).aim(yaw, pitch);
    }

    public static void connect(ServerLevel level, BlockPos monitor, BlockPos... cameras) {
        ((SplitMonitorBlockEntity) level.getBlockEntity(monitor)).configure(2,
                Arrays.stream(cameras).map(Optional::of).toList());
    }
}
