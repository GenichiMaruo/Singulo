package io.github.genichimaruo.singulo.test.harness;

import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Development-only, per-test evidence. Missing/duplicate results fail validation. */
@EventBusSubscriber(modid = "singulo")
public final class TestReports implements TestReporter {
    private static final long NO_PROGRESS_NANOS = 120_000_000_000L;
    private static TestReports active;
    private long lastProgress = System.nanoTime();
    private final List<Result> results = new ArrayList<>();
    private final List<String> expected;
    private final Path output;
    private final long started = System.nanoTime();
    private final TestReporter delegate = new LogTestReporter();

    private TestReports(Path output) {
        this.output = output;
        expected = PortGameTests.definitions().stream().map(d -> d.id().toString()).sorted().toList();
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        String output = System.getProperty("singulo.testReport");
        if (event.getServer() instanceof GameTestServer && output != null) {
            active = new TestReports(Path.of(output));
            GlobalTestReporter.replaceWith(active);
        }
    }

    @SubscribeEvent
    public static void watch(ServerTickEvent.Post event) {
        // Vanilla timeout counting only begins after structure chunks are ticking.
        // A lost chunk ticket can otherwise wait forever without a timeout failure.
        if (active != null && event.getServer() instanceof GameTestServer
                && System.nanoTime() - active.lastProgress > NO_PROGRESS_NANOS) {
            throw new IllegalStateException("GameTests made no progress for 120 seconds; inspect chunk tickets and fixture cleanup");
        }
    }

    /** 長い試験で実際に検証を終えた区間を記録する。空回りするサーバーの tick は進捗に含めない。 */
    public static void checkpoint(GameTestHelper helper, int completed, int total) {
        if (active == null) return;
        active.lastProgress = System.nanoTime();
        io.github.genichimaruo.singulo.Singulo.LOGGER.info("GameTest {} tick {}: verified {}/{}", helper.testInfo.id(),
                helper.getTick(), completed, total);
    }

    /**
     * テスト会場の切り替えで、解放待ちのチャンクがもう一度生成に使われることがある。
     * 生成がサーバースレッドを待ったまま終了処理に入ると、ChunkMap は解放を再登録し続ける。
     * 通常のワールドとテストの tick は進めず、要求済みの生成を先に終わらせる。
     */
    @SubscribeEvent
    public static void beforeShutdown(ServerStoppingEvent event) {
        if (event.getServer() instanceof GameTestServer server) {
            for (var level : server.getAllLevels()) finishGeneration(level);
        }
    }

    public static void finishGeneration(ServerLevel level) {
        var source = level.getChunkSource();
        long since = active != null ? active.lastProgress : System.nanoTime();
        try {
            var chunks = ChunkMap.class.getDeclaredField("visibleChunkMap");
            chunks.setAccessible(true);
            level.getServer().managedBlock(() -> {
                if (System.nanoTime() - since > NO_PROGRESS_NANOS) {
                    throw new IllegalStateException("GameTest chunk generation did not finish before shutdown");
                }
                if (source.pollTask()) return false;
                try {
                    for (var holder : ((java.util.Map<?, ?>) chunks.get(source.chunkMap)).values()) {
                        if (generationRefCount((ChunkHolder) holder) != 0) return false;
                    }
                    return true;
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Cannot inspect GameTest chunks", e);
                }
            });
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect GameTest chunks", e);
        }
    }

    /** このチャンクを使って進んでいる生成の数。 */
    public static int generationRefCount(ChunkHolder holder) {
        try {
            var count = net.minecraft.server.level.GenerationChunkHolder.class.getDeclaredField("generationRefCount");
            count.setAccessible(true);
            return ((java.util.concurrent.atomic.AtomicInteger) count.get(holder)).get();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect GameTest chunks", e);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        if (event.getServer() instanceof GameTestServer) active = null;
    }

    private record Result(String name, String batch, String template, boolean required,
                          String status, long millis, int timeoutTicks) {}
    private record Report(int schema, boolean complete, boolean benchmarks, long elapsedMillis,
                          List<String> expected, List<Result> results) {}

    private void record(GameTestInfo test, String status) {
        lastProgress = System.nanoTime();
        var definition = PortGameTests.definitions().stream().filter(d -> d.id().equals(test.getTestHolder().key().identifier())).findFirst();
        // Vanilla also runs its own built-in tests. Keep delegating their reports, but
        // this mod-specific evidence file must only contain the expected Singulo suite.
        if (definition.isEmpty()) {
            io.github.genichimaruo.singulo.Singulo.LOGGER.info("SINGULO_VANILLA_TEST {} {} required={}", test.getTestHolder().key().identifier(), status, test.isRequired());
            return;
        }
        results.add(new Result(test.getTestHolder().key().identifier().toString(),
                definition.orElseThrow().batch(),
                test.getTest().structure().toString(),
                test.isRequired(), status, test.getRunTime(), test.getTimeoutTicks()));
    }

    @Override public void onTestSuccess(GameTestInfo test) { record(test, "passed"); delegate.onTestSuccess(test); }
    @Override public void onTestFailed(GameTestInfo test) { record(test, "failed"); delegate.onTestFailed(test); }

    @Override public void finish() {
        results.sort(Comparator.comparing(Result::name));
        try {
            Files.createDirectories(output.toAbsolutePath().getParent());
            Files.writeString(output, new GsonBuilder().setPrettyPrinting().create().toJson(new Report(
                    1, true, Boolean.getBoolean("singulo.testBenchmarks"), (System.nanoTime() - started) / 1_000_000,
                    expected, results)));
        } catch (IOException e) { throw new IllegalStateException("Cannot write GameTest evidence", e); }
        delegate.finish();
    }
}
