package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * サーバー → クライアント: 防衛戦の戦況の知らせ（0.27.0）。チャットに流さず、ボスバーの下に ticks の間だけ出す。
 * targets は矢印で指す場所（降下する所や指揮官のいる所）。tone は色: {@link #INFO}・{@link #DANGER}・{@link #GOOD}。
 * ticks が 0 なら、同じ文の知らせを消す。
 */
public record RaidNoticePayload(Component text, int tone, List<BlockPos> targets, int ticks) implements CustomPacketPayload {
    public static final int INFO = 0, DANGER = 1, GOOD = 2;
    public static final Type<RaidNoticePayload> TYPE = new Type<>(Singulo.id("raid_notice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RaidNoticePayload> STREAM_CODEC = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC, RaidNoticePayload::text,
            ByteBufCodecs.VAR_INT, RaidNoticePayload::tone,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(16)), RaidNoticePayload::targets,
            ByteBufCodecs.VAR_INT, RaidNoticePayload::ticks,
            RaidNoticePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(RaidNoticePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> io.github.genichimaruo.singulo.client.RaidNoticeOverlay.show(
                payload.text(), payload.tone(), payload.targets(), payload.ticks()));
    }
}
