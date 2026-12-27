package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ClientConfig;
import io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;

/** Real GPU regression: fifteen visible, overlapping holes that must all be traced, plus a competing remnant distortion and stained glass. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class LensingReviewHarness {
    private static final int[] ROWS = {80, 90, 100};
    private static final int COLUMNS = 5;
    private static final int HOLES = ROWS.length * COLUMNS;
    /** Stained glass (one block of each pane): behind a lens, behind but beside every lens, in front of a lens. */
    private static final BlockPos BENT = new BlockPos(20, 86, -4), BESIDE = new BlockPos(15, 85, -4), FRONT = new BlockPos(29, 86, 8);
    private static final BlockPos[] GLASS = {BENT, BESIDE, FRONT};
    private static final float[][] glass = new float[GLASS.length][];
    private static int ticks, frames;
    private static final float[][] screen = new float[HOLES][];
    private static final int SETTLE = 120, SAMPLE = 300;
    private static final FrameAverage timing = new FrameAverage();
    private static double lensedMs;
    private static boolean requested, complete, checkedFrame, verified;
    private static volatile boolean prepared;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (++ticks > 2400) throw new AssertionError("Many-hole rendering review timed out");
        if (mc.level == null || mc.player == null || mc.getOverlay() != null || complete) return;
        if (!requested) {
            verifyTiming();
            requested = true;
            mc.getSingleplayerServer().execute(() -> {
                var server = mc.getSingleplayerServer();
                var level = server.overworld();
                level.setDayTime(6000);
                level.setWeatherParameters(6000, 0, false, false);
                for (int row : ROWS) for (int i = 0; i < COLUMNS; i++) {
                    BlockPos p = new BlockPos(i * 10, row, 0);
                    level.getChunkAt(p);
                    level.setBlockAndUpdate(p, SinguloBlocks.ROGUE_BLACK_HOLE.get().defaultBlockState());
                    var hole = (RogueBlackHoleBlockEntity) level.getBlockEntity(p);
                    hole.setStable(true);
                    hole.setCore(5000, 0.8);
                }
                for (BlockPos pane : GLASS) for (int dx = -1; dx <= 1; dx++) {
                    level.setBlockAndUpdate(pane.offset(dx, 0, 0), Blocks.MAGENTA_STAINED_GLASS.defaultBlockState());
                }
                var player = server.getPlayerList().getPlayer(mc.player.getUUID());
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(level, 20.5, 88, 62.5, 180, 0);
                prepared = true;
            });
        }
        if (prepared) {
            mc.setScreen(null);
            mc.options.hideGui = true;
            mc.player.setYRot(180);
            mc.player.setXRot(0);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stage(RenderLevelStageEvent event) throws Exception {
        if (!prepared || complete || event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        var field = GravitationalLensing.class.getDeclaredField("SOURCES");
        field.setAccessible(true);
        var sources = (List<?>) field.get(null);
        int traced = 0;
        for (Object source : sources) {
            var disk = source.getClass().getDeclaredMethod("disk");
            disk.setAccessible(true);
            if (disk.invoke(source) != null) traced++;
        }
        if (traced == HOLES) {
            GravitationalLensing.addDistortion(new Vec3(20.5, 80.5, 20), 0.2F, 0.08F, 1.0F);
            project(event);
            checkedFrame = true;
        }
    }

    /** Where each hole and glass center lands on the screen this frame (pixels, y down). */
    private static void project(RenderLevelStageEvent event) {
        int n = 0;
        for (int row : ROWS) for (int i = 0; i < COLUMNS; i++) screen[n++] = project(event, new BlockPos(i * 10, row, 0));
        for (int i = 0; i < GLASS.length; i++) glass[i] = project(event, GLASS[i]);
    }

    private static float[] project(RenderLevelStageEvent event, BlockPos at) {
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f view = new Matrix4f().rotationY((float) Math.PI).rotate(event.getCamera().rotation().conjugate(new Quaternionf()));
        Vector4f v = new Vector4f((float) (at.getX() + 0.5 - cam.x), (float) (at.getY() + 0.5 - cam.y), (float) (at.getZ() + 0.5 - cam.z), 1);
        view.transform(v);
        event.getProjectionMatrix().transform(v);
        return new float[]{(v.x / v.w * 0.5F + 0.5F) * 1280, (0.5F - v.y / v.w * 0.5F) * 800};
    }

    /** How many of 16 pixels around a glass pane's own position show its magenta tint. */
    private static int magenta(NativeImage png, BlockPos pane) {
        float[] at = glass[List.of(GLASS).indexOf(pane)];
        int tinted = 0;
        for (int y = (int) at[1] - 2; y < (int) at[1] + 2; y++) for (int x = (int) at[0] - 2; x < (int) at[0] + 2; x++) {
            int pixel = png.getPixelRGBA(x, y);
            int red = pixel & 255, green = pixel >> 8 & 255, blue = pixel >> 16 & 255;
            if (red > green + 10 && blue > green + 10) tinted++;
        }
        return tinted;
    }

    private static final class FrameAverage {
        private int frames;
        private long start;

        double add(long now) {
            // 準備の最終フレーム終了時から数えるため、計測する間隔はフレーム数と同じ。
            if (++frames == SETTLE) start = now;
            if (frames < SETTLE + SAMPLE) return -1;
            frames = 0;
            return (now - start) / 1.0e6 / SAMPLE;
        }
    }

    /** 準備中の時間が混ざらず、有効・無効を切り替えた後も同じ区間で測れることを調べる。 */
    private static void verifyTiming() {
        var sample = new FrameAverage();
        long now = 0;
        for (int interval : new int[]{20, 8}) {
            for (int i = 1; i <= SETTLE + SAMPLE; i++) {
                now += (i <= SETTLE ? 53L : interval) * 1_000_000L;
                double ms = sample.add(now);
                if (ms != (i == SETTLE + SAMPLE ? interval : -1)) {
                    throw new AssertionError("Frame " + i + ", interval " + interval + " ms, got " + ms);
                }
            }
        }
    }

    private static boolean measure() {
        double ms = timing.add(System.nanoTime());
        if (ms < 0) return false;
        if (lensedMs == 0) {
            lensedMs = ms;
            ClientConfig.GRAVITATIONAL_LENSING.set(false);
            return false;
        }
        ClientConfig.GRAVITATIONAL_LENSING.set(true);
        Singulo.LOGGER.info("SINGULO_LENSING_FRAME_TIME holes={} lensedMs={} unlensedMs={}", HOLES, lensedMs, ms);
        return true;
    }

    @SubscribeEvent
    public static void rendered(TickEvent.RenderTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
        if (verified && !complete && measure()) {
            complete = true;
            Minecraft.getInstance().stop();
            return;
        }
        if (!checkedFrame || complete || verified) return;
        checkedFrame = false;
        if (++frames < 30) return;
        Minecraft mc = Minecraft.getInstance();
        var beamField = JetForgeRenderTypes.class.getDeclaredField("beamShader");
        beamField.setAccessible(true);
        var beam = (net.minecraft.client.renderer.ShaderInstance) beamField.get(null);
        if (beam == null || org.lwjgl.opengl.GL20.glGetAttribLocation(beam.getId(), "Position") != 0
                || org.lwjgl.opengl.GL20.glGetAttribLocation(beam.getId(), "UV0") != 1
                || org.lwjgl.opengl.GL20.glGetAttribLocation(beam.getId(), "Color") != 2) {
            throw new AssertionError("Legacy beam shader attributes do not match POSITION_TEX_COLOR");
        }
        JetForgeActiveReview.verify(mc);
        Path output = Path.of(System.getProperty("singulo.lensingOutput"));
        Files.createDirectories(output);
        try (var png = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            png.writeToFile(output.resolve("many-holes-and-remnant.png"));
            if (png.getWidth() != 1280 || png.getHeight() != 800) throw new AssertionError("Unexpected lensing viewport");
            // Traced holes draw nothing in the world, so a dark center proves the shader drew this hole.
            for (float[] center : screen) {
                int black = 0;
                int cx = (int) center[0];
                int cy = (int) center[1];
                for (int y = cy - 4; y < cy + 4; y++) for (int x = cx - 4; x < cx + 4; x++) {
                    int pixel = png.getPixelRGBA(x, y);
                    if ((pixel & 255) < 20 && (pixel >> 8 & 255) < 20 && (pixel >> 16 & 255) < 20) black++;
                }
                if (black < 40) throw new AssertionError("Black-hole shadow missing at screen " + cx + "," + cy);
            }
            // Translucent terrain behind a lens must bend with the scenery: none of it may stay at its unlensed position.
            int bent = magenta(png, BENT), beside = magenta(png, BESIDE), front = magenta(png, FRONT);
            Singulo.LOGGER.info("SINGULO_LENSING_GLASS unbentBehindLens={}/16 besideLens={}/16 inFrontOfLens={}/16", bent, beside, front);
            if (beside < 14) throw new AssertionError("Glass outside every lens is missing: " + beside + "/16");
            if (front < 14) throw new AssertionError("Glass in front of a lens was bent or hidden: " + front + "/16");
            if (bent > 2) throw new AssertionError("Glass behind a lens shows through undistorted: " + bent + "/16");
        }
        Singulo.LOGGER.info("SINGULO_LENSING_MANY_COMPLETE traced={} remnant=1 frames={} fps={}", HOLES, frames, mc.getFps());
        verified = true;
    }
}
