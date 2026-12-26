package io.github.genichimaruo.singulo.client;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.slf4j.LoggerFactory;

/** Observe the actual main framebuffer, never the camera target or the backing texture. */
public final class MonitorSurfaceTrial {
    private static final BlockPos CHEST = new BlockPos(10, 80, -1);
    private static final int HALF_WIDTH = 66, HALF_HEIGHT = 18;
    private int phase, pigId, moves, watermark = -1;
    private int[] background, furniture;
    private CompletableFuture<Void> task = CompletableFuture.completedFuture(null);

    public boolean tick(Minecraft client, ContinuousMonitorTrial trial) {
        if (!task.isDone()) return false;
        task.join();
        var server = client.getSingleplayerServer();
        if (phase > 0 && !(client.level.getBlockEntity(CHEST) instanceof ChestBlockEntity)) return false;
        if (phase >= 2) {
            if (!(client.level.getEntity(pigId) instanceof Pig pig) || pig.tickCount < 8) return false;
            if (phase == 3 && moves < 12) {
                task = server.submit(() -> {
                    var actor = (Pig) server.overworld().getEntity(pigId);
                    // Cross the image while keeping the snout clear of the chest on the right.
                    actor.move(MoverType.SELF, new Vec3(.15, 0, .09));
                });
                moves++;
                return false;
            }
            if (phase == 3 && (pig.getX() < 7.7 || pig.getZ() < -1.97)) return false;
        }
        // A capture already in the texture when the world changed cannot prove that change.
        if (watermark < 0) watermark = trial.uploadCount();
        if (trial.displayedUpload() <= watermark) return false;
        check(GL11.glGetError() == GL11.GL_NO_ERROR, "GL error before screen readback");
        int[] surface = new int[4 * HALF_WIDTH * HALF_HEIGHT];
        try (var image = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            DirectionalCaptureProbe.writeFixtureImage(client, image, "singulo-monitor-scene-" + phase + ".png");
            int width = image.getWidth(), height = image.getHeight();
            check(width >= 640 && height >= 360, "Monitor surface too small");
            // Same fixed eye and projection as the existing red/green fixture, scaled from 480p.
            for (int y = -HALF_HEIGHT; y < HALF_HEIGHT; y++) {
                for (int x = -HALF_WIDTH; x < HALF_WIDTH; x++) {
                    surface[index(x, y)] = image.getPixelRGBA(width / 2 + Math.round(x * height / 480F),
                            height / 2 + Math.round(y * height / 480F));
                }
            }
        }
        if (phase == 0) {
            background = surface;
            task = server.submit(() -> {
                check(server.overworld().setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState()
                        .setValue(ChestBlock.FACING, Direction.SOUTH)), "Chest placement failed");
            });
        } else {
            if (phase == 1) furniture = surface;
            int chest = changes(background, surface, 47, 66);
            int drift = changes(furniture, surface, 47, 66);
            int left = changes(furniture, surface, -58, -16);
            int right = changes(furniture, surface, 12, 41);
            LoggerFactory.getLogger(getClass()).info("Monitor surface phase={} upload={} chest={} drift={} left={} right={}",
                    phase, trial.displayedUpload(), chest, drift, left, right);
            check(chest >= 60 && drift < 24, "Missing or unstable chest on monitor");
            if (phase == 1) {
                task = server.submit(() -> {
                    var level = server.overworld();
                    var pig = new Pig(EntityType.PIG, level);
                    pig.setNoAi(true);
                    pig.setNoGravity(true);
                    pig.moveTo(5.95, 80, -3, 0, 0);
                    check(level.addFreshEntity(pig), "Pig spawn failed");
                    pigId = pig.getId();
                });
            } else if (phase == 2) {
                check(left >= 80 && right < 24, "Pig not visible on the left of the screen");
            } else {
                check(right >= 80 && left < 24, "Pig did not move across the screen or left stale pixels");
                return true;
            }
        }
        phase++;
        watermark = -1;
        return false;
    }

    private static int index(int x, int y) {
        return (y + HALF_HEIGHT) * 2 * HALF_WIDTH + x + HALF_WIDTH;
    }

    private static int changes(int[] base, int[] image, int from, int to) {
        int count = 0;
        for (int y = -HALF_HEIGHT; y < HALF_HEIGHT; y++) {
            for (int x = from; x < to; x++) {
                int a = base[index(x, y)], b = image[index(x, y)];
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

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
