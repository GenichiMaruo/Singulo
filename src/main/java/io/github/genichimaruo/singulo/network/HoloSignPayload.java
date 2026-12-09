package io.github.genichimaruo.singulo.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * クライアント → サーバー: ホログラム看板の編集画面で決めた名前と表示（0.26.0）。
 * 読み込まれている看板で、手の届く所（ブロックを使える距離）にいて、観戦者・倒れている人でなく、守られた場所（スポーン保護・シールドの鍵）
 * でないときだけ書く。名前は看板の側で制御文字と書式の記号を除き、{@link HoloSignBlockEntity#MAX_TEXT} 文字までにする。
 */
public record HoloSignPayload(BlockPos pos, String text, int mode) {
    /** 送る文字の上限（バイトではなく文字。看板の上限より少し長く受け、看板で切る）。 */
    public static final int MAX_LENGTH = HoloSignBlockEntity.MAX_TEXT * 2;


    static void encode(HoloSignPayload p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos());
        b.writeUtf(p.text(), MAX_LENGTH);
        b.writeVarInt(p.mode());
    }

    static HoloSignPayload decode(FriendlyByteBuf b) {
        return new HoloSignPayload(b.readBlockPos(), b.readUtf(MAX_LENGTH), b.readVarInt());
    }

    static void handle(HoloSignPayload payload, NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) apply(player, payload.pos(), payload.text(), payload.mode());
        });
    }

    /** 確かめてから書く。書けば true。 */
    public static boolean apply(ServerPlayer player, BlockPos pos, String text, int mode) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        if (!level.isLoaded(pos) || player.getEyePosition().distanceToSqr(pos.getCenter()) > Math.pow(player.getBlockReach() + 1.0, 2)) return false;
        if (!(level.getBlockEntity(pos) instanceof HoloSignBlockEntity sign) || !HoloSignBlock.allowed(level, pos, player)) return false;
        sign.setText(text);
        sign.setMode(mode);
        level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.3F, 1.8F);
        return true;
    }
}
