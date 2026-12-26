package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraMonitorBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraOptics;
import io.github.genichimaruo.singulo.camera.MonitorCaptureSession;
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
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.opengl.GL11;

/** Development-only single-screen proof. No texture or capture path in the ordinary JAR. */
public final class AuthorizedMonitorPixelProbe {
    public static final String IMAGE = "singulo-camera-physical-monitor.png";
    public static final String UPDATED_IMAGE = "singulo-camera-physical-monitor-updated.png";
    private static final int CAPTURE_INTERVAL_TICKS = 4;
    private static final ResourceLocation FEED = ResourceLocation.fromNamespaceAndPath("singulo", "probe/monitor");
    private static final float BORDER = 1F / 16F;
    private static final double SCREEN_FACE_OFFSET = 0.503;
    private static final float HALF_IMAGE_HEIGHT = (0.5F - BORDER) * 180F / 320F;
    private final BlockPos monitorPos;
    private ClientLevel world;
    private BlockPos source;
    private CameraBlockEntity cameraDevice;
    private CameraMonitorBlockEntity monitorDevice;
    private int gaps;
    private int yaw, pitch;
    private boolean capturing, drew;
    private FrameKind uploaded, awaited, grabbed, proved;
    private int renderFrames;
    private long firstReadyAt = Long.MIN_VALUE, lastCaptureAt = Long.MIN_VALUE;

    private enum FrameKind {
        ORIGINAL(Blocks.LIME_CONCRETE, IMAGE), UPDATED(Blocks.RED_CONCRETE, UPDATED_IMAGE), OTHER(null, null);
        final Block block;
        final String image;

        FrameKind(Block block, String image) {
            this.block = block;
            this.image = image;
        }

        boolean matches(int r, int g, int b) {
            return this == ORIGINAL ? g >= 30 && g >= Math.max(r, b) + 12
                    : r >= 30 && r >= Math.max(g, b) + 12;
        }
    }
    private MonitorCaptureSession.Capture uploadedRequest;
    private DynamicTexture texture;

    private final ContinuousMonitorTrial trial;
    private final CameraObjectTrial.Pass objects = Boolean.getBoolean("singulo.fabric.probeMonitorScene")
            ? CameraObjectTrial.Pass.BOTH : null;
    private Direction uploadedMount;

