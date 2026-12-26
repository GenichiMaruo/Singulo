package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.raid.GravityWellTrapBlock;
import io.github.genichimaruo.singulo.raid.GravityWellTrapBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.renderer.block.dispatch.BlockModelRotation;

/**
 * 重力井戸の罠（0.27.0）。ブロックのモデルの上に、核の上で回る渦の羽を重ねる。
 * <ul>
 *   <li>構えている間: 羽がゆっくり回り、核の上に紫の光がゆらぐ</li>
 *   <li>働いたとき（{@link GravityWellTrapBlock#EVENT_SPRING}）: 羽が速く回り、効く範囲（{@link GravityWellTrapBlock#RADIUS}）の縁から
 *       中心へ重力波の輪が縮み、核で光がつぶれる</li>
 *   <li>休んでいる間: 板の上に、休みの残りを表す輪の弧が伸びていき、一周すると構え直す</li>
 * </ul>
 * 輪は雲と天気のあとで描く光（{@link FxDraw#lateGlow}・{@link GlowDepth#additive}）で描く。
 */
public class GravityWellTrapRenderer extends SnapshotBlockRenderer<GravityWellTrapBlockEntity> {
    private static final int VIOLET = 0xBE78FF, DEEP = 0x6A2CFF, WHITE = 0xFFFFFF;
    /** 重力波の輪が縮む長さ（tick）。 */
    private static final float WAVE = 16;
    private static final String IDLE = "block/gravity_well_trap_vanes", LIT = IDLE + "_on";
    private static final StandaloneModelKey<QuadCollection> VANES_IDLE = standalone(IDLE), VANES_LIT = standalone(LIT);

    static void registerModels(ModelEvent.RegisterStandalone event) {
        register(event, VANES_IDLE, IDLE);
        register(event, VANES_LIT, LIT);
    }

    private static StandaloneModelKey<QuadCollection> standalone(String path) {
        return new StandaloneModelKey<>(() -> Singulo.MODID + ":" + path);
    }

    private static void register(ModelEvent.RegisterStandalone event, StandaloneModelKey<QuadCollection> key, String path) {
        event.register(key, new SimpleUnbakedStandaloneModel<>(Singulo.id(path), (model, baker, name) ->
                model.bakeTopGeometry(model.getTopTextureSlots(), baker, BlockModelRotation.IDENTITY)));
    }

    private static void drawModel(PoseStack pose, MultiBufferSource buffers, StandaloneModelKey<QuadCollection> key, int light, int overlay) {
        var geometry = Minecraft.getInstance().getModelManager().getStandaloneModel(key);
        if (geometry == null) return;
        var vc = buffers.getBuffer(net.minecraft.client.renderer.rendertype.RenderTypes.entityCutout(
                net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
        var quad = new com.mojang.blaze3d.vertex.QuadInstance();
        quad.setColor(-1);
        quad.setLightCoords(light);
        quad.setOverlayCoords(overlay);
        for (var face : geometry.getAll()) vc.putBakedQuad(pose.last(), face, quad);
    }
    public GravityWellTrapRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(GravityWellTrapBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.getLevel() == null) return;
        boolean armed = be.getBlockState().hasProperty(AbstractMachineBlock.LIT) && be.getBlockState().getValue(AbstractMachineBlock.LIT);
        double time = be.getLevel().getGameTime() + (double) partialTick;
        float age = be.clientWaveAt == Long.MIN_VALUE ? Float.MAX_VALUE : (float) (time - be.clientWaveAt);
        float burst = age < 60 ? (float) Math.exp(-age / 10) : 0;
        float dt = Double.isNaN(be.clientSpunAt) ? 0 : (float) Mth.clamp(time - be.clientSpunAt, 0, 5);
        be.clientSpunAt = time;
        be.clientSpin = (be.clientSpin + dt * ((armed ? 3 : 0.4F) + 45 * burst)) % 360;

        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YN.rotationDegrees(be.clientSpin));
        pose.translate(-0.5, 0, -0.5);
        drawModel(pose, buffers, armed ? VANES_LIT : VANES_IDLE, light, overlay);
        pose.popPose();

        VertexConsumer glow = GlowDepth.additive(buffers).getBuffer(JetForgeRenderTypes.GLOW);
        if (armed) {
            float hum = 0.5F + 0.5F * (float) Math.sin(time * 0.2);
            pose.pushPose();
            pose.translate(0.5, 3.4F / 16, 0.5);
            FxVolume.sphere(pose.last(), glow, 0.12F + 0.04F * hum, 6, 12, VIOLET, (int) (20 + 30 * hum), (int) (70 + 60 * hum), 1.6F, null);
            pose.popPose();
        } else if (be.sprungAt() != Long.MIN_VALUE) {
            // 休みの残り: 板の上の輪に、構え直すまでの弧が伸びていく
            float rest = Mth.clamp((float) (time - be.sprungAt()) / GravityWellTrapBlock.COOLDOWN, 0, 1);
            pose.pushPose();
            pose.translate(0.5, 3.15F / 16, 0.5);
            VertexConsumer late = FxDraw.lateGlow(buffers);
            FxDraw.ring(pose.last(), late, 0.3F, 0.36F, DEEP, 70, 70);
            if (rest > 0.01F) {
                FxDraw.sector(pose.last(), late, 0.28F, 0.38F, -90, -90 + 360 * rest, VIOLET, 210, 210);
            }
            pose.popPose();
        }

        if (age >= WAVE) return;
        float k = age / WAVE, fade = 1 - k * k;
        float r = (float) GravityWellTrapBlock.RADIUS * (1 - k * (2 - k));   // 縁から中心へ、だんだん速く縮む
        pose.pushPose();
        pose.translate(0.5, 0.55, 0.5);
        FxVolume.torus(pose.last(), glow, Math.max(0.05F, r), 0.1F + 0.15F * (1 - k), 40, 6, VIOLET, (int) (50 * fade), (int) (220 * fade), 1.6F, null);
        FxVolume.sphere(pose.last(), glow, Math.max(0.05F, r * 0.9F), 10, 20, DEEP, (int) (10 * fade), (int) (90 * fade), 2.6F, null);
        float crush = Mth.clamp((k - 0.55F) / 0.45F, 0, 1);                     // 輪が着くころ、核で光がつぶれる
        if (crush > 0) {
            FxVolume.sphere(pose.last(), glow, 0.45F * (1 - crush) + 0.08F, 6, 12, WHITE, (int) (120 * crush), (int) (220 * crush), 1.4F, null);
        }
        pose.popPose();
        pose.pushPose();
        pose.translate(0.5, 0.04, 0.5);
        FxDraw.ring(pose.last(), FxDraw.lateGlow(buffers), Math.max(0, r - 0.2F), r + 0.9F, VIOLET, (int) (200 * fade), 0);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(GravityWellTrapBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(GravityWellTrapBlock.RADIUS + 1);
    }
}
