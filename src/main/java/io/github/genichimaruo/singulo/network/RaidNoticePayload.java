package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.client.RaidNoticeOverlay;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * サーバー → クライアント: 防衛戦の戦況の知らせ（0.27.0）。チャットに流さず、ボスバーの下に ticks の間だけ出す。
 * targets は矢印で指す場所（降下する所や指揮官のいる所）。tone は色: {@link #INFO}・{@link #DANGER}・{@link #GOOD}。
 * ticks が 0 なら、同じ文の知らせを消す。
 */
public record RaidNoticePayload(Component text, int tone, List<BlockPos> targets, int ticks) {
    public static final int INFO = 0, DANGER = 1, GOOD = 2;
    private static final int MAX_TARGETS = 16;

    public RaidNoticePayload {
        targets = List.copyOf(targets);
        if (targets.size() > MAX_TARGETS) throw new IllegalArgumentException("Too many raid notice targets");
    }

    static void encode(RaidNoticePayload p, FriendlyByteBuf b) {
        b.writeComponent(p.text());
        b.writeVarInt(p.tone());
        b.writeVarInt(p.targets().size());
        p.targets().forEach(b::writeBlockPos);
        b.writeVarInt(p.ticks());
    }

    static RaidNoticePayload decode(FriendlyByteBuf b) {
        Component text = b.readComponent();
        int tone = b.readVarInt();
        int count = b.readVarInt();
        if (count < 0 || count > MAX_TARGETS) throw new IllegalArgumentException("Invalid raid notice target count");
        List<BlockPos> targets = new ArrayList<>(count);
        for (int i = 0; i < count; i++) targets.add(b.readBlockPos());
        return new RaidNoticePayload(text, tone, targets, b.readVarInt());
    }

    static void handle(RaidNoticePayload payload) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> RaidNoticeOverlay.show(
                payload.text(), payload.tone(), payload.targets(), payload.ticks()));
    }
}
