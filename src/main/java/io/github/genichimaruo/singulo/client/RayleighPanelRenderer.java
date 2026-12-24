package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlockEntity;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * レイリー散乱パネルの投影面（下の面）。空の色は、見ている人の目から面の各点への向き（どれだけ上を見上げているか）で決める。
 * 真上を見上げると深い青、浅く見ると地平線に近い淡い青。色は場所ではなく向きで決まるので、並べたパネルの境目でも色がそろい、
 * 1枚の広い空に見える（雲・太陽・月・星は描かない）。消えている間は同じ決め方で、星のない真夜中の暗い色。
 *
 * <p>縁（1ドット）はブロックのモデルの下の面の絵。同じ種類のパネルが隣にある辺は、投影面を縁の上まで広げて縁を隠す。
 */
public class RayleighPanelRenderer extends SnapshotBlockRenderer<RayleighPanelBlockEntity> {
    /** 真昼の空（真上・地平線の近く）と、真夜中（真上・地平線の近く）の色。アイコンの絵（tools/lab_blocks.py）と同じ色。 */
    static final int NOON_ZENITH = 0x3F7FE4, NOON_HORIZON = 0xBCD9F8, NIGHT_ZENITH = 0x03050B, NIGHT_HORIZON = 0x0C1426;
    /** 縁の色（研究所のもの・作ったもの）。モデルの下の面の絵の縁と同じ色。 */
    static final int LAB_FRAME = 0xD6DCE4, MADE_FRAME = 0x4C525E;
    /** 縁の太さ（ブロック）と、面から少し下げる量（モデルの面と重ねない）。 */
    private static final float FRAME = 1 / 16F, DROP = 0.0015F;
    /** 1辺の分け方（色を頂点ごとに決めるので、細かく分けるほど滑らか）。遠くは1枚の中の色の差が小さいので粗くする。 */
    private static final int GRID = 4;
    private static final ToIntFunction<RayleighPanelBlockEntity> SHAPE = RayleighPanelRenderer::shape;
    private static final int POINTS = GRID + 1;
    private static final float[][][] AXES = {axes(GRID), axes(2), axes(1)};

    private static float[][] axes(int grid) {
        return new float[][]{axis(grid, FRAME, 1 - FRAME), axis(grid, 0, 1 - FRAME), axis(grid, FRAME, 1), axis(grid, 0, 1)};
    }

    private static float[] axis(int grid, float start, float end) {
        float[] points = new float[grid + 1];
        for (int i = 0; i <= grid; i++) points[i] = Mth.lerp(i / (float) grid, start, end);
        return points;
    }

    /** 分割数は辺に沿う距離だけで決める。隣り合う2枚が共有する辺で、必ず同じ頂点になる。 */
    private static float[] axis(double distance, boolean start, boolean end) {
        distance = Math.abs(distance);
        return AXES[distance < 6 ? 0 : distance < 12 ? 1 : 2][(start ? 1 : 0) + (end ? 2 : 0)];
    }

    public RayleighPanelRenderer(BlockEntityRendererProvider.Context context) {}

