package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/** 画面に描く、色だけの立体の絵。中心を原点・上を正とする座標で、頂点はまとめて描くときに直接書き込む。 */
final class GuiMeshState implements GuiElementRenderState {
    private final Matrix4f transform;
    private final BiConsumer<PoseStack.Pose, VertexConsumer> mesh;
    private final @Nullable ScreenRectangle scissor, bounds;

    /** reach は中心から絵が届く最大の距離。 */
    GuiMeshState(GuiGraphicsExtractor graphics, float cx, float cy, float reach, BiConsumer<PoseStack.Pose, VertexConsumer> mesh) {
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        transform = new Matrix4f().m00(pose.m00).m01(pose.m01).m10(pose.m10).m11(pose.m11).m30(pose.m20).m31(pose.m21)
                .translate(cx, cy, 0).scale(1, -1, 1);
        this.mesh = mesh;
        scissor = graphics.peekScissorStack();
        int size = (int) Math.ceil(reach);
        var area = new ScreenRectangle((int) Math.floor(cx) - size, (int) Math.floor(cy) - size, 2 * size + 1, 2 * size + 1)
                .transformMaxBounds(pose);
        bounds = scissor == null ? area : scissor.intersection(area);
    }

    @Override public RenderPipeline pipeline() { return RenderPipelines.GUI; }
    @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
    @Override public @Nullable ScreenRectangle scissorArea() { return scissor; }
    @Override public @Nullable ScreenRectangle bounds() { return bounds; }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        PoseStack pose = new PoseStack();
        pose.mulPose(transform);
        mesh.accept(pose.last(), consumer);
    }
}
