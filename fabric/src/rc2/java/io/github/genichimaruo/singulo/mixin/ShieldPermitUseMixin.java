package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.cable.CoveredConduitBlock;
import io.github.genichimaruo.singulo.platform.ItemInteractions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
abstract class ShieldPermitUseMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow protected abstract void startPrediction(ClientLevel level, PredictiveAction action);

    // RC2 leaves the conduit and its block entity in place on the client. Let the
    // server remove just the cover after tool wear and send the resulting state.
    @Inject(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"),
            cancellable = true)
    private void singulo$predictCoverBreak(BlockPos pos, CallbackInfoReturnable<Boolean> cir, @Local BlockState state) {
        if (state.getBlock() instanceof CoveredConduitBlock
                && ConduitCover.keepConduit(state, minecraft.level, pos, minecraft.player)) {
            cir.setReturnValue(false);
        }
    }

    // Run after Fabric's invocation of UseBlockCallback at this same point. Keep its
    // packet semantics: one sequenced click on SUCCESS, none on FAIL, vanilla on PASS.
    @Inject(method = "useItemOn", order = 1100, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/MultiPlayerGameMode;startPrediction(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"),
            cancellable = true)
    private void singulo$useAfterProtection(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                             CallbackInfoReturnable<InteractionResult> cir) {
        var result = ItemInteractions.beforeBlock(player, hand, hit);
        if (result == InteractionResult.PASS) return;
        if (result == InteractionResult.SUCCESS) {
            startPrediction((ClientLevel) player.level(), sequence -> new ServerboundUseItemOnPacket(hand, hit, sequence));
        }
        cir.setReturnValue(result);
    }

    @ModifyExpressionValue(method = "performUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isSecondaryUseActive()Z"))
    private boolean singulo$secondaryUse(boolean vanilla, @Local(argsOnly = true) LocalPlayer player,
                                         @Local(argsOnly = true) InteractionHand hand,
                                         @Local(argsOnly = true) BlockHitResult hit) {
        return ItemInteractions.secondaryUse(vanilla, player, hand, hit);
    }
}
