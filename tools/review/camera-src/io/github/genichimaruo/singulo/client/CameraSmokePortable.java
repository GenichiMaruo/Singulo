package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.SplitMonitorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;

/** Runs only in CameraSmoke's private test world, with both cameras aimed at the red wall. */
final class CameraSmokePortable {
    private static final InteractionHand HAND = InteractionHand.OFF_HAND;
    private static ItemStack previous;
    private static int stage;
    private static SplitMonitorBlockEntity split;

    static boolean step(Minecraft mc, BlockPos security, BlockPos sphere) {
        if (stage == 0) {
            previous = mc.player.getItemInHand(HAND);
            var item = SinguloItems.PORTABLE_MONITOR.get();
            mc.player.setItemInHand(HAND, new ItemStack(item));
            item.use(mc.level, mc.player, HAND);
            if (!(mc.screen instanceof MonitorScreen)) throw new AssertionError("portable screen did not open");
            String first = selection(mc);
            press(mc, "▶");
            if (first.equals(selection(mc))) throw new AssertionError("portable source did not change");
            if (!selection(mc).startsWith(SinguloBlocks.PANORAMIC_CAMERA.get().getName().getString())) press(mc, "◀");
            stage++;
            return false;
        }
        if (!(mc.screen instanceof MonitorScreen)) throw new AssertionError("monitor screen closed early");
        if (stage == 1) {
            var id = CameraFeeds.remoteSnapshot(mc.player.blockPosition(), sphere);
            if (id.equals(CameraFeeds.black())) return false;
            var texture = (DynamicTexture) mc.getTextureManager().getTexture(id);
            texture.bind();
            var pixels = texture.getPixels();
            pixels.downloadTexture(0, false);
            if (pixels.getWidth() != 2 * pixels.getHeight()
                    || !CameraSmoke.red(CameraSmoke.rgb(pixels, pixels.getWidth() / 2, pixels.getHeight() / 2))
                    || CameraSmoke.rgb(pixels, 1, pixels.getHeight() / 2) != 0) {
                throw new AssertionError("portable dome image or 220 degree mask incorrect");
            }
            mc.screen.onClose();
            mc.player.setItemInHand(HAND, previous);
            BlockPos pos = mc.player.blockPosition().above().north(2);
            if (!mc.level.isEmptyBlock(pos)) throw new AssertionError("split monitor fixture obstructed");
            mc.level.setBlock(pos, SinguloBlocks.SPLIT_MONITOR.get().defaultBlockState()
                    .setValue(DirectionalBlock.FACING, Direction.SOUTH), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            split = (SplitMonitorBlockEntity) mc.level.getBlockEntity(pos);
            var registries = mc.level.registryAccess();
            var tag = split.getUpdateTag(registries);
            tag.putInt("Grid", 3);
            for (int i = 0; i < 9; i++) tag.putLong("Feed" + i, (i % 2 == 0 ? security : sphere).asLong());
            split.handleUpdateTag(tag, registries);
            verifyGrid(mc);
            MonitorScreen.open(split);
            stage++;
            return false;
        }
        press(mc, "3 × 3");
        CameraSmokePermit.checkAccessButton(mc);
        press(mc, "2 × 2");
        mc.screen.onClose();
        mc.level.removeBlock(split.getBlockPos(), false);
        if (!split.isRemoved()) throw new AssertionError("stale split monitor");
        Singulo.LOGGER.info("CAMERA_SMOKE portable camera selection, panorama and nine-way display passed");
        return true;
    }

    private static void verifyGrid(Minecraft mc) {
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(split);
        try (var memory = new ByteBufferBuilder(4096)) {
            var output = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            renderer.render(split, 0, new PoseStack(), type -> output, 0, 0);
            try (var mesh = output.buildOrThrow()) {
                if (mesh.drawState().vertexCount() != 40) throw new AssertionError("missing split monitor tiles");
            }
        }
    }

    private static String selection(Minecraft mc) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getWidth() == 180).findFirst().orElseThrow().getMessage().getString();
    }

    private static void press(Minecraft mc, String text) {
        mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.active && b.getMessage().getString().equals(text)).findFirst().orElseThrow().onPress();
    }
}
