package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ModelEvent;

/** 台座はブロックモデル。レンズだけを実際の撮影方向と同じ回転軸で動かす。 */
public final class CameraHeadRenderer implements BlockEntityRenderer<CameraBlockEntity> {
    private static final ModelResourceLocation HEAD = ModelResourceLocation.standalone(Singulo.id("block/security_camera_head"));

    static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(HEAD);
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
        mc.getItemRenderer().renderModelLists(mc.getModelManager().getModel(HEAD), ItemStack.EMPTY, light, overlay, pose,
                buffers.getBuffer(Sheets.cutoutBlockSheet()));
        pose.popPose();
    }
}
