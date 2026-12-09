package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.android.AndroidStationMenu;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * クライアント → サーバー: 書いた文をプログラムカードに保存する（0.24.0）。containerId が -1 なら手に持ったカード、
 * そうでなければ、その番号の組立ステーション（か制御ターミナル。0.26.0）の画面を開いているときの、プログラムの欄のカード。
 * 書き方の誤りがあっても保存する（カードの説明とステーションに誤りが出て、アンドロイドは動かない）。
 */
public record SaveProgramPayload(int containerId, boolean offHand, String source) {
    public static void encode(SaveProgramPayload payload, net.minecraft.network.FriendlyByteBuf buf) {
        buf.writeVarInt(payload.containerId());
        buf.writeBoolean(payload.offHand());
        buf.writeUtf(payload.source(), Program.MAX_SOURCE);
    }

    public static SaveProgramPayload decode(net.minecraft.network.FriendlyByteBuf buf) {
        return new SaveProgramPayload(buf.readVarInt(), buf.readBoolean(), buf.readUtf(Program.MAX_SOURCE));
    }

    static void handle(SaveProgramPayload payload, net.minecraftforge.network.NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            var player = context.getSender();
            if (player == null) return;
            if (player.isSpectator() || !player.isAlive()) return;
            if (payload.containerId() >= 0) {
                if (player.containerMenu instanceof AndroidStationMenu menu && menu.containerId == payload.containerId()) {
                    menu.saveProgram(player, payload.source());
                } else if (player.containerMenu instanceof io.github.genichimaruo.singulo.control.FactoryControllerMenu menu
                        && menu.containerId == payload.containerId()) {
                    menu.saveProgram(player, payload.source());
                }
            } else if (payload.containerId() == -1 && player.containerMenu == player.inventoryMenu) {
                ItemStack stack = player.getItemInHand(payload.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
                ProgramCardItem.setSource(stack, payload.source());
            }
        });
    }
}
