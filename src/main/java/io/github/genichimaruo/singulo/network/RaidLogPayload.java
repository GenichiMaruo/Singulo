package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** サーバー → クライアント: 誘引ビーコンの防衛記録（0.26.0）。ビーコンの画面を開いている人にだけ送る。 */
public record RaidLogPayload(BlockPos pos, CompoundTag log) implements CustomPacketPayload {
    public static final Type<RaidLogPayload> TYPE = new Type<>(Singulo.id("raid_log"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RaidLogPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, RaidLogPayload::pos, ByteBufCodecs.COMPOUND_TAG, RaidLogPayload::log, RaidLogPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(RaidLogPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> io.github.genichimaruo.singulo.client.LureBeaconScreen.receiveLog(payload.pos(), payload.log()));
    }
}
