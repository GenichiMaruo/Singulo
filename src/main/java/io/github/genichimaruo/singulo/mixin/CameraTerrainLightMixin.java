package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.client.CameraFeeds;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LightLayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 明るさだけが変わったセクションも、監視カメラの地形に反映する。 */
@Mixin(ClientChunkCache.class)
public abstract class CameraTerrainLightMixin {
    @Shadow @Final ClientLevel level;

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void singulo$lightChanged(LightLayer layer, SectionPos pos, CallbackInfo ci) {
        CameraFeeds.sectionChanged(level, pos.x(), pos.y(), pos.z());
    }
}
