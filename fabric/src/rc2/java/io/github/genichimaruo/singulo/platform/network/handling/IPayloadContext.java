package io.github.genichimaruo.singulo.platform.network.handling;

import java.util.concurrent.CompletableFuture;
import net.minecraft.world.entity.player.Player;

/** Fabric play handlers already run on the logical game thread. */
@FunctionalInterface
public interface IPayloadContext {
    Player player();

    default CompletableFuture<Void> enqueueWork(Runnable action) {
        action.run();
        return CompletableFuture.completedFuture(null);
    }
}
