package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.construction.ConstructionScannerBlock;
import io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 建物を下から一段ずつ往復して読み取る。箱全体を透かさず、今読んでいる断面だけを照らす。 */
public final class ConstructionScannerRenderer implements BlockEntityRenderer<ConstructionScannerBlockEntity> {
    private static final int BLUE = 0x2089D5, CYAN = 0x42E9FF, CORE = 0xDDFFFF, MINT = 0x66FFD6;
    private static final float SOURCE = 1.1F, TOP = 1.04F, EDGE = 0.055F;

    public ConstructionScannerRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(ConstructionScannerBlockEntity be, float pt, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var bounds = be.scanBounds();
        var level = be.getLevel();
        var state = be.getBlockState();
        if (bounds == null || level == null || !state.hasProperty(ConstructionScannerBlock.FACING)) return;
        Direction right = state.getValue(ConstructionScannerBlock.FACING).getOpposite().getClockWise();
        boolean rotated = right.getAxis() == Direction.Axis.Z;
        int width = Mth.ceil(rotated ? bounds.getZsize() : bounds.getXsize());
        int depth = Mth.ceil(rotated ? bounds.getXsize() : bounds.getZsize());
        int height = Mth.ceil(bounds.getYsize());
        if (Math.min(width, Math.min(depth, height)) < 1
                || Math.max(width, Math.max(depth, height)) > RecordedStructure.MAX_SIDE) return;

        float progress = Mth.clamp(be.scanProgress(pt), 0, 1) * height;
        int layer = Math.min(height - 1, Mth.floor(progress));
        // 次の段は直前に読み終わった側から始める。同期し直してもサーバーの進捗から位置を再現できる。
        boolean forward = (right.getAxisDirection() == Direction.AxisDirection.POSITIVE) == (layer % 2 == 0);
        float phase = progress - layer;
        float x = (forward ? phase : 1 - phase) * width;
        var low = BlockPos.containing(bounds.minX, bounds.minY + layer, bounds.minZ);
        BlockPos base = low.subtract(be.getBlockPos());
        // 遠景でも線が画素の隙間に落ちて点滅しないよう、主線だけ少し太くする。
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        float stroke = Mth.clamp((float) Math.sqrt(bounds.distanceToSqr(eye)) / 32, 1, 3);
        VertexConsumer late = FxDraw.lateGlow(buffers);
        emitter(pose, late, progress);

        // 作業段を原点とし、向きにかかわらずローカル X 軸に沿って走査面を送る。
        pose.pushPose();
        pose.translate(base.getX() + (rotated ? depth : 0), base.getY(), base.getZ());
        if (rotated) pose.mulPose(Axis.YP.rotationDegrees(-90));
        var source = new Vec3(0.5 - (rotated ? base.getZ() : base.getX()), SOURCE - base.getY(),
                rotated ? base.getX() + depth - 0.5 : 0.5 - base.getZ());
        var near = new Vec3(x, TOP, -EDGE);
        var far = new Vec3(x, TOP, depth + EDGE);
        FxDraw.beam(pose.last(), late, source, near, 0.035F * stroke, CYAN, 78);
        FxDraw.beam(pose.last(), late, source, far, 0.035F * stroke, CYAN, 78);
        FxDraw.beam(pose.last(), late, near, far, 0.055F * stroke, CORE, 165);
        band(pose, late, width, depth, x, forward, stroke);
        contour(pose, late, level, low, width, depth, x, rotated);

        // 芯には昼空でも色が残る半透明、照射口から広がる扇と残光には加算の光を使う。
        var glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        var p = pose.last();
        FxVolume.v(glow, p, (float) source.x, (float) source.y, (float) source.z, CYAN, 96);
        FxVolume.v(glow, p, x, TOP, -EDGE, CYAN, 28);
        FxVolume.v(glow, p, x, TOP, depth + EDGE, CYAN, 28);
        FxVolume.v(glow, p, (float) source.x, (float) source.y, (float) source.z, CYAN, 96);
        float tail = Mth.clamp(x + (forward ? -1 : 1) * Math.min(2, width * 0.45F), 0, width);
        FxVolume.v(glow, p, tail, TOP, -EDGE, BLUE, 0);
        FxVolume.v(glow, p, x, TOP, -EDGE, CYAN, 130);
        FxVolume.v(glow, p, x, TOP, depth + EDGE, CYAN, 130);
        FxVolume.v(glow, p, tail, TOP, depth + EDGE, BLUE, 0);
        pose.popPose();
    }

