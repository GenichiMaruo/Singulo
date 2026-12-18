package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ModelEvent;

/** 台座はブロックモデル。レンズだけを実際の撮影方向と同じ回転軸で動かす。 */
public final class CameraHeadRenderer extends SnapshotBlockRenderer<CameraBlockEntity> {
    private static final net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<net.minecraft.client.resources.model.geometry.QuadCollection> HEAD =
            new net.neoforged.neoforge.client.model.standalone.StandaloneModelKey<>(() -> "singulo:security_camera_head");

    static void registerModels(ModelEvent.RegisterStandalone event) {
        event.register(HEAD, new net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel<>(
                Singulo.id("block/security_camera_head"),
                (model,baker,name) -> model.bakeTopGeometry(model.getTopTextureSlots(),baker,
                        net.minecraft.client.renderer.block.dispatch.BlockModelRotation.IDENTITY)));
    }

    public CameraHeadRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(CameraBlockEntity be, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        renderHead(be, pose, buffers, light, overlay);
    }

    static void renderHead(CameraBlockEntity be, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (be.isRemoved() || !(be.getBlockState().getBlock() instanceof io.github.genichimaruo.singulo.camera.CameraBlock) || be.panoramic()) return;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(CameraProjection.mount(be.facing()));
        pose.translate(0, 0, -1.0 / 16);
        var steering = CameraControlScreen.steering(be);
        pose.mulPose(steering == null ? CameraProjection.turn(be.yaw(), be.pitch(), 0)
                : CameraProjection.turn(steering.yaw(), steering.pitch(), 0));
        pose.translate(-0.5, -0.5, -7.0 / 16);
        var mc = Minecraft.getInstance();
        var quads = mc.getModelManager().getStandaloneModel(HEAD);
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
}
