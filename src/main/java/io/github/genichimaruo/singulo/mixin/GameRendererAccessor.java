package io.github.genichimaruo.singulo.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** 歩行時の投影変換を別のスタックに取得し、人工空のサンプリング方向だけに使う。 */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
    @Invoker("bobView")
    void singulo$bobView(net.minecraft.client.renderer.state.level.CameraRenderState camera, PoseStack pose);
}