    private static void emitter(PoseStack pose, VertexConsumer late, float progress) {
        pose.pushPose();
        pose.translate(0.5, SOURCE, 0.5);
        var camera = Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation();
        float pulse = Mth.cos(progress * Mth.TWO_PI);
        FxDraw.billboard(pose, late, camera, 0.28F + 0.04F * pulse, CYAN, 190);
        FxDraw.flare(pose, late, camera, 1.14F, 0.065F, 0, CORE, 240);
        for (int i = 0; i < 3; i++) {
            float a = i * 120 + progress * 60;
            FxDraw.sector(pose.last(), late, 0.26F, 0.325F, a, a + 88, CYAN, 180, 0);
        }
        pose.popPose();
    }

    /** 上下の目盛りと四隅を建物から少し離す。壁に隠れる走査面も、両端の縦線で位置を追える。 */
    private static void band(PoseStack pose, VertexConsumer late, int width, int depth, float x, boolean forward, float stroke) {
        var p = pose.last();
        FxVolume.v(late, p, x, 0.01F, -EDGE, BLUE, 16);
        FxVolume.v(late, p, x, 0.01F, depth + EDGE, BLUE, 16);
        FxVolume.v(late, p, x, TOP, depth + EDGE, CYAN, 80);
        FxVolume.v(late, p, x, TOP, -EDGE, CYAN, 80);
        for (int side = 0; side < 2; side++) {
            float z = side == 0 ? -EDGE : depth + EDGE;
            float u = side == 0 ? -EDGE : width + EDGE;
            FxDraw.box(pose, late, -EDGE, 0.012F, z - 0.01F, width + EDGE, 0.04F, z + 0.01F,
                    FxDraw.FULL_BRIGHT, BLUE, 100);
            FxDraw.box(pose, late, u - 0.015F, TOP - 0.03F, -EDGE, u + 0.015F, TOP, depth + EDGE,
                    FxDraw.FULL_BRIGHT, CYAN, 118);
            FxDraw.box(pose, late, -EDGE, TOP - 0.03F, z - 0.015F, width + EDGE, TOP, z + 0.015F,
                    FxDraw.FULL_BRIGHT, CYAN, 118);
            FxDraw.box(pose, late, x - 0.036F * stroke, 0.012F, z - 0.025F, x + 0.036F * stroke, TOP, z + 0.025F,
                    FxDraw.FULL_BRIGHT, CORE, 224);
            for (int i = 0; i <= width; i++) {
                boolean done = forward ? i <= x : i >= x;
                float tick = i == 0 || i == width ? 0.42F : 0.12F;
                FxDraw.box(pose, late, i - 0.02F, TOP - tick, z - 0.015F, i + 0.02F, TOP - 0.03F, z + 0.015F,
                        FxDraw.FULL_BRIGHT, done ? MINT : BLUE, done ? 208 : 120);
            }
        }
    }

    /** 奥まった壁や下付きハーフにも光が沿うよう、断面と交わる最大16マスだけを調べる。 */
    private static void contour(PoseStack pose, VertexConsumer late, Level level, BlockPos low,
                                int width, int depth, float x, boolean rotated) {
        int col = Math.min(width - 1, Mth.floor(x));
        for (int j = 0; j < depth; j++) {
            var pos = rotated ? low.offset(depth - 1 - j, 0, col) : low.offset(col, 0, j);
            if (!level.isLoaded(pos)) continue;
            var shape = level.getBlockState(pos).getShape(level, pos);
            if (shape.isEmpty()) continue;
            var box = shape.bounds();
            var axis = rotated ? Direction.Axis.Z : Direction.Axis.X;
            if (x - col < box.min(axis) || x - col > box.max(axis)) continue;
            float a = j + (float) (rotated ? 1 - box.maxX : box.minZ) - 0.015F;
            float b = j + (float) (rotated ? 1 - box.minX : box.maxZ) + 0.015F;
            float y0 = (float) box.minY, y1 = (float) box.maxY;
            FxDraw.box(pose, late, x - 0.022F, y0, a, x + 0.022F, y1 + 0.015F, b,
                    FxDraw.FULL_BRIGHT, CYAN, 148);
        }
    }

    @Override public boolean shouldRenderOffScreen(ConstructionScannerBlockEntity be) { return true; }
    @Override public int getViewDistance() { return 128; }

    @Override
    public boolean shouldRender(ConstructionScannerBlockEntity be, Vec3 camera) {
        return be.scanBounds() != null && getRenderBoundingBox(be).distanceToSqr(camera) <= getViewDistance() * getViewDistance();
    }

    @Override
    public AABB getRenderBoundingBox(ConstructionScannerBlockEntity be) {
        var scanner = new AABB(be.getBlockPos());
        var bounds = be.scanBounds();
        return bounds == null ? scanner : scanner.minmax(bounds).inflate(0.45);
    }
}
