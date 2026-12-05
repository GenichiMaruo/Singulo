package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Real weapons on either side of glass and gravitational distortion, with matching reference frames. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class AndroidWeaponReviewHarness {
    private static final String OUTPUT = System.getProperty("singulo.androidWeaponOutput");
    private static final List<GraphicsPreset> MODES = Arrays.stream(System.getProperty("singulo.androidWeaponGraphics", "fancy,fabulous").split(","))
            .map(s -> GraphicsPreset.valueOf(s.trim().toUpperCase(Locale.ROOT))).distinct().toList();
    private static final AABB SCENE_BOUNDS = new AABB(-8, 178, -8, 9, 187, 8);
    private static final List<Scene> SCENES = List.of(Scene.values());
    private static final int FRAMES_PER_MODE = SCENES.size() * 2;
    private static int frame, settled, elapsed;
    private static boolean requested, captured, capturing, finished;
    private static volatile boolean ready;
    private static Boolean activeTransparency;

    private enum Scene {
        CLEAR("clear", 0), STAIRS_BACK("stairs-back", 2), STAIRS_FRONT("stairs-front", -2),
        RED_BACK("red-back", 2), RED_FRONT("red-front", -2), OPAQUE_FRONT("opaque-front", -2),
        CIEL_BEHIND_LENS("ciel-behind-lens", 0), CIEL_IN_FRONT("ciel-in-front", 0),
        ECLAIR_BEHIND_LENS("eclair-behind-lens", 0);

        final String name;
        final int z;

        Scene(String name, int z) {
            this.name = name;
            this.z = z;
        }

        boolean lensPair() { return this == CIEL_BEHIND_LENS || this == CIEL_IN_FRONT || this == ECLAIR_BEHIND_LENS; }

        BlockState block() {
            return switch (this) {
                case CLEAR, CIEL_BEHIND_LENS, CIEL_IN_FRONT, ECLAIR_BEHIND_LENS -> Blocks.AIR.defaultBlockState();
                case OPAQUE_FRONT -> Blocks.GRAY_CONCRETE.defaultBlockState();
                case RED_BACK, RED_FRONT -> Blocks.RED_STAINED_GLASS.defaultBlockState();
                case STAIRS_BACK, STAIRS_FRONT -> BuiltInRegistries.BLOCK.getValue(Singulo.id("android_gate_glass_stairs"))
                        .defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
            };
        }
    }

    private static GraphicsPreset mode() { return MODES.get(frame / FRAMES_PER_MODE); }
    private static Scene scene() { return SCENES.get(frame % FRAMES_PER_MODE / 2); }
    private static boolean firstCapture() { return frame % 2 == 0; }

    private static void pose(RuinAndroid android) {
        float yaw = scene().lensPair() ? 25 : android.getX() < 0.5 ? 148 : -146;
        android.setYRot(yaw);
        android.setYBodyRot(yaw);
        android.setYHeadRot(yaw);
        android.yRotO = android.yBodyRotO = android.yHeadRotO = yaw;
        android.setXRot(0);
        android.xRotO = 0;
        android.setDeltaMovement(Vec3.ZERO);
    }

    private static void spawn(ServerLevel level, EntityType<? extends RuinAndroid> type, double x) {
        var android = type.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        android.snapTo(x, 180, 0.5, 0, 0);
        android.setNoAi(true);
        android.setPersistenceRequired();
        android.setSilent(true);
        pose(android);
        level.addFreshEntity(android);
    }

    private static int capturedLensActorId = -1;

    private static void prepare(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var level = server.overworld();
        var player = server.getPlayerList().getPlayer(mc.player.getUUID());
        // A lens reference differs in render ordering only. Respawning changes entity identity,
        // animation caches and entity phase; do not rebuild this scene between its two captures.
        if (scene().lensPair() && !firstCapture()) {
            ready = true;
            return;
        }
        if (frame == 0) {
            level.getGameRules().set(GameRules.ADVANCE_TIME, false, server);
            level.getGameRules().set(GameRules.ADVANCE_WEATHER, false, server);
            level.getGameRules().set(GameRules.SPAWN_MOBS, false, server);
            server.clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 6000);
            server.setWeatherParameters(100000, 0, false, false);
            var gray = Blocks.GRAY_CONCRETE.defaultBlockState();
            for (var p : BlockPos.betweenClosed(-4, 179, -7, 4, 179, 4)) level.setBlockAndUpdate(p, gray);
            for (var p : BlockPos.betweenClosed(-5, 180, 4, 5, 185, 4)) level.setBlockAndUpdate(p, gray);
        }
        // The client renders frozen actors with exactly 1.0 partial tick. Fix the
        // fractional animation phase as well as tickCount (set in the client tick below).
        server.tickRateManager().setFrozen(scene().lensPair());
        for (var old : level.getEntitiesOfClass(RuinAndroid.class, SCENE_BOUNDS)) old.discard();
        if (scene() == Scene.ECLAIR_BEHIND_LENS) {
            spawn(level, SinguloEntities.SPARK_ANDROID.get(), 0.5);
        } else if (scene().lensPair()) {
            spawn(level, SinguloEntities.GUNNER_ANDROID.get(), 0.5);
        } else if (firstCapture()) {
            spawn(level, SinguloEntities.BLADE_ANDROID.get(), -0.37);
            spawn(level, SinguloEntities.BIT_ANDROID.get(), 1.37);
        }
        Scene scene = scene();
        for (int z : new int[]{-2, 2}) {
            var block = scene.z == z ? scene.block() : Blocks.AIR.defaultBlockState();
            for (var p : BlockPos.betweenClosed(-3, 180, z, 3, 182, z)) level.setBlockAndUpdate(p, block);
        }
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(level, 0.5, 181.02 - player.getEyeHeight(), -5, java.util.Set.of(), 0, 0, false);
        ready = true;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        if (OUTPUT == null || finished) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 7200) throw new AssertionError("Android weapon review timed out at frame " + frame);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null
                || mc.getEntityRenderDispatcher().camera == null) return;
        if (captured) {
            capturing = captured = ready = requested = false;
            settled = 0;
            if (++frame == FRAMES_PER_MODE * MODES.size()) {
                finished = true; // stop() may allow another client tick before shutdown.
                var server = mc.getSingleplayerServer();
                try {
                    for (var mode : MODES) AndroidWeaponReviewChecks.verify(Path.of(OUTPUT), mode.name().toLowerCase(Locale.ROOT));
                } finally {
                    server.execute(() -> server.tickRateManager().setFrozen(false));
                }
                Singulo.LOGGER.info("SINGULO_ANDROID_WEAPON_REVIEW_COMPLETE {}", frame);
                mc.stop();
                return;
            }
        }
        if (!requested) {
            requested = true;
            if (frame == 0) {
                io.github.genichimaruo.singulo.android.AndroidAnimationReview.verify(mc);
                KatanaGripReview.verify(mc);
            }
            if (frame % FRAMES_PER_MODE == 0) {
                mc.options.graphicsPreset().set(mode());
                mc.options.improvedTransparency().set(mode() == GraphicsPreset.FABULOUS);
                mc.options.fov().set(40);
                mc.levelRenderer.allChanged();
            }
            mc.getSingleplayerServer().execute(() -> prepare(mc));
            return;
        }
        if (!ready) return;
        mc.setScreen(null);
        mc.options.hideGui = true;
        mc.player.setYRot(0);
        mc.player.setXRot(0);
        mc.player.setDeltaMovement(Vec3.ZERO);
        var visible = mc.level.getEntitiesOfClass(RuinAndroid.class, SCENE_BOUNDS);
        for (var android : visible) {
            android.tickCount = 120;
            pose(android);
        }
        int subjects = scene().lensPair() ? 1 : firstCapture() ? 2 : 0;
        if (visible.size() == subjects) settled++;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void lensBeforeTransparency(RenderLevelStageEvent.AfterOpaqueFeatures event) {
        lens(event);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void lensBeforeCapture(RenderLevelStageEvent.AfterLevel event) {
        lens(event);
    }

    private static void lens(RenderLevelStageEvent event) {
        if (OUTPUT == null || !ready || captured) return;
        if (scene() == Scene.RED_FRONT || scene() == Scene.RED_BACK) {
            // Warp the floor/wall seam off to the right while the blade and dagger still overlap ordinary glass.
            if (event instanceof RenderLevelStageEvent.AfterOpaqueFeatures) {
                GravitationalLensing.addDistortion(new Vec3(-0.40, 180.70, -2), 0.14F, 1, 0.32F);
            }
            return;
        }
        if (!scene().lensPair()) return;
        boolean foreground = scene() == Scene.CIEL_IN_FRONT;
        // Without glass the reference is the completely assembled weapon warped once by the real GPU shader.
        // For the foreground control the reference is the unwarped gun.
        if (!firstCapture() && foreground) return;
        if (firstCapture() ? event instanceof RenderLevelStageEvent.AfterOpaqueFeatures : event instanceof RenderLevelStageEvent.AfterLevel) {
            var center = new Vec3(0.28, 180.94, foreground ? 2.8 : -1.7);
            GravitationalLensing.addDistortion(center, 0.35F, 1, 1.15F);
        }
    }

    @SubscribeEvent
    public static void observe(RenderLevelStageEvent.AfterTranslucentFeatures event) {
        // The 26.1 framegraph releases the translucency attachment before AfterLevel.
        if (OUTPUT != null) activeTransparency = Minecraft.getInstance().levelRenderer.getTranslucentTarget() != null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent.AfterLevel event) throws Exception {
        if (!ready || capturing) return;
        if (settled < (frame % FRAMES_PER_MODE == 0 ? 80 : 25)) return;
        var mc = Minecraft.getInstance();
        if (!java.util.Objects.equals(activeTransparency, mode() == GraphicsPreset.FABULOUS)) {
            throw new AssertionError("Requested graphics pipeline is unavailable: " + mode());
        }
        if (scene().lensPair()) {
            if (mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) != 1.0F) {
                throw new AssertionError("Lens fixture did not freeze animation interpolation: " + scene().name);
            }
            var actors = mc.level.getEntitiesOfClass(RuinAndroid.class, SCENE_BOUNDS);
            if (actors.size() != 1) return;
            int actorId = actors.getFirst().getId();
            if (firstCapture()) capturedLensActorId = actorId;
            else if (actorId != capturedLensActorId) throw new AssertionError("Lens reference actor changed: " + scene().name);
        }
        Path dir = Path.of(OUTPUT);
        Files.createDirectories(dir);
        String name = mode().name().toLowerCase(Locale.ROOT) + "-" + scene().name + (scene().lensPair() ? (firstCapture() ? "-actual.png" : "-reference.png")
                : (firstCapture() ? "-subjects.png" : "-empty.png"));
        capturing = true;
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), shot -> {
            try (shot) {
                shot.writeToFile(dir.resolve(name));
                mc.execute(() -> captured = true);
            } catch (java.io.IOException error) {
                mc.execute(() -> { throw new java.io.UncheckedIOException(error); });
            }
        });
    }
}
