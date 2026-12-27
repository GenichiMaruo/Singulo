package io.github.genichimaruo.singulo.reopen.mixin;

import io.github.genichimaruo.singulo.reopen.ReopenBootstrap;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GameTestServer normally constructs a new flat world even when level.dat is present. */
@Mixin(GameTestServer.class)
abstract class ReopenServerMixin {
    // Reuse the same empty test platform high above spawn in both runs. Otherwise
    // GameTestServer generates a new remote region solely for the test runner.
    @ModifyVariable(method = "startTests", at = @At("STORE"), ordinal = 0)
    private BlockPos singulo$testOrigin(BlockPos random, ServerLevel level) {
        return new BlockPos(4, level.getMaxBuildHeight() - 40, 4);
    }

    @Inject(method = "create", at = @At("HEAD"))
    private static void singulo$open(Thread thread, LevelStorageSource.LevelStorageAccess session,
                                     PackRepository packs, Collection<TestFunction> tests, BlockPos spawn,
                                     CallbackInfoReturnable<GameTestServer> cir) {
        ReopenBootstrap.open(session);
    }

    // WorldLoader.load is called inside create's synthetic lambda. Select the single
    // invocation by descriptor so this probe does not depend on a compiler lambda name.
    @ModifyArg(method = "*", index = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/WorldLoader;load(Lnet/minecraft/server/WorldLoader$InitConfig;Lnet/minecraft/server/WorldLoader$WorldDataSupplier;Lnet/minecraft/server/WorldLoader$ResultFactory;Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"))
    private static WorldLoader.WorldDataSupplier<WorldData> singulo$normalWorld(
            WorldLoader.WorldDataSupplier<WorldData> original) {
        return ReopenBootstrap::load;
    }
}
