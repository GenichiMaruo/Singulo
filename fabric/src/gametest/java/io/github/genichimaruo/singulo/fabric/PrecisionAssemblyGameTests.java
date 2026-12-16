package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class PrecisionAssemblyGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void magneticKeyNeedsExactBoardAndPower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var board = machine.inventory();
        int out = machine.outputSlot();
        h.assertTrue(out == 21 && machine.energy().getCapacity() == 100_000, "Incorrect stage-two assembler capacity");
        h.assertTrue(!board.canPlaceItemThroughFace(9, item("meteoric_iron_ingot", 1), Direction.UP),
                "Sided automation may not fill board cells");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(32_000, tx) == 32_000, "Could not load 160 ticks of power");
            tx.commit();
        }
        board.setItem(8, item("meteoric_iron_ingot", 2));
        board.setItem(10, item("data_card_observation_log", 1));
        board.setItem(11, item("steel_plate", 1));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 32_000L, "Accepted a shifted ingredient");
        board.setItem(8, ItemStack.EMPTY);
        board.setItem(9, item("meteoric_iron_ingot", 2));
        board.setItem(0, new ItemStack(Items.STONE));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 32_000L, "Accepted an extra ingredient");
        board.setItem(0, ItemStack.EMPTY);
        board.setItem(out, new ItemStack(Items.STONE));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.energy().getAmount() == 32_000L, "Spent energy despite blocked output");
        board.setItem(out, ItemStack.EMPTY);
        for (int i = 0; i < 159; i++) tick(h, pos, machine);
        h.assertTrue(machine.progress() == 159 && board.getItem(out).isEmpty(), "Completed assembly before the required time");
        tick(h, pos, machine);
        h.assertTrue(board.getItem(out).is(item("magnetic_key", 1).getItem()) && board.getItem(out).getCount() == 1
                && machine.energy().getAmount() == 0 && board.getItem(9).getCount() == 1
                && board.getItem(10).isEmpty() && board.getItem(11).isEmpty(), "Assembly did not spend the original time, energy and items");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void overclockFinishesFasterWithoutFreePower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var board = machine.inventory();
        int upgrade = ProcessingStation.PRECISION_ASSEMBLER.upgradeSlot();
        var chip = new ItemStack(SinguloFabric.OVERCLOCK_CHIP);
        h.assertTrue(board.canPlaceItem(upgrade, chip) && !board.canPlaceItemThroughFace(upgrade, chip, Direction.UP)
                && !board.canPlaceItem(upgrade, new ItemStack(Items.STONE)), "Invalid upgrade slot access");
        board.setItem(upgrade, chip);
        board.setItem(9, item("meteoric_iron_ingot", 1));
        board.setItem(10, item("data_card_observation_log", 1));
        board.setItem(11, item("steel_plate", 1));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(42_400, tx) == 42_400, "Could not supply 53 ticks at 800 FE/t");
            tx.commit();
        }
        tick(h, pos, machine);
        h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 41_600, "Incorrect first overclock tick");
        board.setItem(upgrade, ItemStack.EMPTY);
        for (int i = 1; i < 52; i++) tick(h, pos, machine);
        h.assertTrue(machine.progress() == 52 && machine.energy().getAmount() == 800
                && board.getItem(machine.outputSlot()).isEmpty(), "Changing the chip made the active job free or finish early");
        tick(h, pos, machine);
        h.assertTrue(machine.energy().getAmount() == 0 && board.getItem(machine.outputSlot()).is(item("magnetic_key", 1).getItem()),
                "Expected the original default overclock rate and one key");
        h.succeed();
    }

    private static void tick(GameTestHelper h, BlockPos pos, ProcessingMachine machine) {
        ProcessingMachine.tick(h.getLevel(), pos, h.getLevel().getBlockState(pos), machine);
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count);
    }
}
