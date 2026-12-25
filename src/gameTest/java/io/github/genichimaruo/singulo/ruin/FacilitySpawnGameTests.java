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
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class FacilitySpawnGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static GuardDockBlockEntity dock(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.RUIN_GUARD_DOCK.get());
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
    }

    @GameTest(template = "empty")
    public static void dockTracksOnlyAcceptedDrones(GameTestHelper h) {
        var dock = dock(h);
        TestScope.cancelSpawn(h, SecurityDrone.class, () -> dock.launch(h.getLevel()));
        int live = h.getLevel().getEntitiesOfClass(SecurityDrone.class, h.getBounds()).size();
        h.assertTrue(live == dock.waveSize() - 1 && dock.aliveDrones() == live, "出現を拒否されたドローンを追跡した");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dockLaunchCannotReenter(GameTestHelper h) {
        var dock = dock(h);
        Runnable launch = () -> dock.launch(h.getLevel());
        TestScope.onFirstSpawn(h, SecurityDrone.class, event -> launch.run(), launch);
        int live = h.getLevel().getEntitiesOfClass(SecurityDrone.class, h.getBounds()).size();
        h.assertTrue(live == dock.waveSize() && dock.aliveDrones() == live, "出撃処理中にもう一波が出た");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void partialWaveDoesNotAwardMemory(GameTestHelper h) {
        var dock = dock(h);
        var level = h.getLevel();
        dock.setMemoryChanceForTest(1);
        TestScope.cancelSpawn(h, SecurityDrone.class, () -> dock.launch(level));
        var player = TestScope.player(h);
        var drone = level.getEntitiesOfClass(SecurityDrone.class, h.getBounds()).getFirst();
        drone.hurt(level.damageSources().playerAttack(player), 1000);
        h.runAfterDelay(25, () -> {
            h.assertTrue(dock.aliveDrones() == 0 && dock.saveWithoutMetadata(level.registryAccess()).getLongOr("next_wave", 0L) > level.getGameTime(),
                    "出撃した機体をすべて倒しても待ち時間が始まらない");
            h.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, h.getBounds(),
                    e -> io.github.genichimaruo.singulo.drone.DroneKind.ofMemory(e.getItem()) != null).isEmpty(),
                    "一部しか出撃していない波で設計メモリが出た");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void dockKeepsUnloadedDronesAcrossSave(GameTestHelper h) {
        var dock = dock(h);
        var level = h.getLevel();
        dock.launch(level);
        var wave = level.getEntitiesOfClass(SecurityDrone.class, h.getBounds());
        h.assertTrue(wave.size() == dock.waveSize(), "出撃数が違う");
        wave.forEach(d -> d.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK));
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(dock, dock.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.runAfterDelay(25, () -> {
            h.assertTrue(dock.aliveDrones() == wave.size()
                    && dock.saveWithoutMetadata(level.registryAccess()).getLongOr("next_wave", 0L) == 0,
                    "未読込のドローンを消滅扱いにして次の出撃を予約した");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void dockIgnoresCancelledDeath(GameTestHelper h) {
        var dock = dock(h);
        var level = h.getLevel();
        dock.launch(level);
        var drone = level.getEntitiesOfClass(SecurityDrone.class, h.getBounds()).getFirst();
        var player = TestScope.player(h);
        Consumer<LivingDeathEvent> listener = event -> {
            if (event.getEntity() == drone) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            drone.die(level.damageSources().playerAttack(player));
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
        h.assertTrue(drone.isAlive() && dock.aliveDrones() == dock.waveSize()
                && dock.saveWithoutMetadata(level.registryAccess()).getListOrEmpty("killed").isEmpty(),
                "キャンセルされた撃破を記録した");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "pending_delivery")
    public static void droneDeathDoesNotLoadDistantDock(GameTestHelper h) throws ReflectiveOperationException {
        var dock = dock(h);
        var level = h.getLevel();
        dock.launch(level);
        var drone = level.getEntitiesOfClass(SecurityDrone.class, h.getBounds()).getFirst();
        var player = TestScope.player(h);
        PendingChunks.check(h, 270_000, pos -> {
            drone.setHomeTo(pos, GuardDockBlockEntity.HOME_RADIUS);
            drone.die(level.damageSources().playerAttack(player));
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                    "撃破の通知がドックのチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dockFinishesOldWaveSavedBetweenKillAndCheck(GameTestHelper h) {
        var dock = dock(h);
        var registry = h.getLevel().registryAccess();
        dock.launch(h.getLevel());
        var tag = dock.saveWithoutMetadata(registry);
        tag.put("killed", tag.getListOrEmpty("drones").copy());
        h.getLevel().getEntitiesOfClass(SecurityDrone.class, h.getBounds()).forEach(SecurityDrone::discard);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(dock, tag, registry);
        h.runAfterDelay(25, () -> {
            h.assertTrue(dock.aliveDrones() == 0 && dock.saveWithoutMetadata(registry).getLongOr("next_wave", 0L) > h.getLevel().getGameTime(),
                    "旧版で既に撃破した機体を探し続けた");
            h.succeed();
        });
    }

    private static void firstPrint(GameTestHelper h, Consumer<AndroidFabricatorBlockEntity> check) {
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 5 == 0, "次の印刷判定を待つ"))
                .thenExecute(() -> {
                    h.setBlock(AT, SinguloBlocks.RUIN_ANDROID_FABRICATOR.get());
                    AndroidFabricatorBlockEntity printer = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
                    var registries = h.getLevel().registryAccess();
                    var tag = printer.saveWithFullMetadata(registries);
                    tag.putString("kind", AndroidKind.BLADE.id);
                    tag.putBoolean("wave", true);
                    tag.putInt("wave_size", 2);
                    tag.putLong("last_print", h.getLevel().getGameTime() - 1000);
                    io.github.genichimaruo.singulo.test.harness.TestNbt.load(printer, tag, registries);
                    check.accept(printer);
                }).thenSucceed();
    }

    private static void tick(GameTestHelper h, AndroidFabricatorBlockEntity printer) {
        AndroidFabricatorBlockEntity.serverTick(h.getLevel(), printer.getBlockPos(), printer.getBlockState(), printer);
    }

    private static void checkCount(GameTestHelper h, AndroidFabricatorBlockEntity printer, int expected) {
        int live = h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds()).size();
        int printed = printer.saveWithFullMetadata(h.getLevel().registryAccess()).getIntOr("printed", 0);
        h.assertTrue(live == expected && printer.alive() == expected && printed == expected,
                "印刷した数と実際の出現数が一致しない: " + printed + " / " + live);
    }

    @GameTest(template = "empty")
    public static void fabricatorResumesAfterRejectedPrint(GameTestHelper h) {
        firstPrint(h, printer -> {
            TestScope.cancelSpawn(h, RuinAndroid.class, () -> tick(h, printer));
            checkCount(h, printer, 0);
            tick(h, printer);
            checkCount(h, printer, 1);
        });
    }

    @GameTest(template = "empty")
    public static void facilityPrintCannotReenter(GameTestHelper h) {
        firstPrint(h, printer -> {
            Runnable print = () -> tick(h, printer);
            TestScope.onFirstSpawn(h, RuinAndroid.class, event -> print.run(), print);
            checkCount(h, printer, 1);
        });
    }
}
