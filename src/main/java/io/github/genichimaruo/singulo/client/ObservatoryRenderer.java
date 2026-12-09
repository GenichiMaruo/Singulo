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
 * （{@link DishPartBlock#FORMED}）ので、ここでコアの上に、架台・回転台・皿の中心の軸受け・皿（放物面の反射鏡）・裏の骨組み・支柱・
 * 受信機と、それを支える4本の脚を描く。皿は白いパネルを少しずつすき間をあけて並べ、すき間から裏の暗い面が見えて継ぎ目になる。
 * <p>
 * 部品どうしは重ねない。同じ面に2枚の面を置いたり、面どうしが突き抜けたりすると、遠くでちらつく。
 * <ul>
 * <li>どの面も1回だけ、外向きの法線で描く（{@link #bar}。表と裏の2枚を重ねる描き方は、裏を落とさない描き方では2枚が争う）</li>
 * <li>積み重ねる部品は、細い方の端を太い方の中へ入れて、端の面を同じ高さにそろえない。台はコアの上面より少し下から始める</li>
 * <li>皿の面は中心の軸受けの外から始め、支柱は軸受けの中から立てる。裏の肋は裏の面の下に、曲面に沿って離して通す</li>
 * <li>脚は縁の上の受け金から立ち、皿の上を離れて受信機の中へ入る</li>
 * </ul>
 * 観測中・合わせているあいだ（コアの {@code lit}）は、受信機の口が光り、空から降りる電波の輪と、皿の上を縁から中心へ集まる
 * 光の輪を、{@link GlowDepth#of} で淡く描く。形ができているかは、コアの上の架台の見た目（組み上がり）で決める（手元へ送る値を足さない）。
 */
public class ObservatoryRenderer implements BlockEntityRenderer<ObservatoryBlockEntity> {
    /** 皿の底と縁の高さ（コアの下の面から）と、縁の半径。皿は y = VERTEX + K r²。 */
    static final float VERTEX = 2.45F, RIM_Y = 3.95F, RIM_R = 2.42F, K = (RIM_Y - VERTEX) / (RIM_R * RIM_R);
    /** 表のパネルと裏の面の間（縦）。 */
    private static final float THICK = 0.06F;
    /** 中心の軸受けの半径と、皿の面が始まる半径。 */
    private static final float HUB_R = 0.26F, DISH_IN = 0.28F;
    /** 縁の輪: 外の半径、上の面の高さ（縁の表から）、厚み。 */
    private static final float RIM_OUT = RIM_R + 0.08F, RIM_LIFT = 0.02F, RIM_H = 0.11F;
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

        // 架台: 台（コアの上面より少し下から）、柱、回転台、皿の中心の軸受け。細い方の端は太い方の中に入れる
        bar(last, vc, new Vec3(0, 0.97, 0), new Vec3(0, 1.12, 0), 0.82F, DARK, lit);
        bar(last, vc, new Vec3(0, 1.10, 0), new Vec3(0, 2.02, 0), 0.46F, STEEL, lit);
        bar(last, vc, new Vec3(0, 2.00, 0), new Vec3(0, 2.22, 0), 0.74F, STEEL_LIGHT, lit);
        cylinder(last, vc, 2.20F, VERTEX + 0.03F, HUB_R, STEEL, lit);

        // 皿: 表の白いパネル（すき間をあけて）と、裏の暗い面、縁の輪
        dish(last, vc, lit);

        // 裏の骨組み: 軸受けから皿の裏へ広がる8本の肋（裏の面に沿って、下へ離して）
        for (int i = 0; i < 8; i++) {
            float a = Mth.TWO_PI * i / 8 + Mth.PI / 8;
            Vec3 prev = null;
            for (int k = 0; k <= 6; k++) {
                float r = 0.2F + (RIM_R - 0.25F) * k / 6;
                Vec3 p = new Vec3(Mth.cos(a) * r, dishY(r) - THICK - 0.13, Mth.sin(a) * r);
                if (prev != null) bar(last, vc, prev, p, 0.07F, DARK, lit);
                prev = p;
            }
        }

        // 支柱（軸受けの中から）と受信機（支柱の先は受信機の中へ）、受信機のふた
        bar(last, vc, new Vec3(0, VERTEX, 0), new Vec3(0, RX_BOTTOM + 0.04, 0), 0.13F, STEEL_LIGHT, lit);
        bar(last, vc, new Vec3(0, RX_BOTTOM, 0), new Vec3(0, RX_TOP, 0), RX_HALF * 2, STEEL_LIGHT, lit);
        bar(last, vc, new Vec3(0, RX_TOP - 0.03, 0), new Vec3(0, RX_TOP + 0.06, 0), RX_HALF * 2 + 0.08F, DARK, lit);

        // 受信機を支える4本の脚: 縁の上の受け金から、受信機の中へ
        float rimTop = dishY(RIM_R) + RIM_LIFT, footR = (RIM_R + RIM_OUT) / 2;
        for (int k = 0; k < 4; k++) {
            float a = Mth.HALF_PI * k + Mth.PI / 4;
            float c = Mth.cos(a), sn = Mth.sin(a);
            Vec3 foot = new Vec3(c * footR, rimTop - 0.02, sn * footR);
            bar(last, vc, foot, foot.add(0, 0.09, 0), 0.12F, DARK, lit);
            Vec3 head = new Vec3(c * RX_HALF * 0.7, RX_BOTTOM + 0.25, sn * RX_HALF * 0.7);
            bar(last, vc, foot.add(0, 0.06, 0), head, 0.06F, STEEL, lit);
        }

        if (on) glow(pose, buffers, time);
        pose.popPose();
    }

    private static Vec3 surface(float r, float a, float drop) {
        return new Vec3(Mth.cos(a) * r, dishY(r) - drop, Mth.sin(a) * r);
    }

    /** 放物面の皿。表はパネルごとに少し内側へ縮めて、すき間に裏の面が見えるようにする。縁には閉じた鋼の輪。 */
    private static void dish(PoseStack.Pose last, VertexConsumer vc, int light) {
        float gap = 0.018F;
        for (int i = 0; i < RINGS; i++) {
            float r0 = DISH_IN + (RIM_R - DISH_IN) * i / RINGS, r1 = DISH_IN + (RIM_R - DISH_IN) * (i + 1) / RINGS;
            int segments = i == 0 ? SEGMENTS / 4 : i < 3 ? SEGMENTS / 2 : SEGMENTS;
            for (int j = 0; j < segments; j++) {
                float a0 = Mth.TWO_PI * j / segments, a1 = Mth.TWO_PI * (j + 1) / segments;
                // 裏（すき間なく、少し下）
                quad(last, vc, surface(r0, a0, THICK), surface(r1, a0, THICK), surface(r1, a1, THICK), surface(r0, a1, THICK),
                        BACK, light, -1);
                // 表のパネル
                float ri = r0 + gap, ro = r1 - gap;
                float da = gap / ((ri + ro) / 2);
                float b0 = a0 + da, b1 = a1 - da;
                int rgb = (i + j) % 2 == 0 ? PANEL : PANEL_ALT;
                quad(last, vc, surface(ri, b0, 0), surface(ro, b0, 0), surface(ro, b1, 0), surface(ri, b1, 0), rgb, light, 1);
            }
        }
        // 縁の輪（上・外・下・内の4面で閉じる）。内の面は皿の縁の裏の面の端から、上の面まで
        float top = dishY(RIM_R) + RIM_LIFT, bottom = top - RIM_H;
        for (int j = 0; j < SEGMENTS; j++) {
            float a0 = Mth.TWO_PI * j / SEGMENTS, a1 = Mth.TWO_PI * (j + 1) / SEGMENTS;
            Vec3 i0 = ring(RIM_R, a0, top), i1 = ring(RIM_R, a1, top), o0 = ring(RIM_OUT, a0, top), o1 = ring(RIM_OUT, a1, top);
            Vec3 ib0 = ring(RIM_R, a0, bottom), ib1 = ring(RIM_R, a1, bottom), ob0 = ring(RIM_OUT, a0, bottom), ob1 = ring(RIM_OUT, a1, bottom);
            quad(last, vc, i0, o0, o1, i1, STEEL_LIGHT, light, 2);
            quad(last, vc, o0, ob0, ob1, o1, STEEL, light, 0);
            quad(last, vc, ib0, ob0, ob1, ib1, DARK, light, -2);
            quad(last, vc, i0, ib0, ib1, i1, STEEL, light, 3);
        }
    }

    private static Vec3 ring(float r, float a, float y) {
        return new Vec3(Mth.cos(a) * r, y, Mth.sin(a) * r);
    }

    /**
     * 四角（1回だけ）。up = 1 なら放物面の内向きの法線、-1 なら外向き、0 なら外周の横向き、3 なら内周の内向き、2 / -2 なら真上 / 真下。
     */
    private static void quad(PoseStack.Pose last, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, int rgb, int light, int up) {
        Vec3 mid = p0.add(p1).add(p2).add(p3).scale(0.25);
        Vec3 n = switch (up) {
            case 0 -> new Vec3(mid.x, 0, mid.z).normalize();
            case 3 -> new Vec3(-mid.x, 0, -mid.z).normalize();
            case 2 -> new Vec3(0, 1, 0);
            case -2 -> new Vec3(0, -1, 0);
            default -> new Vec3(-2 * K * mid.x, 1, -2 * K * mid.z).normalize().scale(up);
        };
        for (Vec3 p : new Vec3[]{p0, p1, p2, p3}) {
            FxDraw.vertex(vc, last, (float) p.x, (float) p.y, (float) p.z, rgb, 255, light, (float) n.x, (float) n.y, (float) n.z);
        }
    }

    /** 四角い断面の棒（どの面も1回だけ、外向きの法線で）。 */
    private static void bar(PoseStack.Pose last, VertexConsumer vc, Vec3 from, Vec3 to, float width, int rgb, int light) {
        Vec3 axis = to.subtract(from);
        if (axis.lengthSqr() < 1e-6) return;
        Vec3 dir = axis.normalize();
        Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 a = dir.cross(up).normalize().scale(width / 2);
        Vec3 b = dir.cross(a).normalize().scale(width / 2);
        Vec3[] corner = {a.add(b), a.subtract(b), a.scale(-1).subtract(b), a.scale(-1).add(b)};
        for (int k = 0; k < 4; k++) {
            Vec3 c0 = corner[k], c1 = corner[(k + 1) % 4];
            face(last, vc, from.add(c0), from.add(c1), to.add(c1), to.add(c0), c0.add(c1).normalize(), rgb, light);
        }
        face(last, vc, from.add(corner[0]), from.add(corner[1]), from.add(corner[2]), from.add(corner[3]), dir.scale(-1), rgb, light);
        face(last, vc, to.add(corner[0]), to.add(corner[1]), to.add(corner[2]), to.add(corner[3]), dir, rgb, light);
    }

    /** 縦の円柱（側面と上下のふた。16角）。 */
    private static void cylinder(PoseStack.Pose last, VertexConsumer vc, float y0, float y1, float r, int rgb, int light) {
        int seg = 16;
        for (int j = 0; j < seg; j++) {
            float a0 = Mth.TWO_PI * j / seg, a1 = Mth.TWO_PI * (j + 1) / seg;
            Vec3 b0 = ring(r, a0, y0), b1 = ring(r, a1, y0), t0 = ring(r, a0, y1), t1 = ring(r, a1, y1);
            float mid = (a0 + a1) / 2;
            face(last, vc, b0, b1, t1, t0, new Vec3(Mth.cos(mid), 0, Mth.sin(mid)), rgb, light);
            Vec3 cTop = new Vec3(0, y1, 0), cBottom = new Vec3(0, y0, 0);
            face(last, vc, cTop, t0, t1, cTop, new Vec3(0, 1, 0), rgb, light);
            face(last, vc, cBottom, b1, b0, cBottom, new Vec3(0, -1, 0), rgb, light);
        }
    }

    private static void face(PoseStack.Pose last, VertexConsumer vc, Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, Vec3 n, int rgb, int light) {
        for (Vec3 p : new Vec3[]{p0, p1, p2, p3}) {
            FxDraw.vertex(vc, last, (float) p.x, (float) p.y, (float) p.z, rgb, 255, light, (float) n.x, (float) n.y, (float) n.z);
        }
    }

    /** 観測中の光: 受信機の口、空から降りる電波の輪、皿の上を縁から中心へ集まる輪（どれも面から離して浮かべる）。 */
    private static void glow(PoseStack pose, MultiBufferSource buffers, float time) {
        VertexConsumer g = GlowDepth.of(buffers, FxDraw.WHITE);
        float breathe = 0.75F + 0.25F * Mth.sin(time * 0.12F);
        pose.pushPose();
        pose.translate(0, RX_BOTTOM - 0.04, 0);
        FxDraw.ring(pose.last(), g, 0.08F, RX_HALF * 0.85F, CORE, (int) (190 * breathe), (int) (90 * breathe));
        FxDraw.ring(pose.last(), g, RX_HALF * 0.85F, RX_HALF * 1.6F, HOLO, (int) (70 * breathe), 0);
        pose.popPose();
        for (int k = 0; k < 3; k++) {
            float t = (time * 0.012F + k / 3F) % 1F;
            // 空から降りて受信機へ（降りるほど小さく）
            pose.pushPose();
            pose.translate(0, RX_TOP + 0.2F + 2.4F * (1 - t), 0);
            float r = 0.35F + 1.5F * (1 - t);
            int a = (int) (70 * Math.min(1, t * 4) * Math.min(1, (1 - t) * 3));
            FxDraw.ring(pose.last(), g, r - 0.04F, r, HOLO, a, a / 3);
            pose.popPose();
            // 皿の縁から中心へ（皿の面に沿って、少し上を）
            float s = (time * 0.008F + k / 3F) % 1F;
            float rr = (RIM_R - 0.1F) * (1 - s) + (DISH_IN + 0.15F) * s;
            pose.pushPose();
            pose.translate(0, dishY(rr) + 0.05F, 0);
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
