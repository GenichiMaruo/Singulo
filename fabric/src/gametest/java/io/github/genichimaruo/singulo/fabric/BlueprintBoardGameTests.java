package io.github.genichimaruo.singulo.fabric;
import io.github.genichimaruo.singulo.item.SinguloItem;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.List;

import java.util.function.IntFunction;
import java.util.stream.IntStream;

public final class BlueprintBoardGameTests implements ModInitializer, FabricGameTest {
    @Override
    public void onInitialize() {
        for (String id : new String[]{"quantum_computing_module", "coolant_cartridge", "empty_coolant_cartridge"}) {
            Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id),
                    new SinguloItem(new Item.Properties(), 3, false));
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 445)
    public void originalQuantumModuleFeedsBlueprintTableBoard(GameTestHelper h) {
        var at = new BlockPos(2, 2, 1);
        h.setBlock(at, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler = h.getBlockEntity(at);
        var quantum = recipe(h, "quantum_computing_module");
        var table = recipe(h, "blueprint_table");
        h.assertTrue(quantum.stage() == 3 && quantum.time() == 200 && quantum.energy() == 100
                        && table.stage() == 3 && table.time() == 160 && table.energy() == 100,
                "Original quantum-module or blueprint-table cost changed");
        var level = h.getLevel();
        var plate = item("steel_plate");
        var glass = new ItemStack(Items.GLASS);
        var air = ItemStack.EMPTY;
        var grid = CraftingInput.of(3, 3, List.of(air, plate, air, plate, glass, plate, air, plate, air));
        var crafted = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                .orElseThrow().value().assemble(grid, level.registryAccess());
        h.assertTrue(crafted.is(item("empty_coolant_cartridge").getItem()) && crafted.getCount() == 4,
                "Original steel-and-glass grid did not make four empty cartridges");

        var towerPos = h.absolutePos(new BlockPos(4, 2, 5));
        var back = Direction.EAST;
        var block = SinguloFabric.COOLING_TOWER_CONTROLLER;
        level.setBlockAndUpdate(towerPos, block.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var part = CoolingTower.expected(x, y, z, 7, block);
            if (part != null && part != block)
                level.setBlockAndUpdate(CoolingTower.position(towerPos, back, x, y, z), part.defaultBlockState());
        }
        var tower = (ProcessingMachine) level.getBlockEntity(towerPos);
        long batch = FluidConstants.BUCKET / 10;
        int[] step = {-2};
        int[] towerPaid = {0, 0};
        int[] paid = {0, 0};
        h.onEachTick(() -> {
            int phase = step[0];
            if (phase < 0) {
                int index = phase + 2;
                if (tower.towerHeight() == 7 && tower.energy().getAmount() == 0 && towerPaid[index] < 14) {
                    try (var tx = Transaction.openOuter()) {
                        int fe = phase == -2 ? 1786 : 20;
                        h.assertTrue(tower.energy().insert(fe, tx) == fe, "Exact tower action energy rejected");
                        tx.commit();
                    }
                    towerPaid[index]++;
                }
                return;
            }
            if (phase >= 2 || paid[phase] >= (phase == 0 ? 200 : 160)
                    || assembler.energy().getAmount() != 0) return;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(assembler.energy().insert(100, tx) == 100, "Exact action energy rejected");
                tx.commit();
            }
            paid[phase]++;
        });
        h.startSequence().thenWaitUntil(() ->
                h.assertTrue(tower.nitrogenAmount() == batch, "Formed tower did not produce its own nitrogen"))
        .thenExecute(() -> {
            h.assertTrue(towerPaid[0] == 14 && tower.energy().getAmount() == 0, "Unexpected nitrogen cost");
            tower.inventory().setItem(0, crafted.split(1));
            step[0] = -1;
        }).thenWaitUntil(() -> {
            var result = tower.inventory().getItem(tower.outputSlot());
            h.assertTrue(result.is(item("coolant_cartridge").getItem()) && result.getCount() == 1,
                    "Original cartridge did not fill at the tower");
        }).thenExecute(() -> {
            h.assertTrue(towerPaid[1] == 14 && tower.energy().getAmount() == 0 && tower.nitrogenAmount() == 0
                            && tower.inventory().getItem(0).isEmpty() && crafted.getCount() == 3,
                    "Tower did not spend exactly one empty cartridge, 100 mB nitrogen and 280 FE at height seven");
            var coolant = tower.inventory().removeItem(tower.outputSlot(), 1);
            arrange(assembler, quantum, ch -> switch (ch) {
                case 'A' -> item("entangled_element");
                case 'B' -> item("basic_circuit");
                case 'C' -> coolant;
                default -> throw new IllegalArgumentException();
            });
            step[0] = 0;
        }).thenWaitUntil(() -> {
            var result = assembler.inventory().getItem(assembler.outputSlot());
            h.assertTrue(result.is(item("quantum_computing_module").getItem()) && result.getCount() == 1,
                    "Original module did not assemble");
        }).thenExecute(() -> {
            checkSpent(h, assembler, paid[0], 200);
            var assembled = assembler.inventory().removeItem(assembler.outputSlot(), 1);
            arrange(assembler, table, ch -> switch (ch) {
                case 'A' -> item("steel_plate");
                case 'B' -> new ItemStack(Items.GLASS);
                case 'C' -> new ItemStack(Items.REDSTONE);
                case 'D' -> assembled;
                case 'E' -> item("basic_frame");
                default -> throw new IllegalArgumentException();
            });
            step[0] = 1;
        }).thenWaitUntil(() -> {
            var result = assembler.inventory().getItem(assembler.outputSlot());
            h.assertTrue(result.is(item("blueprint_table").getItem()) && result.getCount() == 1,
                    "Original blueprint table did not assemble from actual module");
        }).thenExecute(() -> {
            checkSpent(h, assembler, paid[1], 160);
            step[0] = 2;
        }).thenSucceed();
    }

    private static ProcessingMachineRecipe recipe(GameTestHelper h, String key) {
        return h.getLevel().getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r -> r.id().equals(SinguloFabric.id("precision_assembler/" + key)))
                .findFirst().orElseThrow().value();
    }

    private static ItemStack item(String key) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(key)));
    }

    private static void arrange(ProcessingMachine assembler, ProcessingMachineRecipe recipe,
            IntFunction<ItemStack> ingredient) {
        for (int i = 0; i < 21; i++) {
            int square = ProcessingStation.assemblySquare(i);
            char cell = recipe.shape().get(square / 5).charAt(square % 5);
            if (cell != ' ') assembler.inventory().setItem(i, ingredient.apply(cell));
        }
    }

    private static void checkSpent(GameTestHelper h, ProcessingMachine assembler, int paid, int expected) {
        h.assertTrue(paid == expected && assembler.energy().getAmount() == 0
                        && IntStream.range(0, 21).allMatch(i -> assembler.inventory().getItem(i).isEmpty()),
                "Precise ingredients or energy were not consumed");
    }
}
