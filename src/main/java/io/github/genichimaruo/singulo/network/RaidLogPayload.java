package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.client.LureBeaconScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** サーバー → クライアント: 誘引ビーコンの防衛記録（0.26.0）。ビーコンの画面を開いている人にだけ送る。 */
public record RaidLogPayload(BlockPos pos, CompoundTag log) {


    static void encode(RaidLogPayload p, FriendlyByteBuf b) {
        b.writeBlockPos(p.pos());
        b.writeNbt(p.log());
    }

    static RaidLogPayload decode(FriendlyByteBuf b) {
        return new RaidLogPayload(b.readBlockPos(), java.util.Objects.requireNonNull(b.readNbt(), "Missing raid log"));
    }

    static void handle(RaidLogPayload payload) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LureBeaconScreen.receiveLog(payload.pos(), payload.log()));
    }
}
