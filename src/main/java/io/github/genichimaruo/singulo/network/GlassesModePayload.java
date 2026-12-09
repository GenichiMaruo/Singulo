package io.github.genichimaruo.singulo.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * クライアント → サーバー（0.26.0）: 測量メガネの診断の表示を決める。slot は 0 = 利き手、1 = もう一方の手、2 = 頭。
 * その欄に測量メガネがあるときだけ変える（観戦者・倒れている人は変えない）。
 */
public record GlassesModePayload(int slot, int mode) {
    public static final int MAIN_HAND = 0, OFF_HAND = 1, HEAD = 2;


    public static EquipmentSlot equipment(int slot) {
        return switch (slot) {
            case OFF_HAND -> EquipmentSlot.OFFHAND;
            case HEAD -> EquipmentSlot.HEAD;
            default -> EquipmentSlot.MAINHAND;
        };
    }

    static void encode(GlassesModePayload p, FriendlyByteBuf b) {
        b.writeVarInt(p.slot());
        b.writeVarInt(p.mode());
    }

    static GlassesModePayload decode(FriendlyByteBuf b) {
        return new GlassesModePayload(b.readVarInt(), b.readVarInt());
    }

    static void handle(GlassesModePayload payload, NetworkEvent.Context context) {
        context.enqueueWork(() -> apply(context.getSender(), payload));
    }

    /** Apply and validate the request on the server thread. */
    public static void apply(net.minecraft.server.level.ServerPlayer player, GlassesModePayload payload) {
        if (player == null || player.isSpectator() || !player.isAlive() || payload.slot() < MAIN_HAND || payload.slot() > HEAD
                || payload.mode() < 0 || payload.mode() >= SurveyGlassesItem.MODES) {
            return;
        }
        ItemStack stack = player.getItemBySlot(equipment(payload.slot()));
        if (stack.getItem() instanceof SurveyGlassesItem) SurveyGlassesItem.setMode(stack, payload.mode());
    }
}
