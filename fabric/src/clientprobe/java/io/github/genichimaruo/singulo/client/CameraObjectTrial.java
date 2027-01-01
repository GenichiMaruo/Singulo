package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;
import org.slf4j.LoggerFactory;

/** A/B captures in one disposable world. No synthetic geometry or screen-space compositing. */
final class CameraObjectTrial {
    private static final BlockPos CHEST = new BlockPos(2, 80, -3);
    private int pigId, step, moves;
    private CompletableFuture<Void> movement;
    private int[] terrainOnly, furniture;
    private long next;

    enum Pass {
        CHEST_ONLY, BOTH;

        // RC1 draws selected objects into the terrain depth buffer, between the two terrain passes.
        void render(Minecraft mc, CameraTerrain terrain, Vec3 eye, Quaternionf look,
                    Matrix4f view, Matrix4f projection, float partial) {
            var dispatcher = mc.getEntityRenderDispatcher();
            var orientation = dispatcher.cameraOrientation();
            boolean panoramic = mc.gameRenderer.isPanoramicMode();
            var frustum = new Frustum(view, projection);
            frustum.prepare(eye.x, eye.y, eye.z);
            try (var memory = new ByteBufferBuilder(256 * 1024)) {
                dispatcher.overrideCameraOrientation(look);
                mc.gameRenderer.setPanoramicMode(true);
                var buffers = MultiBufferSource.immediate(memory);
                var pose = new PoseStack();
                for (var block : terrain.objects()) {
                    var pos = block.getBlockPos();
                    if (!(block instanceof ChestBlockEntity) || block.isRemoved() || !mc.level.isLoaded(pos)
                            || mc.level.getBlockEntity(pos) != block || !frustum.isVisible(new AABB(pos))) continue;
                    pose.pushPose();
                    pose.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
                    mc.getBlockEntityRenderDispatcher().renderItem(block, pose, buffers,
                            LevelRenderer.getLightColor(mc.level, pos), OverlayTexture.NO_OVERLAY);
                    pose.popPose();
                }
                if (this == BOTH) {
                    for (var entity : mc.level.entitiesForRendering()) {
                        if (!(entity instanceof Pig pig) || pig.isRemoved() || pig.isSpectator()
                                || pig.isInvisibleTo(mc.player) || pig.distanceToSqr(eye) > CameraTerrain.RADIUS * CameraTerrain.RADIUS
                                || !dispatcher.shouldRender(pig, frustum, eye.x, eye.y, eye.z)) continue;
                        var p = pig.getPosition(partial).subtract(eye);
                        dispatcher.render(pig, p.x, p.y, p.z, pig.getYRot(), partial, pose, buffers,
                                dispatcher.getPackedLightCoords(pig, partial));
                    }
                }
                buffers.endBatch();
            } finally {
                // DrawState restores a raw VAO. Vanilla must rebind its next immediate buffer.
                BufferUploader.invalidate();
                mc.gameRenderer.setPanoramicMode(panoramic);
                dispatcher.overrideCameraOrientation(orientation);
            }
        }
    }

    void place(ServerLevel level) {
        level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
        var pig = new Pig(EntityType.PIG, level);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.moveTo(-1.3, 80, -3.1, 0, 0);
        check(level.addFreshEntity(pig), "Pig spawn failed");
        pigId = pig.getId();
    }

    void tick(Minecraft client) {
        if (step != 3 || movement != null && !movement.isDone()) return;
        if (movement != null) movement.join();
        if (moves == 12) return;
        var server = client.getSingleplayerServer();
        movement = server.submit(() -> {
            var pig = (Pig) server.overworld().getEntity(pigId);
            pig.move(MoverType.SELF, new Vec3(.15, 0, 0));
        });
        moves++;
    }

    boolean frame(Minecraft mc, CameraBlockEntity camera) {
        if (step > 0) check(GL11.glGetError() == GL11.GL_NO_ERROR, "GL error following object capture");
        if (step == 4) {
            LoggerFactory.getLogger(getClass()).info("SINGULO_CAMERA_OBJECTS_OK chest and moving pig, restored state");
            return true;
        }
        if (!(mc.level.getBlockEntity(CHEST) instanceof ChestBlockEntity)
                || !(mc.level.getEntity(pigId) instanceof Pig pig) || pig.tickCount < 10) return false;
        if (step == 3 && (moves < 12 || !movement.isDone() || pig.getX() < .45)) return false;
        if (step == 3) movement.join();
        long start = System.nanoTime();
        if (step > 0 && start - next < 0) return false;
        var before = DirectionalCaptureProbe.state();
        var orientation = new Quaternionf(mc.getEntityRenderDispatcher().cameraOrientation());
        boolean panoramic = mc.gameRenderer.isPanoramicMode();
        var pass = step == 0 ? null : step == 1 ? Pass.CHEST_ONLY : Pass.BOTH;
        int[] pixels = new int[320 * 180];
        try (var frame = DirectionalTerrainCapture.capture(camera, 0, 0, 1F, pass)) {
            check(GL11.glGetError() == GL11.GL_NO_ERROR && Arrays.equals(before, DirectionalCaptureProbe.state())
                    && orientation.equals(mc.getEntityRenderDispatcher().cameraOrientation())
                    && panoramic == mc.gameRenderer.isPanoramicMode(), "Object capture leaked render state");
            for (int y = 0; y < 180; y++)
                for (int x = 0; x < 320; x++) pixels[y * 320 + x] = frame.getPixelRGBA(x, y);
            DirectionalCaptureProbe.writeFixtureImage(mc, frame, "singulo-camera-object-" + step + ".png");
        }
        long end = System.nanoTime();
        next = Math.max(start + 125_000_000L, end + 8 * (end - start));
        if (step == 0) terrainOnly = pixels;
        if (step == 1) furniture = pixels;
        if (step >= 1) {
            int chest = changes(terrainOnly, pixels, 233, 302);
            int left = changes(furniture, pixels, 28, 112);
            int center = changes(furniture, pixels, 127, 197);
            LoggerFactory.getLogger(getClass()).info("Camera object frame={} pigX={} chest={} left={} center={}",
                    step, pig.getX(), chest, left, center);
            check(chest >= 250 && changes(furniture, pixels, 233, 302) < 50, "Missing or unstable chest");
            if (step == 2) check(left >= 250 && center < 50, "Pig missing on left");
            if (step == 3) check(center >= 250 && left < 50, "Pig failed to move or left stale pixels");
        }
        step++;
        return false; // Also inspect the next vanilla render pass after the final capture.
    }

    // Compare only projected object regions. Ignore minor changes from lighting and rounding.
    private static int changes(int[] base, int[] image, int from, int to) {
        int count = 0;
        for (int y = 59; y < 125; y++) {
            for (int x = from; x < to; x++) {
                int a = base[320 * y + x], b = image[320 * y + x];
                for (int bit = 0; bit < 24; bit += 8) {
                    if (Math.abs((a >> bit & 255) - (b >> bit & 255)) >= 24) {
                        count++;
                        break;
                    }
                }
            }
        }
        return count;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }
}
