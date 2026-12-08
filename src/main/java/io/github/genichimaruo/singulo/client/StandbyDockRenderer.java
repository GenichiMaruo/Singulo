package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.android.StandbyDockBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 待機ドックの光（0.26.0）。紐づいていれば台の上の輪がかすかに光り、アンドロイドが立っているあいだは、
 * 輪が明るくなって、足もとから淡い光の幕がゆっくり上る（飾りの台として映えるように）。
 * 光は {@link GlowDepth#of}（シェーダーパックを使っているときはふつうの半透明の光る面）で描く。
 */
public class StandbyDockRenderer implements BlockEntityRenderer<StandbyDockBlockEntity> {
    private static final int LIGHT = 0xA8E8FF;

    public StandbyDockRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(StandbyDockBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null || be.linked() == null) return;
        float time = be.getLevel().getGameTime() + pt;
        VertexConsumer vc = GlowDepth.of(buffers, FxDraw.WHITE);
        boolean on = be.occupied();
        float top = (float) StandbyDockBlockEntity.TOP + 0.01F;
        pose.pushPose();
        pose.translate(0.5, top, 0.5);
        float pulse = 0.85F + 0.15F * Mth.sin(time * 0.12F);
        FxDraw.ring(pose.last(), vc, 0.36F, 0.44F, LIGHT, (int) ((on ? 150 : 45) * pulse), on ? 40 : 0);
        if (on) {
            // 足もとから上る光の幕（4本の細い光と、上ってゆく輪）
            for (int i = 0; i < 4; i++) {
                float a = Mth.HALF_PI * i + Mth.PI / 4;
                float x = Mth.cos(a) * 0.4F, z = Mth.sin(a) * 0.4F;
                FxDraw.beam(pose.last(), vc, new Vec3(x, 0, z), new Vec3(x, 1.9, z), 0.012F, LIGHT, 45);
            }
            float rise = (time * 0.02F) % 1F;
            pose.pushPose();
            pose.translate(0, rise * 1.9F, 0);
            FxDraw.ring(pose.last(), vc, 0.38F, 0.42F, LIGHT, (int) (90 * (1 - rise)), 0);
            pose.popPose();
        }
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 48;
    }

    @Override
    public AABB getRenderBoundingBox(StandbyDockBlockEntity be) {
        return new AABB(be.getBlockPos()).expandTowards(0, 2, 0);
    }
}
