package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlock;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** カメラ同士が映り込む場合は前回の撮影結果だけを使い、再帰的に撮影しない。 */
public final class SplitMonitorRenderer extends SnapshotBlockRenderer<SplitMonitorBlockEntity> {
    private static final float BORDER = 1F / 16, GAP = 1F / 128;

    public SplitMonitorRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(SplitMonitorBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        draw(be, pose, buffers, Minecraft.getInstance().gameRenderer.getMainCamera().position(), null);
    }

    static float aspect(Level level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof CameraBlockEntity camera
                && !camera.isRemoved() && camera.panoramic() ? 2F : CameraFeeds.ASPECT;
    }

    static void draw(SplitMonitorBlockEntity be, PoseStack pose, MultiBufferSource buffers, Vec3 eye,
                     @Nullable CameraCapture capture) {
        Level level = be.getLevel();
        BlockPos pos = be.getBlockPos();
        if (level == null || be.isRemoved() || !level.isLoaded(pos) || level.getBlockEntity(pos) != be
                || !(be.getBlockState().getBlock() instanceof SplitMonitorBlock)) return;
        var face = be.getBlockState().getValue(SplitMonitorBlock.FACING);
        if ((eye.x - pos.getX() - 0.5) * face.getStepX() + (eye.y - pos.getY() - 0.5) * face.getStepY()
                + (eye.z - pos.getZ() - 0.5) * face.getStepZ() <= 0.5) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;

        pose.pushPose();
        try {
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(CameraProjection.mount(face));
            pose.translate(0.5, 0.5, -0.502);
            boolean allowed = be.canView(player);
            var background = allowed ? CameraFeeds.black() : CameraFeeds.locked();
            CameraMonitorRenderer.quad(buffers.getBuffer(RenderTypes.entitySolid(background)), pose.last(), 0xFFFFFF,
                    BORDER, BORDER, 1 - BORDER, 1 - BORDER, 0, 0, 1, 1);
            if (!allowed) return;
            pose.translate(0, 0, -0.001);
            int n = be.grid();
            float width = (1 - 2 * BORDER - (n - 1) * GAP) / n;
            float height = width / CameraFeeds.ASPECT;
            float top = (1 - n * height - (n - 1) * GAP) / 2;
            for (int slot = 0; slot < n * n; slot++) {
                BlockPos target = be.source(slot);
                if (target == null) continue;
                Identifier image = capture == null ? CameraFeeds.remote(pos, target) : capture.remoteSnapshot(pos, target);
                if (image.equals(CameraFeeds.black())) continue;
                float h = width / aspect(level, target);
                float x = BORDER + (slot % n) * (width + GAP);
                float y = top + (slot / n) * (height + GAP) + (height - h) / 2;
                CameraMonitorRenderer.quad(buffers.getBuffer(RenderTypes.entitySolid(image)), pose.last(), 0xFFFFFF,
                        x, y, x + width, y + h, 0, 0, 1, 1);
            }
        } finally {
            pose.popPose();
        }
    }
}
