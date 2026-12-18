package io.github.genichimaruo.singulo.camera;

import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.FriendlyByteBuf;

/** 操作盤からカメラを選択し、監視カメラの向きまたは人工空パネルの投影角と画質を変える。 */
public record CameraSettingsPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll, int quality) {

    public CameraSettingsPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll) {
        this(controller, camera, yaw, pitch, roll, 0);
    }


    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(controller); buf.writeBoolean(camera != null); if (camera != null) buf.writeBlockPos(camera);
        buf.writeVarInt(yaw); buf.writeVarInt(pitch); buf.writeVarInt(roll); buf.writeVarInt(quality);
    }

    public static CameraSettingsPayload decode(FriendlyByteBuf buf) {
        return new CameraSettingsPayload(buf.readBlockPos(), buf.readBoolean() ? buf.readBlockPos() : null, buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(CameraSettingsPayload payload, ServerPlayer player) {
        if (player == null) return;
        if (!payload.apply(player)) {
            player.displayClientMessage(Component.translatable("gui.singulo.camera.rejected"), true);
        }
    }

    /** 両端とも読み込み済みで操作できる場所かを確認してから変更する。切断時はカメラが無くてもよい。 */
    public boolean apply(ServerPlayer player) {
        boolean applied = apply(player, null);
        if (!applied) CameraPreviewPayload.cancel(player, controller);
        return applied;
    }

    /** プレビューと確定で同じ操作権限・距離・角度の制約を使う。 */
    boolean apply(ServerPlayer player, @Nullable CameraPreviewPayload preview) {
        if (!player.isAlive() || player.isSpectator() || !player.mayBuild()) return false;
        if (yaw < -180 || yaw > 180 || pitch < -90 || pitch > 90 || roll < -180 || roll > 180) return false;
        if (quality < 0 || quality > CameraControllerBlockEntity.MAX_QUALITY) return false;
        ServerLevel level = player.serverLevel();
        if (!player.canReach(controller, 1.0) || !CameraAccess.allowed(level, controller, player)
                || !(level.getBlockEntity(controller) instanceof CameraControllerBlockEntity control)
                || !control.canOperate(player) || !control.canView(player)) return false;
        if (quality != 0 && !control.panoramic()) return false;
        if (camera != null) {
            if (!CameraAccess.allowed(level, camera, player)
                    || !(level.getBlockEntity(camera) instanceof CameraBlockEntity target)
                    || target.panoramic() != control.panoramic() || !target.canOperate(player)
                    || !target.canView(player) || !CameraNetwork.inRange(level, controller, target)) return false;
            if (!target.panoramic() && (yaw < -90 || yaw > 90)) return false;
            if (preview != null) return preview.steer(player, control, target);
            CameraPreviewPayload.finish(player, control, target);
            if (!target.panoramic()) target.aim(yaw, pitch);
        } else {
            CameraPreviewPayload.finish(player, control, null);
        }
        control.configure(camera, yaw, pitch, roll, quality);
        return true;
    }

}
