package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.Vm;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * サーバー → クライアント: プログラムの様子（0.26.0）。制御ターミナルの画面を開いている人へ、様子・行・一言・最近の言葉を、
 * 見張りを頼んだ人（書く画面）には変数も送る。組立ステーションの画面では変数だけ（様子はステーションの同期で送る）。
 * status が -1 なら変数だけの知らせ。
 */
public record ProgramWatchPayload(int containerId, int status, int line, String message, List<String> log, List<String> vars)
        implements CustomPacketPayload {
    public static final Type<ProgramWatchPayload> TYPE = new Type<>(Singulo.id("program_watch"));
    public static final int MAX_LOG = 8;
    public static final StreamCodec<ByteBuf, ProgramWatchPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ProgramWatchPayload::containerId,
            ByteBufCodecs.VAR_INT, ProgramWatchPayload::status,
            ByteBufCodecs.VAR_INT, ProgramWatchPayload::line,
            ByteBufCodecs.stringUtf8(1024), ProgramWatchPayload::message,
            ByteBufCodecs.stringUtf8(160).apply(ByteBufCodecs.list(MAX_LOG)), ProgramWatchPayload::log,
            ByteBufCodecs.stringUtf8(Vm.WATCH_CHARS * 2).apply(ByteBufCodecs.list(Vm.WATCH_LINES)), ProgramWatchPayload::vars,
            ProgramWatchPayload::new);

    public ProgramWatchPayload {
        message = message.length() > 1024 ? message.substring(0, 1024) : message;
        log = List.copyOf(log.size() > MAX_LOG ? log.subList(log.size() - MAX_LOG, log.size()) : log);
        vars = List.copyOf(vars.size() > Vm.WATCH_LINES ? vars.subList(0, Vm.WATCH_LINES) : vars);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(ProgramWatchPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> io.github.genichimaruo.singulo.client.ProgramWatch.receive(payload));
    }
}
