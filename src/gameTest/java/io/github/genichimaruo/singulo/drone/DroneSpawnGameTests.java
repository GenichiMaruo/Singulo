package io.github.genichimaruo.singulo.drone;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class DroneSpawnGameTests {
    private static final BlockPos AT = new BlockPos(2, 1, 2);

    private static DroneStationBlockEntity station(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.DRONE_STATION.get());
        return io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
    }

    private static void printingTick(GameTestHelper h, Consumer<DroneStationBlockEntity> check) {
        h.startSequence().thenWaitUntil(() -> h.assertTrue(h.getLevel().getGameTime() % 10 == 0, "次の印刷判定を待つ"))
                .thenExecute(() -> {
                    var station = station(h);
                    station.energy().setEnergy(DroneStationBlockEntity.CAPACITY);
                    station.items().setStackInSlot(DroneStationBlockEntity.SLOT_MEMORY,
                            new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(DroneKind.ROTOR.memoryId))));
                    station.items().setStackInSlot(DroneStationBlockEntity.SLOT_KIT,
                            new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("drone_kit")), 2));
                    check.accept(station);
                }).thenSucceed();
    }

    private static void tick(GameTestHelper h, DroneStationBlockEntity station) {
        DroneStationBlockEntity.serverTick(h.getLevel(), station.getBlockPos(), station.getBlockState(), station);
    }

    private static void assertOnePrint(GameTestHelper h, DroneStationBlockEntity station) {
        var drones = h.getLevel().getEntitiesOfClass(CargoDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h));
        h.assertTrue(drones.size() == 1 && station.manages(drones.get(0).getUUID(), 0)
                && station.energy().getEnergyStored() == DroneStationBlockEntity.CAPACITY - DroneStationBlockEntity.PRINT_FE
                && station.items().getStackInSlot(DroneStationBlockEntity.SLOT_KIT).getCount() == 1,
                "ドローン1機分の機体と支払いが一致しない");
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rejectedDronePrintingKeepsKitAndPower(GameTestHelper h) {
        printingTick(h, station -> {
            TestScope.cancelSpawn(h, CargoDrone.class, () -> tick(h, station));
            h.assertTrue(station.energy().getEnergyStored() == DroneStationBlockEntity.CAPACITY
                    && station.items().getStackInSlot(DroneStationBlockEntity.SLOT_KIT).getCount() == 2
                    && station.status(0) != DroneStationBlockEntity.S_PRINTING, "拒否された機体の印刷代を支払った");
            tick(h, station);
            assertOnePrint(h, station);
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void droneJoinCannotReusePrintSlot(GameTestHelper h) {
        printingTick(h, station -> {
            TestScope.onFirstSpawn(h, CargoDrone.class, event -> tick(h, station), () -> tick(h, station));
            assertOnePrint(h, station);
        });
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void removedDroneKitPreventsPrinting(GameTestHelper h) {
        printingTick(h, station -> {
            TestScope.onFirstSpawn(h, CargoDrone.class, event ->
                    station.items().setStackInSlot(DroneStationBlockEntity.SLOT_KIT, ItemStack.EMPTY), () -> tick(h, station));
            h.assertTrue(station.energy().getEnergyStored() == DroneStationBlockEntity.CAPACITY
                    && h.getLevel().getEntitiesOfClass(CargoDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h)).isEmpty(), "キットのない状態でドローンを印刷した");
        });
    }

    @GameTest(setupTicks = 20, template = "tall")
    public static void rejectedDroneReturnPreservesFlight(GameTestHelper h) {
        var station = station(h);
        var at = station.getBlockPos();
        var net = DroneNetwork.get(h.getLevel());
        var f = net.create(at, 0, null, at, at);
        TestScope.of(h).defer(() -> net.remove(f));
        net.advanceVirtual(f, DroneNetwork.RETURN, h.getLevel().getGameTime() - 100);
        TestScope.cancelSpawn(h, CargoDrone.class, () -> tick(h, station));
        h.assertTrue(net.flightOf(at, 0) == f && f.virtual && f.drone == null, "実体のない帰還便を消した");
        tick(h, station);
        var drones = h.getLevel().getEntitiesOfClass(CargoDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h));
        h.assertTrue(net.flight(f.id) == null && drones.size() == 1 && station.manages(drones.get(0).getUUID(), 0),
                "実体を出せるようになっても元の枠へ戻れない");
        h.succeed();
    }

    private static DroneNetwork.Flight arriving(GameTestHelper h, DroneNetwork net) {
        BlockPos from = h.absolutePos(new BlockPos(1, 1, 1));
        var f = net.create(from, 0, null, from, h.absolutePos(AT));
        TestScope.of(h).defer(() -> net.remove(f));
        f.crate = DroneCrateItem.pack(new ItemStack(SinguloItems.PACKING_CRATE.get()), List.of(new ItemStack(Items.DIAMOND, 7)));
        net.advanceVirtual(f, DroneNetwork.DELIVER, h.getLevel().getGameTime() - 100);
        return f;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rejectedDroneAtPortStillDeliversOnce(GameTestHelper h) {
        var level = h.getLevel();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "次の到着判定を待つ")).thenExecute(() -> {
            h.setBlock(AT, SinguloBlocks.DRONE_PORT.get());
            DronePortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
            var f = arriving(h, DroneNetwork.get(level));
            Runnable tick = () -> DronePortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port);
            TestScope.cancelSpawn(h, CargoDrone.class, tick);
            tick.run();
            var received = port.items().getStackInSlot(DronePortBlockEntity.SLOT_RECEIVE);
            h.assertTrue(f.virtual && f.drone == null && f.stage == DroneNetwork.RETURN && f.crate.isEmpty()
                    && received.is(Items.DIAMOND) && received.getCount() == 7, "実体を出せないポートで荷物の一度きりの引き渡しに失敗した");
        }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void rejectedWormholeDroneKeepsCargoVirtual(GameTestHelper h) {
        var net = DroneNetwork.get(h.getLevel());
        var f = arriving(h, net);
        var at = h.absolutePos(AT.above()).getCenter();
        TestScope.cancelSpawn(h, CargoDrone.class, () -> h.assertTrue(!CargoDrone.emerge(h.getLevel(), net, f, at, Level.NETHER),
                "ワームホール出口での出現拒否を成功にした"));
        h.assertTrue(f.virtual && f.drone == null && DroneCrateItem.contents(f.crate).get(0).getCount() == 7,
                "出口で荷物か仮想飛行を失った");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void droneFlightCanOnlyMaterializeOnce(GameTestHelper h) {
        var net = DroneNetwork.get(h.getLevel());
        var f = arriving(h, net);
        Runnable spawn = () -> CargoDrone.materialize(h.getLevel(), net, f);
        TestScope.onFirstSpawn(h, CargoDrone.class, event -> spawn.run(), spawn);
        spawn.run();
        var drones = h.getLevel().getEntitiesOfClass(CargoDrone.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(h));
        h.assertTrue(!f.virtual && drones.size() == 1 && drones.get(0).getUUID().equals(f.drone), "同一便のドローンが重複して出現した");
        h.succeed();
    }
}
