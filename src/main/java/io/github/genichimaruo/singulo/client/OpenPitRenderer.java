package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.construction.OpenPitPlan;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;

/** 露天採掘場の範囲。地表の縁に琥珀の線と低い光の幕、作業中の段に水色の線を引き、足場へ渡る昇降路を光の筒で描く。 */
public class OpenPitRenderer implements BlockEntityRenderer<OpenPitStationBlockEntity> {
    private static final int RIM = 0xFFB84A, BENCH = 0x5FE3F0;
    private static final float LINE = 0.05F;

    public OpenPitRenderer(BlockEntityRendererProvider.Context context) {}

    private static boolean visible(OpenPitStationBlockEntity be) {
        return be.getLevel() != null && be.outline() && be.status() != OpenPitStationBlockEntity.Status.FINISHED;
    }

    @Override
    public void render(OpenPitStationBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        var shaft = be.shaft();
        if (shaft != null) {
            var at = shaft.subtract(be.getBlockPos());
            pose.pushPose();
            pose.translate(at.getX() + 0.5, at.getY() + 0.015, at.getZ() + 0.5);
            ConstructionStationRenderer.shaft(pose, buffers, be.getLevel().getGameTime() % 240 + pt, be.shaftHeight());
            pose.popPose();
        }
        if (!visible(be)) return;
        var plan = be.plan();
        VertexConsumer late = FxDraw.lateGlow(buffers);
        pose.pushPose();
        pose.translate(-plan.station.getX(), -plan.station.getY(), -plan.station.getZ());
        float ground = plan.datum + 1.03F;
        frame(pose, late, plan.rim, ground, RIM, 210);
        curtain(pose.last(), late, plan.rim, ground, ground + 1.6F, RIM, 70);
        for (int x : new int[]{plan.rim.x0(), plan.rim.x1() + 1}) {
            for (int z : new int[]{plan.rim.z0(), plan.rim.z1() + 1}) {
                FxDraw.box(pose, late, x - LINE, ground, z - LINE, x + LINE, ground + 3, z + LINE, FxDraw.FULL_BRIGHT, RIM, 220);
            }
        }
        if (be.running() && !be.oresOnly()) frame(pose, late, plan.area(be.lift()), be.frameTop() + 1.04F, BENCH, 190);
        pose.popPose();
    }

    private static void frame(PoseStack pose, VertexConsumer vc, OpenPitPlan.Area a, float y, int color, int alpha) {
        float x0 = a.x0(), x1 = a.x1() + 1, z0 = a.z0(), z1 = a.z1() + 1;
        FxDraw.box(pose, vc, x0 - LINE, y, z0 - LINE, x1 + LINE, y + LINE, z0 + LINE, FxDraw.FULL_BRIGHT, color, alpha);
        FxDraw.box(pose, vc, x0 - LINE, y, z1 - LINE, x1 + LINE, y + LINE, z1 + LINE, FxDraw.FULL_BRIGHT, color, alpha);
        FxDraw.box(pose, vc, x0 - LINE, y, z0 + LINE, x0 + LINE, y + LINE, z1 - LINE, FxDraw.FULL_BRIGHT, color, alpha);
        FxDraw.box(pose, vc, x1 - LINE, y, z0 + LINE, x1 + LINE, y + LINE, z1 - LINE, FxDraw.FULL_BRIGHT, color, alpha);
    }

    /** 上へ消える幕。大きな範囲でも端まで同じ高さで見える。 */
    private static void curtain(PoseStack.Pose p, VertexConsumer vc, OpenPitPlan.Area a, float y0, float y1, int color, int alpha) {
        float x0 = a.x0(), x1 = a.x1() + 1, z0 = a.z0(), z1 = a.z1() + 1;
        side(p, vc, x0, z0, x1, z0, y0, y1, color, alpha, 0, 1);
        side(p, vc, x0, z1, x1, z1, y0, y1, color, alpha, 0, 1);
        side(p, vc, x0, z0, x0, z1, y0, y1, color, alpha, 1, 0);
        side(p, vc, x1, z0, x1, z1, y0, y1, color, alpha, 1, 0);
    }

    private static void side(PoseStack.Pose p, VertexConsumer vc, float ax, float az, float bx, float bz, float y0, float y1,
                             int color, int alpha, float nx, float nz) {
        FxDraw.vertex(vc, p, ax, y0, az, color, alpha, FxDraw.FULL_BRIGHT, nx, 0, nz);
        FxDraw.vertex(vc, p, bx, y0, bz, color, alpha, FxDraw.FULL_BRIGHT, nx, 0, nz);
        FxDraw.vertex(vc, p, bx, y1, bz, color, 0, FxDraw.FULL_BRIGHT, nx, 0, nz);
        FxDraw.vertex(vc, p, ax, y1, az, color, 0, FxDraw.FULL_BRIGHT, nx, 0, nz);
    }

    @Override
    public boolean shouldRenderOffScreen(OpenPitStationBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    @Override
    public AABB getRenderBoundingBox(OpenPitStationBlockEntity be) {
        AABB station = new AABB(be.getBlockPos());
        if (be.shaft() != null) station = station.minmax(new AABB(be.shaft()).expandTowards(0, be.shaftHeight(), 0));
        if (!visible(be)) return station;
        var plan = be.plan();
        var area = station.minmax(plan.bounds()).expandTowards(0, 4, 0);
        return be.running() ? area.minmax(new AABB(new net.minecraft.core.BlockPos(plan.rim.x0(), be.frameTop() + 2, plan.rim.z0()))) : area;
    }
}
