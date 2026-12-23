package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraControllerBlockEntity;
import io.github.genichimaruo.singulo.camera.CameraSmokeLink;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;

/** 工場の中に置いたカメラとパネルの描画時間を、枚数と画質ごとに測る。 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class CameraLoadReview {
    private static final String WORLD = System.getProperty("singulo.camera.load.world");
    private static final long SAMPLE_MS = Long.getLong("singulo.camera.load.ms", 4000), WARM_MS = 2500;
    private static final Map<String, Runnable> SCENES = new LinkedHashMap<>();
    private static final Map<BlockPos, BlockState> PLACED = new LinkedHashMap<>();
    private static final List<BlockPos> FACTORY = new ArrayList<>();
    private static final List<Entity> MOBS = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>();
    private static List<String> names;
    private static ClientLevel level;
    private static BlockPos base;
    private static int scene = -1, query, changes;
    private static float yaw, pitch;
    private static long started, last, feedStart, blockStart;
    private static boolean sampling, timing, pendingQuery, done;
    private static Object savedShader;
    private static final Samples FRAME = new Samples(), FEED = new Samples(), FEED_GPU = new Samples(), BLOCKS = new Samples();

    private static final class Samples {
        private long[] values = new long[8192];
        private int size;

        void add(long value) {
            if (size == values.length) values = Arrays.copyOf(values, 2 * size);
            values[size++] = value;
        }

        double mean() { return Arrays.stream(values, 0, size).average().orElse(0) / 1e6; }

        double at(double part) {
            if (size == 0) return 0;
            long[] sorted = Arrays.copyOf(values, size);
            Arrays.sort(sorted);
            return sorted[(int) Math.min(size - 1, part * size)] / 1e6;
        }

        /** しきい値を超えたコマ数の、1秒あたりの回数。 */
        double over(double ms) { return Arrays.stream(values, 0, size).filter(v -> v > ms * 1e6).count() * 1000.0 / SAMPLE_MS; }
    }

    private static void put(BlockPos pos, BlockState state) {
        PLACED.putIfAbsent(pos.immutable(), level.getBlockState(pos));
        level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    /** 床・柱・階段・ガラス・配管が入り組んだ、変化のない工場。 */
    private static void factory() {
        Random random = new Random(1);
        BlockState[] parts = {Blocks.STONE_BRICK_STAIRS.defaultBlockState(), Blocks.GLASS_PANE.defaultBlockState(),
                Blocks.GLASS.defaultBlockState(), Blocks.IRON_BARS.defaultBlockState(), Blocks.OAK_FENCE.defaultBlockState(),
                Blocks.CUT_COPPER_SLAB.defaultBlockState(), Blocks.LANTERN.defaultBlockState(), Blocks.PISTON.defaultBlockState(),
                Blocks.HOPPER.defaultBlockState(), Blocks.IRON_BLOCK.defaultBlockState(), Blocks.SMOOTH_STONE.defaultBlockState(),
                SinguloBlocks.VIDEO_CABLE.get().defaultBlockState()};
        for (int x = -24; x <= 24; x++) {
            for (int z = -56; z <= -8; z++) {
                for (int y = 0; y <= 16; y++) {
                    BlockPos pos = base.offset(x, y, z);
                    BlockState state = y % 6 == 5 ? Blocks.SMOOTH_STONE.defaultBlockState()
                            : random.nextInt(100) < 30 ? parts[random.nextInt(parts.length)] : null;
                    if (state == null) continue;
                    level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                    FACTORY.add(pos);
                }
            }
        }
    }

    private static BlockPos camera(int i, boolean dome) {
        // 4×3の格子。互いの撮影範囲が一部重なる、実際の拠点に近い置き方。
        BlockPos pos = base.offset(-15 + 10 * (i % 4), 3 + 6 * (i / 4 % 2), -16 - 14 * (i / 4));
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -3), pos.offset(1, 1, 0))) put(p, Blocks.AIR.defaultBlockState());
        put(pos, (dome ? SinguloBlocks.PANORAMIC_CAMERA : SinguloBlocks.SECURITY_CAMERA).get().defaultBlockState()
                .setValue(DirectionalBlock.FACING, Direction.NORTH));
        return pos;
    }

    private static void monitors(int count) {
        look(180, -5);
        for (int i = 0; i < count; i++) {
            BlockPos camera = camera(i, false);
            BlockPos screen = base.offset(-3 + 2 * (i % 4), 1 + 2 * (i / 4), -4);
            put(screen, SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState().setValue(DirectionalBlock.FACING, Direction.SOUTH));
            put(screen.north(), SinguloBlocks.CAMERA_CONTROLLER.get().defaultBlockState());
            CameraSmokeLink.set((CameraControllerBlockEntity) level.getBlockEntity(screen.north()), camera, 0);
        }
    }

    private static void sky(int x0, int size, boolean down) {
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                .setValue(ArtificialSkyPanelBlock.FACING, Direction.DOWN).setValue(ArtificialSkyPanelBlock.LIT, true);
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) put(base.offset(x0 + x, 5, z - size / 2), panel);
    }

    /** cameras 台の全天球カメラを、それぞれ8×8枚の天井に映す。 */
    private static void domes(int cameras, int quality) {
        look(180, -75);
        for (int i = 0; i < cameras; i++) {
            int x = 9 * i - 9 * cameras / 2;
            sky(x, 8, true);
            BlockPos control = base.offset(x, 6, 0);
            put(control, SinguloBlocks.SKY_PANEL_CONTROLLER.get().defaultBlockState());
            var be = (CameraControllerBlockEntity) level.getBlockEntity(control);
            CameraSmokeLink.set(be, camera(i, true), 0);
            CameraSmokeLink.quality(be, quality);
        }
    }

    private static void rayleigh(int size) {
        look(180, -75);
        var panel = SinguloBlocks.RAYLEIGH_PANEL.get().defaultBlockState().setValue(RayleighPanelBlock.LIT, true);
        for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) put(base.offset(x - size / 2, 5, z - size / 2), panel);
    }

    private static void wall(int distance, BlockState state) {
        look(180, -25);
        // 壁の手前にある工場の部品は、測る間だけ取り除く。
        for (int x = -20; x < 20; x++) for (int y = 0; y < 40; y++) for (int z = 8; z < distance; z++) {
            BlockPos pos = base.offset(x, y, -z);
            if (!level.getBlockState(pos).isAir()) put(pos, Blocks.AIR.defaultBlockState());
        }
        for (int x = -20; x < 20; x++) for (int y = 0; y < 40; y++) put(base.offset(x, y, -distance), state);
    }

    private static void mobs() {
        for (int i = 0; i < 80; i++) {
            var cow = EntityType.COW.create(level);
            cow.setId(2_000_000 + i);
            cow.setPos(base.getX() - 20 + 4 * (i % 10) + 0.5, base.getY() + 6 * (i / 40 % 2), base.getZ() - 12 - 4 * (i / 10) + 0.5);
            level.putNonPlayerEntity(cow.getId(), cow);
            MOBS.add(cow);
        }
    }

    /** プレイヤーの画面と最初の1画面の映像を保存し、変更前後や描画経路の違いを比べられるようにする。 */
    private static void dump(String name) {
        try (var shot = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            shot.writeToFile(Path.of(System.getProperty("singulo.camera.load.out")).resolveSibling("shot-" + name + ".png"));
        } catch (IOException e) {
            Singulo.LOGGER.error("CAMERA_LOAD shot", e);
        }
        for (var entry : PLACED.keySet()) {
            if (!(level.getBlockEntity(entry) instanceof CameraControllerBlockEntity control)) continue;
            var texture = Minecraft.getInstance().getTextureManager().getTexture(CameraFeeds.image(control));
            if (!(texture instanceof DynamicTexture feed) || feed.getPixels() == null || feed.getPixels().getWidth() < 64) return;
            feed.bind();
            try {
                feed.getPixels().downloadTexture(0, true);
                Path path = Path.of(System.getProperty("singulo.camera.load.out")).resolveSibling("feed-" + name + ".png");
                feed.getPixels().writeToFile(path);
            } catch (IOException e) {
                Singulo.LOGGER.error("CAMERA_LOAD dump", e);
            }
            return;
        }
    }

    private static void look(float y, float p) { yaw = y; pitch = p; }

    /** シェーダーパック使用時と同じCPU合成の経路にする。 */
    private static void cpu(Runnable scene) {
        try {
            Field field = CameraAtlas.class.getDeclaredField("shader");
            field.setAccessible(true);
            savedShader = field.get(null);
            field.set(null, null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        scene.run();
    }

    private static void restoreShader() {
        if (savedShader == null) return;
        try {
            Field field = CameraAtlas.class.getDeclaredField("shader");
            field.setAccessible(true);
            field.set(null, savedShader);
            savedShader = null;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** 一度も撮影できていないカメラがあれば、測定ごと失敗させる（画面は黒いだけで、数値はむしろ良く見える）。 */
    private static void requirePictures(String name) {
        try {
            Field field = CameraFeeds.class.getDeclaredField("FEEDS");
            field.setAccessible(true);
            for (Object feed : ((Map<?, ?>) field.get(null)).values()) {
                Field ready = feed.getClass().getDeclaredField("ready");
                ready.setAccessible(true);
                if (!ready.getBoolean(feed)) throw new IllegalStateException("CAMERA_LOAD " + name + ": a camera has no picture");
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** 監視カメラの前に生き物を1体ずつ置き、プレイヤーが向きを変えても映像が変わらないことを確かめる。 */
    private static void facing() {
        BlockPos pos = camera(0, false);
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-7, -4, -12), pos.offset(7, 6, -1))) put(p, Blocks.AIR.defaultBlockState());
        var source = (io.github.genichimaruo.singulo.camera.CameraBlockEntity) level.getBlockEntity(pos);
        try (var terrain = new CameraTerrain(level, pos); var capture = new CameraCapture(false, CameraProjection.SIZE);
             var output = new DynamicTexture(CameraFeeds.WIDTH, CameraFeeds.HEIGHT, false)) {
            terrain.update(1, Long.MAX_VALUE);
            CameraSmokeFacing.check(level, pos, () -> {
                capture.capture(source, terrain, 0, 0, null, output, 0);
                int[] pixels = new int[CameraFeeds.WIDTH * CameraFeeds.HEIGHT];
                for (int i = 0; i < pixels.length; i++) {
                    pixels[i] = output.getPixels().getPixelRGBA(i % CameraFeeds.WIDTH, i / CameraFeeds.WIDTH);
                }
                return pixels;
            });
        }
    }

    private static void scenes() {
        SCENES.put("facing", () -> cpu(CameraLoadReview::facing));
        SCENES.put("base-monitor", () -> look(180, -5));
        for (int n : new int[]{1, 4, 12}) SCENES.put("monitor-" + n, () -> monitors(n));
        SCENES.put("monitor-12-changing", () -> { monitors(12); changes = 4; });
        SCENES.put("monitor-12-mobs", () -> { monitors(12); mobs(); });
        SCENES.put("base-sky", () -> look(180, -75));
        for (int q = 0; q < 3; q++) {
            int quality = q;
            SCENES.put("dome-1-q" + q, () -> domes(1, quality));
        }
        SCENES.put("dome-4-q2", () -> domes(4, 2));
        for (int n : new int[]{8, 20, 40}) SCENES.put("sky-" + n * n, () -> { look(180, -75); sky(-n / 2, n, true); });
        for (int n : new int[]{8, 20, 40}) SCENES.put("rayleigh-" + n * n, () -> rayleigh(n));
        // 天井ではなく正面の壁に並べ、全部が同時に見える場合。
        for (int distance : new int[]{12, 30}) {
            SCENES.put("sky-wall-1600-far" + distance, () -> wall(distance, SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState()
                    .setValue(ArtificialSkyPanelBlock.FACING, Direction.SOUTH).setValue(ArtificialSkyPanelBlock.LIT, true)));
        }
        SCENES.put("rayleigh-wide-1600", () -> {
            rayleigh(40);
            // 天井の端から水平に見通し、40×40枚を同時に入れる。
            var panel = SinguloBlocks.RAYLEIGH_PANEL.get().defaultBlockState().setValue(RayleighPanelBlock.LIT, true);
            for (int x = -20; x < 20; x++) for (int z = -45; z < -20; z++) put(base.offset(x, 5, z), panel);
            for (int x = -20; x < 20; x++) for (int y = 0; y < 5; y++) for (int z = 8; z < 46; z++) {
                BlockPos pos = base.offset(x, y, -z);
                if (!level.getBlockState(pos).isAir()) put(pos, Blocks.AIR.defaultBlockState());
            }
            look(180, -8);
        });
        SCENES.put("monitor-wall-1600", () -> {
            wall(20, SinguloBlocks.CAMERA_MONITOR.get().defaultBlockState().setValue(DirectionalBlock.FACING, Direction.SOUTH));
            BlockPos control = base.offset(0, 1, -21);
            put(control, SinguloBlocks.CAMERA_CONTROLLER.get().defaultBlockState());
            CameraSmokeLink.set((CameraControllerBlockEntity) level.getBlockEntity(control), camera(9, false), 0);
        });
        SCENES.put("cpu-monitor-4", () -> cpu(() -> monitors(4)));
        for (int q = 0; q < 3; q++) {
            int quality = q;
            SCENES.put("cpu-dome-1-q" + q, () -> cpu(() -> domes(1, quality)));
        }
        SCENES.put("cpu-dome-4-q2", () -> cpu(() -> domes(4, 2)));
        String only = System.getProperty("singulo.camera.load.scenes", "");
        names = SCENES.keySet().stream().filter(s -> only.isEmpty() || s.startsWith("base")
                || Arrays.stream(only.split(",")).anyMatch(s::startsWith)).toList();
    }

    private static void nextScene() {
        if (scene >= 0) {
            String line = String.format(Locale.ROOT, "%s\t%.0f\t%.2f\t%.2f\t%.2f\t%.2f\t%.1f\t%.3f\t%.2f\t%.2f\t%.3f\t%.2f\t%.3f\t%.2f",
                    names.get(scene), 1000 / FRAME.mean(), FRAME.at(0.5), FRAME.at(0.99), FRAME.at(0.999), FRAME.at(1), FRAME.over(12),
                    FEED.mean(), FEED.at(0.99), FEED.at(1), FEED_GPU.mean(), FEED_GPU.at(1), BLOCKS.mean(), BLOCKS.at(1));
            requirePictures(names.get(scene));
            dump(names.get(scene));
            RESULTS.add(line);
            Singulo.LOGGER.info("CAMERA_LOAD {}", line);
        }
        restoreShader();
        changes = 0;
        MOBS.forEach(mob -> level.removeEntity(mob.getId(), Entity.RemovalReason.DISCARDED));
        MOBS.clear();
        PLACED.forEach((pos, state) -> level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE));
        PLACED.clear();
        for (var s : new Samples[]{FRAME, FEED, FEED_GPU, BLOCKS}) s.size = 0;
        sampling = false;
        if (++scene >= names.size()) {
            done = true;
            try {
                RESULTS.add(0, "scene\tfps\tp50\tp99\tp99.9\tmax\t>12ms/s\tfeedCPU\tfeedCPUp99\tfeedCPUmax\tfeedGPU\tfeedGPUmax\tblocksCPU\tblocksCPUmax");
                Files.write(Path.of(System.getProperty("singulo.camera.load.out")), RESULTS);
            } catch (IOException e) {
                Singulo.LOGGER.error("CAMERA_LOAD write", e);
            }
            Singulo.LOGGER.info("CAMERA_LOAD COMPLETE {} shader pack={}", names.size(), GravitationalLensing.shaderPackInUse());
            Minecraft.getInstance().stop();
            return;
        }
        SCENES.get(names.get(scene)).run();
        started = Util.getMillis();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (WORLD == null || done || mc.level == null || mc.player == null || mc.screen != null || mc.getOverlay() != null) return;
        if (scene < 0) {
            if (mc.player.tickCount < 100) return;
            // 空の色が場面ごとに変わらないよう昼に固定し、測定中に敵に倒されないようにする。
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                server.overworld().setDayTime(6000);
                server.setDifficulty(Difficulty.PEACEFUL, true);
                server.getPlayerList().getPlayers().forEach(player -> player.setGameMode(GameType.CREATIVE));
            });
            level = mc.level;
            base = mc.player.blockPosition();
            mc.options.hideGui = true;
            factory();
            scenes();
            look(180, -5);
            query = GL15.glGenQueries();
            scene = -1;
            nextScene();
            return;
        }
        // 稼働中の機械のように、毎tick少しだけブロックの状態が変わる。
        for (int i = 0; i < changes; i++) {
            BlockPos pos = FACTORY.get((int) ((level.getGameTime() * 7919 + i * 104729L) % FACTORY.size()));
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.IRON_BLOCK) || state.is(Blocks.GOLD_BLOCK)) {
                level.setBlock(pos, (state.is(Blocks.IRON_BLOCK) ? Blocks.GOLD_BLOCK : Blocks.IRON_BLOCK).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void before(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || WORLD == null || done || scene < 0) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        player.setYRot(yaw);
        player.yRotO = yaw;
        player.setXRot(pitch);
        player.xRotO = pitch;
        long now = System.nanoTime();
        long elapsed = Util.getMillis() - started;
        if (!sampling && elapsed > WARM_MS) {
            sampling = true;
        } else if (sampling) FRAME.add(now - last);
        last = now;
        if (elapsed > WARM_MS + SAMPLE_MS) {
            nextScene();
            return;
        }
        if (pendingQuery && GL15.glGetQueryObjecti(query, GL15.GL_QUERY_RESULT_AVAILABLE) != 0) {
            if (sampling) FEED_GPU.add(GL33.glGetQueryObjectui64(query, GL15.GL_QUERY_RESULT));
            pendingQuery = false;
        }
        if (!pendingQuery) {
            GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, query);
            timing = true;
        }
        feedStart = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void after(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START || WORLD == null || done || feedStart == 0) return;
        if (sampling) FEED.add(System.nanoTime() - feedStart);
        feedStart = 0;
        if (timing) {
            GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
            timing = false;
            pendingQuery = true;
        }
    }

    @SubscribeEvent
    public static void stage(RenderLevelStageEvent event) {
        if (WORLD == null || !sampling) return;
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) blockStart = System.nanoTime();
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) BLOCKS.add(System.nanoTime() - blockStart);
    }
}
