package io.github.genichimaruo.singulo.network;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;

/** サーバー → クライアント: 鍵の素材を手に入れたので、JEI に出してよい隠しレシピの完成品。 */
public record SecretRecipesPayload(List<String> revealed) {
    public static void encode(SecretRecipesPayload p, FriendlyByteBuf b) {
        b.writeCollection(p.revealed(), FriendlyByteBuf::writeUtf);
    }

    public static SecretRecipesPayload decode(FriendlyByteBuf b) {
        return new SecretRecipesPayload(b.readList(FriendlyByteBuf::readUtf));
    }

    static void handle(SecretRecipesPayload payload) {
        io.github.genichimaruo.singulo.client.ClientSecretRecipes.set(payload.revealed());
    }
}
