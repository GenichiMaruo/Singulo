package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * クライアント → サーバー: ホログラム看板の編集画面で決めた名前と表示（0.26.0）。
 * 読み込まれている看板で、手の届く所（ブロックを使える距離）にいて、観戦者・倒れている人でなく、守られた場所（スポーン保護・シールドの鍵）
 * でないときだけ書く。名前は看板の側で制御文字と書式の記号を除き、{@link HoloSignBlockEntity#MAX_TEXT} 文字までにする。
 */
public record HoloSignPayload(BlockPos pos, String text, int mode) implements CustomPacketPayload {
    /** 送る文字の上限（バイトではなく文字。看板の上限より少し長く受け、看板で切る）。 */
    public static final int MAX_LENGTH = HoloSignBlockEntity.MAX_TEXT * 2;
    public static final Type<HoloSignPayload> TYPE = new Type<>(Singulo.id("holo_sign"));
    public static final StreamCodec<ByteBuf, HoloSignPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, HoloSignPayload::pos,
            ByteBufCodecs.stringUtf8(MAX_LENGTH), HoloSignPayload::text,
            ByteBufCodecs.VAR_INT, HoloSignPayload::mode,
            HoloSignPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(HoloSignPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) apply(player, payload.pos(), payload.text(), payload.mode());
        });
    }

    /** 確かめてから書く。書けば true。 */
    public static boolean apply(ServerPlayer player, BlockPos pos, String text, int mode) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        if (!player.isWithinBlockInteractionRange(pos, 1.0) || !(LoadedChunks.blockEntity(level, pos) instanceof HoloSignBlockEntity sign)
                || !HoloSignBlock.allowed(level, pos, player)) return false;
        sign.setText(text);
        sign.setMode(mode);
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.3F, 1.8F);
        return true;
    }
}
