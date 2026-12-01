package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.NineTails;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Frozen server-equivalent casts rendered by the registered boss renderer in an actual world. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class NineTailsRayReview {
    private static final String OUT = System.getProperty("singulo.nineTailsRaysReview");
    private static final int STOP = NineTails.RAY_FIRE + NineTails.RAY_TIME, MID = NineTails.RAY_FIRE + 35;
    private static final boolean QUICK = Boolean.getBoolean("singulo.nineTailsRayQuick");
    private static final boolean SEAMS = Boolean.getBoolean("singulo.nineTailsRaySeams");
    private static final GraphicsStatus[] MODES = QUICK || SEAMS ? new GraphicsStatus[]{GraphicsStatus.FAST}
            : new GraphicsStatus[]{GraphicsStatus.FAST, GraphicsStatus.FANCY, GraphicsStatus.FABULOUS};
    private static final Vec3 BASE = new Vec3(0.5, 184, 1.5), OVERVIEW = new Vec3(0.5, 184.5, -15);
    private static final Vec3 WALL_HIT = new Vec3(6, 182.9, -4.88);
    private static final int FOV = 48;

    private enum Scene {
        RISE(6), LOCK(NineTails.RAY_AIM + 6), IGNITION(NineTails.RAY_FIRE), SUSTAIN(MID), PULSE(MID), LAST(STOP - 1),
        CUTOFF(STOP), EXPOSED(STOP + 22), PLAYER_EYE(MID), DOWN_AXIS(MID), NOZZLE(MID), PROFILE_OBLIQUE(MID),
        SALVO_SEVEN(MID), SALVO_NINE(MID), SALVO_SHED(MID), IMPACT(MID), FREE_JET(MID), PURSUIT(111),
        GLASS_BACK(MID), GLASS_FRONT(MID), PARTICLE_BACK(MID), PARTICLE_FRONT(MID), WALL_BACK(MID), WALL_FRONT(MID), WALL_EDGE(MID),
        FACE_LOCK(NineTails.RAY_AIM + 8), FACE_HIT(MID), CHECKER_A(MID), CHECKER_B(MID),
        FALLBACK_CLEAR(MID), FALLBACK_GLASS_BACK(MID), FALLBACK_GLASS_FRONT(MID), FALLBACK_WALL(MID),
        FALLBACK_CHECKER_A(MID), FALLBACK_CHECKER_B(MID), FALLBACK_PROFILE_OBLIQUE(MID), FALLBACK_PURSUIT(111);
        final int tick;
        Scene(int tick) { this.tick = tick; }
    }
    private record Shot(Scene scene, boolean lit, int halfTick) {
        Shot(Scene scene, boolean lit) { this(scene, lit, 0); }
    }
    private static final List<Shot> SHOTS = new ArrayList<>();
    static {
        for (Scene scene : Scene.values()) {
            if (SEAMS && !profile(scene) && !pursuit(scene) && scene != Scene.PULSE) continue;
            if (QUICK && scene != Scene.SUSTAIN && scene != Scene.CHECKER_A && scene != Scene.CHECKER_B
                    && scene != Scene.PROFILE_OBLIQUE) continue;
            if (pursuit(scene)) {
                for (int half : new int[]{0, 1, 4}) SHOTS.add(new Shot(scene, true, half));
                SHOTS.add(new Shot(scene, false));
                continue;
            }
            if (scene == Scene.PULSE) {
                for (int half : new int[]{0, 1, 2, 4, 6, 8, 12, 16}) SHOTS.add(new Shot(scene, true, half));
                continue;
            }
            if (scene == Scene.NOZZLE) {
                SHOTS.add(new Shot(scene, true, 0));
                SHOTS.add(new Shot(scene, true, 8));
                continue;
            }
            if (floorClose(scene)) {
                for (int half : new int[]{0, 8, 16}) SHOTS.add(new Shot(scene, true, half));
                continue;
            }
            SHOTS.add(new Shot(scene, true));
            if (scene == Scene.SUSTAIN || scene == Scene.DOWN_AXIS || scene == Scene.PROFILE_OBLIQUE || salvo(scene)
                    || scene.ordinal() >= Scene.GLASS_BACK.ordinal()) {
                SHOTS.add(new Shot(scene, false));
            }
        }
    }
    private static int frame, settle, elapsed;
    private static boolean configured, captured;
    private static volatile boolean serverReady;
    private static NineTails boss;
    private static Vec3 centralMuzzle, outerMuzzle;
    private static ShaderInstance savedResolve;
    private static ShaderInstance savedJet;
    private static ProbeSmoke smoke;

    private static final class ProbeSmoke extends TextureSheetParticle {
        ProbeSmoke(ClientLevel level, Vec3 center) {
            super(level, center.x, center.y, center.z);
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
            setSprite(atlas.getSprite(ResourceLocation.withDefaultNamespace("generic_7")));
            quadSize = 1.6F;
            setColor(.95F, .03F, .05F);
            setAlpha(.84F);
        }

        @Override public void tick() {}
        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
        @Override protected int getLightColor(float partialTick) { return 0xf000f0; }
    }

    private static boolean verticalFace(Scene scene) {
        return scene == Scene.FACE_LOCK || scene == Scene.FACE_HIT;
    }

    private static boolean salvo(Scene scene) {
        return scene == Scene.SALVO_SEVEN || scene == Scene.SALVO_NINE || scene == Scene.SALVO_SHED;
    }

    private static boolean floorClose(Scene scene) {
        return scene == Scene.IMPACT || scene == Scene.FREE_JET;
    }

    private static boolean pursuit(Scene scene) {
        return scene == Scene.PURSUIT || scene == Scene.FALLBACK_PURSUIT;
    }

    private static boolean particle(Scene scene) {
        return scene == Scene.PARTICLE_BACK || scene == Scene.PARTICLE_FRONT;
    }

    private static boolean checker(Scene scene) {
        return scene == Scene.CHECKER_A || scene == Scene.CHECKER_B
                || scene == Scene.FALLBACK_CHECKER_A || scene == Scene.FALLBACK_CHECKER_B;
    }

    private static boolean profile(Scene scene) {
        return scene == Scene.SUSTAIN || scene == Scene.PROFILE_OBLIQUE
                || scene == Scene.FALLBACK_PROFILE_OBLIQUE || scene == Scene.FALLBACK_CLEAR;
    }

    private static Block checkerTile(Scene scene, int a, int b) {
        boolean light = ((a + b) & 1) == 0;
        boolean inverse = scene == Scene.CHECKER_B || scene == Scene.FALLBACK_CHECKER_B;
        return light != inverse ? Blocks.WHITE_CONCRETE : Blocks.BLACK_CONCRETE;
    }

    private static Vec3 endpoint(Scene scene, int ray) {
        if (ray == 4 && verticalFace(scene)) return WALL_HIT;
        if (salvo(scene)) {
            // Interleave the four additional contacts between the original five. Each active muzzle
            // has an unambiguous middle/ground probe, including after the outer tails shear off.
            int slot = ray < 5 ? 2 * ray : switch (ray) { case 5 -> 1; case 6 -> 7; case 7 -> 3; default -> 5; };
            return new Vec3(.5 + (slot - 4) * 1.18, 180, -3.2 + Math.abs(slot - 4) * .16);
        }
        // Two cannons cross so the resolve pass must preserve a rear white core under another shaft's feather.
        return foot(checker(scene) && ray >= 3 ? 7 - ray : ray);
    }

    /** Exercise both the entity fallback and the plasma ribbons drawn without the jet shader. */
    private static void fallback(boolean requested) {
        try {
            var field = NineTailsLight.class.getDeclaredField("resolveShader");
            field.setAccessible(true);
            var jet = JetForgeRenderTypes.class.getDeclaredField("beamShader");
            jet.setAccessible(true);
            if (requested && savedResolve == null) {
                savedResolve = (ShaderInstance) field.get(null);
                savedJet = (ShaderInstance) jet.get(null);
                if (savedResolve == null || savedJet == null) throw new AssertionError("Regular ray shaders unavailable");
                field.set(null, null);
                jet.set(null, null);
            } else if (!requested && savedResolve != null) {
                field.set(null, savedResolve);
                jet.set(null, savedJet);
                savedResolve = null;
                savedJet = null;
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unable to run the unavailable-shader fallback", e);
        }
    }

    private static Vec3 foot(int ray) {
        return new Vec3(0.5 + (ray - 2) * 2.35, 180, -3.2 + Math.abs(ray - 2) * 0.35);
    }

    private static NineTails spawn(Minecraft mc, Shot shot) {
        Scene scene = shot.scene;
        Vec3 feet = pursuit(scene) ? BASE.add(0, 5, 0) : BASE;
        var result = new NineTails(SinguloEntities.NINE_TAILS.get(), mc.level) {
            @Override public void tick() {}
            @Override public Move move() { return Move.RAYS; }
            @Override public int moveTicks() { return scene.tick + shot.halfTick / 2; }
            @Override public float moveTime(float partialTick) {
                return scene == Scene.PULSE || scene == Scene.NOZZLE || checker(scene) || profile(scene) || salvo(scene) || floorClose(scene) || pursuit(scene) || particle(scene)
                        ? scene.tick + shot.halfTick * 0.5F : super.moveTime(partialTick);
            }
            @Override public int tails() { return scene == Scene.SALVO_SHED ? 6 : salvo(scene) ? 9 : 5; }
            @Override public int phase() { return tails() == 9 ? 1 : 2; }
            @Override public Vec3 rayPoint(int i) {
                if (pursuit(scene)) {
                    // Measured contacts at cast tick 111 while the solo fighter was strafing on the live deck.
                    double x = switch (i) { case 0 -> -2.7501; case 1 -> -2.5722; case 2 -> -2.3987; default -> -1.917; };
                    double z = i < 2 ? -13.114 : -13.110;
                    return feet.add(x + NineTails.RAY_SPEED * shot.halfTick * .5, -9, z);
                }
                return endpoint(scene, i);
            }
            @Override public Vec3 rayPoint(int i, float pt) { return rayPoint(i); }
            @Override public Direction rayFace(int i) {
                if (scene == Scene.FREE_JET && i == 4) return null;
                return i == 4 && verticalFace(scene) ? Direction.WEST : Direction.UP;
            }
            @Override public Vec3 aim() { return foot(2); }
            @Override public Vec3 origin() { return feet; }
            @Override public double floorY() { return 180; }
        };
        if (salvo(scene)) setRayLimit(result, scene == Scene.SALVO_SEVEN ? 7 : 9);
        result.setId(-59210);
        result.moveTo(feet.x, feet.y, feet.z, 180, 0);
        result.xOld = result.xo = feet.x;
        result.yOld = result.yo = feet.y;
        result.zOld = result.zo = feet.z;
        result.yRotO = 180;
        result.yBodyRot = result.yBodyRotO = 156; // deliberately lag the visual torso behind the firing direction
        result.yHeadRot = result.yHeadRotO = 180;
        result.tickCount = scene.tick + 200;
        centralMuzzle = result.rayOrigin(2, BASE, result.getYRot());
        outerMuzzle = result.rayOrigin(4, BASE, result.getYRot());
        mc.level.addEntity(result);
        return result;
    }

    @SuppressWarnings("unchecked")
    private static void setRayLimit(NineTails subject, int count) {
        try {
            // Install the same authorization a remote client receives from the server. Keep the
            // production port mapping and surviving-tail cap intact in this visual fixture.
            var limit = NineTails.class.getDeclaredField("RAY_LIMIT");
            limit.setAccessible(true);
            subject.getEntityData().set((EntityDataAccessor<Integer>) limit.get(null), count);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Cannot install the synchronized ray count", error);
        }
    }

    private static Vec3 eye(Scene scene) {
        return switch (scene) {
            case PLAYER_EYE -> new Vec3(1.2, 181.62, -9.4);
            case DOWN_AXIS -> foot(2).lerp(centralMuzzle, 0.46).add(0.30, 0, 0);
            case NOZZLE -> outerMuzzle.add(1.36, -1.38, -2.25);
            case IMPACT, FREE_JET -> foot(4).add(2.35, 1.8, -3.1);
            case PROFILE_OBLIQUE, FALLBACK_PROFILE_OBLIQUE -> new Vec3(-8.75, 185.0, -12.75);
            case PURSUIT, FALLBACK_PURSUIT -> BASE.add(7.4, 2.4, -22.6);
            case FACE_LOCK, FACE_HIT -> new Vec3(-6, 184, -12);
            default -> OVERVIEW;
        };
    }

    private static Vec3 gaze(Scene scene) {
        return switch (scene) {
            case PLAYER_EYE -> BASE.add(0, 1, 0);
            case DOWN_AXIS -> centralMuzzle;
            case NOZZLE -> outerMuzzle;
            case IMPACT, FREE_JET -> foot(4).add(0, .12, 0);
            case PROFILE_OBLIQUE, FALLBACK_PROFILE_OBLIQUE -> BASE.add(0, .4, -3.1);
            case PURSUIT, FALLBACK_PURSUIT -> BASE.add(0, -.3, -9.2);
            case FACE_LOCK, FACE_HIT -> new Vec3(3, 183, -2.6);
            default -> OVERVIEW.add(0, 0, 1);
        };
    }

    private static void checkMuzzles(NineTails subject) {
        var parts = NineTailsRenderer.createLayer().bakeRoot();
        var body = AndroidModel.createLayer(AndroidRenderer.Variant.BLADE).bakeRoot();
        var rig = new NineTailsRig(body, parts);
        var cap = parts.getChild("tool_cannon").getChild("muzzle");
        float pt = 0.67F;
        rig.pose(subject, pt, subject.tickCount + pt, 0);
        for (int slot = 0; slot < NineTails.MAX_RAYS; slot++) {
            int ray = subject.rayForTail(slot);
            if (ray < 0) continue;
            Vector3f[] curve = NineTailsRenderer.curve(subject, slot, NineTails.Move.RAYS, MID + pt, 300, 1, 0,
                    new Vector3f(), new Vector3f(), pt);
            Vector3f tangent = new Vector3f(curve[3]).sub(curve[2]).normalize();
            PoseStack model = new PoseStack();
            model.translate(BASE.x, BASE.y, BASE.z);
            model.mulPose(Axis.YP.rotationDegrees(180 - subject.yBodyRot));
            model.scale(-1, -1, 1);
            model.translate(0, -1.501F, 0);
            model.translate(0, 1.5F, 0);
            model.scale(NineTailsRenderer.BODY_SCALE, NineTailsRenderer.BODY_SCALE, NineTailsRenderer.BODY_SCALE);
            model.translate(0, -1.5F, 0);
            Vec3 source = subject.rayOrigin(ray, BASE, subject.getYRot());
            Vec3 end = subject.rayPoint(ray, pt);
            assertShaftClears(body, model, source, end);
            model.pushPose();
            ModelPart hips = body.getChild("hips"), torso = hips.getChild("torso");
            hips.translateAndRotate(model);
            assertShaftClears(parts.getChild("skirt"), model, source, end);
            torso.translateAndRotate(model);
            assertShaftClears(parts.getChild("outfit"), model, source, end);
            for (String side : List.of("l", "r")) {
                model.pushPose();
                ModelPart arm = torso.getChild("arm_" + side);
                arm.translateAndRotate(model);
                arm.getChild("forearm_" + side).translateAndRotate(model);
                model.translate(0, -4.5F / 16, 0);
                assertShaftClears(parts.getChild("sleeve_" + side), model, source, end);
                model.popPose();
            }
            torso.getChild("head").translateAndRotate(model);
            for (String name : List.of("mask", "ears", "hair")) assertShaftClears(parts.getChild(name), model, source, end);
            model.popPose();
            model.translate(curve[3].x / 16, curve[3].y / 16, curve[3].z / 16);
            model.mulPose(new Quaternionf().rotationTo(0, 1, 0, tangent.x, tangent.y, tangent.z));
            Vec3 direction = end.subtract(source).normalize();
            cap.visit(model, (pose, path, index, cube) -> {
                Vector3f front = new Vector3f((cube.minX + cube.maxX) / 32, cube.maxY / 16, (cube.minZ + cube.maxZ) / 32);
                Vector3f actual = pose.pose().transformPosition(front);
                Vector3f pointing = pose.pose().transformDirection(new Vector3f(0, 1, 0)).normalize();
                if (actual.distance(source.toVector3f()) > 0.0001F || pointing.dot(direction.toVector3f()) < 0.99999F) {
                    throw new AssertionError("Detached or misdirected ray " + ray + ": " + actual + " vs " + source);
                }
            });
        }
    }

    /** Test the full shaft radius against every posed oriented cuboid, including the detached outfit pieces. */
    private static void assertShaftClears(ModelPart part, PoseStack model, Vec3 source, Vec3 end) {
        part.visit(model, (pose, path, index, cube) -> {
            var inverse = new Matrix4f(pose.pose()).invert();
            Vec3 a = new Vec3(inverse.transformPosition(source.toVector3f()));
            Vec3 b = new Vec3(inverse.transformPosition(end.toVector3f()));
            var swept = new AABB(cube.minX / 16, cube.minY / 16, cube.minZ / 16,
                    cube.maxX / 16, cube.maxY / 16, cube.maxZ / 16).inflate(NineTails.RAY_WIDTH / NineTailsRenderer.BODY_SCALE);
            if (swept.contains(a) || swept.clip(a, b).isPresent()) throw new AssertionError("Shaft intersected posed body " + path);
        });
    }

    private static void arrange(Minecraft mc, Shot shot, boolean first) {
        var server = mc.getSingleplayerServer();
        var level = server.overworld();
        var player = server.getPlayerList().getPlayer(mc.player.getUUID());
        if (first) {
            player.setGameMode(GameType.SPECTATOR);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.setWeatherParameters(100000, 0, false, false);
            level.setDayTime(6000);
            for (var p : BlockPos.betweenClosed(-18, 179, -19, 18, 179, 9)) level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
            for (var p : BlockPos.betweenClosed(-17, 180, 8, 17, 194, 8)) level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
        }
        for (int z : new int[]{-7, 4}) {
            boolean back = z == 4;
            boolean glass = shot.scene == (back ? Scene.GLASS_BACK : Scene.GLASS_FRONT)
                    || shot.scene == (back ? Scene.FALLBACK_GLASS_BACK : Scene.FALLBACK_GLASS_FRONT);
            boolean wall = shot.scene == (back ? Scene.WALL_BACK : Scene.WALL_FRONT) || !back && shot.scene == Scene.FALLBACK_WALL;
            for (var p : BlockPos.betweenClosed(-11, 180, z, 11, 191, z)) {
                boolean edge = !back && shot.scene == Scene.WALL_EDGE && p.getX() >= 1;
                var block = glass ? Blocks.RED_STAINED_GLASS : wall || edge ? Blocks.GRAY_CONCRETE : Blocks.AIR;
                if (back && checker(shot.scene)) block = checkerTile(shot.scene, p.getX(), p.getY());
                var state = block.defaultBlockState();
                if (level.getBlockState(p) != state) level.setBlockAndUpdate(p, state);
            }
        }
        // Low rays project onto the floor before they reach the backing wall.
        for (var p : BlockPos.betweenClosed(-11, 179, -6, 11, 179, 7)) {
            var block = checker(shot.scene) ? checkerTile(shot.scene, p.getX(), p.getZ()) : Blocks.GRAY_CONCRETE;
            var state = block.defaultBlockState();
            if (level.getBlockState(p) != state) level.setBlockAndUpdate(p, state);
        }
        for (var p : BlockPos.betweenClosed(6, 181, -5, 6, 184, -4)) {
            var state = (verticalFace(shot.scene) ? Blocks.GRAY_CONCRETE : Blocks.AIR).defaultBlockState();
            if (level.getBlockState(p) != state) level.setBlockAndUpdate(p, state);
        }
        Vec3 eye = eye(shot.scene);
        Vec3 look = gaze(shot.scene).subtract(eye);
        float yaw = (float)Math.atan2(-look.x, look.z) * Mth.RAD_TO_DEG;
        float pitch = (float)Math.atan2(-look.y, look.horizontalDistance()) * Mth.RAD_TO_DEG;
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        serverReady = true;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (OUT == null) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 7500) throw new AssertionError("Timed out at ray capture " + frame);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        if (captured) {
            captured = configured = serverReady = false;
            settle = 0;
            if (++frame == MODES.length * SHOTS.size()) {
                Singulo.LOGGER.info("NINE_TAILS_RAY_CAPTURE_COMPLETE {} images", frame);
                fallback(false);
                mc.stop();
                return;
            }
        }
        Shot shot = SHOTS.get(frame % SHOTS.size());
        if (!configured) {
            configured = true;
            fallback(shot.scene.ordinal() >= Scene.FALLBACK_CLEAR.ordinal());
            if (frame % SHOTS.size() == 0) {
                mc.options.graphicsMode().set(MODES[frame / SHOTS.size()]);
                mc.levelRenderer.allChanged();
            }
            mc.options.fov().set(pursuit(shot.scene) ? 74 : FOV);
            if (boss != null) boss.discard();
            boss = shot.lit ? spawn(mc, shot) : null;
            if (boss != null && (shot.scene == Scene.SUSTAIN || salvo(shot.scene))) checkMuzzles(boss);
            if (smoke != null) {
                smoke.remove();
                smoke = null;
            }
            if (particle(shot.scene)) {
                Vec3 center = centralMuzzle.lerp(foot(2), .55);
                Vec3 away = center.subtract(OVERVIEW).normalize();
                smoke = new ProbeSmoke(mc.level, center.add(away.scale(shot.scene == Scene.PARTICLE_BACK ? 3 : -3)));
                mc.particleEngine.add(smoke);
            }
            boolean first = frame == 0;
            mc.getSingleplayerServer().execute(() -> arrange(mc, shot, first));
        }
        if (serverReady) {
            mc.setScreen(null);
            mc.options.hideGui = true;
            settle++;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) throws Exception {
        if (!serverReady || captured || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (settle < (frame % SHOTS.size() == 0 ? 50 : 13)) return;
        var mc = Minecraft.getInstance();
        Shot shot = SHOTS.get(frame % SHOTS.size());
        GraphicsStatus mode = MODES[frame / SHOTS.size()];
        if ((mc.levelRenderer.getTranslucentTarget() != null) != (mode == GraphicsStatus.FABULOUS)) {
            throw new AssertionError("Ray fixture graphics mode " + mode);
        }
        Path out = Path.of(OUT);
        Files.createDirectories(out);
        String prefix = (mode.name() + "-" + shot.scene.name()).toLowerCase(Locale.ROOT);
        try (var photo = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            if (profile(shot.scene) && shot.lit) {
                writeRadii(event, photo.getWidth(), photo.getHeight(), out.resolve(prefix + "-radii.csv"));
            }
            if (shot.scene == Scene.CHECKER_A && shot.lit) {
                writeContrastProbes(event, photo.getWidth(), photo.getHeight(), out.resolve(prefix + ".csv"));
            }
            if (shot.scene == Scene.PULSE || shot.scene == Scene.NOZZLE || floorClose(shot.scene)) {
                if (shot.scene == Scene.PULSE && shot.halfTick == 0) {
                    writePulseProbes(event, photo.getWidth(), photo.getHeight(), out.resolve(prefix + ".csv"));
                }
                prefix += "-" + shot.halfTick;
            }
            if (pursuit(shot.scene) && shot.lit) prefix += "-" + shot.halfTick;
            if (shot.lit && (profile(shot.scene) || shot.scene == Scene.PULSE || pursuit(shot.scene))) {
                // Bound the entire visible length of each projected shaft, excluding the muzzle and impact.
                var edges = new StringBuilder("ray,t,radius,x,y\n");
                for (int ray = 0; ray < NineTails.RAY_COUNT; ray++) {
                    Vec3 from = boss.rayOrigin(ray, boss.position(), 180), to = boss.rayPoint(ray);
                    Vec3 side = to.subtract(from).cross(eye(shot.scene).subtract(from)).normalize();
                    for (double t : new double[]{.15, .88}) {
                        for (double r : new double[]{-.44, 0, .44}) {
                            edges.append(ray).append(',').append(t).append(',').append(r).append(',')
                                    .append(project(event, from.lerp(to, t).add(side.scale(r)), photo.getWidth(), photo.getHeight()));
                        }
                    }
                }
                Files.writeString(out.resolve(prefix + "-beam-edges.csv"), edges);
            }
            if (shot.scene == Scene.IMPACT && shot.halfTick == 0) {
                // A matched FREE_JET frame differs only by the server reporting no hit face.
                var ground = new StringBuilder("radius,x,y\n");
                for (int step = 1; step <= 30; step++) {
                    double r = step * .05;
                    for (int angle = 0; angle < 360; angle += 4) {
                        double a = Math.toRadians(angle);
                        Vec3 p = foot(4).add(r * Math.cos(a), .025, r * Math.sin(a));
                        ground.append(r).append(',').append(project(event, p, photo.getWidth(), photo.getHeight()));
                    }
                }
                Files.writeString(out.resolve(prefix + ".csv"), ground);
            }
            if (salvo(shot.scene) && shot.lit) {
                var projection = new StringBuilder("ray,active,x,y\n");
                for (int ray = 0; ray < NineTails.MAX_RAYS; ray++) {
                    Vec3 from = boss.rayOrigin(ray, BASE, 180), to = endpoint(shot.scene, ray);
                    Vec3 halfway = from.lerp(to, .63);
                    projection.append(ray).append(',').append(boss.isRayActive(ray) ? 1 : 0).append(',')
                            .append(project(event, halfway, photo.getWidth(), photo.getHeight()));
                }
                Files.writeString(out.resolve(prefix + ".csv"), projection);
            }
            if (shot.scene == Scene.PLAYER_EYE) {
                Files.writeString(out.resolve(prefix + ".csv"), "part,x,y\nhead," +
                        project(event, BASE.add(0, 1.73, 0), photo.getWidth(), photo.getHeight()) + "torso," +
                        project(event, BASE.add(0, 1.17, 0), photo.getWidth(), photo.getHeight()));
                var spans = new StringBuilder("ray,x,y\n");
                for (int ray = 0; ray < NineTails.RAY_COUNT; ray++) {
                    Vec3 source = boss.rayOrigin(ray, BASE, 180), end = foot(ray);
                    Vec3 axis = end.subtract(source).normalize();
                    Vec3 width = axis.cross(event.getCamera().getPosition().subtract(source)).normalize().scale(.12);
                    for (Vec3 corner : List.of(source.subtract(width), source.add(width), end.add(width), end.subtract(width))) {
                        spans.append(ray).append(',').append(project(event, corner, photo.getWidth(), photo.getHeight()));
                    }
                }
                Files.writeString(out.resolve(prefix + "-shafts.csv"), spans);
            }
            if (shot.scene == Scene.SUSTAIN && shot.lit) {
                var projection = new StringBuilder("ray,x,y\n");
                for (int i = 0; i < NineTails.RAY_COUNT; i++) {
                    Vec3 source = boss.rayOrigin(i, BASE, 180), end = foot(i);
                    Vec3 target = source.lerp(end, (source.y - 182.4) / (source.y - end.y));
                    projection.append(i).append(',').append(project(event, target, photo.getWidth(), photo.getHeight()));
                }
                Files.writeString(out.resolve(prefix + ".csv"), projection);
            }
            if (verticalFace(shot.scene) && shot.lit) {
                var bounds = new StringBuilder("supported,x,y\n");
                for (double radius = 0.15; radius < 1; radius += 0.045) {
                    for (int a = 0; a < 360; a += 5) {
                        double angle = Math.toRadians(a);
                        Vec3 p = WALL_HIT.add(-0.02, radius * Math.sin(angle), radius * Math.cos(angle));
                        if (Math.abs(p.z + 5) < 0.12) continue; // don't classify antialiased pixels at the physical edge
                        bounds.append(p.z >= -5 ? 1 : 0).append(',').append(project(event, p, photo.getWidth(), photo.getHeight()));
                    }
                }
                Files.writeString(out.resolve(prefix + ".csv"), bounds);
            }
            photo.writeToFile(out.resolve(prefix + (shot.lit ? "-on.png" : "-empty.png")));
        }
        captured = true;
    }

    private static void writePulseProbes(RenderLevelStageEvent event, int width, int height, Path dest) throws Exception {
        var samples = new StringBuilder("ray,section,side,x,y\n");
        for (int i = 0; i < NineTails.RAY_COUNT; i++) {
            Vec3 muzzle = boss.rayOrigin(i, BASE, 180), axis = foot(i).subtract(muzzle).normalize();
            Vec3 side = axis.cross(event.getCamera().getPosition().subtract(muzzle)).normalize();
            // Follow both shoulders of the emission profile, away from the muzzle flash and the floor impact.
            for (int section = 0; section <= 32; section++) {
                Vec3 center = muzzle.add(axis.scale(1.75 + section * .125));
                for (double offset : new double[]{-.247, -.203, -.16, 0, .16, .203, .247}) {
                    Vec3 point = center.add(side.scale(offset));
                    samples.append(i).append(',').append(section).append(',').append(Double.compare(offset, 0)).append(',')
                            .append(project(event, point, width, height));
                }
            }
        }
        Files.writeString(dest, samples);
    }

    private static void writeContrastProbes(RenderLevelStageEvent event, int width, int height, Path dest) throws Exception {
        var samples = new StringBuilder("ray,section,offset,x,y\n");
        for (int ray = 0; ray < NineTails.RAY_COUNT; ray++) {
            Vec3 muzzle = boss.rayOrigin(ray, BASE, 180);
            Vec3 axis = boss.rayPoint(ray).subtract(muzzle).normalize();
            Vec3 side = axis.cross(event.getCamera().getPosition().subtract(muzzle)).normalize();
            for (int s = 0; s <= 16; s++) {
                Vec3 center = muzzle.add(axis.scale(1.75 + .25 * s));
                for (double offset : new double[]{-.68, -.41, -.24, -.15, -.092, -.055, 0, .055, .092, .15, .24, .41, .68}) {
                    samples.append(ray).append(',').append(s).append(',').append(offset).append(',')
                            .append(project(event, center.add(side.scale(offset)), width, height));
                }
            }
        }
        Files.writeString(dest, samples);
    }

    private static void writeRadii(RenderLevelStageEvent event, int width, int height, Path dest) throws Exception {
        var rows = new StringBuilder("ray,section,offset,x,y\n");
        Vec3 eye = event.getCamera().getPosition();
        for (int ray = 0; ray < NineTails.RAY_COUNT; ray++) {
            Vec3 source = boss.rayOrigin(ray, BASE, 180);
            Vec3 axis = foot(ray).subtract(source).normalize(), side = axis.cross(eye.subtract(source)).normalize();
            for (int s = 0; s <= 12; s++) {
                Vec3 center = source.add(axis.scale(2.5 + .2 * s));
                // Measure diameters in world units at this camera's actual perspective and range.
                for (int hundredths = -44; hundredths <= 44; hundredths++) {
                    rows.append(ray).append(',').append(s).append(',').append(hundredths).append(',')
                            .append(project(event, center.add(side.scale(hundredths * .01)), width, height));
                }
            }
        }
        Files.writeString(dest, rows);
    }

    private static String project(RenderLevelStageEvent event, Vec3 point, int width, int height) {
        var cameraRelative = point.subtract(event.getCamera().getPosition()).toVector3f();
        Vector4f clip = new Vector4f(cameraRelative, 1).mul(event.getModelViewMatrix()).mul(event.getProjectionMatrix());
        return String.format(Locale.ROOT, "%.2f,%.2f%n", (0.5F + 0.5F * clip.x / clip.w) * width,
                (0.5F - 0.5F * clip.y / clip.w) * height);
    }
}
