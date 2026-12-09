package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * 紹介動画の自動撮影。-Psingulo.trailerRecord（trailer.gradle の -PtrailerRecord）を付けたときだけ動く。
 *
 * <p>新しいワールドを作り、場面を順に建てて、カメラの道筋のうち編集（cuts.json）で使う所だけを撮る。
 * 使う所の手前までは、ふつうの時計で早送りする（読み出さない）。撮る間は {@link TrailerClock} で時計をつかみ、
 * 描いたフレームを 1 枚ずつ書いては、ゲームの時刻をちょうど 1/60 秒進める（tick の速さは 20 のまま）。
 * カメラも世界も同じ刻みで動くので、描く速さにかかわらず 60fps でむらなく動く。描くのが 60fps より速ければ、
 * 実時間より速く撮れる。
 *
 * <p>絵は GPU のシェーダーで NV12 にして PBO に読み出し（描画を止めずに）、2 フレーム遅れで取り出して ffmpeg
 * （NVENC）に渡す。場面ごとに mp4 と、撮り始めた時刻を書いた &lt;場面&gt;.json を書く（edit.py が使う）。
 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class TrailerRecorder {
    private static final String OUTPUT = System.getProperty("singulo.trailerRecord");
    private static final String FFMPEG = System.getProperty("singulo.ffmpeg", "ffmpeg");
    /** 使う所の切り出し（cuts.json）。空なら道筋を最初から最後まで撮る。 */
    private static final String CUTS = System.getProperty("singulo.trailerCuts", "");
    /** 使う所の前後に余分に撮る秒数（ゲームの時刻）。 */
    private static final double PRE_ROLL = 0.5;
    private static final double POST_ROLL = 0.3;
    private static final int FPS = 60;
    /** 書き出す動画の大きさ（-PtrailerSize。読み出した画面と違えば縮める）。 */
    private static final String SIZE = System.getProperty("singulo.trailerSize", "1920x1080");
    private static final String WORLD = "Trailer";
    private static final long SEED = Long.getLong("singulo.trailerSeed", 20261205L);

    private enum Phase { TITLE, LOADING, BUILD, WAIT_BUILT, PREWARM, RECORD, DONE }

    private static Phase phase = Phase.TITLE;
    private static int wait;
    private static final ArrayDeque<String> queue = new ArrayDeque<>();
    private static String current;
    private static Encoder encoder;
    /** 次に書くフレームの番号と、書き終える番号（道筋の時刻 × 60）。 */
    private static int frame;
    private static int frames;
    /** 撮る所の始め（秒）。 */
    private static double windowStart;
    /** 場面を撮り始めた実時刻。 */
    private static long sceneNanos;
    private static Map<String, double[]> windows;
    /** tick の歩調の確かめ: 前のフレームまでの tick の数と、3 フレームに 1 回からはずれたフレームの数。 */
    private static int lastClientTicks;
    private static int lastServerTicks;
    private static int offBeat;

    private TrailerRecorder() { }

    static boolean enabled() {
        return OUTPUT != null && !OUTPUT.isBlank();
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) throws IOException {
        if (!enabled() || phase == Phase.DONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        switch (phase) {
            case TITLE -> {
                if (!(mc.screen instanceof TitleScreen)) {
                    return;
                }
                TrailerClock.install();
                // 場面を選ばなければ、cuts.json で使う場面だけ撮る（cuts.json がなければ全部）
                String only = System.getProperty("singulo.trailerScenes", "");
                window("", 0);
                for (TrailerScenes.Scene s : TrailerScenes.ALL) {
                    boolean chosen = only.isBlank() ? windows.isEmpty() || windows.containsKey(s.id())
                            : Arrays.asList(only.split(",")).contains(s.id());
                    if (chosen) {
                        queue.add(s.id());
                    }
                }
                Singulo.LOGGER.info("SINGULO_TRAILER_RECORD start {}", queue);
                deleteWorld(mc);
                Files.writeString(mc.gameDirectory.toPath().resolve("trailer-anchor.txt"), "0 64 0");
                // 昼夜・天気・湧きは、場面を建てるときに止める（TrailerDirector.go）
                GameRules rules = new GameRules();
                LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules,
                        WorldDataConfiguration.DEFAULT);
                phase = Phase.LOADING;
                wait = 0;
                mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, false, false),
                        WorldPresets::createNormalWorldDimensions, new TitleScreen());
            }
            case LOADING -> {
                if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null) {
                    return;
                }
                if (wait++ == 0) {
                    setUpOptions(mc);
                    mc.setScreen(null);
                }
                if (wait > 100) {
                    phase = Phase.BUILD;
                }
            }
            case BUILD -> {
                current = queue.poll();
                if (current == null) {
                    phase = Phase.DONE;
                    Singulo.LOGGER.info("SINGULO_TRAILER_RECORD complete");
                    mc.stop();
                    return;
                }
                mc.setScreen(null);
                TrailerDirector.go(current);
                phase = Phase.WAIT_BUILT;
                wait = 0;
            }
            case WAIT_BUILT -> {
                if (TrailerDirector.failed()) {
                    Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD skipped {} (could not be built)", current);
                    phase = Phase.BUILD;
                    return;
                }
                if (++wait > 20 * 300) {
                    throw new IllegalStateException("Trailer scene was not built: " + current);
                }
                if (TrailerDirector.ready()) {
                    phase = Phase.PREWARM;
                    wait = 0;
                }
            }
            case PREWARM -> {
                // 場面の装置が落ち着き（アンドロイドが働き始め）、見える範囲のチャンクが描き終わるまで待つ
                wait++;
                int warm = TrailerDirector.warmTicks();
                if (wait < warm || (wait < warm + 500 && !mc.levelRenderer.hasRenderedAllSections())) {
                    return;
                }
                double[] window = window(current, TrailerDirector.duration());
                windowStart = window[0];
                frame = (int) Math.round(window[0] * FPS);
                frames = (int) Math.ceil(window[1] * FPS);
                encoder = new Encoder(Path.of(OUTPUT).resolve(current + ".mp4"), mc);
                // 使う所の手前までは、ふつうの時計のまま早送りする
                TrailerDirector.play(true);
                sceneNanos = System.nanoTime();
                phase = Phase.RECORD;
                Singulo.LOGGER.info("SINGULO_TRAILER_RECORD scene {} ({}–{} s, {} frames)", current,
                        String.format(Locale.ROOT, "%.2f", (double) frame / FPS), String.format(Locale.ROOT, "%.2f", (double) frames / FPS),
                        frames - frame);
            }
            default -> { }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) throws IOException {
        if (phase != Phase.RECORD || encoder == null || !TrailerDirector.playing()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!TrailerClock.locked()) {
            // 早送り中。撮る所の 1 フレーム手前まで来たら時計をつかみ、次のフレームから frame 番を描かせる
            if (TrailerDirector.clock() >= windowStart - 1.0 / FPS) {
                TrailerClock.lock(mc.getSingleplayerServer(), mc.getTimer());
                lastClientTicks = TrailerDirector.clientTicks();
                lastServerTicks = TrailerClock.serverTicks();
                offBeat = 0;
                TrailerDirector.lockedFrame = frame;
                TrailerClock.step(FPS);
                TrailerClock.awaitServer(mc.getSingleplayerServer());
            }
            return;
        }
        // このフレームは frame 番の時刻を描いた。tick は 3 フレームに 1 回、サーバー・クライアントとも 1 つずつのはず
        int expected = TrailerClock.tickFrame() ? 1 : 0;
        int client = TrailerDirector.clientTicks() - lastClientTicks, server = TrailerClock.serverTicks() - lastServerTicks;
        lastClientTicks += client;
        lastServerTicks += server;
        if (client != expected || server != expected) {
            if (++offBeat <= 5) {
                Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD frame {}: client ticks {}, server ticks {}, expected {}", frame, client, server, expected);
            }
        }
        // 書いて、時計を 1/60 秒進める
        encoder.capture(mc, 1);
        frame++;
        if (frame < frames) {
            TrailerDirector.lockedFrame = frame;
            TrailerClock.step(FPS);
            TrailerClock.awaitServer(mc.getSingleplayerServer());
            return;
        }
        encoder.close();
        encoder = null;
        TrailerDirector.lockedFrame = -1;
        TrailerDirector.stopPlaying();
        TrailerClock.unlock();
        writeSidecar(current, windowStart);
        double seconds = (System.nanoTime() - sceneNanos) / 1e9;
        Singulo.LOGGER.info("SINGULO_TRAILER_RECORD done {} in {} s ({} fps, server waits timed out {} times, {} frames off the tick beat)", current,
                String.format(Locale.ROOT, "%.1f", seconds), String.format(Locale.ROOT, "%.0f", (frames - Math.round(windowStart * FPS)) / Math.max(1e-3, seconds)),
                TrailerClock.stalls, offBeat);
        phase = Phase.BUILD;
    }

    /** 撮る所（秒）: cuts.json でその場面を使う所の前後を少し広げた所。cuts.json にない場面は全部。 */
    private static double[] window(String scene, double duration) {
        if (windows == null) {
            windows = new HashMap<>();
            if (!CUTS.isBlank()) {
                try {
                    var spec = com.google.gson.JsonParser.parseString(Files.readString(Path.of(CUTS))).getAsJsonObject();
                    double fade = spec.has("fade") ? spec.get("fade").getAsDouble() : 0;
                    for (var e : spec.getAsJsonArray("cuts")) {
                        var cut = e.getAsJsonObject();
                        if (!cut.has("scene")) {
                            continue;
                        }
                        double a = cut.get("start").getAsDouble() - PRE_ROLL;
                        double b = cut.get("start").getAsDouble() + cut.get("length").getAsDouble() + fade + POST_ROLL;
                        windows.merge(cut.get("scene").getAsString(), new double[] {a, b},
                                (x, y) -> new double[] {Math.min(x[0], y[0]), Math.max(x[1], y[1])});
                    }
                    Singulo.LOGGER.info("SINGULO_TRAILER_RECORD windows from {}: {}", CUTS, windows.keySet());
                } catch (IOException | RuntimeException ex) {
                    Singulo.LOGGER.warn("SINGULO_TRAILER_RECORD could not read {}; recording whole paths", CUTS, ex);
                }
            }
        }
        double[] w = windows.get(scene);
        if (w == null) {
            return new double[] {0, duration};
        }
        // 始めは 1/60 秒の刻みにそろえる（edit.py が引く offset と、動画の最初のフレームの時刻を合わせる）
        double a = Math.floor(Math.max(0, w[0]) * FPS) / FPS;
        return new double[] {a, Math.min(duration, Math.max(a + 1.0 / FPS, w[1]))};
    }

    private static void writeSidecar(String scene, double start) throws IOException {
        Files.writeString(Path.of(OUTPUT).resolve(scene + ".json"),
                String.format(Locale.ROOT, "{\"offset\": %.6f}%n", Math.round(start * FPS) / (double) FPS));
    }

    private static void setUpOptions(Minecraft mc) {
        // 画面より大きく撮るとき（4K など）は、枠のないウィンドウにして大きさを決め直す。枠があると、
        // Windows がタイトルバーの分だけ描く所を縮めてしまう
        String[] size = SIZE.split("x");
        int w = Integer.parseInt(size[0]), h = Integer.parseInt(size[1]);
        var target = mc.getMainRenderTarget();
        if (target.width != w || target.height != h) {
            long window = mc.getWindow().getWindow();
            org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(window, org.lwjgl.glfw.GLFW.GLFW_DECORATED, org.lwjgl.glfw.GLFW.GLFW_FALSE);
            org.lwjgl.glfw.GLFW.glfwSetWindowPos(window, 0, 0);
            org.lwjgl.glfw.GLFW.glfwSetWindowSize(window, w, h);
        }
        var o = mc.options;
        o.pauseOnLostFocus = false;
        o.hideGui = true;
        o.renderDistance().set(16);
        o.simulationDistance().set(12);
        o.fov().set(75);
        o.gamma().set(1.0);
        o.graphicsMode().set(GraphicsStatus.FANCY);
        o.cloudStatus().set(CloudStatus.FANCY);
        o.particles().set(ParticleStatus.ALL);
        o.bobView().set(false);
        o.enableVsync().set(false);
        o.framerateLimit().set(260);
        o.ambientOcclusion().set(true);
        o.entityShadows().set(true);
        o.save();
    }

    private static void deleteWorld(Minecraft mc) throws IOException {
        Path dir = mc.gameDirectory.toPath().resolve("saves").resolve(WORLD);
        if (!Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            List<Path> paths = new ArrayList<>(walk.toList());
            paths.sort(Comparator.reverseOrder());
            for (Path p : paths) {
                Files.delete(p);
            }
        }
    }

    /**
     * 画面の絵を読み出して ffmpeg に渡す。描画のスレッドで、画面の色を GPU のシェーダーで NV12（BT.601・
     * テレビの範囲。NVENC がそのまま食べる形。RGBA の 3/8 の大きさ）にして R8 の枠に描き、PBO へ読み出す。
     * 上下もここで返す。PBO は 3 つを回して使い、2 フレーム後に取り出すので描画を待たない。ffmpeg へ書くのは
     * 別のスレッドで、一枚を一度の書き込みで渡す。
     */
    private static final class Encoder {
        private record Job(byte[] pixels, int repeat) { }

        private static final Job END = new Job(null, 0);
        private static final int RING = 3;
        private static final String VERTEX = """
                #version 150
                void main() {
                    vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
                }
                """;
        /** 出す枠の行 r（下から数えた gl_FragCoord.y。読み出すとメモリの r 行目）: H より下は Y、上は U と V の交互。 */
        private static final String FRAGMENT = """
                #version 150
                uniform sampler2D src;
                uniform ivec2 size;
                out vec4 color;
                vec3 rgb(int x, int y) {
                    // y は上から数える。元の絵は下から数えるので返す。大きさが違うときは近い画素を拾う
                    vec2 uv = vec2((float(x) + 0.5) / float(size.x), 1.0 - (float(y) + 0.5) / float(size.y));
                    return texture(src, uv).rgb;
                }
                void main() {
                    ivec2 f = ivec2(gl_FragCoord.xy);
                    float v;
                    if (f.y < size.y) {
                        v = (16.0 + dot(rgb(f.x, f.y), vec3(65.481, 128.553, 24.966))) / 255.0;
                    } else {
                        int bx = f.x / 2 * 2, by = (f.y - size.y) * 2;
                        vec3 c = (rgb(bx, by) + rgb(bx + 1, by) + rgb(bx, by + 1) + rgb(bx + 1, by + 1)) * 0.25;
                        v = (f.x % 2 == 0)
                                ? (128.0 + dot(c, vec3(-37.797, -74.203, 112.0))) / 255.0
                                : (128.0 + dot(c, vec3(112.0, -93.786, -18.214))) / 255.0;
                    }
                    color = vec4(v, 0.0, 0.0, 1.0);
                }
                """;
        private final Process process;
        private final int outWidth;
        private final int outHeight;
        private final int rows;
        private final int bytes;
        private final int fbo;
        private final int rbo;
        private final int program;
        private final int vao;
        private final int srcUniform;
        private final int sizeUniform;
        private final int[] pbo = new int[RING];
        private final int[] pending = new int[RING];
        private int head;
        private final BlockingQueue<byte[]> free = new ArrayBlockingQueue<>(4);
        private final BlockingQueue<Job> full = new ArrayBlockingQueue<>(4);
        private final Thread writer;
        private volatile IOException failure;
        /** かかった時間（ナノ秒）: 変換して読み出しを頼む・PBO から取り出す・空きを待つ・ffmpeg へ書く。 */
        private long readNanos;
        private long mapNanos;
        private long waitNanos;
        private volatile long writeNanos;
        private int captured;

        Encoder(Path output, Minecraft mc) throws IOException {
            Files.createDirectories(output.getParent());
            var target = mc.getMainRenderTarget();
            String[] size = SIZE.split("x");
            outWidth = Integer.parseInt(size[0]);
            outHeight = Integer.parseInt(size[1]);
            rows = outHeight * 3 / 2;
            bytes = outWidth * rows;
            Singulo.LOGGER.info("SINGULO_TRAILER_RECORD frame {}x{} -> {} (NV12 on the GPU)", target.width, target.height, SIZE);

            program = GL20.glCreateProgram();
            int vs = shader(GL20.GL_VERTEX_SHADER, VERTEX), fs = shader(GL20.GL_FRAGMENT_SHADER, FRAGMENT);
            GL20.glAttachShader(program, vs);
            GL20.glAttachShader(program, fs);
            GL30.glBindFragDataLocation(program, 0, "color");
            GL20.glLinkProgram(program);
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) {
                throw new IOException("capture shader: " + GL20.glGetProgramInfoLog(program));
            }
            srcUniform = GL20.glGetUniformLocation(program, "src");
            sizeUniform = GL20.glGetUniformLocation(program, "size");
            vao = GL30.glGenVertexArrays();

            int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            fbo = GL30.glGenFramebuffers();
            rbo = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, rbo);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_R8, outWidth, rows);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, 0);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
            GL30.glFramebufferRenderbuffer(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RENDERBUFFER, rbo);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IOException("capture framebuffer incomplete: " + status);
            }
            for (int i = 0; i < RING; i++) {
                pbo[i] = GL15.glGenBuffers();
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
                GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, bytes, GL15.GL_STREAM_READ);
            }
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);

            List<String> cmd = new ArrayList<>(List.of(FFMPEG, "-hide_banner", "-loglevel", "error", "-y",
                    "-f", "rawvideo", "-pix_fmt", "nv12", "-s", outWidth + "x" + outHeight, "-framerate", String.valueOf(FPS), "-i", "-",
                    "-c:v", "h264_nvenc", "-preset", "p5", "-tune", "hq", "-rc", "vbr", "-cq", "16", "-b:v", "0",
                    output.toString()));
            process = new ProcessBuilder(cmd).redirectErrorStream(true)
                    .redirectOutput(output.resolveSibling(output.getFileName() + ".log").toFile()).start();
            for (int i = 0; i < 4; i++) {
                free.add(new byte[bytes]);
            }
            OutputStream out = process.getOutputStream();
            writer = new Thread(() -> {
                try (out) {
                    while (true) {
                        Job job = full.take();
                        if (job == END) {
                            break;
                        }
                        long t0 = System.nanoTime();
                        for (int i = 0; i < job.repeat(); i++) {
                            out.write(job.pixels());
                        }
                        writeNanos += System.nanoTime() - t0;
                        free.put(job.pixels());
                    }
                } catch (IOException ex) {
                    failure = ex;
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }, "Singulo trailer encoder");
            writer.setDaemon(true);
            writer.start();
        }

        private static int shader(int type, String source) throws IOException {
            int id = GL20.glCreateShader(type);
            GL20.glShaderSource(id, source);
            GL20.glCompileShader(id);
            if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == 0) {
                throw new IOException("capture shader: " + GL20.glGetShaderInfoLog(id));
            }
            return id;
        }

        void capture(Minecraft mc, int repeat) throws IOException {
            if (failure != null) {
                throw failure;
            }
            int slot = head;
            if (pending[slot] > 0) {
                drain(slot);                                        // 3 フレーム前の絵を取り出してから使う
            }
            long t0 = System.nanoTime();
            var target = mc.getMainRenderTarget();
            // Minecraft は GL の状態を覚えて使い回すので、触った物はすべて元の値に戻す
            int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            int previousUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int previousAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
            int[] viewport = new int[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE), scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            boolean stencil = GL11.glIsEnabled(GL11.GL_STENCIL_TEST);
            ByteBuffer mask = org.lwjgl.BufferUtils.createByteBuffer(16);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            boolean[] colorMask = {mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0};

            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL11.glColorMask(true, true, true, true);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, fbo);
            GL11.glViewport(0, 0, outWidth, rows);
            GL20.glUseProgram(program);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, target.getColorTextureId());
            GL20.glUniform1i(srcUniform, 0);
            GL20.glUniform2i(sizeUniform, outWidth, outHeight);
            GL30.glBindVertexArray(vao);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[slot]);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, outWidth, rows, GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, 0L);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);

            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, previousAlign);
            GL30.glBindVertexArray(previousVao);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousUnit);
            GL20.glUseProgram(previousProgram);
            GL11.glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            set(GL11.GL_BLEND, blend);
            set(GL11.GL_DEPTH_TEST, depth);
            set(GL11.GL_CULL_FACE, cull);
            set(GL11.GL_SCISSOR_TEST, scissor);
            set(GL11.GL_STENCIL_TEST, stencil);
            GL11.glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            pending[slot] = repeat;
            head = (slot + 1) % RING;
            readNanos += System.nanoTime() - t0;
            captured++;
        }

        private static void set(int cap, boolean on) {
            if (on) {
                GL11.glEnable(cap);
            } else {
                GL11.glDisable(cap);
            }
        }

        /** PBO から絵を取り出して、書くスレッドへ渡す。 */
        private void drain(int slot) {
            byte[] pixels;
            long t0 = System.nanoTime();
            try {
                pixels = free.take();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            long t1 = System.nanoTime();
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[slot]);
            ByteBuffer mapped = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, bytes, null);
            if (mapped != null) {
                mapped.get(pixels);
            }
            GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            waitNanos += t1 - t0;
            mapNanos += System.nanoTime() - t1;
            int repeat = pending[slot];
            pending[slot] = 0;
            try {
                full.put(new Job(pixels, repeat));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }

        void close() throws IOException {
            for (int i = 0; i < RING; i++) {
                int slot = (head + i) % RING;
                if (pending[slot] > 0) {
                    drain(slot);
                }
            }
            for (int id : pbo) {
                GL15.glDeleteBuffers(id);
            }
            GL30.glDeleteFramebuffers(fbo);
            GL30.glDeleteRenderbuffers(rbo);
            GL30.glDeleteVertexArrays(vao);
            GL20.glDeleteProgram(program);
            try {
                full.put(END);
                writer.join();
                if (!process.waitFor(120, TimeUnit.SECONDS)) {
                    process.destroy();
                    throw new IOException("ffmpeg did not finish");
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            if (failure != null) {
                throw failure;
            }
            if (process.exitValue() != 0) {
                throw new IOException("ffmpeg failed: " + process.exitValue());
            }
            int n = Math.max(1, captured);
            Singulo.LOGGER.info("SINGULO_TRAILER_RECORD per frame: convert+read {} ms, map+copy {} ms, wait for writer {} ms, write {} ms",
                    String.format(Locale.ROOT, "%.1f", readNanos / 1e6 / n), String.format(Locale.ROOT, "%.1f", mapNanos / 1e6 / n),
                    String.format(Locale.ROOT, "%.1f", waitNanos / 1e6 / n), String.format(Locale.ROOT, "%.1f", writeNanos / 1e6 / n));
        }
    }
}
