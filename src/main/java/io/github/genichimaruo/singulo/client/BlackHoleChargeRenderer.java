package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity;
import io.github.genichimaruo.singulo.reactor.ChargeYield;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 設置型ブラックホール爆弾の動く部分。ブロックのモデル（台座）の上に重ねる。
 * <ul>
 *   <li>中央に浮かぶ黒い核と、光の輪。質量ペレットが多いほど大きい</li>
 *   <li>核のまわりを別々の軸で回る2つの金属の輪</li>
 *   <li>両脇の質量セルの目盛り（8個で1つ灯る）と、手前の表示器の秒数</li>
 *   <li>秒読みの間: 輪が加速し、核が放電し、消される範囲を光の球で示す</li>
 * </ul>
 * 位置は、床に置いたモデルの座標（1/16 ブロック）で組む。
 */
public class BlackHoleChargeRenderer extends SnapshotBlockRenderer<BlackHoleChargeBlockEntity> {
    private static final float PX = 1 / 16F;
    private static final Vector3f CORE = new Vector3f(8, 8.4F, 6.5F).mul(PX);
    private static final int RED = 0xFF3A2A, PALE = 0x9FD8FF;
    private static final java.util.List<net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<net.minecraft.client.resources.model.geometry.QuadCollection>> RINGS =
            java.util.List.of(new net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<>(() -> "singulo:black_hole_charge_ring"),
                    new net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<>(() -> "singulo:black_hole_charge_ring_inner"));
    /** 秒読みの長さによらず、残りがこの長さ（tick）を切ると輪が加速する。 */
    private static final int RUSH = 100;
    /** 警告を隠すときの光の半径。核からいちばん近いブロックの面（約0.4）より内側。 */
    private static final float INSIDE = 0.37F;

    static void registerModels(ModelEvent.RegisterStandalone event) {
        for (int i=0; i<RINGS.size(); i++) {
            var id = Singulo.id(i == 0 ? "block/black_hole_charge_ring" : "block/black_hole_charge_ring_inner");
            event.register(RINGS.get(i), new net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel<>(
                    id, (model,baker,name) -> model.bakeTopGeometry(model.getTopTextureSlots(),baker,
                            net.minecraft.client.renderer.block.dispatch.BlockModelRotation.IDENTITY)));
        }
    }

    public BlackHoleChargeRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(BlackHoleChargeBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        BlockState state = be.getBlockState();
        if (level == null || !(state.getBlock() instanceof BlackHoleChargeBlock)) return;
        boolean armed = be.armed();
        double time = level.getGameTime() + (double) partialTick + be.getBlockPos().hashCode() % 97;
        float left = Math.max(0, be.fuse() - partialTick), rush = armed ? Mth.clamp(1 - left / RUSH, 0, 1) : 0;
        float fill = be.pellets() / (float) ChargeYield.MAX_PELLETS;
        float spin = be.spin(time, armed ? 7 + 38 * rush * rush : 2.2F);

        var turn = new Quaternionf().rotateYXZ(-BlackHoleChargeBlock.turn(state) * Mth.DEG_TO_RAD, -BlackHoleChargeBlock.tilt(state) * Mth.DEG_TO_RAD, 0);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(turn);
        pose.translate(-0.5, -0.5, -0.5);
        VertexConsumer glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        display(be, left, armed, time, pose, glow);
        cells(be.pellets(), pose.last(), glow, armed, time);

        pose.translate(CORE.x, CORE.y, CORE.z);
        // 残り100 tick の加速分だけを積分する。変わる速さをワールド時刻全体に掛けると点滅が飛ぶ。
        double phase = armed ? time * 0.35 + 0.45 * RUSH * rush * rush : time * 0.12;
        float beat = 0.5F + 0.5F * (float) Math.sin(phase);
        float core = (1.05F + 0.55F * fill) * PX * (1 + 0.18F * rush * beat);
        FxDraw.sphere(pose.last(), buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entitySolid(FxDraw.WHITE)), core, 0x000000, light);
        FxVolume.sphere(pose.last(), glow, core * 1.28F, 10, 20, BlackHoleBombFx.CYAN, 0, 170 + (int) (70 * beat), 2.2F, null);
        pose.pushPose();
        pose.mulPose(Axis.XP.rotationDegrees(18));
        float flow = (float) ((time * (armed ? 0.5 : 0.22)) % (2 * Math.PI));
        FxVolume.torus(pose.last(), glow, core * 1.75F, core * 0.22F, 28, 6, BlackHoleBombFx.BLUE, 70, 230, 1.2F, (a, y) -> 0.55F + 0.45F * Mth.sin(2 * a + flow));
        FxDraw.ring(pose.last(), glow, core * 1.25F, core * 2.2F, BlackHoleBombFx.CYAN, 150, 0);
        pose.popPose();
        ring(0, spin, 0, pose, buffers, light, overlay);
        ring(1, -1.6F * spin, 90, pose, buffers, light, overlay);
        pose.popPose();

