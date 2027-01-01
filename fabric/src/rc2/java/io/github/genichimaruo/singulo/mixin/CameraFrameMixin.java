package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.client.CameraFeeds;
import io.github.genichimaruo.singulo.client.HandbookScreen;
import io.github.genichimaruo.singulo.platform.client.HandbookLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class CameraFrameMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "CONSTANT", args = "floatValue=21000.0"))
    private float singulo$handbookDepth(float far) {
        return far + HandbookLayers.extraDepth();
    }

    // RC2 animates its screens with game time, even when the real-time UI timer has advanced.
    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lnet/minecraft/client/DeltaTracker;getRealtimeDeltaTicks()F"))
    private float singulo$screenTime(float realtime, DeltaTracker ticks, boolean renderLevel) {
        var screen = Minecraft.getInstance().screen;
        if (screen != null && (HandbookLayers.extraDepth() > 0
                || screen.getClass().getPackageName().equals(HandbookScreen.class.getPackageName()))) {
            return ticks.getGameTimeDeltaTicks();
        }
        return realtime;
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void singulo$frame(DeltaTracker ticks, boolean renderLevel, CallbackInfo ci) {
        CameraFeeds.beforeFrame(ticks);
    }
}
