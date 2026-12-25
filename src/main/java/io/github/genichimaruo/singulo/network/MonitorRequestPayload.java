package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * クライアント → サーバー: 開いている工場モニターの画面を新しくしてほしい（0.21.0。画面が毎秒送る）。
 * モニターがまだあり、プレイヤーがそばにいるときだけ答える（離れた所の様子をのぞけないように）。
 */
public record MonitorRequestPayload(BlockPos monitor) {
    private static final java.util.Map<ServerPlayer, Long> LAST_SCAN = new java.util.WeakHashMap<>();

    static void encode(MonitorRequestPayload p, FriendlyByteBuf b) {
        b.writeBlockPos(p.monitor());
    }

    static MonitorRequestPayload decode(FriendlyByteBuf b) {
        return new MonitorRequestPayload(b.readBlockPos());
    }

    static void handle(MonitorRequestPayload payload, NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                send(player, payload.monitor(), false);
            }
        });
    }

    /** モニターを使える所にいれば、まとめを送る（open なら画面を開かせる）。 */
    public static void send(ServerPlayer player, BlockPos monitor, boolean open) {
        var level = player.serverLevel();
        if (player.isSpectator() || !player.isAlive()
                || player.distanceToSqr(monitor.getCenter()) > FactoryMonitor.USE_DISTANCE * FactoryMonitor.USE_DISTANCE) {
            return;
        }
        long now = level.getGameTime();
        Long previous = LAST_SCAN.get(player);
        if (!open && previous != null && now >= previous && now - previous < 20) return;
        var chunk = LoadedChunks.get(level, monitor);
        if (chunk == null || !chunk.getBlockState(monitor).is(SinguloBlocks.DESK_MONITOR.get())) return;
        LAST_SCAN.put(player, now);
        var snapshot = FactoryMonitor.scan(level, monitor);
        // 記録（0.26.0）: 動いているモニターの輪の記録を添える。まだ何もなければ、今のまとめを最初の1回にする
        if (chunk.getBlockEntity(monitor) instanceof io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity be && be.active()) {
            if (be.history().isEmpty()) be.record(snapshot);
            snapshot = snapshot.withHistory(be.history());
        }
        SinguloNetwork.sendToPlayer(player, new MonitorPayload(snapshot, open));
    }
}
