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

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidKitAndProductionUpgradeKeepOriginalPrecisionCost(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var board = machine.inventory();
        for (int round = 0; round < 2; round++) {
            board.setItem(1, item("basic_circuit", 1));
            for (int slot : new int[]{4, 6, 14, 16}) board.setItem(slot, item("white_ceramic_composite", 1));
            for (int slot : new int[]{5, 15}) board.setItem(slot, item("ceramic_substrate", 1));
            for (int slot : new int[]{9, 11}) board.setItem(slot, item("steel_plate", 1));
            board.setItem(10, item("superconducting_coil", 1));
            payExactAndroidAssembly(h, pos, machine, "android_kit", 10);
            board.setItem(machine.outputSlot(), ItemStack.EMPTY);
        }
        board.setItem(4, item("android_kit", 1));
        board.setItem(5, new ItemStack(Items.REDSTONE));
        board.setItem(6, item("android_kit", 1));
        board.setItem(9, item("basic_circuit", 1));
        board.setItem(10, item("ceramic_substrate", 1));
        board.setItem(11, item("basic_circuit", 1));
        board.setItem(14, item("superconducting_coil", 1));
        board.setItem(16, item("superconducting_coil", 1));
        payExactAndroidAssembly(h, pos, machine, "android_production_upgrade", 8);
        board.setItem(machine.outputSlot(), ItemStack.EMPTY);
        for (int slot : new int[]{4, 6}) board.setItem(slot, new ItemStack(Items.GLASS));
        for (int slot : new int[]{5, 15}) board.setItem(slot, item("basic_circuit", 1));
        for (int slot : new int[]{9, 11}) board.setItem(slot, item("superconducting_coil", 1));
        for (int slot : new int[]{14, 16}) board.setItem(slot, item("ceramic_substrate", 1));
        board.setItem(10, item("basic_frame", 1));
        payExactAndroidAssembly(h, pos, machine, "android_station", 9, 200);
        h.assertTrue(board.getItem(machine.outputSlot()).getItem() instanceof net.minecraft.world.item.BlockItem placed
                        && placed.getBlock() == io.github.genichimaruo.singulo.android.OwnedAndroidStationMenus.block(),
                "Original stage-two recipe did not produce the functional runtime station");
        h.succeed();
    }

    private static void payExactAndroidAssembly(GameTestHelper h, BlockPos pos, ProcessingMachine machine,
                                                 String expected, int count) {
        payExactAndroidAssembly(h, pos, machine, expected, count, 160);
    }

    private static void payExactAndroidAssembly(GameTestHelper h, BlockPos pos, ProcessingMachine machine,
                                                 String expected, int count, int ticks) {
        var board = machine.inventory();
        int output = machine.outputSlot();
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(100L * ticks, tx) == 100L * ticks, "Wrong initial FE");
            tx.commit();
        }
        for (int i = 0; i < ticks - 1; i++) tick(h, pos, machine);
        int inputCount = 0;
        for (int slot = 0; slot < output; slot++) inputCount += board.getItem(slot).getCount();
        h.assertTrue(machine.progress() == ticks - 1 && machine.energy().getAmount() == 100 && board.getItem(output).isEmpty()
                && inputCount == count, "Original Android job completed early or consumed parts before completion: " + expected);
        tick(h, pos, machine);
        for (int slot = 0; slot < output; slot++) {
            h.assertTrue(board.getItem(slot).isEmpty(), "Android assembly left an unexpected ingredient at " + slot);
        }
        h.assertTrue(machine.energy().getAmount() == 0 && board.getItem(output).is(item(expected, 1).getItem())
                && board.getItem(output).getCount() == 1, "Wrong original Android assembly output or power: " + expected);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidEquipmentKeepsOriginalEnchantmentCategories(GameTestHelper h) {
        var enchantments = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE);
        var silk = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH);
        var luck = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA);
        var protection = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION);
        var sharpness = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        var looting = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING);
        var mining = item("android_mining_upgrade", 1);
        var plate = item("android_armor_plate", 1);
        var amplifier = item("android_weapon_module", 1);
        h.assertTrue(mining.getMaxStackSize() == 1 && mining.getItem().getEnchantmentValue() == 10
                && fortune.isSupportedItem(mining) && silk.isSupportedItem(mining) && !luck.isSupportedItem(mining),
                "Mining upgrade lost its original enchantment behavior");
        h.assertTrue(protection.isSupportedItem(plate) && !sharpness.isSupportedItem(plate)
                && io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.tierOf(plate).armor == 8,
                "Original Mk1 armor or enchantment support changed");
        h.assertTrue(amplifier.getMaxStackSize() == 1 && amplifier.is(net.minecraft.tags.ItemTags.SWORD_ENCHANTABLE) && !sharpness.isSupportedItem(amplifier) && looting.isSupportedItem(amplifier)
                && !fortune.isSupportedItem(amplifier) && luck.isSupportedItem(item("android_fishing_upgrade", 1)),
                "Combat/fishing support did not match original categories");
        h.succeed();
    }

    private static void tick(GameTestHelper h, BlockPos pos, ProcessingMachine machine) {
        ProcessingMachine.tick(h.getLevel(), pos, h.getLevel().getBlockState(pos), machine);
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count);
    }
}
