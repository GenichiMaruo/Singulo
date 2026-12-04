package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock;
import io.github.genichimaruo.singulo.ruin.lab.RayleighSky;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Compare the same stationary Create cogwheel in the main world as the local light changes. */
final class FlywheelLightingReview {
    private static final BlockPos COG = new BlockPos(1, 200, 0);
    private static final String[] CAPTURES = {"daylight", "midnight", "panel-on", "panel-off", "panel-on-again"};
    private static final double[] brightness = new double[CAPTURES.length];
    private static int capture, wait;
    private static volatile boolean ready;
    private static boolean capturing;

    static void start(Minecraft mc) throws Exception {
        FlywheelShaderReview.verify();
        var manager = Class.forName("dev.engine_room.flywheel.api.backend.BackendManager");
        if (!(boolean) manager.getMethod("isBackendOn").invoke(null)) throw new AssertionError("Flywheel backend is off");
        mc.options.hideGui = true;
        mc.options.fov().set(70);
        var server = mc.getSingleplayerServer();
        var playerId = mc.player.getUUID();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            server.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000);
            server.setWeatherParameters(10000, 0, false, false);
            var player = server.getPlayerList().getPlayer(playerId);
            player.setGameMode(GameType.SPECTATOR);
            player.teleportTo(level, 8.5, 199, 0.5, java.util.Set.of(), 90, 0, false);
            for (int y = 196; y <= 205; y++) {
                for (int z = -8; z <= 8; z++) level.setBlockAndUpdate(new BlockPos(0, y, z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
            }
            var cog = BuiltInRegistries.BLOCK.getValue(Identifier.parse("create:cogwheel")).defaultBlockState()
                    .setValue(BlockStateProperties.AXIS, Direction.Axis.X);
            level.setBlockAndUpdate(COG, cog);
            level.setBlockAndUpdate(COG.south(2), Blocks.OAK_PLANKS.defaultBlockState());
            ready = true;
        });
    }

    static void tick(Minecraft mc) throws Exception {
        if (!ready || capturing || capture == CAPTURES.length) return;
        mc.player.setYRot(90);
        mc.player.setXRot(0);
        if (++wait < 100) return;
        if (mc.level.getBlockEntity(COG) == null) throw new AssertionError("Create cogwheel is not loaded");
        boolean powered = capture == 2 || capture == 4;
        if ((RayleighSky.light(mc.level, COG.east()) == 15) != powered)
            throw new AssertionError("Unexpected panel light at " + CAPTURES[capture]);
        capturing = true;
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), image -> {
            try (image) {
                measure(image);
                mc.execute(() -> { capturing = false; finishCapture(mc); });
            } catch (java.io.IOException error) {
                mc.execute(() -> { throw new java.io.UncheckedIOException(error); });
            }
        });
    }
    private static void measure(com.mojang.blaze3d.platform.NativeImage image) throws java.io.IOException {
            image.writeToFile(Path.of(System.getProperty("singulo.ponderOutput"), "flywheel-" + CAPTURES[capture] + ".png"));
            // The camera looks squarely at the hub. Keep terrain and sky outside the sampled region.
            int cx = image.getWidth() / 2, cy = image.getHeight() * 51 / 100;
            int sum = 0;
            for (int y = cy - 8; y < cy + 8; y++) for (int x = cx - 8; x < cx + 8; x++) {
                int rgb = image.getPixel(x, y);
                sum += (rgb & 255) + (rgb >> 8 & 255) + (rgb >> 16 & 255);
            }
            brightness[capture] = sum / (256.0 * 3);
        }
    private static void finishCapture(Minecraft mc) {
        Singulo.LOGGER.info("Flywheel cogwheel {} RGB mean {}", CAPTURES[capture], brightness[capture]);
        if (++capture == CAPTURES.length) {
            double day = brightness[0], night = brightness[1], on = brightness[2], off = brightness[3], again = brightness[4];
            if (day < 12 || day - night < 8 || Math.abs(on - day) > 3 || on - off < 8 || Math.abs(again - on) > 2)
                throw new AssertionError("Unexpected Flywheel light cycle " + java.util.Arrays.toString(brightness));
            Singulo.LOGGER.info("SINGULO_FLYWHEEL_WORLD_LIGHT_COMPLETE");
            mc.stop();
            return;
        }

        wait = 0;
        ready = false;
        var server = mc.getSingleplayerServer();
        int next = capture;
        server.execute(() -> {
            var level = server.overworld();
            if (next == 1) server.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 18000);
            var panel = SinguloBlocks.LAB_RAYLEIGH_PANEL.get().defaultBlockState()
                    .setValue(RayleighPanelBlock.LIT, next == 2 || next == 4);
            for (int x = -2; x <= 4; x++) {
                for (int z = -3; z <= 3; z++) level.setBlockAndUpdate(new BlockPos(x, 205, z), panel);
            }
            ready = true;
        });
    }
}