        if (armed) countdown(be, turn, left, fill, rush, beat, time, pose, buffers);
    }

    private static void ring(int part, float spin, float lean, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(spin));
        pose.mulPose(Axis.XP.rotationDegrees(lean + 0.7F * spin));
        pose.translate(-0.5, -0.5, -0.5);
        var mc = Minecraft.getInstance();
        var quads = mc.getModelManager().getStandaloneModel(RINGS.get(part));
        if (quads != null) {
            var instance = new com.mojang.blaze3d.vertex.QuadInstance();
            instance.setColor(-1);
            instance.setLightCoords(light);
            instance.setOverlayCoords(overlay);
            var output = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(
                    net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
            for (var quad : quads.getAll()) output.putBakedQuad(pose.last(), quad, instance);
        }
        pose.popPose();
    }

    private static void quad(PoseStack.Pose last, VertexConsumer vc, float x0, float z0, float x1, float z1, float y, int rgb, int alpha) {
        FxVolume.v(vc, last, x0, y, z0, rgb, alpha);
        FxVolume.v(vc, last, x0, y, z1, rgb, alpha);
        FxVolume.v(vc, last, x1, y, z1, rgb, alpha);
        FxVolume.v(vc, last, x1, y, z0, rgb, alpha);
    }

    /** 手前の斜めの表示器に秒数を出す。モデルの表示器と同じ軸で傾ける。 */
    private static void display(BlackHoleChargeBlockEntity be, float left, boolean armed, double time, PoseStack pose, VertexConsumer glow) {
        String text = SevenSegment.clock(armed ? (int) left : be.seconds() * 20, armed);
        float unit = 2.5F / SevenSegment.HEIGHT * PX, x = 8 * PX - SevenSegment.width(text) * unit / 2;
        int rgb = armed ? RED : PALE;
        boolean blink = armed && left < RUSH && (int) (time / 3) % 2 == 0;
        pose.pushPose();
        pose.translate(0, 3 * PX, 14.6 * PX);
        pose.mulPose(Axis.XP.rotationDegrees(22.5F));
        pose.translate(0, 0, -3.05 * PX);
        var last = pose.last();
        SevenSegment.draw(text, (x0, y0, x1, y1, on) ->
                quad(last, glow, x + x0 * unit, y0 * unit, x + x1 * unit, y1 * unit, 1.24F * PX, rgb, on ? blink ? 255 : 210 : 14));
        pose.popPose();
    }

    /** 両脇の質量セルの上の目盛り。奥から手前へ灯る。 */
    private static void cells(int pellets, PoseStack.Pose last, VertexConsumer glow, boolean armed, double time) {
        int lit = Mth.positiveCeilDiv(pellets, 8);
        for (int i = 0; i < 8; i++) {
            float z = (3.3F + 0.95F * i) * PX;
            int alpha = i >= lit ? 18 : 150 + (int) (90 * (0.5 + 0.5 * Math.sin(time * (armed ? 0.6 : 0.2) - i * 0.8)));
            quad(last, glow, 1.9F * PX, z, 3.1F * PX, z + 0.6F * PX, 4.56F * PX, BlackHoleBombFx.CYAN, alpha);
            quad(last, glow, 12.9F * PX, z, 14.1F * PX, z + 0.6F * PX, 4.56F * PX, BlackHoleBombFx.CYAN, alpha);
        }
    }

    /** 秒読みの間: 核の放電と、消される範囲を示す光の球・地平の輪。警告を隠す設定では、ブロックの中に収まる光だけにする。 */
    private void countdown(BlackHoleChargeBlockEntity be, Quaternionf turn, float left, float fill, float rush, float beat, double time,
                           PoseStack pose, MultiBufferSource buffers) {
        Vector3f at = turn.transform(new Vector3f(CORE).sub(0.5F, 0.5F, 0.5F)).add(0.5F, 0.5F, 0.5F);
        Vec3 center = Vec3.atLowerCornerOf(be.getBlockPos()).add(at.x, at.y, at.z);
        var facing = CameraCapture.facing();
        var group = GlowDepth.group(center);
        boolean inside = be.silent();
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        VertexConsumer vc = GlowDepth.additive(buffers, group, true).getBuffer(JetForgeRenderTypes.GLOW);
        if (group != null && PlasmaVolume.available()) {
            float radius = 0.27F + 0.05F * fill + 0.26F * rush * rush;
            group.volume(PlasmaVolume.Cloud.orb(center, inside ? Math.min(INSIDE, radius) : radius, (float) (time / 20), 7, 0.45F + 0.9F * rush));
        }
        FxDraw.billboard(pose, vc, facing, inside ? INSIDE / 0.6F : 0.9F + 1.9F * rush, BlackHoleBombFx.BLUE, 34 + (int) (130 * rush * (0.5F + 0.5F * beat)));
        for (int i = 0; i < 2 + 4 * rush; i++) {
            long seed = (long) (time / 2.5) * 31 + i * 7919L + be.getBlockPos().asLong();
            float a = Mth.TWO_PI * FxVolume.hash(seed), r = inside ? 0.24F + 0.1F * FxVolume.hash(seed + 1) : 0.32F + 0.14F * FxVolume.hash(seed + 1);
            Vector3f to = turn.transform(new Vector3f(Mth.cos(a) * r, -0.28F, Mth.sin(a) * r + 0.08F));
            FxVolume.arc(pose.last(), vc, Vec3.ZERO, new Vec3(to), 6, 0.10F, seed, 0.022F, BlackHoleBombFx.CYAN, 120);
            FxVolume.arc(pose.last(), vc, Vec3.ZERO, new Vec3(to), 6, 0.10F, seed, 0.008F, BlackHoleBombFx.WHITE, 230);
        }
        pose.popPose();
        if (inside) return;

        // 消される範囲（中心はブロックの中心）。1秒ごとに輪が縁から縮む
        float range = (float) ChargeYield.eraseRadius(be.pellets());
        VertexConsumer late = FxDraw.lateGlow(buffers);
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        float wave = (float) ((time * 0.15) % (2 * Math.PI));
        FxVolume.sphere(pose.last(), late, range, 24, 48, RED, 4, 46 + (int) (40 * rush), 3.2F, (a, y) -> 0.7F + 0.3F * Mth.sin(y * 60 - wave));
        FxVolume.torus(pose.last(), late, range, 0.1F, 96, 4, RED, 40, 130, 1, null);
        float pulse = range * (left % 20 / 20F);
        FxVolume.torus(pose.last(), late, pulse, 0.06F, 64, 4, RED, 20, (int) (80 * (1 - pulse / range)) + 20, 1, null);
        pose.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public AABB getRenderBoundingBox(BlackHoleChargeBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(be.armed() && !be.silent() ? ChargeYield.eraseRadius(be.pellets()) : 0.5);
    }
}
