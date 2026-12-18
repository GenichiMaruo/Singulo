package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.Singulo;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 操作盤からカメラを選択し、監視カメラの向きまたは人工空パネルの投影角と画質を変える。 */
public record CameraSettingsPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll, int quality)
        implements CustomPacketPayload {
    public static final Type<CameraSettingsPayload> TYPE = new Type<>(Singulo.id("camera_settings"));
    public static final StreamCodec<ByteBuf, CameraSettingsPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CameraSettingsPayload::controller,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC).<BlockPos>map(o -> o.orElse(null), Optional::ofNullable),
            CameraSettingsPayload::camera,
            ByteBufCodecs.VAR_INT, CameraSettingsPayload::yaw,
            ByteBufCodecs.VAR_INT, CameraSettingsPayload::pitch,
            ByteBufCodecs.VAR_INT, CameraSettingsPayload::roll,
            ByteBufCodecs.VAR_INT, CameraSettingsPayload::quality,
            CameraSettingsPayload::new);

    public CameraSettingsPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll) {
        this(controller, camera, yaw, pitch, roll, 0);
    }

    @Override
    public Type<CameraSettingsPayload> type() { return TYPE; }

    public static void handle(CameraSettingsPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && !payload.apply(player)) {
                player.sendOverlayMessage(Component.translatable("gui.singulo.camera.rejected"));
            }
        });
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
        ServerLevel level = player.level();
        if (!player.isWithinBlockInteractionRange(controller, 1.0) || !CameraAccess.allowed(level, controller, player)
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
