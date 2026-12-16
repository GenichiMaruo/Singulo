package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** 建設中の昇降路と受け渡し場所。足場が何枚あっても描画はステーション1台につき1回。 */
public class ConstructionStationRenderer implements BlockEntityRenderer<ConstructionStationBlockEntity> {
    private static final int SHAFT = 0x7CC8FF, RING = 0xBCEBFF, WAIT = 0xFFBB53, READY = 0x63FFD0;

    public ConstructionStationRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(ConstructionStationBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!be.active() || be.getLevel() == null) return;
        BlockPos origin = be.getBlockPos(), base = be.shaft(), site = be.landing();
        var bounds = be.workBounds();
        if (bounds != null) enclosure(pose.last(), FxDraw.lateGlow(buffers), bounds, origin, base);
        float time = be.getLevel().getGameTime() % 240 + pt;
        int height = site.getY() - base.getY() + 1;
        if (height > 0) {
            pose.pushPose();
            center(pose, origin, base);
            shaft(pose, buffers, time, height);
            pose.popPose();
        }
        pose.pushPose();
        center(pose, origin, site);
        stagingArea(pose, FxDraw.lateGlow(buffers), time, be.supplied());
        pose.popPose();
    }

    /** 昇降路。淡い筒の縁に、作業階へ上る切れ目のある環。長い昇降路でも環は8段まで。 */
    static void shaft(PoseStack pose, MultiBufferSource buffers, float time, int height) {
        VertexConsumer glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        FxVolume.cylinder(pose.last(), glow, 0.43F, 0, height, 16, 4, SHAFT, 6, 95, 2,
                (angle, y) -> Math.min(1, (height - y) * 2));
        VertexConsumer late = FxDraw.lateGlow(buffers);
        FxDraw.ring(pose.last(), late, 0.36F, 0.44F, SHAFT, 180, 80);
        int rings = Math.min(8, (height + 1) / 2);
        for (int i = 0; i < rings; i++) {
            float y = (i + time % 40 / 40F) * height / rings;
            float fade = Math.min(1, Math.min(y, height - y) * 3);
            pose.pushPose();
            pose.translate(0, y, 0);
            for (int side = 0; side < 4; side++) {
                float angle = time * 1.5F + side * 90;
                FxDraw.sector(pose.last(), late, 0.35F, 0.425F, angle, angle + 65, RING, (int) (145 * fade), 0);
            }
            pose.popPose();
        }
    }

    /** 最下段の仮囲い。足場や手すりと重ならないよう、床の外側に沿って一枚ずつ張る。 */
    private static void enclosure(PoseStack.Pose p, VertexConsumer vc, AABB bounds, BlockPos origin, BlockPos shaft) {
        float x0 = (float) (bounds.minX - origin.getX()), x1 = (float) (bounds.maxX - origin.getX());
        float z0 = (float) (bounds.minZ - origin.getZ()), z1 = (float) (bounds.maxZ - origin.getZ());
        int sx = shaft.getX() - origin.getX(), sz = shaft.getZ() - origin.getZ();
        wall(p, vc, true, z0 - 0.035F, x0, x1, sz == z0 - 1 ? sx : Integer.MIN_VALUE);
        wall(p, vc, true, z1 + 0.035F, x0, x1, sz == z1 ? sx : Integer.MIN_VALUE);
        wall(p, vc, false, x0 - 0.035F, z0, z1, sx == x0 - 1 ? sz : Integer.MIN_VALUE);
        wall(p, vc, false, x1 + 0.035F, z0, z1, sx == x1 ? sz : Integer.MIN_VALUE);
    }

    private static void wall(PoseStack.Pose p, VertexConsumer vc, boolean alongX, float plane, float start, float end, int door) {
        float left = start - 0.035F;
        for (int i = (int) start; i < end; ) {
            if (i == door) {
                left = ++i;
                continue;
            }
            int next = Math.min(i + 2, (int) end);
            if (door > i && door < next) next = door;
            float right = next == end ? end + 0.035F : next;
            // 不透明度の違う帯と中央の窓を突き合わせ、重なりや視点による明滅を防ぐ。
            var panel = new WallPanel(p, vc, alongX, plane);
            float a = left + 0.018F, b = right - 0.018F;
            panel.strip(left, a, 0.025F, 2, 0x78C8D5, 170, 190);
            panel.strip(b, right, 0.025F, 2, 0x78C8D5, 170, 190);
            panel.strip(a, b, 0.025F, 0.18F, 0x174B60, 164, 142);
            panel.strip(a, b, 0.18F, 0.205F, 0x57D6E4, 171, 171);
            panel.strip(a, b, 0.205F, 0.91F, 0x328AA4, 84, 40);
            panel.strip(a, b, 0.91F, 0.935F, 0x86CADA, 102, 102);
            panel.strip(a, b, 0.935F, 1.9F, 0x58C9DC, 35, 50);
            panel.strip(a, b, 1.9F, 1.965F, 0x1B526A, 163, 163);
            panel.strip(a, a + 0.13F, 1.965F, 2, 0xFFBD4C, 225, 225);
            panel.strip(a + 0.13F, b - 0.13F, 1.965F, 2, 0x8CF4F6, 185, 185);
            panel.strip(b - 0.13F, b, 1.965F, 2, 0xFFBD4C, 225, 225);
            left = right;
            i = next;
        }
    }

    private record WallPanel(PoseStack.Pose pose, VertexConsumer vc, boolean alongX, float plane) {
        void strip(float a, float b, float bottom, float top, int color, int low, int high) {
            point(a, bottom, color, low);
            point(b, bottom, color, low);
            point(b, top, color, high);
            point(a, top, color, high);
        }

        private void point(float offset, float y, int color, int alpha) {
            FxDraw.vertex(vc, pose, alongX ? offset : plane, y, alongX ? plane : offset,
                    color, alpha, FxDraw.FULL_BRIGHT, alongX ? 0 : -1, 0, alongX ? 1 : 0);
        }
    }

    private static void center(PoseStack pose, BlockPos origin, BlockPos feet) {
        pose.translate(feet.getX() - origin.getX() + 0.5, feet.getY() - origin.getY() + 0.015, feet.getZ() - origin.getZ() + 0.5);
    }

    /** 空きは琥珀の四隅。荷が届くと緑に変わり、箱の像も浮かぶ。 */
    private static void stagingArea(PoseStack pose, VertexConsumer late, float time, boolean supplied) {
        int color = supplied ? READY : WAIT;
        int alpha = supplied ? 210 : (int) (145 + 45 * Mth.sin(time * Mth.TWO_PI / 60));
        for (int side = 0; side < 4; side++) {
            FxDraw.box(pose, late, -0.43F, 0, -0.43F, -0.16F, 0.028F, -0.38F, FxDraw.FULL_BRIGHT, color, alpha);
            FxDraw.box(pose, late, -0.43F, 0, -0.38F, -0.38F, 0.028F, -0.16F, FxDraw.FULL_BRIGHT, color, alpha);
            pose.mulPose(Axis.YP.rotationDegrees(90));
        }
        if (!supplied) return;
        pose.translate(0, 0.12 + 0.025 * Mth.sin(time * Mth.TWO_PI / 60), 0);
        FxDraw.box(pose, late, -0.25F, 0, -0.25F, 0.25F, 0.35F, 0.25F, FxDraw.FULL_BRIGHT, READY, 80);
        for (int side = 0; side < 2; side++) {
            FxDraw.box(pose, late, -0.035F, -0.008F, -0.26F, 0.035F, 0.36F, 0.26F, FxDraw.FULL_BRIGHT, 0xD9FFF3, 150);
            pose.mulPose(Axis.YP.rotationDegrees(90));
        }
    }

    @Override
    public boolean shouldRenderOffScreen(ConstructionStationBlockEntity be) {
        return true;
    }

    @Override
    public AABB getRenderBoundingBox(ConstructionStationBlockEntity be) {
        AABB station = new AABB(be.getBlockPos());
        if (!be.active()) return station;
        var area = station.minmax(new AABB(be.shaft())).minmax(new AABB(be.landing()));
        if (be.workBounds() != null) area = area.minmax(be.workBounds()).expandTowards(0, 1, 0);
        return area.inflate(0.05);
    }
}