    public AuthorizedMonitorPixelProbe(BlockPos monitorPos, ContinuousMonitorTrial trial) {
        this.trial = trial;
        this.monitorPos = monitorPos.immutable();
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            var client = Minecraft.getInstance();
            drew = false;
            var session = CameraTransportClient.monitor();
            if (trial != null) {
                // This fixture mounts the monitor facing south. Demand precedes the first texture.
                trial.visit(!capturing && session != null && monitorPos.equals(session.position())
                        && client.getOverlay() == null && context.frustum() != null
                        && context.frustum().isVisible(new AABB(monitorPos))
                        && context.camera().getPosition().z > monitorPos.getZ() + 1);
                if (!trial.visible()) return;
            }
            if (capturing || !displayable() || texture == null || uploaded == null || client.level != world || session == null
                    || !monitorPos.equals(session.position()) || session.liveMetadata() == null
                    || !source.equals(session.liveMetadata().source())
                    || yaw != session.liveMetadata().yaw() || pitch != session.liveMetadata().pitch()
                    || world.getBlockEntity(monitorPos) != monitorDevice
                    || world.getBlockEntity(source) != cameraDevice) return;
            var monitor = monitorDevice;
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
                if (trial != null) trial.drawn(uploaded == FrameKind.ORIGINAL, uploaded == FrameKind.UPDATED);
            } finally {
                pose.popPose();
            }
        });
        WorldRenderEvents.END.register(context -> finishFrame(Minecraft.getInstance()));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> { if (client.isSameThread()) reset(client); else client.execute(() -> reset(client)); });
    }

    private boolean displayable() {
        return trial == null ? CameraTransportClient.canDisplay(uploadedRequest)
                : ContinuousMonitorTrial.valid(uploadedRequest, uploadedMount);
    }

    private void finishFrame(Minecraft client) {
        if (capturing) return;
        var session = CameraTransportClient.monitor();
        var frame = session == null || !monitorPos.equals(session.position()) ? null : session.liveMetadata();
        if (trial != null && trial.visible() && frame == null && session != null)
            CameraTransportClient.refreshMonitor();
        // A late refresh can leave an open subscription temporarily without a usable frame.
        // Retain only the allocation and the completed PNG proof for these same devices.
        // Never draw the expired image or count it towards the next capture.
        if ((frame == null || (uploaded != null && !displayable()))
                && session != null && monitorPos.equals(session.position())
                && world != null && client.level == world && world.getBlockEntity(monitorPos) == monitorDevice
                && world.getBlockEntity(source) == cameraDevice) {
            if (uploaded != null) gaps++;
            uploadedRequest = null;
            uploaded = grabbed = null;
            drew = false;
            renderFrames = 0;
            firstReadyAt = Long.MIN_VALUE;
            return;
        }
        if (client.level == null || frame == null
                || !(client.level.getBlockEntity(monitorPos) instanceof CameraMonitorBlockEntity monitor)
                || !client.level.isLoaded(frame.source())
                || !(client.level.getBlockEntity(frame.source()) instanceof CameraBlockEntity camera)) {
            reset(client);
            return;
        }
        if (world != client.level || camera != cameraDevice || monitor != monitorDevice
                || !frame.source().equals(source) || frame.yaw() != yaw || frame.pitch() != pitch) {
            reset(client);
            world = client.level;
            monitorDevice = monitor;
            cameraDevice = camera;
            source = frame.source().immutable();
            yaw = frame.yaw();
            pitch = frame.pitch();
        }
        var next = trial == null ? fixtureRequest() : null;
        if (trial == null && next == null) return;
        var request = trial == null ? CameraTransportClient.pollCapture(monitorPos) : trial.request(monitorPos);
        if (request == null) return;
        if (request.camera() != camera || request.yaw() != yaw || request.pitch() != pitch)
            throw new IllegalStateException("Monitor capture request disagrees with live metadata");
        var mount = camera.facing();
        int[] before = objects == null ? null : DirectionalCaptureProbe.state();
        capturing = true;
        try (NativeImage pixels = DirectionalTerrainCapture.capture(
                request.camera(), request.yaw(), request.pitch(), 1F, objects)) {
            if (!CameraTransportClient.isCurrent(request) || (trial != null && camera.facing() != mount)) return;
            int abgr = pixels.getPixelRGBA(160, 90);
            if (trial != null) {
                // Observe pixels only after capture. Transitional frames are not proof of either color.
                next = FrameKind.OTHER;
                for (var kind : new FrameKind[]{FrameKind.ORIGINAL, FrameKind.UPDATED}) {
                    if (kind.matches(abgr & 255, (abgr >>> 8) & 255, (abgr >>> 16) & 255)) next = kind;
                }
            } else if (!next.matches(abgr & 255, (abgr >>> 8) & 255, (abgr >>> 16) & 255)) {
                throw new IllegalStateException("Authorized " + next + " capture has wrong center color: "
                        + Integer.toHexString(abgr));
            }
            upload(client, pixels);
            if (trial != null) trial.uploaded(request, mount, texture);
            uploadedMount = mount;
            uploadedRequest = request;
            if (trial == null || uploaded != next) {
                renderFrames = 0;
                drew = false;
            }
            uploaded = next;
            firstReadyAt = Long.MIN_VALUE;
            lastCaptureAt = world.getGameTime();
        } finally {
            capturing = false;
            if (trial != null) trial.finish();
            if (before != null && !java.util.Arrays.equals(before, DirectionalCaptureProbe.state()))
                throw new IllegalStateException("Monitor capture and upload leaked GL state");
        }
    }

    // DynamicTexture binds its ID and NativeImage overwrites the unpack parameters.
    // This upload runs after DirectionalTerrainCapture has already restored the world pass.
    private void upload(Minecraft client, NativeImage pixels) {
        int binding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int alignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int rowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int skipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int skipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        try {
            if (texture == null) {
                // The texture owns its persistent backing; both captures reuse this same texture ID.
                texture = new DynamicTexture(pixels.getWidth(), pixels.getHeight(), false);
                client.getTextureManager().register(FEED, texture);
            }
            var backing = texture.getPixels();
            if (backing == null) throw new IllegalStateException("Authorized monitor lost its texture backing");
            backing.copyFrom(pixels);
            texture.upload();
        } finally {
            RenderSystem.bindTexture(binding);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, alignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, rowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, skipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, skipPixels);
        }
    }

    private FrameKind fixtureRequest() {
        // Only the deterministic fixture's two verified changes request a readback. The
        // normal monitor protocol still sends metadata, not pixels or refresh commands.
        var next = proved == FrameKind.ORIGINAL ? FrameKind.UPDATED : FrameKind.ORIGINAL;
        if (proved == FrameKind.UPDATED || uploaded == next) return null;
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (!world.getBlockState(new BlockPos(source.getX() + 6 + dx, source.getY() + dy, -6))
                        .is(next.block)) {
                    firstReadyAt = Long.MIN_VALUE;
                    return null;
                }
            }
        }
        long now = world.getGameTime();
        if (firstReadyAt == Long.MIN_VALUE) firstReadyAt = now;
        if (now - firstReadyAt < CAPTURE_INTERVAL_TICKS
                || (lastCaptureAt != Long.MIN_VALUE && now - lastCaptureAt < CAPTURE_INTERVAL_TICKS)) return null;
        return next;
    }

    public boolean prove(Minecraft client, boolean updated) {
        var expected = updated ? FrameKind.UPDATED : FrameKind.ORIGINAL;
        if (proved == expected) return true;
        if (awaited != expected) {
            awaited = expected;
            grabbed = null;
        }
        if (client.player == null || client.level == null
                || !(client.level.getBlockEntity(monitorPos) instanceof CameraMonitorBlockEntity monitor)) return false;
        var face = monitor.getBlockState().getValue(CameraBlock.FACING);
        // Aim at the displayed plane rather than the center behind it. At close range the
        // parallax offset otherwise makes the upper sample strip land on the black bezel.
        var screenCenter = Vec3.atCenterOf(monitorPos).add(face.getStepX() * SCREEN_FACE_OFFSET,
                face.getStepY() * SCREEN_FACE_OFFSET, face.getStepZ() * SCREEN_FACE_OFFSET);
        client.player.lookAt(EntityAnchorArgument.Anchor.EYES, screenCenter);
        var file = screenshot(client, expected);
        if (trial != null && !trial.sampled(updated)) return false;
        if (uploaded == expected && drew && renderFrames >= 4 && grabbed != expected) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ex) {
                throw new IllegalStateException("Could not clear old monitor screenshot", ex);
            }
            Screenshot.grab(client.gameDirectory, expected.image, client.getMainRenderTarget(), text -> {});
            grabbed = expected;
        }
        if (grabbed != expected || !Files.isRegularFile(file)) return false;
        try {
            var png = ImageIO.read(file.toFile());
            if (png == null || png.getWidth() < 640 || png.getHeight() < 360) return false;
            int xMid = png.getWidth() / 2, yMid = png.getHeight() / 2;
            int matches = 0;
            // Do not count the GUI crosshair. Sample four off-center strips within the physical face.
            for (int dy : new int[]{-14, -11, 11, 14})
                for (int dx : new int[]{-14, -11, 11, 14}) {
                    int rgb = png.getRGB(xMid + dx, yMid + dy);
                    if (expected.matches((rgb >>> 16) & 255, (rgb >>> 8) & 255, rgb & 255)) matches++;
                }
            if (matches < 12) throw new IllegalStateException("Physical monitor screenshot shows only "
                    + matches + "/16 " + expected + " samples");
            proved = expected;
            return true;
        } catch (IOException ex) {
            // Screenshot writer may still be finishing; controller probe has a strict timeout.
            return false;
        }
    }

    public boolean hasOriginalProof() { return proved != null; }

    public String diagnostics(Minecraft client, BlockPos camera) {
        var session = CameraTransportClient.monitor();
        int green = 0, red = 0;
        if (client.level != null) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    var state = client.level.getBlockState(new BlockPos(camera.getX() + 6 + dx, camera.getY() + dy, -6));
                    if (state.is(FrameKind.ORIGINAL.block)) green++;
                    if (state.is(FrameKind.UPDATED.block)) red++;
                }
            }
        }
        return "session=" + session + " gaps=" + gaps + " lime=" + green + "/9 red=" + red + "/9 uploaded=" + uploaded
                + " proved=" + proved + " grabbed=" + grabbed + " draws=" + renderFrames
                + " originalFile=" + Files.isRegularFile(screenshot(client, FrameKind.ORIGINAL))
                + " updatedFile=" + Files.isRegularFile(screenshot(client, FrameKind.UPDATED));
    }

    public boolean released() {
        return texture == null && source == null && world == null && uploaded == null
                && uploadedRequest == null && (trial == null || trial.detached());
    }

    private void reset(Minecraft client) {
        if (texture != null) {
            int id = texture.getId();
            client.getTextureManager().release(FEED);
            if (trial != null) trial.detach();
            if (texture.getPixels() != null || GL11.glIsTexture(id))
                throw new IllegalStateException("Monitor backing or GL texture survived release");
        }
        texture = null;
        world = null;
        source = null;
        cameraDevice = null;
        monitorDevice = null;
        drew = false;
        renderFrames = 0;
        uploadedRequest = null;
        uploaded = null;
        awaited = null;
        grabbed = null;
        proved = null;
        firstReadyAt = Long.MIN_VALUE;
        lastCaptureAt = Long.MIN_VALUE;
    }

    private static Path screenshot(Minecraft client, FrameKind kind) {
        return client.gameDirectory.toPath().resolve("screenshots").resolve(kind.image);
    }

    private static void vertex(VertexConsumer v, PoseStack.Pose pose, float x, float y, float u, float w) {
        v.addVertex(pose, -x, -y, 0).setColor(255, 255, 255, 255)
                .setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 0, -1);
    }
}
