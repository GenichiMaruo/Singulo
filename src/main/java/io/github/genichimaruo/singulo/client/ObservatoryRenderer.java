package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.astro.DishPartBlock;
import io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 組み上がった天文観測所（0.26.0）を、ひと続きの電波望遠鏡として描く。形ができると部品のブロックは見えなくなる
 * （{@link DishPartBlock#FORMED}）ので、ここでコアの上に、架台・回転台・皿（放物面の反射鏡）・裏の骨組み・支柱・
 * 受信機と、それを支える4本の脚を描く。皿は白いパネルを少しずつすき間をあけて並べ、すき間から裏の暗い面が見えて継ぎ目になる。
 * <p>
 * 観測中・合わせているあいだ（コアの {@code lit}）は、受信機の口が光り、空から降りる電波の輪と、皿の上を縁から中心へ集まる
 * 光の輪を、{@link GlowDepth#of} で淡く描く。形ができているかは、コアの上の架台の見た目（組み上がり）で決める（手元へ送る値を足さない）。
 */
public class ObservatoryRenderer implements BlockEntityRenderer<ObservatoryBlockEntity> {
    /** 皿の底と縁の高さ（コアの下の面から）と、縁の半径。皿は y = VERTEX + K r²。 */
    static final float VERTEX = 2.45F, RIM_Y = 3.95F, RIM_R = 2.42F, K = (RIM_Y - VERTEX) / (RIM_R * RIM_R);
    private static final float THICK = 0.06F;
    private static final int RINGS = 6, SEGMENTS = 32;
    /** 受信機（電波受信機の段のまん中）。 */
    private static final float RX_BOTTOM = 4.35F, RX_TOP = 4.95F, RX_HALF = 0.2F;

    private static final int PANEL = 0xEEF1F5, PANEL_ALT = 0xE2E7EE, BACK = 0x4A5262, STEEL = 0x7A8394, STEEL_LIGHT = 0xA4ADBC,
            DARK = 0x3A404C, HOLO = 0x96E1FF, CORE = 0xE6F8FF;

    public ObservatoryRenderer(BlockEntityRendererProvider.Context context) {}

    static float dishY(float r) {
        return VERTEX + K * r * r;
    }

    @Override
    public void render(ObservatoryBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) return;
        BlockPos pos = be.getBlockPos();
        if (!DishPartBlock.formed(level.getBlockState(pos.above()))) return;
        BlockState core = be.getBlockState();
        boolean on = core.hasProperty(AbstractMachineBlock.LIT) && core.getValue(AbstractMachineBlock.LIT);
        int lit = LevelRenderer.getLightColor(level, pos.above(3));
        float time = level.getGameTime() + pt;

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        PoseStack.Pose last = pose.last();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(FxDraw.WHITE));

        // 架台: 台の縁、柱、回転台、皿を抱える左右の腕
        FxDraw.rod(last, vc, new Vec3(0, 1.0, 0), new Vec3(0, 1.12, 0), 0.82F, DARK, lit);
        FxDraw.rod(last, vc, new Vec3(0, 1.12, 0), new Vec3(0, 2.05, 0), 0.46F, STEEL, lit);
        FxDraw.rod(last, vc, new Vec3(0, 2.0, 0), new Vec3(0, 2.22, 0), 0.74F, STEEL_LIGHT, lit);
        for (int s = -1; s <= 1; s += 2) {
            FxDraw.rod(last, vc, new Vec3(0.36 * s, 2.2, 0), new Vec3(0.36 * s, VERTEX + 0.02, 0), 0.1F, STEEL, lit);
        }

        // 皿: 表の白いパネル（すき間をあけて）と、裏の暗い面
        dish(last, vc, lit);

        // 裏の骨組み: 回転台から皿の裏へ広がる8本の肋
        for (int i = 0; i < 8; i++) {
            float a = Mth.TWO_PI * i / 8 + Mth.PI / 8;
            Vec3 prev = new Vec3(0, VERTEX - 0.12, 0);
            for (float r : new float[]{0.8F, 1.6F, 2.3F}) {
                Vec3 p = new Vec3(Mth.cos(a) * r, dishY(r) - THICK - 0.05, Mth.sin(a) * r);
                FxDraw.rod(last, vc, prev, p, 0.07F, DARK, lit);
                prev = p;
            }
        }

        // 支柱と受信機、受信機を支える4本の脚
        FxDraw.rod(last, vc, new Vec3(0, VERTEX - 0.02, 0), new Vec3(0, RX_BOTTOM, 0), 0.13F, STEEL_LIGHT, lit);
        FxDraw.rod(last, vc, new Vec3(0, RX_BOTTOM, 0), new Vec3(0, RX_TOP, 0), RX_HALF * 2, STEEL_LIGHT, lit);
        FxDraw.rod(last, vc, new Vec3(0, RX_TOP, 0), new Vec3(0, RX_TOP + 0.06, 0), RX_HALF * 2 + 0.08F, DARK, lit);
        for (int k = 0; k < 4; k++) {
            float a = Mth.HALF_PI * k + Mth.PI / 4;
            float rr = RIM_R - 0.08F;
            Vec3 foot = new Vec3(Mth.cos(a) * rr, dishY(rr) + 0.02, Mth.sin(a) * rr);
            Vec3 head = new Vec3(Mth.cos(a) * RX_HALF * 1.1, RX_BOTTOM + 0.25, Mth.sin(a) * RX_HALF * 1.1);
            FxDraw.rod(last, vc, foot, head, 0.06F, STEEL, lit);
        }

        if (on) glow(pose, buffers, time);
        pose.popPose();
    }

    private static Vec3 surface(float r, float a, float drop) {
        return new Vec3(Mth.cos(a) * r, dishY(r) - drop, Mth.sin(a) * r);
    }

    /** 放物面の皿。表はパネルごとに少し内側へ縮めて、すき間に裏の面が見えるようにする。縁には鋼の帯。 */
    private static void dish(PoseStack.Pose last, VertexConsumer vc, int light) {
        float gap = 0.018F;
        for (int i = 0; i < RINGS; i++) {
            float r0 = RIM_R * i / RINGS, r1 = RIM_R * (i + 1) / RINGS;
            int segments = i == 0 ? SEGMENTS / 4 : i < 3 ? SEGMENTS / 2 : SEGMENTS;
            for (int j = 0; j < segments; j++) {
                float a0 = Mth.TWO_PI * j / segments, a1 = Mth.TWO_PI * (j + 1) / segments;
                // 裏（すき間なく、少し下）
                quad(last, vc, surface(r0, a0, THICK), surface(r1, a0, THICK), surface(r1, a1, THICK), surface(r0, a1, THICK),
                        BACK, light, -1);
                // 表のパネル
                float ri = i == 0 ? 0 : r0 + gap, ro = r1 - gap;
                float da = gap / Math.max(0.3F, (ri + ro) / 2);
                float b0 = a0 + da, b1 = a1 - da;
                int rgb = (i + j) % 2 == 0 ? PANEL : PANEL_ALT;
                quad(last, vc, surface(ri, b0, 0), surface(ro, b0, 0), surface(ro, b1, 0), surface(ri, b1, 0), rgb, light, 1);
            }
        }
        // 縁の帯（表の縁から裏の縁まで）と、外へ少し張り出した縁
        for (int j = 0; j < SEGMENTS; j++) {
            float a0 = Mth.TWO_PI * j / SEGMENTS, a1 = Mth.TWO_PI * (j + 1) / SEGMENTS;
            float out = RIM_R + 0.07F;
            Vec3 t0 = surface(RIM_R, a0, -0.02F), t1 = surface(RIM_R, a1, -0.02F);
            Vec3 o0 = new Vec3(Mth.cos(a0) * out, t0.y, Mth.sin(a0) * out), o1 = new Vec3(Mth.cos(a1) * out, t1.y, Mth.sin(a1) * out);
            Vec3 d0 = o0.subtract(0, THICK + 0.04, 0), d1 = o1.subtract(0, THICK + 0.04, 0);
            quad(last, vc, t0, o0, o1, t1, STEEL_LIGHT, light, 1);
            quad(last, vc, o0, d0, d1, o1, STEEL, light, 0);
        }
    }

    /** 四角（両面を描く描き方で）。up = 1 なら放物面の内向きの法線、-1 なら外向き、0 なら外周の横向き。 */
    private static void quad(PoseStack.Pose last, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int rgb, int light, int up) {
        Vec3 mid = p0.add(p1).add(p2).add(p3).scale(0.25);
        Vec3 n = up == 0 ? new Vec3(mid.x, 0, mid.z).normalize()
                : new Vec3(-2 * K * mid.x, 1, -2 * K * mid.z).normalize().scale(up);
        for (Vec3 p : new Vec3[]{p0, p1, p2, p3}) {
            FxDraw.vertex(vc, last, (float) p.x, (float) p.y, (float) p.z, rgb, 255, light, (float) n.x, (float) n.y, (float) n.z);
        }
    }

    /** 観測中の光: 受信機の口、空から降りる電波の輪、皿の上を縁から中心へ集まる輪。 */
    private static void glow(PoseStack pose, MultiBufferSource buffers, float time) {
        VertexConsumer g = GlowDepth.of(buffers, FxDraw.WHITE);
        float breathe = 0.75F + 0.25F * Mth.sin(time * 0.12F);
        pose.pushPose();
        pose.translate(0, RX_BOTTOM - 0.005, 0);
        FxDraw.ring(pose.last(), g, 0, RX_HALF * 0.85F, CORE, (int) (190 * breathe), (int) (90 * breathe));
        FxDraw.ring(pose.last(), g, RX_HALF * 0.85F, RX_HALF * 1.6F, HOLO, (int) (70 * breathe), 0);
        pose.popPose();
        for (int k = 0; k < 3; k++) {
            float t = (time * 0.012F + k / 3F) % 1F;
            // 空から降りて受信機へ（降りるほど小さく）
            pose.pushPose();
            pose.translate(0, RX_TOP + 2.4F * (1 - t), 0);
            float r = 0.35F + 1.5F * (1 - t);
            int a = (int) (70 * Math.min(1, t * 4) * Math.min(1, (1 - t) * 3));
            FxDraw.ring(pose.last(), g, r - 0.04F, r, HOLO, a, a / 3);
            pose.popPose();
            // 皿の縁から中心へ（皿の面に沿って）
            float s = (time * 0.008F + k / 3F) % 1F;
            float rr = RIM_R * (1 - s) * 0.97F + 0.12F;
            pose.pushPose();
            pose.translate(0, dishY(rr) + 0.012F, 0);
            int b = (int) (60 * Math.min(1, s * 5) * (1 - s));
            FxDraw.ring(pose.last(), g, rr - 0.05F, rr, HOLO, b, b);
            pose.popPose();
        }
    }

    @Override
    public boolean shouldRenderOffScreen(ObservatoryBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    @Override
    public AABB getRenderBoundingBox(ObservatoryBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(3, 0, 3).expandTowards(0, 6, 0);
    }
}
