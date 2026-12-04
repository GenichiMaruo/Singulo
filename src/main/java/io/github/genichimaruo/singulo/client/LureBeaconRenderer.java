package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.raid.RaidAssaultGoal;
import io.github.genichimaruo.singulo.raid.RaidWaves;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * 誘引ビーコンの降下範囲のホログラム（0.25.0）。画面の「範囲」で表示を切り替える。
 * <ul>
 *   <li>水色の円: 部隊が降りてこない内側の境界（{@link LureBeaconBlockEntity#DROP_MIN}）</li>
 *   <li>橙の円: 降りてくる帯の外側の境界（{@link LureBeaconBlockEntity#DROP_MAX}）</li>
 *   <li>赤い円: 入った敵がコアを削れる範囲（{@link RaidAssaultGoal#REACH}。壁で囲っても削れる）。ビーコンの足もとの高さに平らに描く</li>
 *   <li>白い円: 敵がブロックを壊せる区画（{@link LureBeaconBlockEntity#zoneRadius}）</li>
 * </ul>
 * 建て直しの印（壊された物の元の場所と向き）は、範囲の表示と関係なくいつも描く: 半分の大きさの見本ブロックと水色の枠。
 * どちらも地表の高さに沿って、低い光の幕で描く（下が明るく、上へ消える）。光の筋がゆっくり円を回る。
 * 地表の高さは1秒ごとに測り直す（読み込まれていない所は描かない）。
 */
public class LureBeaconRenderer extends SnapshotBlockRenderer<LureBeaconBlockEntity> {
    static final int INNER = 0x60D8FF, OUTER = 0xFF9A50, CORE = 0xFF3040, ZONE = 0xF0F0FF;
    private static final net.minecraft.world.phys.AABB MARK_OUTLINE = new net.minecraft.world.phys.AABB(0.05, 0.05, 0.05, 0.95, 0.95, 0.95);
    /** 幕の高さ（ブロック）と、円の区切りのおよその長さ。 */
    static final float CURTAIN = 2.5F, STEP = 1.2F;
    /** 地表の高さの覚え（ビーコンごと。円ごとに区切りの数だけ）。 */
    private static final Map<LureBeaconBlockEntity, Heights> HEIGHTS = new WeakHashMap<>();

    private record Heights(long at, int[] inner, int[] outer, int zoneRadius, int[] zone) {}

    private static final int ROTATION_TICKS = 480;
    private static final java.util.Map<Integer, net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<net.minecraft.client.resources.model.geometry.QuadCollection>> CORES = new java.util.HashMap<>();
    static void registerModels(ModelEvent.RegisterStandalone event) {
        for (int i = 0; i <= RaidWaves.MAX_STAGE; i++) {
            if (i > 0 && i < RaidWaves.MIN_STAGE) continue;
            String path = "block/lure_beacon_core" + (i == 0 ? "" : "_" + i);
            var key = new net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<net.minecraft.client.resources.model.geometry.QuadCollection>(() -> Singulo.MODID + ":" + path);
            CORES.put(i, key);
            event.register(key, new net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel<>(
                    Singulo.id(path), (model, baker, name) -> model.bakeTopGeometry(model.getTopTextureSlots(), baker,
                            net.minecraft.client.renderer.block.dispatch.BlockModelRotation.IDENTITY)));
        }
    }

    public LureBeaconRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(LureBeaconBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null) {
            return;
        }
        long now = level.getGameTime();
        boolean lit = be.getBlockState().getValue(AbstractMachineBlock.LIT);
        int stage = be.clientCoreStage();
        var core = stage >= RaidWaves.MIN_STAGE && stage <= RaidWaves.MAX_STAGE ? CORES.get(stage) : CORES.get(0);
        var mc = Minecraft.getInstance();
        pose.pushPose();
        pose.translate(0.5, lit ? 1.25 / 16 : 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees((now % ROTATION_TICKS + partialTick) * (360F / ROTATION_TICKS)));
        pose.translate(-0.5, 0, -0.5);
        if (core != null) {
            var geometry = mc.getModelManager().getStandaloneModel(core);
            if (geometry != null) {
                var vertices = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
                var quad = new com.mojang.blaze3d.vertex.QuadInstance();
                quad.setColor(-1);
                quad.setLightCoords(lit ? net.minecraft.util.LightCoordsUtil.FULL_BRIGHT : light);
                quad.setOverlayCoords(overlay);
                for (var face : geometry.getAll()) vertices.putBakedQuad(pose.last(), face, quad);
            }
        }
        pose.popPose();
        drawMarks(be, pose, buffers, now + partialTick);
        if (!be.preview()) return;
        Heights h = HEIGHTS.get(be);
        if (h == null || now - h.at() >= 20 || now < h.at() || h.zoneRadius() != be.zoneRadius()) {
            h = new Heights(now, measure(level, be.getBlockPos(), (float) LureBeaconBlockEntity.DROP_MIN),
                    measure(level, be.getBlockPos(), (float) LureBeaconBlockEntity.DROP_MAX), be.zoneRadius(),
                    measure(level, be.getBlockPos(), be.zoneRadius()));
            HEIGHTS.put(be, h);
        }
        float t = now + partialTick;
        VertexConsumer vc = FxDraw.glow(buffers);
        circle(pose, vc, be.getBlockPos(), (float) LureBeaconBlockEntity.DROP_MIN, h.inner(), INNER, 200, t);
        circle(pose, vc, be.getBlockPos(), (float) LureBeaconBlockEntity.DROP_MAX, h.outer(), OUTER, 150, t);
        circle(pose, vc, be.getBlockPos(), h.zoneRadius(), h.zone(), ZONE, 120, t);
        float reach = (float) RaidAssaultGoal.REACH;
        circle(pose, vc, be.getBlockPos(), reach, new int[segments(reach)], CORE, 220, t);   // 足もとの高さに平らに
    }

    /** 建て直しの印: 半分の大きさの見本ブロックと、脈打つ水色の枠。 */
    private static void drawMarks(LureBeaconBlockEntity be, PoseStack pose, MultiBufferSource buffers, float t) {
        var marks = be.marks();
        if (marks.isEmpty()) {
            return;
        }
        var renderer = BlockDraw.get();
        BlockPos origin = be.getBlockPos();
        float pulse = 0.55F + 0.45F * Mth.sin(t * 0.15F);
        for (var m : marks) {
            BlockPos p = m.pos();
            pose.pushPose();
            pose.translate(p.getX() - origin.getX(), p.getY() - origin.getY(), p.getZ() - origin.getZ());
            ShapeLines.renderLineBox(pose, buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.lines()),
                    MARK_OUTLINE, 0.47F, 0.82F, 0.94F, pulse);
            pose.translate(0.25, 0.25, 0.25);
            pose.scale(0.5F, 0.5F, 0.5F);
            renderer.renderSingleBlock(m.state(), pose, buffers, FxDraw.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }

    private static int segments(float r) {
        return Math.max(24, Mth.ceil(Mth.TWO_PI * r / STEP));
    }

    /** 円の区切りの点ごとの地表の高さ（ビーコンの高さから。読み込まれていなければ Integer.MIN_VALUE）。 */
    private static int[] measure(Level level, BlockPos center, float r) {
        int n = segments(r);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            float a = Mth.TWO_PI * i / n;
            int x = Mth.floor(center.getX() + 0.5 + Mth.cos(a) * r), z = Mth.floor(center.getZ() + 0.5 + Mth.sin(a) * r);
            if (!level.hasChunk(x >> 4, z >> 4)) {
                out[i] = Integer.MIN_VALUE;
                continue;
            }
            out[i] = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - center.getY();
        }
        return out;
    }

    /** 地表に沿った光の幕の円（両面）。 */
    private static void circle(PoseStack pose, VertexConsumer vc, BlockPos center, float r, int[] heights, int rgb, int alpha, float t) {
        int n = heights.length;
        PoseStack.Pose last = pose.last();
        int lit = FxDraw.FULL_BRIGHT;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (heights[i] == Integer.MIN_VALUE || heights[j] == Integer.MIN_VALUE) {
                continue;
            }
            float a0 = Mth.TWO_PI * i / n, a1 = Mth.TWO_PI * j / n;
            float x0 = 0.5F + Mth.cos(a0) * r, z0 = 0.5F + Mth.sin(a0) * r;
            float x1 = 0.5F + Mth.cos(a1) * r, z1 = 0.5F + Mth.sin(a1) * r;
            float y0 = heights[i] + 0.05F, y1 = heights[j] + 0.05F;
            // 光の筋がゆっくり円を回る（明るさを少し揺らす）
            float wave = 0.75F + 0.25F * Mth.sin(a0 * 6 - t * 0.08F);
            int base = (int) (alpha * wave);
            float nx = Mth.cos((a0 + a1) / 2), nz = Mth.sin((a0 + a1) / 2);
            FxDraw.vertex(vc, last, x0, y0, z0, rgb, base, lit, nx, 0, nz);
            FxDraw.vertex(vc, last, x1, y1, z1, rgb, base, lit, nx, 0, nz);
            FxDraw.vertex(vc, last, x1, y1 + CURTAIN, z1, rgb, 0, lit, nx, 0, nz);
            FxDraw.vertex(vc, last, x0, y0 + CURTAIN, z0, rgb, 0, lit, nx, 0, nz);
            FxDraw.vertex(vc, last, x0, y0 + CURTAIN, z0, rgb, 0, lit, -nx, 0, -nz);
            FxDraw.vertex(vc, last, x1, y1 + CURTAIN, z1, rgb, 0, lit, -nx, 0, -nz);
            FxDraw.vertex(vc, last, x1, y1, z1, rgb, base, lit, -nx, 0, -nz);
            FxDraw.vertex(vc, last, x0, y0, z0, rgb, base, lit, -nx, 0, -nz);
        }
    }

    @Override
    public boolean shouldRenderOffScreen() {
        // 建て直しの印は、ビーコン（の区画）が見えていなくても描く
        return true;
    }

    @Override
    public int getViewDistance() {
        return 192;
    }

    @Override
    public AABB getRenderBoundingBox(LureBeaconBlockEntity be) {
        if (be.preview()) {
            double r = LureBeaconBlockEntity.DROP_MAX + 2;
            return new AABB(be.getBlockPos()).inflate(r, 64, r);
        }
        // 印がある間は、印をすべて含む箱（視界にビーコンがなくても、印が見えていれば描く）
        AABB box = new AABB(be.getBlockPos());
        for (LureBeaconBlockEntity.Mark m : be.marks()) {
            box = box.minmax(new AABB(m.pos()));
        }
        return box.inflate(1);
    }
}
