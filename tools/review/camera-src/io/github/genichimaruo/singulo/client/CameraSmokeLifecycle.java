package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSmokeLink;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Check real frame boundaries, including the last capture's teardown. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class CameraSmokeLifecycle {
    private static final int[] before = new int[6], after = new int[6];
    private static int frame;
    private static BlockState camera;
    private static boolean flashed;
    private static String leak;
    private static final ByteBuffer PIXEL = BufferUtils.createByteBuffer(4);
    private static BlockPos dome;
    private static int entries;
    private static boolean inView;

    private static void bindings(int[] values) {
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, values);
        values[4] = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        values[5] = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void before(RenderFrameEvent.Pre event) {
        if (Minecraft.getInstance().level != null) bindings(before);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void after(RenderFrameEvent.Pre event) {
        if (Minecraft.getInstance().level == null) return;
        bindings(after);
        if (!Arrays.equals(before, after) && leak == null) {
            leak = "frame " + frame + " target changed " + Arrays.toString(before) + " -> " + Arrays.toString(after);
            Singulo.LOGGER.info("CAMERA_SMOKE {}", leak);
        }
    }

    static void begin(Minecraft mc, CameraControllerBlockEntity normal, CameraControllerBlockEntity sky) {
        checkHemispheres();
        // A separate, unlinked dome faces the player, unlike the mounted source behind its support.
        dome = mc.player.blockPosition().offset(3, 4, 4);
        mc.level.setBlock(dome.south(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        mc.level.setBlock(dome, mc.level.getBlockState(sky.cameraPos()), Block.UPDATE_ALL);
        // 地表の2台はここまでで確認済み。置き直しの検査では空中に同じ向きのカメラを置き、
        // 5フレームの間に平地一面を組む速度と、古い地形が残る不具合を切り分ける。
        BlockPos old = sky.cameraPos(), isolated = old.above(48);
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        mc.level.setBlock(isolated.south(), Blocks.STONE.defaultBlockState(), flags);
        mc.level.setBlock(isolated.north(), Blocks.LIME_CONCRETE.defaultBlockState(), flags);
        mc.level.setBlock(isolated, mc.level.getBlockState(old), flags);
        mc.level.setBlock(old, Blocks.AIR.defaultBlockState(), flags);
        if (!CameraFeeds.image(sky).equals(CameraFeeds.black())) throw new AssertionError("removed ground camera retained a frame");
        CameraSmokeLink.set(sky, isolated, 0);
        turn(mc, false);
        // Remove the displays so no BER requests an image, regardless of camera frustum or chunk boundaries.
        for (BlockPos p : new BlockPos[]{normal.getBlockPos().west(), normal.getBlockPos().west(2), sky.getBlockPos().east(2)})
            mc.level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        frame = -1;
    }

    static boolean step(Minecraft mc, CameraControllerBlockEntity normal, CameraControllerBlockEntity sky) {
        if (frame < 0) {
            NativeImage image = CameraSmoke.image(mc, sky);
            if (image == null) return false;
            if (!CameraSmoke.green(CameraSmoke.rgb(image, image.getWidth() / 4, 2)))
                throw new AssertionError("wrong initial color before replacement");
            frame = 0;
            return false;
        }
        frame++;
        checkPlayerView(mc);
        if (frame == 6 || frame == 19 || frame == 28) turn(mc, true);
        if (frame == 12 || frame == 24 || frame == 35) turn(mc, false);
        if (frame == 10) {
            flashed = CameraFeeds.image(sky).equals(CameraFeeds.black());
            Singulo.LOGGER.info("CAMERA_SMOKE first returning frame black={}", flashed);
        } else if (frame == 13) {
            camera = mc.level.getBlockState(sky.cameraPos());
            for (var c : new CameraControllerBlockEntity[]{normal, sky}) {
                mc.level.setBlock(c.cameraPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (!CameraFeeds.image(c).equals(CameraFeeds.black())) throw new AssertionError("removed camera retained a frame");
            }
        } else if (frame == 23) {
            mc.level.setBlock(sky.cameraPos().north(), Blocks.RED_CONCRETE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            mc.level.setBlock(sky.cameraPos(), camera, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        } else if (frame > 23 && frame <= 29) {
            NativeImage image = CameraSmoke.image(mc, sky);
            if (image == null) {
                if (frame == 29) throw new AssertionError("no picture after replacement");
            } else if (!CameraSmoke.red(CameraSmoke.rgb(image, image.getWidth() / 4, 2))) {
                throw new AssertionError("replaced camera reused terrain from before removal");
            }
        } else if (frame == 30) {
            mc.level.setBlock(sky.cameraPos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            mc.level.setBlock(sky.cameraPos().north(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        } else if (frame >= 40) {
            if (leak != null) throw new AssertionError(leak);
            if (flashed) throw new AssertionError("black flash on returning to the panel");
            if (entries != 3) throw new AssertionError("camera entered view " + entries + " times");
            Singulo.LOGGER.info("CAMERA_SMOKE player view lit for {} frames, dome entered view {} times", frame, entries);
            Singulo.LOGGER.info("CAMERA_SMOKE viewport and read/draw targets stable on return, removal and replacement");
            return true;
        }
        return false;
    }

    private static void turn(Minecraft mc, boolean toward) {
        var eye = mc.player.getEyePosition();
        var d = dome.getCenter().subtract(eye);
        float yaw = toward ? (float) Math.toDegrees(Math.atan2(-d.x, d.z)) : 180;
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
    }

    private static void checkPlayerView(Minecraft mc) {
        var eye = mc.gameRenderer.getMainCamera();
        var ray = dome.getCenter().subtract(eye.getPosition()).normalize().toVector3f();
        boolean looking = eye.getLookVector().dot(ray) > 0.99F;
        if (looking && !inView) entries++;
        inView = looking;
        // A patch of unobstructed sky above the test scene must stay visible even while feeds disconnect.
        var target = mc.getMainRenderTarget();
        GL11.glReadPixels(target.width / 2, target.height * 7 / 8, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, PIXEL);
        if ((PIXEL.get(0) | PIXEL.get(1) | PIXEL.get(2)) == 0)
            throw new AssertionError("black player view on frame " + frame);
    }

    // CPU fallback at higher resolutions must split the two disks at their actual width.
    private static void checkHemispheres() {
        int size = CameraProjection.SIZE * 2;
        try (var top = new NativeImage(size, size, false);
             var other = new NativeImage(size, size, false);
             var result = new NativeImage(2 * size, size, false)) {
            top.fillRect(0, 0, size, size, 0xFFFFFFFF);
            other.fillRect(0, 0, size, size, 0xFF000000);
            var faces = new NativeImage[CameraProjection.FACES.length];
            for (int i = 0; i < faces.length; i++) faces[i] = CameraProjection.FACES[i] == Direction.UP ? top : other;
            new CameraProjection(Direction.NORTH, 0, 0, 0, false, size).project(faces, result);
            for (int x : new int[]{size / 2 - 8, size / 2 + 8}) {
                if (result.getPixelRGBA(x, size / 2) != 0xFFFFFFFF || result.getPixelRGBA(x + size, size / 2) != 0xFF000000)
                    throw new AssertionError("High resolution CPU hemisphere selection at " + x);
            }
        }
    }
}
