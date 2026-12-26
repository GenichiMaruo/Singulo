package io.github.genichimaruo.singulo.android.work;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class AndroidItemSupplyGameTests {
    @GameTest(template = "empty")
    public static void consoleStockKeepsComponentVariantsInSourceOrder(GameTestHelper h) {
        var pos = new BlockPos(2, 2, 2);
        var portPos = pos.above(2);
        h.setBlock(pos, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(portPos, SinguloBlocks.ANDROID_SUPPLY_PORT.get());
        h.setBlock(pos.east(), Blocks.BARREL);
        h.setBlock(portPos.east(), Blocks.BARREL);
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        SupplyPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, portPos);
        BarrelBlockEntity first = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos.east());
        BarrelBlockEntity second = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, portPos.east());
        port.setConsole(console.getBlockPos());
        console.addLink(port.getBlockPos());

        var a = new ItemStack(Items.PAPER);
        a.setHoverName(Component.literal("Aa"));
        var b = new ItemStack(Items.PAPER);
        b.setHoverName(Component.literal("BB"));
        var water = FluidSamples.of(new FluidStack(Fluids.WATER, 1));
        var largerSample = FluidSamples.of(new FluidStack(Fluids.WATER, 25));
        first.setItem(0, a.copyWithCount(4));
        first.setItem(1, new ItemStack(SinguloItems.UNSTABLE_WORMHOLE_MOUTH.get())); // No birth time, already expired.
        first.setItem(2, b.copyWithCount(3));
        first.setItem(3, a.copyWithCount(2));
        first.setItem(4, largerSample.copy());
        second.setItem(0, a.copyWithCount(5));
        second.setItem(1, water.copy());
        port.entries().setItem(0, a.copy());

        var stock = console.stock();
        h.assertTrue(stock.size() == 4, "Expired mouth, duplicate, or merged component variants in stock");
        h.assertTrue(stock.get(0).matches(a) && stock.get(0).count == 11 && stock.get(0).takePriority == 9,
                "The first paper lost its position, total or best extraction priority");
        h.assertTrue(stock.get(1).matches(b) && stock.get(1).count == 3 && stock.get(1).takePriority == 0,
                "Different named paper inherited another entry's count or priority");
        h.assertTrue(stock.get(2).matches(largerSample) && stock.get(2).count == 1
                && stock.get(3).matches(water) && stock.get(3).count == 1,
                "Physical sample items with different amounts were combined or reordered");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sharedMachineSlotIsReservedAndCollectedThroughItsOutputFace(GameTestHelper h) {
        var pos = new BlockPos(2, 2, 2);
        var type = MachineType.PRECISION_ASSEMBLER;
        h.setBlock(pos.below(), SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(pos.above(), SinguloBlocks.ANDROID_SUPPLY_PORT.get());
        h.setBlock(pos, SinguloBlocks.MACHINES.get(type).get());
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos.below());
        SupplyPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos.above());
        MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        port.setConsole(console.getBlockPos());
        console.addLink(port.getBlockPos());
        var ingot = new ItemStack(Items.COPPER_INGOT);
        int slot = type.outputSlot();
        machine.items().setStackInSlot(slot, ingot.copyWithCount(6));

        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.INPUT, false);
        machine.setSide(0, SideConfig.Face.TOP, SideConfig.INPUT, false);
        h.assertTrue(ItemCount.get(console.stock(), ingot) == 0 && !console.plan(ingot, 1).ok(),
                "Two input faces exposed inaccessible stock");
        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.OUTPUT, false);
        machine.setSide(0, SideConfig.Face.TOP, SideConfig.OUTPUT, false);
        h.assertTrue(ItemCount.get(console.stock(), ingot) == 6 && !console.plan(ingot, 7).ok(),
                "Two output faces counted the same six ingots twice");
        machine.setSide(0, SideConfig.Face.BOTTOM, SideConfig.INPUT, false);
        h.assertTrue(ItemCount.get(console.stock(), ingot) == 6 && console.plan(ingot, 6).ok(),
                "The console's input face hid the port's output face");

        var player = TestScope.player(h);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        BlockPos stand = h.absolutePos(pos.below().south());
        worker.makeGuard(player.getUUID(), stand, RuinAndroid.MODE_GUARD, 30);
        worker.moveTo(Vec3.atBottomCenterOf(stand));
        h.getLevel().addFreshEntity(worker);
        TestScope.of(h).defer(worker::discard);
        h.assertTrue(console.start(player, ingot, 6, List.of(worker.getUUID()), null) == null, "Stock delivery was refused");
        var order = console.orders().get(0);
        h.assertTrue(order.held(console.getBlockPos(), ingot) == 0 && order.held(port.getBlockPos(), ingot) == 6,
                "The six ingots must be reserved at the output port");
        var job = console.requestJob(worker);
        var route = console.planPickup(job, stand);
        h.assertTrue(route != null && route.size() == 1 && route.get(0).point().equals(port.getBlockPos())
                && ItemCount.get(route.get(0).items(), ingot) == 6, "Worker was not sent to the output port for six ingots");
        h.assertTrue(console.fetchAt(worker, job, route.get(0)) && worker.inventory().countItem(Items.COPPER_INGOT) == 6
                && machine.items().getStackInSlot(slot).isEmpty() && order.held(null, ingot) == 0,
                "Pickup did not move the physical ingots and clear their reservation");
        h.succeed();
    }

    /** 作業指令台の側だけを何度読み直しても、残った樽に古い監視役がたまらない。 */
    @GameTest(template = "empty")
    public static void consoleDoesNotAccumulateStoreListeners(GameTestHelper h) throws ReflectiveOperationException {
        var pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        h.setBlock(pos.east(), Blocks.BARREL);
        WorkConsoleBlockEntity console = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos.east());
        barrel.setItem(0, new ItemStack(Items.IRON_INGOT, 3));
        var window = barrel.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST);
        var field = LazyOptional.class.getDeclaredField("listeners");
        field.setAccessible(true);
        var listeners = (java.util.Set<?>) field.get(window);
        int before = listeners.size();
        for (int i = 0; i < 8; i++) {
            console.adjacentItems.clear();
            var store = console.adjacentItems.get(Direction.EAST);
            h.assertTrue(store != null && store.getStackInSlot(0).getCount() == 3, "樽を読めない");
        }
        h.assertTrue(listeners.size() == before, "樽に監視役が残った " + (listeners.size() - before));
        barrel.invalidateCaps();
        h.assertTrue(console.adjacentItems.get(Direction.EAST) == null, "無効になった窓口を使い続けた");
        barrel.reviveCaps();
        h.assertTrue(console.adjacentItems.get(Direction.EAST) != null, "作り直した窓口を見落とした");
        h.succeed();
    }
}
