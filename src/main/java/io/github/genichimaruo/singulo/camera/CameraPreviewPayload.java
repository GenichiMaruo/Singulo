package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;

/** ドラッグ中はレンズと投影だけを動かす。画質変更と保存は「適用」時に行う。 */
@EventBusSubscriber(modid = io.github.genichimaruo.singulo.Singulo.MODID)
public record CameraPreviewPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll,
                                   boolean refreshOnly) {

    public CameraPreviewPayload(BlockPos controller, @Nullable BlockPos camera, int yaw, int pitch, int roll) {
        this(controller, camera, yaw, pitch, roll, false);
    }

    public CameraPreviewPayload heartbeat() {
        return new CameraPreviewPayload(controller, camera, yaw, pitch, roll, true);
    }


    public void encode(FriendlyByteBuf buf) {
        buf.writeBlockPos(controller); buf.writeBoolean(camera != null); if (camera != null) buf.writeBlockPos(camera);
        buf.writeVarInt(yaw); buf.writeVarInt(pitch); buf.writeVarInt(roll); buf.writeBoolean(refreshOnly);
    }

    public static CameraPreviewPayload decode(FriendlyByteBuf buf) {
        return new CameraPreviewPayload(buf.readBlockPos(), buf.readBoolean() ? buf.readBlockPos() : null, buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
    }

    public static void handle(CameraPreviewPayload payload, ServerPlayer player) {
        if (player == null) return;
        payload.apply(player);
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
            int elapsed = player.server.getTickCount() - lastTick;
            return player.isRemoved() || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                    || control.isRemoved() || target.isRemoved() || player.level() != control.getLevel()
                    || !control.canOperate(player) || !control.canView(player) || !target.canOperate(player) || !target.canView(player)
                    || !player.canReach(control.getBlockPos(), 1.0)
                    || !LoadedChunks.at(player.level(), target.getBlockPos()) || elapsed >= 60
                    || (elapsed >= 10 && elapsed % 10 == 0 && !connected(player));
        }

        private boolean connected(ServerPlayer player) {
            var level = player.serverLevel();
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
        ACTIVE.put(player, new Session(control, target, player.server.getTickCount()));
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
    static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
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
