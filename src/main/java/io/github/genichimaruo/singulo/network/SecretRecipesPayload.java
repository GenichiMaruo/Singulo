package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** サーバー → クライアント: 素材をすべて手に入れたので、JEI に出してよい隠しレシピの完成品。 */
public record SecretRecipesPayload(List<String> revealed) implements CustomPacketPayload {
    public static final Type<SecretRecipesPayload> TYPE = new Type<>(Singulo.id("secret_recipes"));
    public static final StreamCodec<ByteBuf, SecretRecipesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SecretRecipesPayload::revealed, SecretRecipesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    static void handle(SecretRecipesPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> io.github.genichimaruo.singulo.client.ClientSecretRecipes.set(payload.revealed()));
    }
}
