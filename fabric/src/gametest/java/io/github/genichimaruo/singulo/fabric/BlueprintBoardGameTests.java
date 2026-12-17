package io.github.genichimaruo.singulo.fabric;
import io.github.genichimaruo.singulo.item.SinguloItem;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.IntFunction;
import java.util.stream.IntStream;

public final class BlueprintBoardGameTests implements ModInitializer, FabricGameTest {
    @Override
    public void onInitialize() {
        for (String id : new String[]{"quantum_computing_module", "coolant_cartridge"}) {
            Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id),
                    new SinguloItem(new Item.Properties(), 3, false));
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 395)
    public void originalQuantumModuleFeedsBlueprintTableBoard(GameTestHelper h) {
        var at = new BlockPos(2, 2, 1);
        h.setBlock(at, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler = h.getBlockEntity(at);
        var quantum = recipe(h, "quantum_computing_module");
        var table = recipe(h, "blueprint_table");
        h.assertTrue(quantum.stage() == 3 && quantum.time() == 200 && quantum.energy() == 100
                        && table.stage() == 3 && table.time() == 160 && table.energy() == 100,
                "Original quantum-module or blueprint-table cost changed");
        arrange(assembler, quantum, ch -> switch (ch) {
            case 'A' -> item("entangled_element");
            case 'B' -> item("basic_circuit");
            case 'C' -> item("coolant_cartridge");
            default -> throw new IllegalArgumentException();
        });
        int[] step = {0};
        int[] paid = {0, 0};
        h.onEachTick(() -> {
            int phase = step[0];
            if (phase >= 2 || paid[phase] >= (phase == 0 ? 200 : 160)
                    || assembler.energy().getAmount() != 0) return;
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(assembler.energy().insert(100, tx) == 100, "Exact action energy rejected");
                tx.commit();
            }
            paid[phase]++;
        });
        h.startSequence().thenWaitUntil(() -> {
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
