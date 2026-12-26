package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class MachineOutputGameTests {
    private static MachineBlockEntity machine(GameTestHelper h, MachineType type) {
        var p = new BlockPos(2, 1, 2);
        h.setBlock(p, SinguloBlocks.MACHINES.get(type).get());
        return io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, p);
    }

    private static void set(MachineBlockEntity machine, String name, int value) throws ReflectiveOperationException {
        var f = MachineBlockEntity.class.getDeclaredField(name);
        f.setAccessible(true);
        f.setInt(machine, value);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void blockedByproductAloneConsumesNoEnergy(GameTestHelper h) throws ReflectiveOperationException {
        var type = MachineType.KILN;
        var machine = machine(h, type);
        var ingredient = new MachineRecipe.ItemInput(Ingredient.of(Items.COBBLESTONE), 1, 0);
        var r = new MachineRecipe(type.id(), 1, 10, 12, List.of(ingredient), List.of(), Optional.empty(), Optional.empty(),
                ItemStack.EMPTY, List.of(), 0, 0, new ItemStack(Items.IRON_INGOT));
        machine.items().setStackInSlot(0, new ItemStack(Items.COBBLESTONE));
        machine.items().setStackInSlot(type.outputSlot(), new ItemStack(Items.GOLD_INGOT));
        machine.energy().receiveEnergy(1000, false);
        int stored = machine.energy().getEnergyStored();
        h.assertTrue(stored >= 12, "検査用の電力が不足した");
        set(machine, "usage", 12);
        set(machine, "maxProgress", 10);
        var process = MachineBlockEntity.class.getDeclaredMethod("process", Level.class, BlockPos.class, MachineRecipe.class);
        process.setAccessible(true);
        var status = process.invoke(machine, h.getLevel(), machine.getBlockPos(), r);
        h.assertTrue(status == MachineBlockEntity.Status.OUTPUT_FULL && machine.energy().getEnergyStored() == stored,
                "副産物だけが出るレシピで出口が詰まっても電力を支払った");
        machine.items().setStackInSlot(type.outputSlot(), ItemStack.EMPTY);
        for (int i = 0; i < 10; i++) process.invoke(machine, h.getLevel(), machine.getBlockPos(), r);
        h.assertTrue(machine.energy().getEnergyStored() == stored - 120 && machine.items().getStackInSlot(0).isEmpty()
                && machine.items().getStackInSlot(type.outputSlot()).is(Items.IRON_INGOT), "空いた後の消費と出力が違う");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void outputPredictionMatchesSequentialInserts(GameTestHelper h) throws ReflectiveOperationException {
        var type = MachineType.CATALYTIC_REACTOR;
        var machine = machine(h, type);
        int first = type.outputSlot(), max = machine.items().getSlotLimit(first);
        var choices = List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, max - 1), new ItemStack(Items.GOLD_INGOT),
                new ItemStack(Items.IRON_INGOT, max), new ItemStack(Items.WOODEN_PICKAXE));
        var results = List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, 2), new ItemStack(Items.GOLD_INGOT, 3),
                new ItemStack(Items.IRON_INGOT, max), new ItemStack(Items.WOODEN_PICKAXE));
        var fits = MachineBlockEntity.class.getDeclaredMethod("fitsOutputs", ItemStack.class, ItemStack.class);
        fits.setAccessible(true);
        for (var a : choices) for (var b : choices) for (var primary : results) for (var secondary : results) {
            machine.items().setStackInSlot(first, a.copy());
            machine.items().setStackInSlot(first + 1, b.copy());
            boolean predicted = (boolean) fits.invoke(machine, primary, secondary);
            h.assertTrue(ItemStack.matches(a, machine.items().getStackInSlot(first))
                    && ItemStack.matches(b, machine.items().getStackInSlot(first + 1)), "出力の見積もりが在庫を書き換えた");
            boolean actual = machine.insertOutput(primary.copy(), false).isEmpty() && machine.insertOutput(secondary.copy(), false).isEmpty();
            if (predicted != actual) h.fail("見積もりと搬入の不一致 " + a + " / " + b + " ← " + primary + " / " + secondary);
        }
        if (Boolean.getBoolean("singulo.testBenchmarks")) {
            var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            machine.items().setStackInSlot(first, choices.get(1).copy());
            machine.items().setStackInSlot(first + 1, ItemStack.EMPTY);
            var primary = results.get(1);
            var denied = results.get(2);
            for (int round = -3; round < 5; round++) {
                long before = threads.getCurrentThreadAllocatedBytes();
                long start = System.nanoTime();
                for (int i = 0; i < 16384; i++) {
                    if (!(boolean) fits.invoke(machine, primary, primary) || (boolean) fits.invoke(machine, primary, denied))
                        h.fail("計測中に見積もりが変わった");
                }
                long nanos = System.nanoTime() - start;
                long bytes = threads.getCurrentThreadAllocatedBytes() - before;
                if (round >= 0) com.mojang.logging.LogUtils.getLogger().info("SINGULO_BENCH fitsOutputs hit + miss x 16384, {} us, {} bytes",
                        nanos / 1000, bytes);
            }
        }
        h.succeed();
    }
}
