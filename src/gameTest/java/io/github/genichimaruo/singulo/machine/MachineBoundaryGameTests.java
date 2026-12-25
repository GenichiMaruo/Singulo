package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.drone.DronePortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class MachineBoundaryGameTests {
    private static void invoke(Method method, Object owner, Object... args) {
        try {
            method.setAccessible(true);
            method.invoke(owner, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static boolean pending(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void heatSourceScanLeavesNeighborsPending(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var scan = ThermoelectricGeneratorBlockEntity.class.getDeclaredMethod("scan", Level.class, BlockPos.class);
        PendingChunks.check(h, 174_000, p -> {
            var generator = new ThermoelectricGeneratorBlockEntity(p, SinguloBlocks.THERMOELECTRIC_GENERATOR.get().defaultBlockState());
            invoke(scan, generator, level, p);
            h.assertTrue(pending(level, p), "熱源を探すためにチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void turbineDoesNotLoadAHeatSource(GameTestHelper h) {
        var level = h.getLevel();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "熱源の確認を待つ"))
                .thenExecute(() -> {
                    try {
                        PendingChunks.check(h, 234_000, p -> {
                            var state = SinguloBlocks.CRYOGENIC_TURBINE.get().defaultBlockState();
                            var turbine = new CryogenicTurbineBlockEntity(p, state);
                            CryogenicTurbineBlockEntity.serverTick(level, p, state, turbine);
                            h.assertTrue(pending(level, p), "タービンが熱源を探すためにチャンクを読み込んだ");
                        });
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                }).thenSucceed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void droneDoesNotLoadAnEjectionTarget(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var eject = DronePortBlockEntity.class.getDeclaredMethod("autoEject", ServerLevel.class, boolean.class);
        PendingChunks.check(h, 176_000, p -> {
            var port = new DronePortBlockEntity(p, SinguloBlocks.DRONE_PORT.get().defaultBlockState());
            port.sides().setEjectEnabled(true);
            port.items().setStackInSlot(DronePortBlockEntity.SLOT_RECEIVE, new ItemStack(Items.IRON_INGOT, 3));
            invoke(eject, port, level, true);
            h.assertTrue(pending(level, p) && port.items().getStackInSlot(DronePortBlockEntity.SLOT_RECEIVE).getCount() == 3,
                    "荷物の搬出先を探すためにチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void machineDoesNotLoadAnEjectionTarget(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var eject = MachineBlockEntity.class.getDeclaredMethod("autoEject", Level.class);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getGameTime() % 10 == 0, "搬出 tick を待つ"))
                .thenExecute(() -> {
                    try {
                        PendingChunks.check(h, 178_000, p -> {
                            var machine = new MachineBlockEntity(p, SinguloBlocks.MACHINES.get(MachineType.KILN).get().defaultBlockState());
                            machine.itemSides().setEjectEnabled(true);
                            int slot = machine.type().outputSlot();
                            machine.items().setStackInSlot(slot, new ItemStack(Items.IRON_INGOT, 2));
                            invoke(eject, machine, level);
                            h.assertTrue(pending(level, p) && machine.items().getStackInSlot(slot).getCount() == 2,
                                    "完成品の搬出先を探すためにチャンクを読み込んだ");
                        });
                    } catch (ReflectiveOperationException e) {
                        throw new AssertionError(e);
                    }
                }).thenSucceed();
    }
}
