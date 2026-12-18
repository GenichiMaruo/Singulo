package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlock;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** 同じ面の各ブロックが1枚の映像の一部を受け持つ。外枠だけを残して縦横比を保つ。 */
public final class CameraMonitorRenderer extends SnapshotBlockRenderer<CameraMonitorBlockEntity> {
    private static final float BORDER = 1F / 16;

    public CameraMonitorRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(CameraMonitorBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(be, pose, buffers, Minecraft.getInstance().gameRenderer.getMainCamera().position(), null);
    }

    static void draw(CameraMonitorBlockEntity be, PoseStack pose, MultiBufferSource buffers, Vec3 eye,
                     @Nullable CameraCapture capture) {
        Level level = be.getLevel();
        if (level == null || !(be.getBlockState().getBlock() instanceof CameraMonitorBlock)) return;
        BlockPos pos = be.getBlockPos();
        Direction face = be.facing();
        if ((eye.x - pos.getX() - 0.5) * face.getStepX() + (eye.y - pos.getY() - 0.5) * face.getStepY()
                + (eye.z - pos.getZ() - 0.5) * face.getStepZ() <= 0.5) return;
        CameraDisplays screen = CameraDisplays.find(be);
        if (screen == null) return;
        float x0 = screen.joins(pos, screen.right.getOpposite()) ? 0 : BORDER;
        float x1 = screen.joins(pos, screen.right) ? 1 : 1 - BORDER;
        float y0 = screen.joins(pos, screen.down.getOpposite()) ? 0 : BORDER;
        float y1 = screen.joins(pos, screen.down) ? 1 : 1 - BORDER;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(CameraProjection.mount(face));
        pose.translate(0.5, 0.5, -0.502);
        Identifier image = capture == null ? screen.image(level) : capture.monitorImage(screen);
        VertexConsumer vc = buffers.getBuffer(RenderTypes.entitySolid(image == null ? CameraFeeds.black() : image));
        if (image == null) {
            quad(vc, pose.last(), 0, x0, y0, x1, y1, 0, 0, 1, 1);
        } else {
            float width = screen.maxX - screen.minX + 1 - 2 * BORDER;
            float height = screen.maxY - screen.minY + 1 - 2 * BORDER;
            float w = Math.min(width, height * CameraFeeds.ASPECT), h = w / CameraFeeds.ASPECT;
            float x = screen.minX - screen.x(pos) + BORDER + (width - w) / 2;
            float y = screen.minY - screen.y(pos) + BORDER + (height - h) / 2;
            float left = Math.max(x0, x), right = Math.min(x1, x + w);
            float top = Math.max(y0, y), bottom = Math.min(y1, y + h);
            float u = (left - x) / w, v = (top - y) / h;
            // 余白も映像と同じバッファに黒い頂点色で描き、タイルごとのテクスチャ切り替えを避ける。
            if (left > x0 || right < x1 || top > y0 || bottom < y1) {
                float bu = Math.min(1, u), bv = Math.min(1, v);
                quad(vc, pose.last(), 0, x0, y0, x1, y1, bu, bv, bu, bv);
            }
            if (left < right && top < bottom) {
                pose.translate(0, 0, -0.001);
                quad(vc, pose.last(), 0xFFFFFF, left, top, right, bottom, u, v, (right - x) / w, (bottom - y) / h);
            }
        }
        pose.popPose();
    }

    static void quad(VertexConsumer vc, PoseStack.Pose pose, int color,
                             float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        vertex(vc, pose, color, x0, y0, u0, v0);
        vertex(vc, pose, color, x0, y1, u0, v1);
        vertex(vc, pose, color, x1, y1, u1, v1);
        vertex(vc, pose, color, x1, y0, u1, v0);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, int color, float x, float y, float u, float v) {
        FxDraw.uvVertex(vc, pose, -x, -y, 0, u, v, FxDraw.FULL_BRIGHT, color, 255, 0, 0, -1);
    }
}
