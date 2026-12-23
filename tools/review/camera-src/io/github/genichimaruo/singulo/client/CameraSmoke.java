package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSmokeLink;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class CameraSmoke {
    private static final String WORLD = System.getProperty("singulo.camera.smoke.world");
    private static final long START = Util.getMillis();
    private static long phaseStart = START;
    private static int phase;
    private static CameraSmokeCovers covers;
    private static CameraSmokePermit permit;
    private static ClientLevel level;
    private static BlockPos base, security, sphere;
    private static CameraControllerBlockEntity normal, panoramic;
    private static CameraBlockEntity headTarget;
    private static CameraSmokeSteering steering;
    private static CameraSmokeMonitors monitors;
    private static String sample = "waiting for world";
    private static boolean stopped;

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void finish(Minecraft mc, Throwable error) {
        if (stopped) return;
        stopped = true;
        if (error == null) Singulo.LOGGER.info("CAMERA_SMOKE PASS live frames, color change, 90° pan, 220° mask, panorama flip, three resolutions, groups, sliders, cancel, loss of signal, server steering and projection");
        else Singulo.LOGGER.error("CAMERA_SMOKE FAIL phase=" + phase + " " + sample + " screen=" + mc.screen, error);
        mc.stop();
    }

    @SubscribeEvent
    public static void timeout(ClientTickEvent.Post event) {
        long now = Util.getMillis();
        if (WORLD != null && !stopped && (now - START > 150_000 || phase != 0 && now - phaseStart > 20_000)) {
            finish(Minecraft.getInstance(), new AssertionError("timeout"));
        }
    }

    private static void next(String message) {
        Singulo.LOGGER.info("CAMERA_SMOKE phase={} {} {}", phase, message, sample);
        phaseStart = Util.getMillis();
        phase++;
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        if (WORLD == null || stopped) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.getOverlay() != null) return;
            if (phase == 0) {
                if (mc.level == null || mc.player == null || mc.player.tickCount < 30 || mc.screen != null) return;
                var server = mc.getSingleplayerServer();
                check(server != null && WORLD.equals(server.getWorldData().getLevelName()), "unexpected world");
                base = mc.player.blockPosition();
                level = mc.level;
                if (!level.isLoaded(base.offset(-12, 4, -12)) || !level.isLoaded(base.offset(12, 4, -12))) return;
                Singulo.LOGGER.info("CAMERA_SMOKE BEGIN {}", WORLD);
                checkViewingAngle();
                setup();
                CameraSmokeRefresh.check(level, security);
                sample = "normal=" + security + " sphere=" + sphere;
                next("seeded");
                return;
            }
            check(mc.level == level && mc.player != null, "left the test world");
            if (phase == 17) {
                if (permit.step(mc)) {
                    Singulo.LOGGER.info("CAMERA_SMOKE permit editor and camera registration passed");
                    finish(mc, null);
                }
            } else if (phase == 16) {
                if (covers.step(mc)) {
                    Singulo.LOGGER.info("CAMERA_SMOKE cable cover models and removal passed");
                    permit = new CameraSmokePermit(mc);
                    next("permit editor and camera registration");
                }
            } else if (phase == 15) {
                if (steering.permissions(mc)) {
                    Singulo.LOGGER.info("CAMERA_SMOKE permit grant and revocation passed");
                    covers = new CameraSmokeCovers(mc);
                    next("cable covers");
                }
            } else if (phase == 14) {
                if (monitors.step(mc)) next("camera permissions");
            } else if (phase == 13) {
                if (steering.step(mc)) {
                    monitors = new CameraSmokeMonitors(mc);
                    next("nested monitor capture");
                }
            } else if (phase == 12) {
                if (CameraSmokeLifecycle.step(mc, normal, panoramic)) {
                    steering = new CameraSmokeSteering(mc);
                    next("integrated server steering");
                }
            } else if (phase <= 7) {
                NativeImage monitor = image(mc, normal), sky = image(mc, panoramic);
                if (monitor == null || sky == null) {
                    sample = "ready: monitor=" + (monitor != null) + " panorama=" + (sky != null);
                    return;
                }
                int x = monitor.getWidth() / 2, y = monitor.getHeight() / 2;
                int center = rgb(monitor, x, y);
                int side = rgb(monitor, x / 4, y);
                // The upper disk is the left half. North and south lie at its top and bottom rims.
                int front = rgb(sky, sky.getWidth() / 4, 2);
                int rear = rgb(sky, sky.getWidth() / 4, sky.getHeight() - 3);
                sample = String.format("sky=%dx%d ABGR center=%06x side=%06x front=%06x rear=%06x",
                        sky.getWidth(), sky.getHeight(), center, side, front, rear);
                int quality = switch (phase) { case 5 -> 1; case 6 -> 2; default -> 0; };
                check(panoramic.quality() == quality, "wrong controller quality");
                if (sky.getWidth() != (512 << quality) || sky.getHeight() != (256 << quality)) return;
                if (phase == 1 && red(center) && red(front) && rear == 0 && blue(side)) {
                    if (!CameraSmokePortable.step(mc, security, sphere)) return;
                    if (Boolean.getBoolean("singulo.camera.benchmark")) CameraSmokeBenchmark.run(level, security, sphere);
                    CameraSmokeAtlas.check();
                    CameraSmokeObjects.check(level, security, sphere);
                    CameraSmokeFacing.check(level, security, () -> CameraSmokeObjects.capture(level, security));
                    CameraSmokeRemoval.check(mc);
                    CameraSmokeWalking.check(mc, panoramic.getBlockPos().east(2), normal.getBlockPos().west());
                    checkSurface(mc, normal, normal.getBlockPos().west(2), 0, 0.5F);
                    checkSurface(mc, normal, normal.getBlockPos().west(), 0.5F, 1);
                    checkSurface(mc, panoramic, panoramic.getBlockPos().east(2), 0, 1);
                    next("red wall + blue edge + rear mask");
                    wall(Blocks.LIGHT_BLUE_CONCRETE);
                } else if (phase == 2 && blue(center) && blue(front) && rear == 0) {
                    next("changed to blue without recreating feeds");
                    CameraSmokeLink.aim((CameraBlockEntity) level.getBlockEntity(security), 90);
                } else if (phase == 3 && green(center) && blue(front) && rear == 0) {
                    next("security camera turned 90 degrees to green wall, panorama unchanged");
                    CameraSmokeLink.set(panoramic, sphere, 180);
                } else if (phase == 4 && green(center) && front == 0 && blue(rear)) {
                    next("turned projection by 180 degrees");
                    CameraSmokeLink.aim((CameraBlockEntity) level.getBlockEntity(security), 0);
                    // A different front color at each size excludes stale frames, even when going back to Standard.
                    changeQuality(1, Blocks.RED_CONCRETE);
                } else if (phase == 5 && red(center) && red(front) && rear == 0) {
                    next("High, red wall and masked rear");
                    changeQuality(2, Blocks.LIGHT_BLUE_CONCRETE);
                } else if (phase == 6 && blue(center) && blue(front) && rear == 0) {
                    CameraSmokeAtlas.checkFallback(panoramic);
                    next("Ultra, blue wall and masked rear");
                    changeQuality(0, Blocks.LIME_CONCRETE);
                } else if (phase == 7 && rear == 0 && green(center)) {
                    if (headTarget == null && green(front)) {
                        Singulo.LOGGER.info("CAMERA_SMOKE back to Standard, green wall and masked rear {}", sample);
                        BlockPos target = sphere.north(2);
                        put(target.north(), Blocks.LIME_CONCRETE.defaultBlockState());
                        put(target, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState()
                                .setValue(DirectionalBlock.FACING, Direction.SOUTH));
                        headTarget = (CameraBlockEntity) level.getBlockEntity(target);
                        check(headTarget != null, "missing camera facing the panoramic lens");
                    } else if (headTarget != null && checkHead(sky)) {
                        checkSurface(mc, panoramic, panoramic.getBlockPos().east(2), 0, 1);
                        put(headTarget.getBlockPos(), Blocks.AIR.defaultBlockState());
                        put(headTarget.getBlockPos().north(), Blocks.AIR.defaultBlockState());
                        next("live camera head tilted down");
                        CameraControlScreen.open(normal.getBlockPos());
                    }
                }
            } else if (phase == 8 || phase == 10) {
                int count = phase == 8 ? 2 : 3;
                check(mc.screen instanceof CameraControlScreen, "control screen did not open");
                checkQualityButton(mc, count == 3);
                var sliders = mc.screen.children().stream().filter(AbstractSliderButton.class::isInstance)
                        .map(AbstractSliderButton.class::cast).toList();
                check(sliders.size() == count, "unexpected number of axes " + sliders.size());
                for (var slider : sliders) {
                    check(slider.getMessage().getString().endsWith(" 0°"), "wrong initial angle");
                    check(mc.screen.mouseScrolled(slider.getX() + 5, slider.getY() + 5, 0, 1), "scroll was ignored");
                    check(slider.getMessage().getString().endsWith(" 1°"), "one-degree step failed");
                }
                sample = "axes=" + count;
                next("live preview, quality button and slider interaction");
            } else if (Util.getMillis() - phaseStart >= 500) {
                check(mc.screen instanceof CameraControlScreen, "control screen closed prematurely");
                mc.screen.onClose();
                var camera = (CameraBlockEntity) level.getBlockEntity(security);
                check(camera.yaw() == 0 && camera.pitch() == 0 && panoramic.yaw() == 0 && panoramic.pitch() == 0
                        && panoramic.roll() == 0 && panoramic.quality() == 0
                        && security.equals(normal.cameraPos()) && sphere.equals(panoramic.cameraPos()),
                        "draft changed the linked cameras, their angles or quality");
                if (phase == 9) {
                    next("security cancel");
                    CameraControlScreen.open(panoramic.getBlockPos());
                } else {
                    next("sky cancel, look away from both screens");
                    CameraSmokeLifecycle.begin(mc, normal, panoramic);
                }
            }
        } catch (Throwable error) {
            finish(mc, error);
        }
    }

    /**
     * A second security camera faces the panoramic lens two blocks away. Its mount stays put.
     * Against the lime backdrop, the head alone reaches the west and downward sample windows
     * when turned 90° in yaw, then 90° in pitch. Wait for the corresponding live frame each time.
     */
    private static boolean checkHead(NativeImage sky) {
        int lens = 0, west = 0, down = 0;
        int north = sky.getWidth() / 4;
        for (int middle : new int[]{north, 3 * north}) {
            for (int x = -8; x < 8; x++) {
                for (int y = 2; y <= 8; y++) {
                    int color = rgb(sky, middle + x, y);
                    int blue = color >>> 16;
                    if (blue > (color & 255) + 16 && blue > ((color >>> 8) & 255) + 4) lens++;
                }
                if (middle == 3 * north) {
                    for (int y = 20; y <= 25; y++) {
                        if (!green(rgb(sky, middle + x, y))) down++;
                    }
                }
            }
            for (int x = -30; x <= -24; x++) {
                for (int y = 5; y <= 11; y++) {
                    if (!green(rgb(sky, middle + x, y))) west++;
                }
            }
        }
        sample = "yaw=" + headTarget.yaw() + " pitch=" + headTarget.pitch() + " lens=" + lens + "/224 west=" + west + "/98 down=" + down + "/96";
        if (headTarget.yaw() == 0 && lens >= 60 && west < 20 && down < 20) {
            Singulo.LOGGER.info("CAMERA_SMOKE camera head facing lens {}", sample);
            CameraSmokeLink.aim(headTarget, 90, 0);
        } else if (headTarget.yaw() == 90 && headTarget.pitch() == 0 && west >= 60 && down < 20) {
            Singulo.LOGGER.info("CAMERA_SMOKE camera head turned west {}", sample);
            CameraSmokeLink.aim(headTarget, 90, 90);
        } else if (headTarget.pitch() == 90 && down >= 60 && west < 20) {
            return true;
        }
        return false;
    }

    /** Run the actual tile renderer. Both monitors must use the same texture and meet at U=0.5. */
    private static void checkSurface(Minecraft mc, CameraControllerBlockEntity controller, BlockPos pos, float left, float right) {
        var be = level.getBlockEntity(pos);
        var renderer = mc.getBlockEntityRenderDispatcher().getRenderer(be);
        var expected = RenderType.entitySolid(CameraFeeds.image(controller));
        try (var memory = new ByteBufferBuilder(65536)) {
            var output = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
            class Sample extends VertexConsumerWrapper {
                float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
                Sample() { super(output); }
                @Override
                public VertexConsumer setUv(float u, float v) {
                    min = Math.min(u, min);
                    max = Math.max(u, max);
                    return super.setUv(u, v);
                }
            }
            var sample = new Sample();
            renderer.render(be, 0, new PoseStack(), type -> type == expected ? sample : output, 0, 0);
            check(sample.min <= sample.max && sample.min >= left - 0.0001F && sample.max <= right + 0.0001F,
                    "missing or incorrect feed on " + pos);
            if (!controller.panoramic()) {
                check(Math.abs(sample.min - left) < 0.0001F && Math.abs(sample.max - right) < 0.0001F,
                        "monitor seam " + sample.min + " to " + sample.max);
            }
        }
    }

    private static void changeQuality(int quality, Block color) {
        wall(color);
        CameraSmokeLink.quality(panoramic, quality);
    }

    private static void checkQualityButton(Minecraft mc, boolean expected) {
        var buttons = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().endsWith("512×256")).toList();
        check(buttons.size() == (expected ? 1 : 0), "wrong quality controls");
        if (!expected) return;
        Button button = buttons.getFirst();
        int x = button.getX() + button.getWidth() / 2, y = button.getY() + button.getHeight() / 2;
        for (String size : new String[]{"1024×512", "2048×1024", "512×256", "1024×512"}) {
            check(mc.screen.mouseClicked(x, y, 0), "quality click was ignored");
            mc.screen.mouseReleased(x, y, 0);
            check(button.getMessage().getString().endsWith(size), "expected quality " + size);
            check(panoramic.quality() == 0, "draft quality applied before confirmation");
        }
    }

    static NativeImage image(Minecraft mc, CameraControllerBlockEntity controller) {
        var id = CameraFeeds.image(controller);
        if (id.equals(CameraFeeds.black())) return null;
        var texture = mc.getTextureManager().getTexture(id);
        check(texture instanceof DynamicTexture, "missing dynamic feed " + id);
        NativeImage pixels = ((DynamicTexture) texture).getPixels();
        check(pixels != null, "released camera texture " + id);
        // The shader writes to the GPU texture; only the smoke test needs a CPU-side copy.
        texture.bind();
        pixels.downloadTexture(0, false);
        return pixels;
    }

    static int rgb(NativeImage image, int x, int y) {
        return image.getPixelRGBA(x, y) & 0xFFFFFF;
    }

    static boolean red(int rgb) { return (rgb & 255) > (rgb >>> 16) + 3; }
    private static boolean blue(int rgb) { return (rgb >>> 16) > (rgb & 255) + 3; }
    static boolean green(int rgb) { return ((rgb >>> 8) & 255) > Math.max(rgb & 255, rgb >>> 16) + 3; }

    /** A white cubemap isolates coverage from the brightness of the test world. */
    private static void checkViewingAngle() {
        int n = CameraProjection.SIZE;
        double cutoff = Math.cos(Math.toRadians(110));
        int lit = 0, masked = 0;
        try (var white = new NativeImage(n, n, false); var preview = new NativeImage(2 * n, n, false)) {
            white.fillRect(0, 0, n, n, 0xFFFFFFFF);
            var faces = new NativeImage[CameraProjection.FACES.length];
            java.util.Arrays.fill(faces, white);
            new CameraProjection(Direction.NORTH, 0, 0, 0, true).project(faces, preview);
            for (int y = 0; y < n; y++) {
                double latitude = Math.PI * (0.5 - (y + 0.5) / n);
                for (int x = 0; x < 2 * n; x++) {
                    double longitude = Math.PI * ((x + 0.5) / n - 1);
                    double dot = Math.cos(latitude) * Math.cos(longitude);
                    // Only the narrow band within Mth's sine lookup error is ambiguous.
                    if (Math.abs(dot - cutoff) < 0.0002) continue;
                    boolean visible = dot >= cutoff;
                    if (visible) lit++; else masked++;
                    if (rgb(preview, x, y) != (visible ? 0xFFFFFF : 0)) {
                        throw new AssertionError("220 degree mask mismatch at " + x + "," + y);
                    }
                }
            }
        }
        Singulo.LOGGER.info("CAMERA_SMOKE 220° coverage: {} inside, {} outside", lit, masked);
    }

    private static void put(BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static void wall(Block stripe) {
        for (int x = -11; x <= 11; x++) {
            for (int y = 1; y <= 8; y++) {
                Block block = Math.abs(Math.abs(x) - 3) <= 1 ? stripe
                        : (y == 8 ? Blocks.SEA_LANTERN : Blocks.BLUE_CONCRETE);
                put(base.offset(x, y, -10), block.defaultBlockState());
            }
        }
    }

    private static void setup() {
        security = base.offset(-3, 4, -4);
        sphere = base.offset(3, 4, -4);
        wall(Blocks.RED_CONCRETE);
        for (int y = -2; y <= 2; y++) {
            for (int z = -1; z <= 1; z++) {
                put(security.offset(4, y, z), Blocks.LIME_CONCRETE.defaultBlockState());
            }
        }
        put(security.south(), Blocks.STONE.defaultBlockState());
        put(sphere.south(), Blocks.STONE.defaultBlockState());
        put(security, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState().setValue(DirectionalBlock.FACING, Direction.NORTH));
        put(sphere, SinguloBlocks.PANORAMIC_CAMERA.get().defaultBlockState().setValue(DirectionalBlock.FACING, Direction.NORTH));
        BlockPos a = base.offset(-2, 1, -2), b = base.offset(2, 1, -2);
        put(a, SinguloBlocks.CAMERA_CONTROLLER.get().defaultBlockState());
        put(b, SinguloBlocks.SKY_PANEL_CONTROLLER.get().defaultBlockState());
        normal = (CameraControllerBlockEntity) level.getBlockEntity(a);
        panoramic = (CameraControllerBlockEntity) level.getBlockEntity(b);
        CameraSmokeLink.set(normal, security, 0);
        CameraSmokeLink.set(panoramic, sphere, 0);
        var monitor = SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState().setValue(DirectionalBlock.FACING, Direction.SOUTH);
        put(a.west(), monitor);
        put(a.west(2), monitor);
        put(b.east(), SinguloBlocks.SKY_PANEL_CABLE.get().defaultBlockState());
        put(b.east(2), SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, Direction.SOUTH).setValue(ArtificialSkyPanelBlock.LIT, true));
        CameraDisplays.clear();
        var group = CameraDisplays.find(level.getBlockEntity(a.west(2)));
        check(group != null && group.controller(level) == normal && group.maxX - group.minX == 1 && group.minY == group.maxY, "monitor group");
        var sky = CameraDisplays.find(level.getBlockEntity(b.east(2)));
        check(sky != null && sky.controller(level) == panoramic, "sky cable group");
    }
}
