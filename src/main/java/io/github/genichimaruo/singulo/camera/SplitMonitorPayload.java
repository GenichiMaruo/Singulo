package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.Singulo;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 表示枠をまとめて検査し、全枠の接続を許可できた場合だけ反映する。 */
public record SplitMonitorPayload(BlockPos monitor, int grid, List<Optional<BlockPos>> sources) implements CustomPacketPayload {
    public static final Type<SplitMonitorPayload> TYPE = new Type<>(Singulo.id("split_monitor"));
    public static final StreamCodec<ByteBuf, SplitMonitorPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, SplitMonitorPayload::monitor,
            ByteBufCodecs.VAR_INT, SplitMonitorPayload::grid,
            ByteBufCodecs.optional(BlockPos.STREAM_CODEC).apply(ByteBufCodecs.list(SplitMonitorBlockEntity.SLOTS)),
            SplitMonitorPayload::sources, SplitMonitorPayload::new);

    @Override
    public Type<SplitMonitorPayload> type() { return TYPE; }

    public static void handle(SplitMonitorPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && !payload.apply(player)) {
                player.displayClientMessage(net.minecraft.network.chat.Component.translatable("gui.singulo.monitor.rejected"), true);
            }
        });
    }

    public boolean apply(ServerPlayer player) {
        if ((grid != 2 && grid != 3) || sources.size() != grid * grid
                || !player.isAlive() || player.isSpectator() || !player.mayBuild()) return false;
        ServerLevel level = player.serverLevel();
        if (!player.canInteractWithBlock(monitor, 1.0) || !CameraAccess.allowed(level, monitor, player)
                || !(level.getBlockEntity(monitor) instanceof SplitMonitorBlockEntity screen)
                || !screen.canOperate(player) || !screen.canView(player)) return false;

        List<CameraBlockEntity> available = null;
        for (int i = 0; i < sources.size(); i++) {
            BlockPos target = sources.get(i).orElse(null);
            // 圏外になった枠も接続を維持・解除できる。新しい接続だけ現在の権限と経路を確認する。
            if (target == null || Objects.equals(screen.source(i), target)) continue;
            if (!CameraAccess.allowed(level, target, player)
                    || !(level.getBlockEntity(target) instanceof CameraBlockEntity camera)
                    || !camera.canView(player) || !camera.canOperate(player)) return false;
            if (available == null) available = CameraNetwork.discover(level, monitor);
            if (!available.contains(camera)) return false;
        }
        screen.configure(grid, sources);
        return true;
    }
}
