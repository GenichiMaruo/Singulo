package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.raid.DropPod;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 防衛戦の降下ポッド「装甲柩」（0.27.0）。角張った鋼の柩で、形は箱を並べて組む（単位は 1/16 ブロック、素材は {@link PodMesh}）。
 * 高いところでは焼けた尾を引き、地面が近づくと底の4つの口から青白い逆噴射を出す。着地すると4本の脚を広げ、
 * 前の扉が倒れて坂になる。少し残ってから扉と脚をたたみ、噴射で空へ帰る。扉はポッドの向き（ビーコンの側）を向く。
 */
public class DropPodRenderer extends EntityRenderer<DropPod> {
    private static final int ORANGE = 0xFF8A3A, RETRO = 0xA8D8FF;

    public DropPodRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(DropPod entity) {
        return FxDraw.WHITE;
    }

    private static float smooth(float k) {
        k = Mth.clamp(k, 0, 1);
        return k * k * (3 - 2 * k);
    }

    @Override
    public void render(DropPod e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        int landed = e.landedTicks();
        boolean falling = landed < 0;
        float t = falling ? -1 : landed + partialTick;
        float height = (float) (Mth.lerp(partialTick, e.yo, e.getY()) - e.groundY());
        float shut = falling ? 0 : smooth((t - 40) / 8F);   // 帰る前に扉と脚をたたむ
        float hatch = falling ? 0 : smooth((t - 6) / 12F) * (1 - shut);
        float legs = falling ? 0 : smooth(t / 6F) * (1 - shut);
        float relaunch = falling ? 0 : Mth.clamp((t - 50) / 30F, 0, 1);
        float rise = relaunch * relaunch * 34;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));
        PodMesh m = new PodMesh(light);
        pose.pushPose();
        pose.translate(0, rise, 0);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        body(m, pose);
        // 4本の脚: 隅から斜め外へ伸びる
        for (int k = 0; k < 4; k++) {
            float sx = k % 2 == 0 ? -1 : 1, sz = k < 2 ? -1 : 1;
            pose.pushPose();
            pose.translate(sx * 8, 11, sz * 6);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(sx, sz)));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(legs, 5, 38)));
            float len = Mth.lerp(legs, 5, 14);
            m.box(pose, PodMesh.FRAME, -1, -len, -1, 1, 0, 1);
            m.box(pose, PodMesh.HULL, -1.5F, -len - 1, -2, 1.5F, -len + 0.5F, 2);
            pose.popPose();
        }
        // 前の扉: 下の縁で蝶番になり、前へ倒れて坂になる
        pose.pushPose();
        pose.translate(0, 6, 7);
        pose.mulPose(Axis.XP.rotationDegrees(hatch * 96));
        hatch(m, pose);
        pose.popPose();
        m.emit(buffers);
        pose.popPose();
        // 高いところは焼けた尾、地面が近いと青白い逆噴射、帰るときも噴射（空を背にするので、雲のあとで描く）
        VertexConsumer vc = FxDraw.lateGlow(buffers);
        if (falling && height > 14) {
            FxDraw.beam(pose.last(), vc, new Vec3(0, 1.5, 0), new Vec3(0, 8, 0), 1.1F, ORANGE, 120);
        }
        float retro = falling ? Mth.clamp((16 - height) / 10F, 0, 1) : relaunch > 0 ? 1 : 0;
        if (retro > 0) {
            float len = falling ? 0.6F + retro * 1.6F : 2.4F;
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sz = -1; sz <= 1; sz += 2) {
                    float x = sx * 5 / 16F, z = sz * 3.5F / 16F;
                    FxDraw.beam(pose.last(), vc, new Vec3(x, rise, z), new Vec3(x, rise - len, z), 0.26F, RETRO, (int) (220 * retro));
                    FxDraw.beam(pose.last(), vc, new Vec3(x, rise, z), new Vec3(x, rise - len * 0.55, z), 0.12F, 0xFFFFFF, (int) (200 * retro));
                }
            }
        }
        pose.popPose();
        super.render(e, yaw, partialTick, pose, buffers, light);
    }

    /** 胴（前が +Z）。後ろと横は鋼の板、前は扉の口（中が見える）。 */
    private static void body(PodMesh m, PoseStack pose) {
        m.box(pose, PodMesh.HULL, -9, 6, -7, 9, 38, 5);
        m.box(pose, PodMesh.INTERIOR, -7, 8, 5, 7, 35, 5.1F);
        m.box(pose, PodMesh.GLOW, -6, 33, 5.1F, 6, 34, 5.3F);
        m.box(pose, PodMesh.FRAME, -9, 6, 5, -7, 38, 7);
        m.box(pose, PodMesh.FRAME, 7, 6, 5, 9, 38, 7);
        m.box(pose, PodMesh.FRAME, -7, 35, 5, 7, 38, 7);
        // 隅の肋と帯
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                m.box(pose, PodMesh.FRAME, sx * 8, 4, sz * 6, sx * 10, 40, sz * 8);
            }
        }
        for (float y : new float[] {15, 28}) {
            m.box(pose, PodMesh.FRAME, -9.5F, y, -7.5F, 9.5F, y + 2, -6.5F);
            m.box(pose, PodMesh.FRAME, -9.5F, y, -7.5F, -8.5F, y + 2, 5);
            m.box(pose, PodMesh.FRAME, 8.5F, y, -7.5F, 9.5F, y + 2, 5);
        }
        m.box(pose, PodMesh.STRIPE, -9.3F, 7, -7.3F, 9.3F, 10, 5);
        m.box(pose, PodMesh.GLOW, -9.4F, 19, -3, -9, 25, 1);
        m.box(pose, PodMesh.GLOW, 9, 19, -3, 9.4F, 25, 1);
        // 上: 縁の板と、減速の傘を収めた箱
        m.box(pose, PodMesh.FRAME, -10, 38, -8, 10, 40, 8);
        m.box(pose, PodMesh.VENT, -6, 40, -4.5F, 6, 44, 4.5F);
        m.box(pose, PodMesh.STRIPE, -6.3F, 40.5F, -4.8F, 6.3F, 41.5F, 4.8F);
        m.box(pose, PodMesh.GLOW, -0.6F, 44, -0.6F, 0.6F, 46, 0.6F);
        // 下: 耐熱の底と、逆噴射の4つの口
        m.box(pose, PodMesh.SHIELD, -8.5F, 3, -6.5F, 8.5F, 6, 6.5F);
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                m.box(pose, PodMesh.FRAME, sx * 5 - 1.5F, 0, sz * 3.5F - 1.5F, sx * 5 + 1.5F, 3, sz * 3.5F + 1.5F);
                m.box(pose, PodMesh.INTERIOR, sx * 5 - 1, -0.1F, sz * 3.5F - 1, sx * 5 + 1, 0, sz * 3.5F + 1);
            }
        }
    }

    /** 前の扉（蝶番の位置が原点、外が +Z）。内側には坂の滑り止め。 */
    private static void hatch(PodMesh m, PoseStack pose) {
        m.box(pose, PodMesh.HULL, -7, 0, -2, 7, 29, 0);
        m.box(pose, PodMesh.FRAME, -7, 27, -2.3F, 7, 29, 0.3F);
        m.box(pose, PodMesh.STRIPE, -6, 2, 0, 6, 5, 0.4F);
        m.box(pose, PodMesh.VENT, -5, 8, 0, 5, 14, 0.35F);
        m.box(pose, PodMesh.GLOW, -3, 19, 0, 3, 23, 0.4F);
        m.box(pose, PodMesh.FRAME, -7.5F, 16, -2.3F, 7.5F, 17.5F, 0.3F);
        m.box(pose, PodMesh.INTERIOR, -6, 1, -2.2F, 6, 27, -2);
        for (float y = 4; y < 26; y += 5) {
            m.box(pose, PodMesh.FRAME, -5.5F, y, -2.8F, 5.5F, y + 1, -2.2F);
        }
    }
}
