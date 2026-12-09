package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.android.program.Vm;
import io.github.genichimaruo.singulo.client.ProgramWatch;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * サーバー → クライアント: プログラムの様子（0.26.0）。制御ターミナルの画面を開いている人へ、様子・行・一言・最近の言葉を、
 * 見張りを頼んだ人（書く画面）には変数も送る。組立ステーションの画面では変数だけ（様子はステーションの同期で送る）。
 * status が -1 なら変数だけの知らせ。
 */
public record ProgramWatchPayload(int containerId, int status, int line, String message, List<String> log, List<String> vars) {
    public static final int MAX_LOG = 8;

    public ProgramWatchPayload {
        message = message.length() > 1024 ? message.substring(0, 1024) : message;
        log = List.copyOf(log.size() > MAX_LOG ? log.subList(log.size() - MAX_LOG, log.size()) : log);
        vars = List.copyOf(vars.size() > Vm.WATCH_LINES ? vars.subList(0, Vm.WATCH_LINES) : vars);
    }


    static void encode(ProgramWatchPayload p, FriendlyByteBuf b) {
        b.writeVarInt(p.containerId());
        b.writeVarInt(p.status());
        b.writeVarInt(p.line());
        b.writeUtf(p.message(), 1024);
        b.writeCollection(p.log(), (buf, line) -> buf.writeUtf(line, 160));
        b.writeCollection(p.vars(), (buf, line) -> buf.writeUtf(line, Vm.WATCH_CHARS * 2));
    }

    static ProgramWatchPayload decode(FriendlyByteBuf b) {
        return new ProgramWatchPayload(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readUtf(1024),
                readStrings(b, MAX_LOG, 160), readStrings(b, Vm.WATCH_LINES, Vm.WATCH_CHARS * 2));
    }

    private static List<String> readStrings(FriendlyByteBuf b, int maxCount, int maxLength) {
        int size = b.readVarInt();
        if (size < 0 || size > maxCount) throw new io.netty.handler.codec.DecoderException("Invalid program-watch list size");
        var values = new java.util.ArrayList<String>(size);
        for (int i = 0; i < size; i++) values.add(b.readUtf(maxLength));
        return values;
    }

    static void handle(ProgramWatchPayload payload) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ProgramWatch.receive(payload));
    }
}
