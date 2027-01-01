package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraAccess;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraNetwork;
import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity.Access;
import io.github.genichimaruo.singulo.platform.network.PacketDistributor;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Disposable standalone integrated world. The monitor is the only code requesting captures.
 * Each observation reads two 8x8 colour patches, without saving any image or mutating the feed.
 */
public final class CameraProbe implements ClientModInitializer {
    private static final String WORLD = "singulo-camera-probe";
    private static final String NAME = "Probe North";
    private static final Logger LOG = LoggerFactory.getLogger(CameraProbe.class);
    private static final int SIDE = 8;
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(SIDE * SIDE * 4);
    private enum Phase { TITLE, JOIN, OWN, REGISTER, RED, CHANGE, BLUE, CLOSED, REMOVED, LOGOUT, DONE }
    private Phase phase = Phase.TITLE;
    private int age, frames, opened, redFrame = -1, blueFrame = -1, closedFrame;
    private int textureId;
    private BlockPos pos;
    private ResourceLocation image;
    private String observed = "no monitor render";
    private CompletableFuture<BlockPos> placement;
    private CompletableFuture<Boolean> change;

    @Override
    public void onInitializeClient() {
        WorldRenderEvents.END.register(context -> frames++);
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (screen instanceof MonitorScreen) {
                ScreenEvents.afterRender(screen).register((current, graphics, x, y, tick) -> {
                    if (current == mc.screen) observe(mc, graphics);
                });
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void require(boolean result, String message) {
        if (!result) throw new IllegalStateException("Singulo camera probe: " + message);
    }

    private static void gl(String pass) {
        int error = GL11.glGetError();
        require(error == GL11.GL_NO_ERROR, pass + " GL error 0x" + Integer.toHexString(error));
    }

    private void next(Phase next) {
        LOG.info("SINGULO_CAMERA_STEP {} -> {} ticks={} frames={}", phase, next, age, frames);
        phase = next;
        age = 0;
    }

    private static void wall(ServerLevel level, BlockPos camera, Block material) {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                require(level.setBlockAndUpdate(camera.offset(x, y, -4), material.defaultBlockState()),
                        "cannot place test target " + material);
            }
        }
    }

    private static BlockPos setup(ServerLevel level) {
        var player = level.players().getFirst();
        level.setDayTime(6000);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        var camera = player.blockPosition().east(2).above();
        var support = camera.south();
        level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
        wall(level, camera, Blocks.RED_CONCRETE);
        var stack = new ItemStack(SinguloBlocks.SECURITY_CAMERA.get());
        var hand = InteractionHand.MAIN_HAND;
        player.setItemInHand(hand, stack);
        var hit = new BlockHitResult(support.getCenter().add(0, 0, -0.5), Direction.NORTH, support, false);
        var result = ((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, hand, stack, hit));
        require(result.consumesAction(), "camera block item placement failed: " + result);
        require(level.getBlockEntity(camera) instanceof CameraBlockEntity be && be.owns(player)
                && be.facing() == Direction.NORTH && !be.panoramic(), "server placement or owner missing");
        player.setItemInHand(hand, new ItemStack(SinguloItems.PORTABLE_MONITOR.get()));
        player.containerMenu.sendAllDataToRemote();
        return camera;
    }

