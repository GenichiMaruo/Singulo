package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.netty.buffer.ByteBuf;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** ドラッグ中はレンズと投影だけを動かす。画質変更と保存は「適用」時に行う。 */
@EventBusSubscriber(modid = Singulo.MODID)
public record CameraPreviewPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll,
                                   boolean refreshOnly)
        implements CustomPacketPayload {
    public static final Type<CameraPreviewPayload> TYPE = new Type<>(Singulo.id("camera_preview"));
    public static final StreamCodec<ByteBuf, CameraPreviewPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CameraPreviewPayload::controller,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC).<BlockPos>map(o -> o.orElse(null), Optional::ofNullable),
            CameraPreviewPayload::camera,
            ByteBufCodecs.VAR_INT, CameraPreviewPayload::yaw,
            ByteBufCodecs.VAR_INT, CameraPreviewPayload::pitch,
            ByteBufCodecs.VAR_INT, CameraPreviewPayload::roll,
            ByteBufCodecs.BOOL, CameraPreviewPayload::refreshOnly,
            CameraPreviewPayload::new);

    public CameraPreviewPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll) {
        this(controller, camera, yaw, pitch, roll, false);
    }

    public CameraPreviewPayload heartbeat() {
        return new CameraPreviewPayload(controller, camera, yaw, pitch, roll, true);
    }

    @Override
    public Type<CameraPreviewPayload> type() { return TYPE; }

    public static void handle(CameraPreviewPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) payload.apply(player);
        });
    }

    public boolean apply(ServerPlayer player) {
        if (camera == null) return cancel(player, controller);
        return new CameraSettingsPayload(controller, camera, yaw, pitch, roll).apply(player, this);
    }

    // サーバースレッドだけで扱う。プレイヤーが画面を開いている間、静止時にも毎秒1回更新する。
    private static final Map<ServerPlayer, Session> ACTIVE = new IdentityHashMap<>();

    private record Session(CameraControllerBlockEntity control, CameraBlockEntity target, int lastTick) {
        void clear() {
            control.preview(null);
            if (!target.isRemoved() && !target.panoramic()) target.preview(null);
        }

        boolean expired(ServerPlayer player) {
            int elapsed = player.level().getServer().getTickCount() - lastTick;
            return player.isRemoved() || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                    || control.isRemoved() || target.isRemoved() || player.level() != control.getLevel()
                    || !control.canOperate(player) || !control.canView(player) || !target.canOperate(player) || !target.canView(player)
                    || !player.isWithinBlockInteractionRange(control.getBlockPos(), 1.0)
                    || !LoadedChunks.at(player.level(), target.getBlockPos()) || elapsed >= 60
                    || (elapsed >= 10 && elapsed % 10 == 0 && !connected(player));
        }

        private boolean connected(ServerPlayer player) {
            var level = player.level();
            return CameraAccess.allowed(level, control.getBlockPos(), player)
                    && CameraAccess.allowed(level, target.getBlockPos(), player)
                    && CameraNetwork.inRange(level, control.getBlockPos(), target);
        }
    }

    boolean steer(ServerPlayer player, CameraControllerBlockEntity control, CameraBlockEntity target) {
        Session previous = ACTIVE.get(player);
        if (previous == null || previous.control != control || previous.target != target) {
            // 別の人が操作した後に、開いたままの画面から届く定期通信で操作を奪い返さない。
            if (refreshOnly) return false;
            finish(player, control, target);
        }
        ACTIVE.put(player, new Session(control, target, player.level().getServer().getTickCount()));
        if (refreshOnly) return true;
        if (target.panoramic()) {
            control.preview(this);
        } else {
            control.preview(new CameraPreviewPayload(controller, camera, 0, 0, 0));
            target.preview(this);
        }
        return true;
    }

    static boolean cancel(ServerPlayer player, BlockPos controller) {
        Session session = ACTIVE.get(player);
        if (session == null || !session.control.getBlockPos().equals(controller)) return false;
        ACTIVE.remove(player);
        session.clear();
        return true;
    }

    static void invalidate(CameraSettingsBlockEntity device) {
        ACTIVE.entrySet().removeIf(entry -> {
            var session = entry.getValue();
            if (session.control != device && session.target != device) return false;
            session.clear();
            return true;
        });
    }

    /** 同じレンズや制御盤を別の人が操作し始めた後に、以前の取消が反映されないようにする。 */
    static void finish(ServerPlayer player, CameraControllerBlockEntity control, @Nullable CameraBlockEntity target) {
        ACTIVE.entrySet().removeIf(entry -> {
            Session session = entry.getValue();
            if (entry.getKey() != player && session.control != control
                    && (target == null || target.panoramic() || session.target != target)) return false;
            session.clear();
            return true;
        });
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        ACTIVE.entrySet().removeIf(entry -> {
            if (!entry.getValue().expired(entry.getKey())) return false;
            entry.getValue().clear();
            return true;
        });
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
