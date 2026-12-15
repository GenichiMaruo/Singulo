package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.construction.OpenPitPlan;
import io.github.genichimaruo.singulo.construction.OpenPitStationBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 露天採掘場の範囲。地表の縁を {@link PitBarrier} の壁で囲い、足場へ渡る昇降路を光の筒で描く。 */
public class OpenPitRenderer implements BlockEntityRenderer<OpenPitStationBlockEntity> {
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
        // 原点から遠い場所でも位置が丸められないよう、ステーションからの差で描く。
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(Vec3.atLowerCornerOf(plan.station));
        int base = plan.station.getY();
        // 作業中の段の線は範囲の内側に沿わせる。鉱石だけを抜くときは、掘る段がない。
        var bench = be.running() && !be.oresOnly() ? local(plan, plan.area(be.lift())) : null;
        PitBarrier.draw(pose, buffers, be.getLevel().getGameTime() + (double) pt, be.running(), local(plan, plan.rim), plan.datum - base + 1.03F, camera,
                bench, be.frameTop() - base + 1.04F);
    }

    private static OpenPitPlan.Area local(OpenPitPlan plan, OpenPitPlan.Area a) {
        int x = plan.station.getX(), z = plan.station.getZ();
        return new OpenPitPlan.Area(a.x0() - x, a.z0() - z, a.x1() - x, a.z1() - z);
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
        var area = station.minmax(plan.bounds()).inflate(0.5, 0, 0.5).expandTowards(0, 4, 0);
        return be.running() ? area.minmax(new AABB(new net.minecraft.core.BlockPos(plan.rim.x0(), be.frameTop() + 2, plan.rim.z0()))) : area;
    }
}
