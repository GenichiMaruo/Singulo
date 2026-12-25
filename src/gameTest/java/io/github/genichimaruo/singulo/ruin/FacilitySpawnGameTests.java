package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class FacilitySpawnGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static GuardDockBlockEntity dock(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.RUIN_GUARD_DOCK.get());
        discardWave(h, AT);
        return io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
    }

    /** 出撃したドローンは構造物の外まで飛ぶ。1.20.1 では終わったテストの実体が残り、後のテストの対空塔などに狙われるので、ドックを基準に片付ける。 */
    public static void discardWave(GameTestHelper h, BlockPos dock) {
        var home = h.absolutePos(dock);
        TestScope.of(h).defer(() -> h.getLevel().getEntitiesOfClass(SecurityDrone.class, new net.minecraft.world.phys.AABB(home).inflate(48),
                drone -> drone.hasRestriction() && drone.getRestrictCenter().equals(home)).forEach(SecurityDrone::discard));
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dockTracksOnlyAcceptedDrones(GameTestHelper h) {
        var dock = dock(h);
        TestScope.cancelSpawn(h, SecurityDrone.class, () -> dock.launch(h.getLevel()));
        int live = h.getLevel().getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size();
        h.assertTrue(live == dock.waveSize() - 1 && dock.aliveDrones() == live, "出現を拒否されたドローンを追跡した");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dockLaunchCannotReenter(GameTestHelper h) {
        var dock = dock(h);
        Runnable launch = () -> dock.launch(h.getLevel());
        TestScope.onFirstSpawn(h, SecurityDrone.class, event -> launch.run(), launch);
        int live = h.getLevel().getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size();
        h.assertTrue(live == dock.waveSize() && dock.aliveDrones() == live, "出撃処理中にもう一波が出た");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void partialWaveDoesNotAwardMemory(GameTestHelper h) {
        var dock = dock(h);
        var level = h.getLevel();
        dock.setMemoryChanceForTest(1);
        TestScope.cancelSpawn(h, SecurityDrone.class, () -> dock.launch(level));
        var player = TestScope.player(h);
        var drone = level.getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).get(0);
        drone.hurt(level.damageSources().playerAttack(player), 1000);
        h.runAfterDelay(25, () -> {
            h.assertTrue(dock.aliveDrones() == 0 && dock.saveWithoutMetadata().getLong("next_wave") > level.getGameTime(),
                    "出撃した機体をすべて倒しても待ち時間が始まらない");
            h.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h),
                    e -> io.github.genichimaruo.singulo.drone.DroneKind.ofMemory(e.getItem()) != null).isEmpty(),
                    "一部しか出撃していない波で設計メモリが出た");
            h.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dockKeepsUnloadedDronesAcrossSave(GameTestHelper h) {
        var dock = dock(h);
        var level = h.getLevel();
        dock.launch(level);
        var wave = level.getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h));
        h.assertTrue(wave.size() == dock.waveSize(), "出撃数が違う");
        wave.forEach(d -> d.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK));
        dock.load(dock.saveWithoutMetadata());
        h.runAfterDelay(25, () -> {
            h.assertTrue(dock.aliveDrones() == wave.size()
                    && dock.saveWithoutMetadata().getLong("next_wave") == 0,
                    "未読込のドローンを消滅扱いにして次の出撃を予約した");
            h.succeed();
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dockIgnoresCancelledDeath(GameTestHelper h) {
        var dock = dock(h);
        var level = h.getLevel();
        dock.launch(level);
        var drone = level.getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).get(0);
        var player = TestScope.player(h);
        Consumer<LivingDeathEvent> listener = event -> {
            if (event.getEntity() == drone) event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            drone.die(level.damageSources().playerAttack(player));
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
        h.assertTrue(drone.isAlive() && dock.aliveDrones() == dock.waveSize()
                && dock.saveWithoutMetadata().getList("killed", Tag.TAG_INT_ARRAY).isEmpty(),
                "キャンセルされた撃破を記録した");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty", batch = "pending_delivery")
    public static void droneDeathDoesNotLoadDistantDock(GameTestHelper h) throws ReflectiveOperationException {
        var dock = dock(h);
        var level = h.getLevel();
        dock.launch(level);
        var drone = level.getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).get(0);
        var player = TestScope.player(h);
        PendingChunks.check(h, 270_000, pos -> {
            drone.restrictTo(pos, GuardDockBlockEntity.HOME_RADIUS);
            drone.die(level.damageSources().playerAttack(player));
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                    "撃破の通知がドックのチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void dockFinishesOldWaveSavedBetweenKillAndCheck(GameTestHelper h) {
        var dock = dock(h);
        var registry = h.getLevel().registryAccess();
        dock.launch(h.getLevel());
        var tag = dock.saveWithoutMetadata();
        tag.put("killed", tag.getList("drones", Tag.TAG_INT_ARRAY).copy());
        h.getLevel().getEntitiesOfClass(SecurityDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).forEach(SecurityDrone::discard);
        dock.load(tag);
        h.runAfterDelay(25, () -> {
            h.assertTrue(dock.aliveDrones() == 0 && dock.saveWithoutMetadata().getLong("next_wave") > h.getLevel().getGameTime(),
                    "旧版で既に撃破した機体を探し続けた");
            h.succeed();
        });
    }

    private static void firstPrint(GameTestHelper h, Consumer<AndroidFabricatorBlockEntity> check) {
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 5 == 0, "次の印刷判定を待つ"))
                .thenExecute(() -> {
                    h.setBlock(AT, SinguloBlocks.RUIN_ANDROID_FABRICATOR.get());
                    AndroidFabricatorBlockEntity printer = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
                    var registries = h.getLevel().registryAccess();
                    var tag = printer.saveWithFullMetadata();
                    tag.putString("kind", AndroidKind.BLADE.id);
                    tag.putBoolean("wave", true);
                    tag.putInt("wave_size", 2);
                    tag.putLong("last_print", h.getLevel().getGameTime() - 1000);
                    printer.load(tag);
                    check.accept(printer);
                }).thenSucceed();
    }

    private static void tick(GameTestHelper h, AndroidFabricatorBlockEntity printer) {
        AndroidFabricatorBlockEntity.serverTick(h.getLevel(), printer.getBlockPos(), printer.getBlockState(), printer);
    }

    private static void checkCount(GameTestHelper h, AndroidFabricatorBlockEntity printer, int expected) {
        int live = h.getLevel().getEntitiesOfClass(RuinAndroid.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).size();
        int printed = printer.saveWithFullMetadata().getInt("printed");
        h.assertTrue(live == expected && printer.alive() == expected && printed == expected,
                "印刷した数と実際の出現数が一致しない: " + printed + " / " + live);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void fabricatorResumesAfterRejectedPrint(GameTestHelper h) {
        firstPrint(h, printer -> {
            TestScope.cancelSpawn(h, RuinAndroid.class, () -> tick(h, printer));
            checkCount(h, printer, 0);
            tick(h, printer);
            checkCount(h, printer, 1);
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void facilityPrintCannotReenter(GameTestHelper h) {
        firstPrint(h, printer -> {
            Runnable print = () -> tick(h, printer);
            TestScope.onFirstSpawn(h, RuinAndroid.class, event -> print.run(), print);
            checkCount(h, printer, 1);
        });
    }
}
