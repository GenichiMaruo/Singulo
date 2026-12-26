package io.github.genichimaruo.singulo.test.harness;

import com.google.gson.GsonBuilder;
import io.github.genichimaruo.singulo.Singulo;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

/** Development-only, per-test evidence. Missing/duplicate results fail validation. */
@EventBusSubscriber(modid = Singulo.MODID)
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
        expected = GameTestRegistry.getAllTestFunctions().stream().map(TestFunction::getTestName).sorted().toList();
    }

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        String output = System.getProperty("singulo.testReport");
        if (event.getServer() instanceof GameTestServer && output != null) {
            active = new TestReports(Path.of(output));
            GlobalTestReporter.replaceWith(active);
            // Forge 1.20.1 はバニラの GameTest 用のゲームルールを使わずに起動する。湧いた敵がテストに割り込むので、同じ値にする
            var rules = event.getServer().getGameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, event.getServer());
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, event.getServer());
            wrapBatches((GameTestServer) event.getServer());
        }
    }

    /**
     * 1.20.1 のバニラは、テストごとに強制読み込みした5×5チャンクを最後まで放さない。終わったテストの分まで tick し続け、
     * 後のテストほど遅くなる。新しい版のバニラと同じく、1つのバッチが終わるたびに放す。
     * また、チャンクが動き出すのを待たずにテストを始めるので、遅いPCでは最初の数tickに何も動かない。これも待ってから始める。
     */
    private static void wrapBatches(GameTestServer server) {
        try {
            for (var field : GameTestServer.class.getDeclaredFields()) {
                if (!Collection.class.isAssignableFrom(field.getType()) || Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                var batches = (Collection<?>) field.get(server);
                if (batches.isEmpty() || !batches.stream().allMatch(GameTestBatch.class::isInstance)) continue;
                field.set(server, batches.stream().map(GameTestBatch.class::cast).map(batch -> new GameTestBatch(batch.getName(),
                        batch.getTestFunctions(), level -> {
                            var chunks = level.getForcedChunks().longStream()
                                    .mapToObj(chunk -> new ChunkPos(chunk).getWorldPosition()).toList();
                            if (!TestFixtures.awaitEntityTicking(level, chunks)) {
                                throw new IllegalStateException("GameTest chunks did not start ticking: " + batch.getName());
                            }
                            batch.runBeforeBatchFunction(level);
                        }, level -> {
                            batch.runAfterBatchFunction(level);
                            for (long chunk : level.getForcedChunks().toLongArray()) {
                                level.setChunkForced(ChunkPos.getX(chunk), ChunkPos.getZ(chunk), false);
                            }
                        })).toList());
                return;
            }
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Cannot wrap GameTest batches", e); }
        throw new IllegalStateException("GameTestServer has no batches");
    }

    @SubscribeEvent
    public static void watch(ServerTickEvent event) {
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
        Singulo.LOGGER.info("GameTest {} tick {}: verified {}/{}", TestScope.info(helper).getTestName(),
                helper.getTick(), completed, total);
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
        results.add(new Result(test.getTestName(), test.getTestFunction().getBatchName(), test.getStructureName(),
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
