package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.NineTails;
import io.github.genichimaruo.singulo.ruin.NineTailsOrb;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Real level passes, with paired empty frames for subtracting the colored background. */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class NineTailsDepthReview {
    private static final String OUT = System.getProperty("singulo.nineTailsDepthReview");
    enum Scene { CLEAR, GLASS_BACK, GLASS_FRONT, ENTITY_BACK, ENTITY_FRONT, PARTICLE_BACK, PARTICLE_FRONT, WALL, WALL_EDGE,
                 WATER_BACK, WATER_FRONT, ENTITY_EDGE }
    private static final Scene[] SCENES = Scene.values();
    private static final GraphicsStatus[] MODES = {GraphicsStatus.FAST, GraphicsStatus.FANCY, GraphicsStatus.FABULOUS};
    private static int frame, settle, elapsed;
    private static volatile boolean ready;
    private static boolean requested, captured;
    private static boolean reloadStarted;
    private static NineTailsOrb orb;
    private static NineTails boss;
    private static Display.BlockDisplay display;
    private static RedParticle particle;
    private static GraphicsStatus mode() { return MODES[frame / (2 * SCENES.length)]; }
    private static Scene scene() { return SCENES[frame / 2 % SCENES.length]; }
    private static boolean lit() { return frame % 2 == 0; }

    private static class RedParticle extends TextureSheetParticle {
        RedParticle(ClientLevel level, double z) {
            super(level, 0.5, 181.55, z);
            var atlas = (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES);
            setSprite(atlas.getSprite(ResourceLocation.withDefaultNamespace("generic_7")));
            quadSize = 2.6F;
            setColor(0.95F, 0.03F, 0.05F);
            setAlpha(0.68F);
        }
        @Override public void tick() {}
        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }
        @Override protected int getLightColor(float pt) { return 0xf000f0; }
    }

    private static void locate(Entity e, int id, double x, double y, double z) {
        e.setId(id);
        e.moveTo(x, y, z, 0, 0);
        e.xOld = e.xo = x; e.yOld = e.yo = y; e.zOld = e.zo = z;
        Minecraft.getInstance().level.addEntity(e);
    }

    private static void subjects(Minecraft mc) {
        if (orb != null) { orb.discard(); orb = null; }
        if (boss != null) { boss.discard(); boss = null; }
        if (display != null) { display.discard(); display = null; }
        if (particle != null) { particle.remove(); particle = null; }
        if (lit()) {
            orb = new NineTailsOrb(SinguloEntities.NINE_TAILS_ORB.get(), mc.level) {
                @Override public int kind() { return FOXFIRE; }
                @Override public void tick() {}
            };
            locate(orb, -59101, 0.5, 181.23, 0.5);
            orb.tickCount = 80;
            boss = new NineTails(SinguloEntities.NINE_TAILS.get(), mc.level) {
                @Override public void tick() {}
                @Override public Move move() { return Move.THRUST; }
                @Override public int moveTicks() { return THRUST_WINDUP + 2; }
                @Override public Vec3 origin() { return new Vec3(-1.0, 182.35, 0.5); }
                @Override public Vec3 aim() { return new Vec3(2.0, 182.35, 0.5); }
                @Override public int phase() { return 3; }
            };
            locate(boss, -59102, 11, 180, 0.5);
            boss.tickCount = 80;
        }
        if (scene() == Scene.ENTITY_BACK || scene() == Scene.ENTITY_FRONT || scene() == Scene.ENTITY_EDGE) {
            display = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, mc.level);
            CompoundTag state = new CompoundTag();
            state.put("block_state", NbtUtils.writeBlockState((scene() == Scene.ENTITY_EDGE ? Blocks.QUARTZ_BRICKS
                    : Blocks.RED_STAINED_GLASS).defaultBlockState()));
            display.load(state);
            locate(display, -59103, scene() == Scene.ENTITY_EDGE ? 0.5 : 0, 181.0, scene() == Scene.ENTITY_BACK ? 2 : -2);
        }
        if (scene() == Scene.PARTICLE_BACK || scene() == Scene.PARTICLE_FRONT) {
            particle = new RedParticle(mc.level, scene() == Scene.PARTICLE_BACK ? 2.5 : -1.5);
            mc.particleEngine.add(particle);
        }
    }

    private static void prepare(Minecraft mc, Scene current) {
        var server = mc.getSingleplayerServer();
        var level = server.overworld();
        var player = server.getPlayerList().getPlayer(mc.player.getUUID());
        if (frame == 0) {
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.setDayTime(6000);
            level.setWeatherParameters(100000, 0, false, false);
            for (var p : BlockPos.betweenClosed(-5, 177, 4, 6, 187, 4)) level.setBlockAndUpdate(p, Blocks.GRAY_CONCRETE.defaultBlockState());
            player.setGameMode(GameType.SPECTATOR);
            player.teleportTo(level, 0.5, 181.5 - player.getEyeHeight(), -5.5, 0, 0);
        }
        for (int z : new int[]{-2, 2}) {
            boolean water = current == Scene.WATER_BACK && z == 2 || current == Scene.WATER_FRONT && z == -2;
            // Contain the real fluid with invisible non-occluding barriers so it cannot reach the camera.
            for (var p : BlockPos.betweenClosed(-4, 178, z - 1, 4, 185, z + 1)) {
                if (p.getZ() != z || p.getX() == -4 || p.getX() == 4 || p.getY() == 178 || p.getY() == 185) {
                    level.setBlock(p, water ? Blocks.BARRIER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 18);
                }
            }
            var block = (current == Scene.GLASS_BACK && z == 2 || current == Scene.GLASS_FRONT && z == -2)
                    ? Blocks.RED_STAINED_GLASS : water ? Blocks.WATER : current == Scene.WALL && z == -2 ? Blocks.GRAY_CONCRETE : Blocks.AIR;
            for (var p : BlockPos.betweenClosed(-3, 179, z, 3, 184, z)) {
                var actual = current == Scene.WALL_EDGE && z == -2 && p.getX() >= 1 ? Blocks.QUARTZ_BRICKS : block;
                level.setBlockAndUpdate(p, actual.defaultBlockState());
            }
        }
        ready = true;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (OUT == null) return;
        var mc = Minecraft.getInstance();
        if (++elapsed > 5000) throw new AssertionError("Stalled at " + frame);
        if (mc.player == null || mc.level == null || mc.getOverlay() != null || mc.getSingleplayerServer() == null) return;
        if (captured) {
            captured = requested = ready = false;
            settle = 0;
            if (++frame == 2 * SCENES.length * MODES.length) {
                Singulo.LOGGER.info("NINE_TAILS_DEPTH_CAPTURE_COMPLETE {} images", frame);
                mc.stop();
                return;
            }
        }
        if (!requested) {
            if (frame == 2 * SCENES.length && !reloadStarted) {
                reloadStarted = true;
                mc.reloadResourcePacks();
                return;
            }
            requested = true;
            if (frame % (2 * SCENES.length) == 0) {
                mc.options.graphicsMode().set(mode());
                mc.options.fov().set(38);
                mc.levelRenderer.allChanged();
            }
            subjects(mc);
            Scene current = scene();
            mc.getSingleplayerServer().execute(() -> prepare(mc, current));
        }
        if (ready) {
            mc.setScreen(null);
            mc.options.hideGui = true;
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            settle++;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) throws Exception {
        if (!ready || captured || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (settle < (frame % (2 * SCENES.length) == 0 ? 75 : 18)) return;
        var mc = Minecraft.getInstance();
        if ((mc.levelRenderer.getTranslucentTarget() != null) != (mode() == GraphicsStatus.FABULOUS)) {
            throw new AssertionError("Inactive graphics pipeline " + mode());
        }
        String name = (mode() + "-" + scene() + (lit() ? "-fx.png" : "-empty.png")).toLowerCase(Locale.ROOT);
        Path file = Path.of(OUT, name);
        Files.createDirectories(file.getParent());
        try (var screenshot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            screenshot.writeToFile(file);
        }
        captured = true;
    }
}
