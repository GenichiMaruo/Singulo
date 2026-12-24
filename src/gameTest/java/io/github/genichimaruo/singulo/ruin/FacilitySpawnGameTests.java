package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidFabricatorBlockEntity;
import io.github.genichimaruo.singulo.android.AndroidKind;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class FacilitySpawnGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static GuardDockBlockEntity dock(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.RUIN_GUARD_DOCK.get());
        return h.getBlockEntity(AT);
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

    private static void firstPrint(GameTestHelper h, Consumer<AndroidFabricatorBlockEntity> check) {
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 5 == 0, "次の印刷判定を待つ"))
                .thenExecute(() -> {
                    h.setBlock(AT, SinguloBlocks.RUIN_ANDROID_FABRICATOR.get());
                    AndroidFabricatorBlockEntity printer = h.getBlockEntity(AT);
                    var registries = h.getLevel().registryAccess();
                    var tag = printer.saveWithFullMetadata(registries);
                    tag.putString("kind", AndroidKind.BLADE.id);
                    tag.putBoolean("wave", true);
                    tag.putInt("wave_size", 2);
                    tag.putLong("last_print", h.getLevel().getGameTime() - 1000);
                    printer.loadWithComponents(tag, registries);
                    check.accept(printer);
                }).thenSucceed();
    }

    private static void tick(GameTestHelper h, AndroidFabricatorBlockEntity printer) {
        AndroidFabricatorBlockEntity.serverTick(h.getLevel(), printer.getBlockPos(), printer.getBlockState(), printer);
    }

    private static void checkCount(GameTestHelper h, AndroidFabricatorBlockEntity printer, int expected) {
        int live = h.getLevel().getEntitiesOfClass(RuinAndroid.class, h.getBounds()).size();
        int printed = printer.saveWithFullMetadata(h.getLevel().registryAccess()).getInt("printed");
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
