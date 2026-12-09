package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import net.minecraft.client.Minecraft;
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
 * 重力リフトの光の昇降路（0.26.0）。どれも台の面（{@link GravityLiftBlockEntity#start}）から始まり、出口へ向かって薄くなる。
 * <ul>
 * <li>台の面: 光の口の輪と、ゆっくり回る4つの弧（流れの向きに回る）、中心の芯</li>
 * <li>道: 四方の淡い光の幕（下ほど明るい）、四隅の光の線、流れの向きへねじれながら進む2本のらせん</li>
 * <li>流れ: 1ブロックごとに進む光の輪（途中で少し広がる）と、流れに乗って上る小さな光の粒</li>
 * <li>出口: うすい光の輪（降りる高さの目印）</li>
 * </ul>
 * 流れが台へ向かうときは菫色。光は加算の光（{@link JetForgeRenderTypes#GLOW}）で、{@link GlowDepth#additive} を通して
 * 雲・天気まで描き終えてから、固体の奥行きと比べて足す。道の光はほとんどが淡く、深度を書かない（{@link GlowDepth#of} は濃い所しか
 * 深度を書かない）ので、ブロックエンティティの時点で描くと、あとから描く雲が道の奥にあっても手前に重なって見える。
 */
public class GravityLiftRenderer implements BlockEntityRenderer<GravityLiftBlockEntity> {
    private static final int LIGHT = 0x8FD4FF, CORE = 0xE6F7FF;
    private static final int REVERSE_LIGHT = 0xC4A0FF, REVERSE_CORE = 0xF2E8FF;
    private static final float HALF = 0.47F;

    public GravityLiftRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GravityLiftBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = be.getBlockState();
        if (be.getLevel() == null || be.length() <= 0 || !state.hasProperty(GravityLiftBlock.LIT) || !state.getValue(GravityLiftBlock.LIT)) {
            return;
        }
        Vec3 u = GravityLiftBlockEntity.axis(state);
        float start = (float) GravityLiftBlockEntity.start(state) + 0.004F;
        float end = (float) GravityLiftBlockEntity.reach(state, be.length());
        boolean reverse = state.getValue(GravityLiftBlock.REVERSE);
        int color = reverse ? REVERSE_LIGHT : LIGHT, core = reverse ? REVERSE_CORE : CORE;
        int dir = reverse ? -1 : 1;
        float time = be.getLevel().getGameTime() + pt;
        float span = end - start;
        VertexConsumer vc = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        Quaternionf toAxis = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f((float) u.x, (float) u.y, (float) u.z));
        pose.pushPose();
        pose.mulPose(toAxis);

        // 台の面: 光の口・回る弧・芯
        pose.pushPose();
        pose.translate(0, start, 0);
        float breathe = 0.8F + 0.2F * Mth.sin(time * 0.15F);
        FxDraw.ring(pose.last(), vc, 0.36F, HALF, color, (int) (150 * breathe), 20);
        FxDraw.ring(pose.last(), vc, 0F, 0.2F, core, (int) (120 * breathe), 0);
        float spin = time * 2.2F * dir;
        for (int k = 0; k < 4; k++) {
            FxDraw.sector(pose.last(), vc, 0.24F, 0.31F, spin + k * 90, spin + k * 90 + 52, core, 170, 60);
        }
        pose.popPose();

        // 四方の光の幕（下ほど明るく、出口で消える）と四隅の線
        for (int k = 0; k < 4; k++) {
            float a0 = Mth.HALF_PI * k + Mth.PI / 4, a1 = a0 + Mth.HALF_PI;
            float x0 = Mth.cos(a0) * HALF * Mth.SQRT_OF_TWO, z0 = Mth.sin(a0) * HALF * Mth.SQRT_OF_TWO;
            float x1 = Mth.cos(a1) * HALF * Mth.SQRT_OF_TWO, z1 = Mth.sin(a1) * HALF * Mth.SQRT_OF_TWO;
            curtain(pose.last(), vc, x0, z0, x1, z1, start, end, color, 38, 0);
            FxDraw.beam(pose.last(), vc, new Vec3(x0, start, z0), new Vec3(x0, end, z0), 0.018F, core, 90);
        }

        // 流れの向きへ進む2本のらせん（ひと巻き3ブロック）
        int steps = Math.max(8, (int) (span * 10));
        for (int strand = 0; strand < 2; strand++) {
            Vec3 prev = null;
            for (int i = 0; i <= steps; i++) {
                float y = start + span * i / steps;
                float a = (y - time * 0.05F * dir) * Mth.TWO_PI / 3F + strand * Mth.PI;
                Vec3 p = new Vec3(Mth.cos(a) * 0.36F, y, Mth.sin(a) * 0.36F);
                if (prev != null) {
                    float fade = edgeFade(y, start, end);
                    FxDraw.beam(pose.last(), vc, prev, p, 0.022F, color, (int) (95 * fade));
                }
                prev = p;
            }
        }

        // 1ブロックごとに進む光の輪（途中で少し広がる）
        float flow = (time * 0.05F) % 1F;
        int rings = Math.max(1, (int) span);
        for (int i = 0; i < rings; i++) {
            float k = ((dir > 0 ? i + flow : rings - i - flow) % rings + rings) % rings / rings;
            float y = start + k * span;
            float fade = edgeFade(y, start, end);
            if (fade <= 0.02F) continue;
            float swell = 1F + 0.08F * Mth.sin(k * Mth.PI);
            pose.pushPose();
            pose.translate(0, y, 0);
            FxDraw.ring(pose.last(), vc, 0.34F * swell, 0.43F * swell, color, (int) (125 * fade), (int) (20 * fade));
            pose.popPose();
        }

        // 出口の目印
        pose.pushPose();
        pose.translate(0, end, 0);
        FxDraw.ring(pose.last(), vc, 0.40F, HALF, core, (int) (70 * breathe), 0);
        pose.popPose();
        pose.popPose();

        // 流れに乗る光の粒（カメラの方を向く。道の軸の回転は使わず、軸に沿った位置だけ計算する）
        Quaternionf camera = Minecraft.getInstance().gameRenderer.getMainCamera().rotation();
        Vec3 e1 = u.cross(Math.abs(u.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 e2 = u.cross(e1).normalize();
        int motes = Math.min(96, (int) (span * 4));
        for (int i = 0; i < motes; i++) {
            long h = mix(be.getBlockPos().asLong() * 31 + i);
            float phase = (h & 0xFFFF) / 65535F, angle = ((h >>> 16) & 0xFFFF) / 65535F * Mth.TWO_PI;
            float radius = 0.08F + ((h >>> 32) & 0xFF) / 255F * 0.32F, speed = 0.012F + ((h >>> 40) & 0xFF) / 255F * 0.014F;
            float k = ((phase + time * speed * dir) % 1F + 1F) % 1F;
            float y = start + k * span;
            float fade = edgeFade(y, start, end);
            if (fade <= 0.05F) continue;
            float twist = angle + time * 0.03F * dir;
            Vec3 p = u.scale(y).add(e1.scale(Mth.cos(twist) * radius)).add(e2.scale(Mth.sin(twist) * radius));
            pose.pushPose();
            pose.translate(p.x, p.y, p.z);
            FxDraw.billboard(pose, vc, camera, 0.07F, core, (int) (170 * fade));
            pose.popPose();
        }
        pose.popPose();
    }

    /** 台と出口の近くで薄くする。 */
    private static float edgeFade(float y, float start, float end) {
        return Mth.clamp(Math.min((y - start) * 2.5F, (end - y) * 1.2F), 0F, 1F);
    }

    private static long mix(long x) {
        x ^= x >>> 33;
        x *= 0xFF51AFD7ED558CCDL;
        x ^= x >>> 33;
        x *= 0xC4CEB9FE1A85EC53L;
        return x ^ (x >>> 33);
    }

    /** 道の一辺の縦長の光の幕（両面）。下 y0 の透明度 a0 から、上 y1 の a1 へ。 */
    private static void curtain(PoseStack.Pose last, VertexConsumer vc, float x0, float z0, float x1, float z1,
                                float y0, float y1, int rgb, int a0, int a1) {
        int segments = Math.max(1, (int) ((y1 - y0) / 2F));
        for (int s = 0; s < segments; s++) {
            float ya = y0 + (y1 - y0) * s / segments, yb = y0 + (y1 - y0) * (s + 1) / segments;
            int aa = (int) Mth.lerp((float) s / segments, a0, a1), ab = (int) Mth.lerp((float) (s + 1) / segments, a0, a1);
            FxDraw.vertex(vc, last, x0, ya, z0, rgb, aa, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x1, ya, z1, rgb, aa, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x1, yb, z1, rgb, ab, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x0, yb, z0, rgb, ab, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x0, yb, z0, rgb, ab, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x1, yb, z1, rgb, ab, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x1, ya, z1, rgb, aa, FxDraw.FULL_BRIGHT, 0, 1, 0);
            FxDraw.vertex(vc, last, x0, ya, z0, rgb, aa, FxDraw.FULL_BRIGHT, 0, 1, 0);
        }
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
