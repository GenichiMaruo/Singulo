package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 重力リフトの光の昇降路（0.26.0）。道の四隅に沿う淡い光の線と、流れの向きへ進む光の輪を描く。
 * 光は {@link GlowDepth#of}（シェーダーパックを使っているときはふつうの半透明の光る面）で描く。
 * 輪の数は道の長さに比例し（1ブロックに1つ）、見える距離は64ブロックまで。
 */
public class GravityLiftRenderer implements BlockEntityRenderer<GravityLiftBlockEntity> {
    private static final int LIGHT = 0x9FD8FF;
    private static final int REVERSE_LIGHT = 0xC8A8FF;

    public GravityLiftRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GravityLiftBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (be.getLevel() == null || be.length() <= 0 || !state.hasProperty(GravityLiftBlock.LIT) || !state.getValue(GravityLiftBlock.LIT)) {
            return;
        }
        Vec3 u = GravityLiftBlockEntity.axis(state);
        double end = GravityLiftBlockEntity.reach(state, be.length());
        boolean reverse = state.getValue(GravityLiftBlock.REVERSE);
        int color = reverse ? REVERSE_LIGHT : LIGHT;
        float time = be.getLevel().getGameTime() + pt;
        VertexConsumer vc = GlowDepth.of(buffers, FxDraw.WHITE);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        // 道の向きを y 軸に合わせる
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f((float) u.x, (float) u.y, (float) u.z)));
        float start = 0.35F, len = (float) end;
        // 四隅の淡い光の線
        float w = 0.42F;
        for (int i = 0; i < 4; i++) {
            float a = Mth.HALF_PI * i + Mth.PI / 4;
            float x = Mth.cos(a) * w, z = Mth.sin(a) * w;
            FxDraw.beam(pose.last(), vc, new Vec3(x, start, z), new Vec3(x, len, z), 0.02F, color, 60);
        }
        // 流れの向きへ進む輪（1ブロックに1つ。出口と台の近くで薄くなる）
        float flow = (time * 0.06F) % 1F;
        int rings = Math.max(1, (int) len);
        for (int i = 0; i < rings; i++) {
            float y = start + ((reverse ? rings - i - flow : i + flow) % rings + rings) % rings * (len - start) / rings;
            float fade = Math.min(1F, Math.min(y - start, len - y) * 1.5F);
            if (fade <= 0.02F) continue;
            pose.pushPose();
            pose.translate(0, y, 0);
            FxDraw.ring(pose.last(), vc, 0.32F, 0.4F, color, (int) (110 * fade), (int) (30 * fade));
            pose.popPose();
        }
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(GravityLiftBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 64;
    }

    @Override
    public AABB getRenderBoundingBox(GravityLiftBlockEntity be) {
        Vec3 u = GravityLiftBlockEntity.axis(be.getBlockState());
        Vec3 c = Vec3.atCenterOf(be.getBlockPos());
        return new AABB(c, c.add(u.scale(GravityLiftBlockEntity.reach(be.getBlockState(), be.length())))).inflate(1);
    }
}