    private void tick(Minecraft mc) {
        // A tick behind the initial resource loader is not an interactive title-screen tick.
        if (phase == Phase.TITLE && mc.getOverlay() instanceof LoadingOverlay) return;
        age++;
        if (age % 200 == 0) {
            LOG.info("SINGULO_CAMERA_WAIT phase={} ticks={} frames={} screen={} last={}",
                    phase, age, frames, mc.screen, observed);
        }
        require(age < (phase == Phase.JOIN ? 3600 : 1800),
                "timeout in " + phase + ", screen=" + mc.screen + ", last=" + observed);
        if (mc.getOverlay() != null) return;
        if (phase == Phase.TITLE) {
            if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
                onboarding.onClose();
                return;
            }
            if (!(mc.screen instanceof TitleScreen title) || age < 20) return;
            require(!mc.getLevelSource().levelExists(WORLD), "expected a fresh game directory");
            next(Phase.JOIN);
            mc.createWorldOpenFlows().createFreshLevel(WORLD,
                    new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(123L, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), title);
            return;
        }
        if (phase == Phase.LOGOUT) {
            if (!(mc.screen instanceof TitleScreen) || mc.level != null) return;
            gl("logout");
            next(Phase.DONE);
            LOG.info("SINGULO_RC2_CAMERA_OK redFrame={} blueFrame={} monitorFrames={} released=true gl=0",
                    redFrame, blueFrame, opened);
            mc.stop();
            return;
        }
        var server = mc.getSingleplayerServer();
        if (server == null || mc.level == null || mc.player == null || mc.gameMode == null) return;
        if (phase == Phase.RED || phase == Phase.CHANGE || phase == Phase.BLUE) {
            require(mc.screen instanceof MonitorScreen, "monitor closed before update: " + mc.screen);
        }
        switch (phase) {
            case JOIN -> {
                if (mc.screen != null || frames < 3 || !mc.player.onGround()) return;
                placement = server.submit(() -> setup(server.overworld()));
                next(Phase.OWN);
            }
            case OWN -> {
                if (!placement.isDone()) return;
                pos = placement.join();
                if (!(mc.level.getBlockEntity(pos) instanceof CameraBlockEntity camera)
                        || !camera.owns(mc.player) || !mc.player.getMainHandItem().is(SinguloItems.PORTABLE_MONITOR.get())
                        || !mc.level.getBlockState(pos.north(4)).is(Blocks.RED_CONCRETE)) return;
                require(camera.canManage(mc.player) && camera.facing() == Direction.NORTH,
                        "owner cannot manage placed camera");
                LOG.info("SINGULO_CAMERA_OWNER_OK pos={} direction={}", pos.toShortString(), camera.facing());
                PacketDistributor.sendToServer(new CameraAccess(pos, NAME, 8, Access.PRIVATE, Access.PRIVATE,
                        CameraAccess.Permit.KEEP, -1, 0L, List.of()));
                next(Phase.REGISTER);
            }
            case REGISTER -> {
                if (!(mc.level.getBlockEntity(pos) instanceof CameraBlockEntity camera)
                        || !camera.displayName().equals(NAME)) return;
                require(camera.owns(mc.player) && camera.canView(mc.player) && camera.viewing() == Access.PRIVATE
                        && camera.operating() == Access.PRIVATE && camera.range() == 8, "invalid settings sync");
                var cameras = CameraNetwork.discover(mc.level, mc.player.blockPosition());
                require(cameras.size() == 1 && cameras.getFirst() == camera, "unexpected camera network " + cameras);
                LOG.info("SINGULO_CAMERA_REGISTER_OK name={} private=true range={}", NAME, camera.range());
                gl("before opening");
                next(Phase.RED);
                var use = mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                require(use.consumesAction() && mc.screen instanceof MonitorScreen, "portable monitor did not open");
            }
            case RED -> {
                if (redFrame < 0) return;
                change = server.submit(() -> {
                    wall(server.overworld(), pos, Blocks.BLUE_CONCRETE);
                    return true;
                });
                next(Phase.CHANGE);
            }
            case CHANGE -> {
                if (!change.isDone() || !change.join() || !mc.level.getBlockState(pos.north(4)).is(Blocks.BLUE_CONCRETE)) return;
                next(Phase.BLUE);
            }
            case BLUE -> {
                if (blueFrame < 0) return;
                require(blueFrame > redFrame, "camera frame did not advance");
                mc.screen.onClose();
                require(mc.screen == null, "monitor did not close");
                closedFrame = frames;
                gl("monitor close");
                next(Phase.CLOSED);
            }
            case CLOSED -> {
                if (frames - closedFrame < 3) return;
                require(mc.screen == null, "unexpected screen after close");
                change = server.submit(() -> server.overworld().removeBlock(pos, false));
                next(Phase.REMOVED);
            }
            case REMOVED -> {
                if (!change.isDone()) return;
                require(change.join(), "server failed to remove camera");
                if (!mc.level.isEmptyBlock(pos) || mc.getTextureManager().getTexture(image, null) != null) return;
                require(CameraNetwork.discover(mc.level, mc.player.blockPosition()).isEmpty(),
                        "removed camera still discoverable");
                gl("camera removal");
                LOG.info("SINGULO_CAMERA_CLOSED_OK texture={} released=true", image);
                next(Phase.LOGOUT);
                mc.level.disconnect();
                mc.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
                mc.setScreen(new TitleScreen());
            }
            default -> { }
        }
    }

    private record Patch(int r, int g, int b) {
        boolean red() { return r > g + 16 && r > b + 16; }
        boolean blue() { return b > r + 16 && b > g + 16; }
    }

    private Patch sample(int x, int y) {
        pixels.clear();
        GL11.glReadPixels(x - SIDE / 2, y - SIDE / 2, SIDE, SIDE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        int r = 0, g = 0, b = 0;
        for (int n = 0; n < SIDE * SIDE; n++) {
            r += pixels.get(n * 4) & 255;
            g += pixels.get(n * 4 + 1) & 255;
            b += pixels.get(n * 4 + 2) & 255;
        }
        return new Patch(r / (SIDE * SIDE), g / (SIDE * SIDE), b / (SIDE * SIDE));
    }

    private void observe(Minecraft mc, GuiGraphics graphics) {
        opened++;
        graphics.flush();
        gl("monitor render");
        if (phase != Phase.RED && phase != Phase.BLUE || phase == Phase.RED && redFrame >= 0
                || phase == Phase.BLUE && blueFrame >= 0) return;
        // Unlike remote(), this accessor never queues a capture. Only the actual tile requests a feed.
        var id = CameraFeeds.remoteSnapshot(mc.player.blockPosition(), pos);
        if (id.equals(CameraFeeds.black())) {
            observed = "waiting for first capture";
            require(image == null, "live feed stopped after first image");
            return;
        }
        require(id.getNamespace().equals(Singulo.MODID) && id.getPath().startsWith("dynamic/camera_"),
                "missing or restricted feed " + id);
        var raw = mc.getTextureManager().getTexture(id, null);
        require(raw instanceof DynamicTexture, "dynamic texture not registered " + id);
        var texture = (DynamicTexture) raw;
        var data = texture.getPixels();
        require(data != null && data.getWidth() == 320 && data.getHeight() == 180, "unexpected camera dimensions");
        if (image == null) {
            image = id;
            textureId = texture.getId();
        }
        require(image.equals(id) && textureId == texture.getId(), "camera changed texture during update");
        int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int reader = GL30.glGenFramebuffers();
        Patch feed, panel;
        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, reader);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, textureId, 0);
            require(GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE,
                    "incomplete diagnostic framebuffer");
            feed = sample(160, 90);
            // The tile centre is ten GUI pixels above the screen centre. Sample just left of the cursor.
            var target = mc.getMainRenderTarget();
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
            int x = (mc.screen.width / 2 - 16) * target.viewWidth / mc.screen.width;
            int y = (mc.screen.height / 2 + 10) * target.viewHeight / mc.screen.height;
            panel = sample(x, y);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
            GL30.glDeleteFramebuffers(reader);
        }
        gl("read texture and monitor");
        int frame = CameraFeeds.frame();
        observed = "frame=" + frame + " texture=" + feed + " panel=" + panel;
        if (phase == Phase.RED && feed.red() && panel.red()) {
            redFrame = frame;
            LOG.info("SINGULO_CAMERA_FRAME_RED image={} id={} {}", image, textureId, observed);
        }
        if (phase == Phase.BLUE && feed.blue() && panel.blue()) {
            blueFrame = frame;
            LOG.info("SINGULO_CAMERA_FRAME_BLUE image={} id={} {}", image, textureId, observed);
        }
    }
}
