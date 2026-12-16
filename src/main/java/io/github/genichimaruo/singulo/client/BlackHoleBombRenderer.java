package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 飛んでいるブラックホール爆弾: アイテムの絵を放電の球で包み、短い光の尾を引く。 */
public class BlackHoleBombRenderer extends SnapshotEntityRenderer<BlackHoleBomb> {
    private static final float RADIUS = 0.62F;

    public BlackHoleBombRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(BlackHoleBomb bomb, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation());
        ItemDraw.get().renderStatic(bomb.getItem(), net.minecraft.world.item.ItemDisplayContext.GROUND, light,
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, buffers, bomb.level(), bomb.getId());
        pose.popPose();
        Vec3 middle = new Vec3(0, bomb.getBbHeight() / 2, 0);
        Vec3 center = bomb.getPosition(partialTick).add(middle);
        double near = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().position().distanceTo(center);
        if (bomb.tickCount < 2 && near < 3.5) {
            return;                                         // 投げた直後は目の前を光でふさがない（アイテムの絵と同じ）
        }
        // 手元を離れるまでは薄くしておく
        float clear = (float) Mth.clamp((near - 1.2) / 2, 0, 1);
        float age = bomb.tickCount + partialTick;
        var group = GlowDepth.group(center);
        boolean solid = group != null && PlasmaVolume.available();
        if (solid) {
            group.volume(PlasmaVolume.Cloud.orb(center, RADIUS, age / 20F, bomb.getId() % 41, 1.1F * clear));
        }
        pose.pushPose();
        pose.translate(middle.x, middle.y, middle.z);
        VertexConsumer vc = GlowDepth.additive(buffers, group, true).getBuffer(JetForgeRenderTypes.GLOW);
        FxDraw.billboard(pose, vc, net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation(), 2.1F, BlackHoleBombFx.BLUE, (int) (80 * clear));
        if (!solid) {
            FxVolume.sphere(pose.last(), vc, RADIUS * 0.8F, 8, 14, BlackHoleBombFx.CYAN, 10, 130, 2, (a, y) -> 0.6F + 0.4F * Mth.sin(a * 4 + y * 9 + age));
        }
        trail(bomb, center, clear, pose, vc, middle);
        pose.popPose();
    }

    private static void trail(BlackHoleBomb bomb, Vec3 center, float clear, PoseStack pose, VertexConsumer vc, Vec3 middle) {
        List<Vec3> points = new ArrayList<>();
        points.add(Vec3.ZERO);
        for (Vec3 p : BlackHoleBombFx.trail(bomb)) {
            Vec3 at = p.add(middle).subtract(center);
            if (at.distanceToSqr(points.getLast()) > 0.01) points.add(at);
        }
        int n = points.size() - 1;
        if (n < 1) {
            return;
        }
        for (int i = 0; i < n; i++) {
            BlackHoleBombFx.tail(pose.last(), vc, points.get(i), points.get(i + 1), 1 - i / (float) n, 1 - (i + 1) / (float) n, 0.5F, clear);
        }
    }

    /** 尾は本体の箱より長いので、距離だけで決める。 */
    @Override
    public boolean shouldRender(BlackHoleBomb bomb, Frustum frustum, double x, double y, double z) {
        return bomb.shouldRender(x, y, z);
    }
}
