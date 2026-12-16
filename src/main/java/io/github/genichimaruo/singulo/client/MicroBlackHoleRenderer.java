package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.reactor.ChargeBlackHole;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * ブラックホール爆弾が開いた小さなブラックホール: 黒い地平線・降着円盤・景色の歪みを、立体のプラズマ（渦・両極のジェット・放電）で包む。
 * 設置型の爆弾が開いたもの（{@link ChargeBlackHole}）は大きさに合わせて広げ、飛ばされている間は光の尾を引く小さな球にする。
 * 開く瞬間と閉じる前の演出もここで重ねる（閉じたあとは {@link BlackHoleBombFx}）。
 */
public class MicroBlackHoleRenderer extends SnapshotEntityRenderer<MicroBlackHole> {
    /** ジェットの長さ（影の半径の何倍か）。 */
    private static final float JET = 4.6F;

    public MicroBlackHoleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(MicroBlackHole hole, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        if (hole instanceof ChargeBlackHole charge && charge.flying()) {
            flight(charge, partialTick, pose, buffers);
            return;
        }
        float horizon = hole.horizon(partialTick), scale = hole.scale();
        float age = hole.age() + partialTick;
        float collapse = BlackHoleBombFx.collapse(age);
        Vec3 center = hole.getPosition(partialTick);
        float region = horizon * 8, shadow = PenroseReactorRenderer.shadow(horizon, region);
        // 開いた勢いで一度まぶしくなってから落ち着き、閉じる前に白く熱くなる
        float surge = (float) Math.exp(-(age - 8) * (age - 8) / 60F), lit = smooth(age / 10F);
        float power = lit * (0.85F + 0.7F * surge + 0.06F * Mth.sin(age * 0.45F)) + 1.2F * collapse * collapse;
        float clock = age / 20F + 1.6F * collapse * collapse * collapse;
        GlowDepth.JetGroup group = GlowDepth.group(center);
        pose.pushPose();
        PenroseReactorRenderer.renderHole(pose, buffers, horizon, 0.7F, age * 3, center, region, 1 + 0.5F * surge + 1.3F * collapse,
                group == null ? null : group.lensGroup);
        float jet = JET * smooth((age - 5) / 14F);
        if (group != null && PlasmaVolume.available()) {
            group.volume(PlasmaVolume.Cloud.corona(center, PenroseReactorRenderer.DISK_NORMAL, shadow, clock, hole.getId() % 61, power,
                    Math.max(0.8F * surge, collapse), jet, 0.9F * lit + 0.7F * collapse, 0.9F));
            if (collapse > 0) {
                // 外の殻が内へつぶれる
                group.volume(PlasmaVolume.Cloud.nova(center, 4 * scale, 2 - collapse * 1.5F, hole.getId() % 53, 0.9F * Mth.sin(Mth.PI * Math.min(1, collapse * 1.05F)),
                        0.04F + 0.68F * (1 - collapse) * (1 - collapse), 0.07F, collapse * 0.35F));
            }
        } else {
            plainPlasma(pose, GlowDepth.additive(buffers, group, true).getBuffer(JetForgeRenderTypes.GLOW), shadow, age, Math.min(1, power), jet * shadow);
        }
        BlackHoleBombFx.drawArcs(pose, buffers, group, BlackHoleBombFx.arcs(hole), center, age, shadow * 0.98F, 1 + 0.5F * Math.max(surge, collapse), scale);
        if (collapse > 0) {
            pose.pushPose();
            pose.scale(scale, scale, scale);
            BlackHoleBombFx.collapsingRings(pose, GlowDepth.additive(buffers, group, true).getBuffer(JetForgeRenderTypes.GLOW), collapse, age, 3.2F);
            pose.popPose();
        }
        BlackHoleBombFx.blast(pose, buffers, group, center, age / BlackHoleBombFx.OPEN, BlackHoleBombFx.OPEN_RADIUS * scale, 1, hole.getId() * 31L);
        pose.popPose();
    }

