package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * クライアント → サーバー（0.26.0）: 測量メガネの診断の表示を決める。slot は 0 = 利き手、1 = もう一方の手、2 = 頭。
 * その欄に測量メガネがあるときだけ変える（観戦者・倒れている人は変えない）。
 */
public record GlassesModePayload(int slot, int mode) implements CustomPacketPayload {
    public static final int MAIN_HAND = 0, OFF_HAND = 1, HEAD = 2;
    public static final Type<GlassesModePayload> TYPE = new Type<>(Singulo.id("glasses_mode"));
    public static final StreamCodec<ByteBuf, GlassesModePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GlassesModePayload::slot,
            ByteBufCodecs.VAR_INT, GlassesModePayload::mode,
            GlassesModePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static EquipmentSlot equipment(int slot) {
        return switch (slot) {
            case OFF_HAND -> EquipmentSlot.OFFHAND;
            case HEAD -> EquipmentSlot.HEAD;
            default -> EquipmentSlot.MAINHAND;
        };
    }

    static void handle(GlassesModePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            var player = context.player();
            if (player.isSpectator() || !player.isAlive() || payload.slot() < MAIN_HAND || payload.slot() > HEAD
                    || payload.mode() < 0 || payload.mode() >= SurveyGlassesItem.MODES) {
                return;
            }
            ItemStack stack = player.getItemBySlot(equipment(payload.slot()));
            if (stack.getItem() instanceof SurveyGlassesItem) {
                SurveyGlassesItem.setMode(stack, payload.mode());
            }
        });
    }
}
