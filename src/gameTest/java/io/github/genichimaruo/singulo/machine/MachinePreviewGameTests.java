package io.github.genichimaruo.singulo.machine;

import com.mojang.logging.LogUtils;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class MachinePreviewGameTests {
    private static RecipeHolder<MachineRecipe> recipe(String name, int priority, boolean free, Item result) {
        var input = new MachineRecipe.ItemInput(Ingredient.of(Items.COBBLESTONE), 1, 0);
        return new RecipeHolder<>(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Singulo.id(name)), new MachineRecipe(MachineType.KILN.id(), 1, 100, 12,
                free ? List.of() : List.of(input), List.of(), Optional.empty(), Optional.empty(),
                new ItemStack(result), List.of(), 0, priority, ItemStack.EMPTY));
    }

    private static void tick(MachineBlockEntity machine) {
        MachineBlockEntity.serverTick(machine.getLevel(), machine.getBlockPos(), machine.getBlockState(), machine);
    }

    private static boolean hasFree(MachineBlockEntity machine) {
        return (machine.syncData().getInt(MachineBlockEntity.D_FLAGS) & MachineBlockEntity.FLAG_HAS_FREE) != 0;
    }

    @GameTest(template = "empty", batch = "machine_preview_reload")
    public static void machinePreviewFollowsSlotsAndRecipeReload(GameTestHelper h) {
        var manager = h.getLevel().recipeAccess();
        var original = List.copyOf(manager.getRecipes());
        var p = new BlockPos(2, 1, 2);
        h.setBlock(p, SinguloBlocks.MACHINES.get(MachineType.KILN).get());
        MachineBlockEntity machine = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, p);
        int out = machine.type().outputSlot();
        var iron = recipe("primary", 2, false, Items.IRON_INGOT);
        var gold = recipe("secondary", 1, false, Items.GOLD_INGOT);
        var free = recipe("free", 0, true, Items.DIAMOND);
        try {
            io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, List.of(iron, gold, free));
            machine.items().setStackInSlot(0, new ItemStack(Items.COBBLESTONE));
            machine.energy().setEnergy(1200);
            tick(machine);
            h.assertTrue(machine.status() == MachineBlockEntity.Status.RUNNING && hasFree(machine),
                    "先頭のレシピで照合が終わると材料不要のスイッチが消えた");
            machine.items().setStackInSlot(out, new ItemStack(Items.COPPER_INGOT));
            tick(machine);
            int stored = machine.energy().getEnergyStored();
            h.assertTrue(machine.status() == MachineBlockEntity.Status.OUTPUT_FULL && stored == 1188,
                    "加工中に詰まった出力を見落とした");
            tick(machine);
            h.assertTrue(machine.energy().getEnergyStored() == stored, "詰まりの継続中に電力を払った");
            machine.items().setStackInSlot(out, new ItemStack(Items.GOLD_INGOT));
            tick(machine);
            h.assertTrue(machine.status() == MachineBlockEntity.Status.RUNNING && machine.energy().getEnergyStored() == stored - 12,
                    "出力できる次候補を選べない");
            io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, List.of(iron));
            tick(machine);
            h.assertTrue(machine.status() == MachineBlockEntity.Status.OUTPUT_FULL && !hasFree(machine),
                    "再読込で消えた候補か材料不要の表示が残った");
            machine.items().setStackInSlot(out, ItemStack.EMPTY);
            machine.items().extractItem(0, 1, false);
            tick(machine);
            h.assertTrue(machine.status() == MachineBlockEntity.Status.IDLE && machine.energy().getEnergyStored() == stored - 12,
                    "材料がなくなったのに進捗を進めた");
            machine.items().setStackInSlot(0, new ItemStack(Items.COBBLESTONE));
            machine.energy().setEnergy(0);
            tick(machine);
            h.assertTrue(machine.status() == MachineBlockEntity.Status.NO_POWER, "材料を戻しても運転待ちにならない");
            if (Boolean.getBoolean("singulo.testBenchmarks")) measure(h, machine);
            machine.energy().setEnergy(1200);
            for (int i = 0; i < 100; i++) tick(machine);
            h.assertTrue(machine.items().getStackInSlot(out).is(Items.IRON_INGOT)
                    && machine.items().getStackInSlot(0).isEmpty() && machine.energy().getEnergyStored() == 0,
                    "再照合後の支払いと完成品が変わった");
        } finally {
            io.github.genichimaruo.singulo.test.harness.RecipeReload.replace(manager, original);
        }
        h.succeed();
    }

    private static void measure(GameTestHelper h, MachineBlockEntity machine) {
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        for (int round = -4; round < 7; round++) {
            long before = threads.getCurrentThreadAllocatedBytes(), cpu = threads.getCurrentThreadCpuTime();
            for (int i = 0; i < 8192; i++) tick(machine);
            long time = threads.getCurrentThreadCpuTime() - cpu;
            long bytes = threads.getCurrentThreadAllocatedBytes() - before;
            h.assertTrue(machine.status() == MachineBlockEntity.Status.NO_POWER, "計測中に装置の状態が変わった");
            if (round >= 0) LogUtils.getLogger().info("SINGULO_BENCH kiln_no_power x 8192, {} cpu_us, {} bytes", time / 1000, bytes);
        }
    }
}