    /** ボスに飛ばされている間: 放電の球に包まれた小さな影と、まっすぐな光の尾。 */
    private void flight(ChargeBlackHole hole, float partialTick, PoseStack pose, MultiBufferSource buffers) {
        Vec3 center = hole.getPosition(partialTick), drift = hole.drift();
        float flown = hole.tickCount + partialTick, horizon = hole.horizon(partialTick);
        GlowDepth.JetGroup group = GlowDepth.group(center);
        PenroseReactorRenderer.renderHole(pose, buffers, horizon, 0.7F, flown * 6, center, horizon * 8, 1.4F, group == null ? null : group.lensGroup);
        if (group != null && PlasmaVolume.available()) {
            group.volume(PlasmaVolume.Cloud.orb(center, 1.3F, flown / 12F, hole.getId() % 41, 1.5F));
        }
        VertexConsumer vc = GlowDepth.additive(buffers, group, true).getBuffer(JetForgeRenderTypes.GLOW);
        FxDraw.billboard(pose, vc, net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().rotation(), 4.5F, BlackHoleBombFx.BLUE, 110);
        int links = 8;
        double length = Math.min(flown, 5);
        for (int i = 0; i < links; i++) {
            BlackHoleBombFx.tail(pose.last(), vc, drift.scale(-length * i / links), drift.scale(-length * (i + 1) / links),
                    1 - i / (float) links, 1 - (i + 1) / (float) links, 1.1F, 1);
        }
    }

    /** 立体のプラズマを描けないとき（シェーダーパックの使用時など）: 厚みのある輪・3本の渦・両極の光の柱を面で描く。 */
    private static void plainPlasma(PoseStack pose, VertexConsumer vc, float shadow, float age, float power, float jet) {
        pose.pushPose();
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), PenroseReactorRenderer.DISK_NORMAL.toVector3f()));
        float turn = age * 0.14F;
        FxVolume.torus(pose.last(), vc, shadow * 1.7F, shadow * 0.42F, 48, 8, BlackHoleBombFx.BLUE, (int) (30 * power), (int) (120 * power), 1.5F,
                (a, y) -> 0.55F + 0.45F * Mth.sin(3 * (a + turn)));
        for (int arm = 0; arm < 3; arm++) {
            Vec3 last = null;
            for (int i = 0; i <= 20; i++) {
                float f = i / 20F, r = shadow * (3.1F - 2 * f), a = arm * Mth.TWO_PI / 3 - turn + 2.8F * (float) Math.log(r / shadow);
                Vec3 p = new Vec3(Mth.cos(a) * r, 0.25F * shadow * (1 - f) * Mth.sin(a * 2), Mth.sin(a) * r);
                if (last != null) {
                    FxDraw.beam(pose.last(), vc, last, p, shadow * 0.34F, BlackHoleBombFx.BLUE, (int) (70 * power * f));
                    FxDraw.beam(pose.last(), vc, last, p, shadow * 0.10F, BlackHoleBombFx.CYAN, (int) (190 * power * f));
                }
                last = p;
            }
        }
        if (jet > 0.1F) {
            for (int s = -1; s <= 1; s += 2) {
                Vec3 from = new Vec3(0, s * shadow * 0.9, 0), to = new Vec3(0, s * (shadow * 0.9 + jet), 0);
                FxVolume.tube(pose, vc, from, to, shadow * 0.20F, 12, 8, BlackHoleBombFx.BLUE, (int) (70 * power), (int) (150 * power), 1.2F,
                        (a, y) -> (1 - y) * (0.6F + 0.4F * Mth.sin(2 * a + 9 * y - age * 0.8F)));
                FxVolume.tube(pose, vc, from, to, shadow * 0.07F, 8, 8, BlackHoleBombFx.WHITE, (int) (220 * power), (int) (220 * power), 1, (a, y) -> 1 - y);
            }
        }
        pose.popPose();
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    @Override
    public boolean shouldRender(MicroBlackHole hole, Frustum frustum, double x, double y, double z) {
        return true;
    }

     public Identifier getTextureLocation(MicroBlackHole hole) {
        return FxDraw.WHITE;
    }
}
