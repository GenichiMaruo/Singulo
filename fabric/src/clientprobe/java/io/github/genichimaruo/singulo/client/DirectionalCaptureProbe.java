package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import io.github.genichimaruo.singulo.camera.CameraBlock;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.slf4j.LoggerFactory;

/** Runs only in the disposable graphical profile. Captures actual blocks from a real camera. */
public final class DirectionalCaptureProbe {
    private static final String WORLD = "singulo-directional-capture-probe";
    private static final BlockPos CAMERA = new BlockPos(0, 80, 0);
    private final CameraObjectTrial objects = Boolean.getBoolean("singulo.fabric.probeCameraObjects")
            ? new CameraObjectTrial() : null;
    private int ticks;
    private boolean requested, armed, finished;
    private CompletableFuture<Void> placement;

    public DirectionalCaptureProbe() {
        WorldRenderEvents.END.register(context -> {
            if (!armed || finished) return;
            var client = Minecraft.getInstance();
            if (client.level == null || !(client.level.getBlockEntity(CAMERA) instanceof CameraBlockEntity camera)) return;
            if (objects != null) {
                finished = objects.frame(client, camera);
                return;
            }
            finished = true;
            var before = state();
            try (var north = DirectionalTerrainCapture.capture(camera, 0, 0, 1.0F)) {
                require(Arrays.equals(before, state()), "Directional capture did not restore framebuffer/viewport/program state");
                // A nearer red wall covers the center; farther blue geometry must survive to either side.
                checkColor(north, 160, 90, 0);
                checkColor(north, 65, 90, 2);
                checkColor(north, 255, 90, 2);
                writeFixtureImage(client, north, "singulo-directional-camera.png");
            }
            try (var east = DirectionalTerrainCapture.capture(camera, 90, 0, 1.0F)) {
                require(Arrays.equals(before, state()), "Rotated capture did not restore framebuffer/viewport/program state");
                writeFixtureImage(client, east, "singulo-directional-camera-east.png");
                checkColor(east, 160, 90, 1);
            }
            LoggerFactory.getLogger(getClass()).info("SINGULO_FABRIC_DIRECTIONAL_PIXELS_OK red occlusion, blue background, green rotated view and restored GL state");
        });
    }

    public void tick(Minecraft client) {
        if (finished) {
            client.stop();
            return;
        }
        if (++ticks > 1600) throw new IllegalStateException("Directional capture probe timed out");
        if (!requested) {
            if (!(client.screen instanceof TitleScreen title) || client.getOverlay() != null || ticks < 60) return;
            require(!client.getLevelSource().levelExists(WORLD), "Directional capture probe requires a fresh world");
            requested = true;
            client.createWorldOpenFlows().createFreshLevel(WORLD,
                    new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(123L, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), title);
            return;
        }
        if (client.level == null || client.player == null || client.screen != null || client.getOverlay() != null) return;
        if (placement == null) {
            var server = client.getSingleplayerServer();
            placement = server.submit(() -> {
                var world = server.overworld();
                world.setDayTime(6000);
                world.setBlockAndUpdate(CAMERA.south(), Blocks.STONE.defaultBlockState());
                world.setBlockAndUpdate(CAMERA, SinguloFabric.SECURITY_CAMERA.defaultBlockState()
                        .setValue(CameraBlock.FACING, Direction.NORTH));
                for (int y = 77; y <= 83; y++) {
                    for (int x = -7; x <= 7; x++)
                        world.setBlockAndUpdate(new BlockPos(x, y, -10), Blocks.BLUE_CONCRETE.defaultBlockState());
                    // Lime retains clear green separation on a shaded vertical face.
                    for (int z = -3; z <= 3; z++)
                        world.setBlockAndUpdate(new BlockPos(5, y, z), Blocks.LIME_CONCRETE.defaultBlockState());
                }
                for (int y = 79; y <= 81; y++)
                    for (int x = -1; x <= 1; x++)
                        world.setBlockAndUpdate(new BlockPos(x, y, -5), Blocks.RED_CONCRETE.defaultBlockState());
                // Fix the rotated wall's lighting independently of sky propagation and face shading.
                world.setBlockAndUpdate(new BlockPos(4, 80, 0),
                        Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15));
                if (objects != null) objects.place(world);
                var platform = new BlockPos(1, 79, 2);
                world.setBlockAndUpdate(platform, Blocks.STONE.defaultBlockState());
                world.players().getFirst().teleportTo(1.5, 80, 2.5);
            });
        }
        if (!placement.isDone()) return;
        placement.join();
        if (armed && objects != null) objects.tick(client);
        armed = client.level.getBlockState(new BlockPos(0, 80, -5)).is(Blocks.RED_CONCRETE)
                && client.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, new BlockPos(4, 80, 0)) == 15
                && client.level.getBlockState(new BlockPos(5, 80, 0)).is(Blocks.LIME_CONCRETE)
                && client.level.getBlockState(new BlockPos(5, 80, -10)).is(Blocks.BLUE_CONCRETE)
                && client.level.getBlockState(new BlockPos(-5, 80, -10)).is(Blocks.BLUE_CONCRETE);
    }

    static void writeFixtureImage(Minecraft client, NativeImage pixels, String filename) {
        var directory = client.gameDirectory.toPath().resolve("screenshots");
        try {
            Files.createDirectories(directory);
            pixels.writeToFile(directory.resolve(filename));
        } catch (IOException ex) {
            throw new IllegalStateException("Could not write actual framebuffer pixels", ex);
        }
    }

    static int[] state() {
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        return new int[] {GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING),
                GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM),
                GlStateManager._getActiveTexture(), GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D),
                GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT), GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH),
                GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS), GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS),
                viewport[0], viewport[1], viewport[2], viewport[3]};
    }

    private static void checkColor(NativeImage image, int x, int y, int channel) {
        require(image.getWidth() == 320 && image.getHeight() == 180, "Unexpected capture resolution");
        int matches = 0;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int abgr = image.getPixelRGBA(x + dx, y + dy);
                int selected = abgr >>> (8 * channel) & 255;
                int other1 = abgr >>> (8 * ((channel + 1) % 3)) & 255;
                int other2 = abgr >>> (8 * ((channel + 2) % 3)) & 255;
                // Sky can also be blue, but its much brighter red/green components cannot pass this bound.
                boolean notSky = channel != 2 || other1 < 95 && other2 < 120;
                if (notSky && selected >= 30 && selected >= Math.max(other1, other2) + 12) matches++;
            }
        }
        require(matches >= 20, "Unexpected framebuffer pixels at " + x + "," + y + " expected channel "
                + channel + ", matched " + matches + "/25, center ABGR " + Integer.toHexString(image.getPixelRGBA(x, y)));
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new IllegalStateException(reason);
    }
}
