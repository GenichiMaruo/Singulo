package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Exercise block entities retained by an old render section after the world has already changed. */
final class CameraSmokeRemoval {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static void check(Minecraft mc) {
        var level = mc.level;
        var dispatcher = mc.getBlockEntityRenderDispatcher();
        // Original report: north-facing space panel at (-16,-59,6), dawn panel immediately south.
        // Keep the eye on the front side even if the random spawn is farther south.
        int eyeZ = BlockPos.containing(mc.gameRenderer.getMainCamera().getPosition()).getZ();
        var pos = new BlockPos(-16, -59, Math.max(6, eyeZ + 3));
        var original = level.getBlockState(pos);
        var south = level.getBlockState(pos.south());
        var east = level.getBlockState(pos.east());
        var space = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, Direction.NORTH)
                .setValue(ArtificialSkyPanelBlock.LIT, true).setValue(ArtificialSkyPanelBlock.SKY, Sky.SPACE);
        var dawn = space.setValue(ArtificialSkyPanelBlock.FACING, Direction.UP)
                .setValue(ArtificialSkyPanelBlock.LIT, false).setValue(ArtificialSkyPanelBlock.SKY, Sky.DAWN);
        var monitor = SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH);
        var skyTexture = RenderType.entitySolid(Singulo.id("artificial_sky/space"));
        try {
            level.setBlock(pos.south(), dawn, FLAGS);
            level.setBlock(pos, space, FLAGS);
            var panel = (ArtificialSkyPanelBlockEntity) level.getBlockEntity(pos);
            var skyRenderer = dispatcher.getRenderer(panel);
            visible(skyRenderer, panel, skyTexture);

            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            if (!level.getBlockState(pos).isAir() || level.getBlockState(pos.south()) != dawn) {
                throw new AssertionError("missing sky panel removal setup");
            }
            // The original failure required traversal from air, not a hit in the group cache.
            CameraDisplays.clear();
            skipped(skyRenderer, panel);
            var detached = new ArtificialSkyPanelBlockEntity(pos, space);
            detached.setLevel(level);
            if (detached.isRemoved()) throw new AssertionError("detached sky unexpectedly marked removed");
            skipped(skyRenderer, detached);

            // Populate the cache again, then change the display kind twice without advancing a tick.
            level.setBlock(pos, space, FLAGS);
            panel = (ArtificialSkyPanelBlockEntity) level.getBlockEntity(pos);
            skipped(skyRenderer, detached);
            visible(skyRenderer, panel, skyTexture);
            level.setBlock(pos.east(), monitor, FLAGS);
            level.setBlock(pos, monitor, FLAGS);
            skipped(skyRenderer, panel);
            var screen = (CameraMonitorBlockEntity) level.getBlockEntity(pos);
            var monitorRenderer = dispatcher.getRenderer(screen);
            visible(monitorRenderer, screen, RenderType.entitySolid(CameraFeeds.black()));
            var pair = CameraDisplays.find(screen);
            if (pair == null || !pair.joins(pos, Direction.EAST) || pair.maxX - pair.minX != 1) {
                throw new AssertionError("replacement monitor retained sky topology");
            }

            level.setBlock(pos, space, FLAGS);
            skipped(monitorRenderer, screen);
            var stale = new CameraMonitorBlockEntity(pos, monitor);
            stale.setLevel(level);
            skipped(monitorRenderer, stale);
            visible(skyRenderer, (ArtificialSkyPanelBlockEntity) level.getBlockEntity(pos), skyTexture);
            var single = CameraDisplays.find(level.getBlockEntity(pos));
            if (single == null || single.joins(pos, Direction.EAST)) {
                throw new AssertionError("replacement sky retained monitor topology");
            }
            // Switch the same powered display without a tick or a block entity replacement.
            for (Sky scene : Sky.values()) {
                var id = Singulo.id("artificial_sky/" + scene.getSerializedName());
                if (!(mc.getTextureManager().getTexture(id) instanceof ArtificialSkyTexture)) {
                    throw new AssertionError("missing sky texture " + id);
                }
                level.setBlock(pos, space.setValue(ArtificialSkyPanelBlock.SKY, scene), FLAGS);
                visible(skyRenderer, (ArtificialSkyPanelBlockEntity) level.getBlockEntity(pos), RenderType.entitySolid(id));
            }
            Singulo.LOGGER.info("CAMERA_SMOKE all {} sky textures loaded and selected", Sky.values().length);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            CameraDisplays.clear();
            skipped(monitorRenderer, screen);
            skipped(monitorRenderer, stale);
            Singulo.LOGGER.info("CAMERA_SMOKE stale panel and monitor skipped, same-tick replacements visible at {}", pos);
        } finally {
            level.setBlock(pos, original, FLAGS);
            level.setBlock(pos.south(), south, FLAGS);
            level.setBlock(pos.east(), east, FLAGS);
            CameraDisplays.clear();
        }
    }

    private static <T extends BlockEntity> void skipped(BlockEntityRenderer<T> renderer, T stale) {
        renderer.render(stale, 0, new PoseStack(), type -> {
            throw new AssertionError("stale display requested a buffer at " + stale.getBlockPos());
        }, 0, 0);
    }

    private static <T extends BlockEntity> void visible(BlockEntityRenderer<T> renderer, T live, RenderType expected) {
        try (var memory = new ByteBufferBuilder(256 * 1024)) {
            var output = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            renderer.render(live, 0, new PoseStack(), type -> {
                if (type != expected) throw new AssertionError("wrong replacement texture at " + live.getBlockPos());
                return output;
            }, 0, 0);
            try (var mesh = output.buildOrThrow()) {
                if (mesh.drawState().vertexCount() < 4) throw new AssertionError("missing display at " + live.getBlockPos());
            }
        }
    }
}