    /**
     * 描く範囲を1マス広げる。ブロックの箱ちょうどだと、画面の端で面が途切れて見えるとき、空の描画だけが先に省かれて
     * モデルの下の面がのぞき、歩くと端が黒くちらついた。
     */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox(RayleighPanelBlockEntity be) {
        return new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1);
    }

    /**
     * 目から見た向きの高さで空の色を決める。Vec3.normalize() と同じ長さ・しきい値を使う。
     */
    private static int skyColor(double dx, double dy, double dz, boolean lit) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        // 見上げる角度の sin（0 = 水平、1 = 真上）。下を向いた面なので、見えるときは正
        float up = (float) Mth.clamp(length < 1.0E-4 ? 0 : dy / length, 0, 1);
        float t = (float) Math.pow(Mth.clamp((up - 0.05F) / 0.95F, 0, 1), 0.65);
        return lit ? FxDraw.lerpRgb(NOON_HORIZON, NOON_ZENITH, t) : FxDraw.lerpRgb(NIGHT_HORIZON, NIGHT_ZENITH, t);
    }

    @Override
    public void render(RayleighPanelBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        if (level == null || !(be.getBlockState().getBlock() instanceof RayleighPanelBlock panel)) {
            return;
        }
        BlockPos pos = be.getBlockPos();
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().position();
        if (eye.y >= pos.getY()) {
            return;                                                         // 下の面は、下からしか見えない
        }
        boolean lit = be.getBlockState().getValue(RayleighPanelBlock.LIT);
        // 隣にパネルがある辺は縁まで広げる
        int shape = be.shape(SHAPE);
        boolean west = (shape & 1) != 0, east = (shape & 2) != 0, north = (shape & 4) != 0, south = (shape & 8) != 0;
        float[] xs = axis(pos.getX() + 0.5 - eye.x, west, east);
        float[] zs = axis(pos.getZ() + 0.5 - eye.z, north, south);
        VertexConsumer vc = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(FxDraw.WHITE));
        PoseStack.Pose last = pose.last();
        // 点いている間は自分で光る（周りの暗さに関係なく真昼の色）。消えていれば周りの明るさのまま
        int packed = lit ? FxDraw.FULL_BRIGHT : light;
        drawSky(vc, last, pos, eye, xs, zs, lit, packed);
        // 角: 2つの隣はあるのに斜めの隣がない所（L字の内側の角）は、縁の角（1ドット）を描き足す
        if ((shape & 16) != 0) corner(level, panel, last, vc, pos, 0, 0);
        if ((shape & 32) != 0) corner(level, panel, last, vc, pos, 1 - FRAME, 0);
        if ((shape & 64) != 0) corner(level, panel, last, vc, pos, 0, 1 - FRAME);
        if ((shape & 128) != 0) corner(level, panel, last, vc, pos, 1 - FRAME, 1 - FRAME);
    }

    /** つながる向き（西・東・北・南）と、斜めだけが欠けた角（北西・北東・南西・南東）を1ビットずつ。 */
    private static int shape(RayleighPanelBlockEntity be) {
        Level level = be.getLevel();
        BlockPos pos = be.getBlockPos();
        var panel = (RayleighPanelBlock) be.getBlockState().getBlock();
        boolean west = panel.connects(level, pos, Direction.WEST), east = panel.connects(level, pos, Direction.EAST);
        boolean north = panel.connects(level, pos, Direction.NORTH), south = panel.connects(level, pos, Direction.SOUTH);
        return (west ? 1 : 0) | (east ? 2 : 0) | (north ? 4 : 0) | (south ? 8 : 0)
                | (west && north && !panel.connects(level, pos.west(), Direction.NORTH) ? 16 : 0)
                | (east && north && !panel.connects(level, pos.east(), Direction.NORTH) ? 32 : 0)
                | (west && south && !panel.connects(level, pos.west(), Direction.SOUTH) ? 64 : 0)
                | (east && south && !panel.connects(level, pos.east(), Direction.SOUTH) ? 128 : 0);
    }

    private static void drawSky(VertexConsumer vc, PoseStack.Pose last, BlockPos pos, Vec3 eye, float[] xs, float[] zs,
                                boolean lit, int light) {
        // 直前の列の5色だけを持つ。描画ごとに独立し、別スレッドや入れ子の描画が同じ配列を書き換えることもない。
        int[] colors = new int[POINTS];
        double dy = pos.getY() - DROP - eye.y;
        double dx = pos.getX() + xs[0] - eye.x;
        for (int k = 0; k < zs.length; k++) colors[k] = skyColor(dx, dy, pos.getZ() + zs[k] - eye.z, lit);
        for (int i = 0; i < xs.length - 1; i++) {
            dx = pos.getX() + xs[i + 1] - eye.x;
            int left = colors[0];
            int right = skyColor(dx, dy, pos.getZ() + zs[0] - eye.z, lit);
            colors[0] = right;
            for (int k = 0; k < zs.length - 1; k++) {
                int nextLeft = colors[k + 1];
                int nextRight = skyColor(dx, dy, pos.getZ() + zs[k + 1] - eye.z, lit);
                vertex(vc, last, xs[i], -DROP, zs[k], left, light, 1);
                vertex(vc, last, xs[i + 1], -DROP, zs[k], right, light, 1);
                vertex(vc, last, xs[i + 1], -DROP, zs[k + 1], nextRight, light, 1);
                vertex(vc, last, xs[i], -DROP, zs[k + 1], nextLeft, light, 1);
                colors[k + 1] = nextRight;
                left = nextLeft;
                right = nextRight;
            }
        }
    }

    /** 縁の角の1ドット: 投影面は辺ごとに縁まで広げるので、2辺とも広げると角まで空になる。斜めの隣がなければ、そこに縁を戻す。 */
    private static void corner(Level level, RayleighPanelBlock panel, PoseStack.Pose last, VertexConsumer vc, BlockPos pos,
                               float cx, float cz) {
        int rgb = panel.lab() ? LAB_FRAME : MADE_FRAME;
        int light = net.minecraft.client.renderer.LevelRenderer.getLightCoords(level, pos.below());
        float y = -DROP * 2;
        vertex(vc, last, cx, y, cz, rgb, light, -1);
        vertex(vc, last, cx + FRAME, y, cz, rgb, light, -1);
        vertex(vc, last, cx + FRAME, y, cz + FRAME, rgb, light, -1);
        vertex(vc, last, cx, y, cz + FRAME, rgb, light, -1);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose last, float x, float y, float z, int rgb, int light, int normalY) {
        vc.addVertex(last, x, y, z).setColor((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255).setUv(0.5F, 0.5F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(last, 0, normalY, 0);
    }
}
