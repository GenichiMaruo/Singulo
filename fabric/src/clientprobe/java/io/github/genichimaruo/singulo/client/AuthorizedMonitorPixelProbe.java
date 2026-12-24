package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraOptics;
import io.github.genichimaruo.singulo.fabric.client.CameraTransportClient;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Development-only single-screen proof. No texture or capture path in the ordinary JAR. */
public final class AuthorizedMonitorPixelProbe {
    public static final String IMAGE = "singulo-camera-physical-monitor.png";
    private static final ResourceLocation FEED = ResourceLocation.fromNamespaceAndPath("singulo", "probe/monitor");
    private static final float BORDER = 1F / 16F;
    private static final double SCREEN_FACE_OFFSET = 0.503;
    private static final float HALF_IMAGE_HEIGHT = (0.5F - BORDER) * 180F / 320F;
    private final BlockPos monitorPos;
    private ClientLevel world;
    private BlockPos source;
    private int yaw, pitch;
    private boolean capturing, drew, grabbing, proved;
    private int renderFrames;
    private DynamicTexture texture;

    public AuthorizedMonitorPixelProbe(BlockPos monitorPos) {
        this.monitorPos = monitorPos.immutable();
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            var client = Minecraft.getInstance();
            drew = false;
            var session = CameraTransportClient.monitor();
            if (capturing || texture == null || client.level != world || session == null
                    || !monitorPos.equals(session.position()) || session.liveMetadata() == null
                    || !source.equals(session.liveMetadata().source())
                    || yaw != session.liveMetadata().yaw() || pitch != session.liveMetadata().pitch()
                    || !(world.getBlockEntity(monitorPos) instanceof CameraMonitorBlockEntity monitor)
                    || !(world.getBlockEntity(source) instanceof CameraBlockEntity)) return;
            var pose = context.matrixStack();
            if (pose == null) return;
            Vec3 eye = context.camera().getPosition();
            var face = monitor.getBlockState().getValue(CameraBlock.FACING);
            Vec3 delta = eye.subtract(Vec3.atCenterOf(monitorPos));
            if (delta.x * face.getStepX() + delta.y * face.getStepY() + delta.z * face.getStepZ() <= 0.5)
                return;
            var type = RenderType.entitySolid(FEED);
            var buffers = client.renderBuffers().bufferSource();
            pose.pushPose();
            try {
                pose.translate(-delta.x, -delta.y, -delta.z);
                pose.mulPose(CameraOptics.mount(face));
                pose.translate(0.5, 0.5, -SCREEN_FACE_OFFSET);
                var vertices = buffers.getBuffer(type);
                var entry = pose.last();
                float x0 = BORDER, x1 = 1 - BORDER, y0 = .5F - HALF_IMAGE_HEIGHT, y1 = .5F + HALF_IMAGE_HEIGHT;
                // The original monitor quad uses this winding and negates its tile-space X/Y.
                vertex(vertices, entry, x0, y0, 0, 0);
                vertex(vertices, entry, x0, y1, 0, 1);
                vertex(vertices, entry, x1, y1, 1, 1);
                vertex(vertices, entry, x1, y0, 1, 0);
                buffers.endBatch(type);
                drew = true;
                renderFrames++;
            } finally {
                pose.popPose();
            }
        });
        WorldRenderEvents.END.register(context -> finishFrame(Minecraft.getInstance()));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> { if (client.isSameThread()) reset(client); else client.execute(() -> reset(client)); });
    }

    private void finishFrame(Minecraft client) {
        if (capturing) return;
        var session = CameraTransportClient.monitor();
        var frame = session == null || !monitorPos.equals(session.position()) ? null : session.liveMetadata();
        if (client.level == null || frame == null
                || !(client.level.getBlockEntity(monitorPos) instanceof CameraMonitorBlockEntity)
                || !(client.level.getBlockEntity(frame.source()) instanceof CameraBlockEntity camera)) {
            reset(client);
            return;
        }
        if (world != client.level || !frame.source().equals(source) || frame.yaw() != yaw || frame.pitch() != pitch) {
            reset(client);
            world = client.level;
            source = frame.source().immutable();
            yaw = frame.yaw();
            pitch = frame.pitch();
        }
        if (texture != null) return; // One real captured frame is enough for this probe, not a live feed.
        // Wait for the fixture block packet before capturing once. Also prevents empty-chunk success.
        if (!world.getBlockState(new BlockPos(source.getX() + 6, source.getY(), -6))
                .is(net.minecraft.world.level.block.Blocks.LIME_CONCRETE)) return;
        capturing = true;
        try {
            NativeImage pixels = DirectionalTerrainCapture.capture(camera, yaw, pitch, 1F);
            if (!fixtureColor(pixels.getPixelRGBA(160, 90) & 255,
                    (pixels.getPixelRGBA(160, 90) >>> 8) & 255, (pixels.getPixelRGBA(160, 90) >>> 16) & 255)) {
                pixels.close();
                throw new IllegalStateException("Authorized camera produced no lime wall at the center");
            }
            // DynamicTexture takes ownership of the image. Its manager releases it on session loss.
            try {
                texture = new DynamicTexture(pixels);
            } catch (RuntimeException | Error ex) {
                pixels.close();
                throw ex;
            }
            client.getTextureManager().register(FEED, texture);
        } finally {
            capturing = false;
        }
    }

    public boolean prove(Minecraft client) {
        if (proved) return true;
        if (client.player == null || client.level == null
                || !(client.level.getBlockEntity(monitorPos) instanceof CameraMonitorBlockEntity monitor)) return false;
        var face = monitor.getBlockState().getValue(CameraBlock.FACING);
        // Aim at the displayed plane rather than the center behind it. At close range the
        // parallax offset otherwise makes the upper sample strip land on the black bezel.
        var screenCenter = Vec3.atCenterOf(monitorPos).add(face.getStepX() * SCREEN_FACE_OFFSET,
                face.getStepY() * SCREEN_FACE_OFFSET, face.getStepZ() * SCREEN_FACE_OFFSET);
        client.player.lookAt(EntityAnchorArgument.Anchor.EYES, screenCenter);
        var file = screenshot(client);
        if (drew && renderFrames >= 4 && !grabbing) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ex) {
                throw new IllegalStateException("Could not clear old monitor screenshot", ex);
            }
            Screenshot.grab(client.gameDirectory, IMAGE, client.getMainRenderTarget(), text -> {});
            grabbing = true;
        }
        if (!grabbing || !Files.isRegularFile(file)) return false;
        try {
            var png = ImageIO.read(file.toFile());
            if (png == null || png.getWidth() < 640 || png.getHeight() < 360) return false;
            int xMid = png.getWidth() / 2, yMid = png.getHeight() / 2;
            int matches = 0;
            // Do not count the GUI crosshair. Sample four off-center strips within the physical face.
            for (int dy : new int[]{-14, -11, 11, 14})
                for (int dx : new int[]{-14, -11, 11, 14}) {
                    int rgb = png.getRGB(xMid + dx, yMid + dy);
                    if (fixtureColor((rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255)) matches++;
                }
            if (matches < 12) throw new IllegalStateException("Physical monitor screenshot shows " + matches + "/16 lime samples");
            proved = true;
            return true;
        } catch (IOException ex) {
            // Screenshot writer may still be finishing; controller probe has a strict timeout.
            return false;
        }
    }

    public boolean released() { return texture == null && source == null && world == null; }

    private void reset(Minecraft client) {
        if (texture != null) client.getTextureManager().release(FEED);
        texture = null;
        world = null;
        source = null;
        drew = false;
        renderFrames = 0;
    }

    private static boolean fixtureColor(int r, int g, int b) {
        return g >= 30 && g >= Math.max(r, b) + 12;
    }

    private static Path screenshot(Minecraft client) {
        return client.gameDirectory.toPath().resolve("screenshots").resolve(IMAGE);
    }

    private static void vertex(VertexConsumer v, PoseStack.Pose pose, float x, float y, float u, float w) {
        v.addVertex(pose, -x, -y, 0).setColor(255, 255, 255, 255)
                .setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 0, -1);
    }
}
