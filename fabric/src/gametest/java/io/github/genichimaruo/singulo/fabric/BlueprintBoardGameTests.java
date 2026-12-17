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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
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
        assembleConstructionBoard(h, false);
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 685)
    public void originalCoolantAndLightningFeedConstructionScanner(GameTestHelper h) {
        assembleConstructionBoard(h, true);
    }

    private static void assembleConstructionBoard(GameTestHelper h, boolean scanner) {
        var at = new BlockPos(2, 2, 1);
        h.setBlock(at, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler = h.getBlockEntity(at);
        var quantum = recipe(h, "quantum_computing_module");
        var resultId = scanner ? "construction_scanner" : "blueprint_table";
        var destination = recipe(h, resultId);
        int destinationTicks = scanner ? 200 : 160;
        h.assertTrue(quantum.stage() == 3 && quantum.time() == 200 && quantum.energy() == 100
                        && destination.stage() == 3 && destination.time() == destinationTicks && destination.energy() == 100,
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
        ProcessingMachine laser;
        if (scanner) {
            var sand = h.absolutePos(new BlockPos(1, 2, 3));
            level.setBlockAndUpdate(sand, Blocks.RED_SAND.defaultBlockState());
            level.setBlockAndUpdate(sand.above(), Blocks.LIGHTNING_ROD.defaultBlockState());
            OpticalSubstrateGameTests.strike(h, sand.above(2));
            h.assertTrue(level.getBlockState(sand).is(BuiltInRegistries.BLOCK.get(SinguloFabric.id("fulgurite_block"))),
                    "Lightning did not turn ordinary red sand into Fulgurite");
            h.assertTrue(level.destroyBlock(sand, true), "Fulgurite could not be harvested");
            var chunks = level.getEntitiesOfClass(ItemEntity.class, new AABB(sand).inflate(1),
                    drop -> drop.getItem().is(item("fulgurite").getItem()));
            h.assertTrue(chunks.size() == 1 && chunks.getFirst().getItem().getCount() >= 2,
                    "Ordinary Fulgurite loot not found");
            var optics = new BlockPos(1, 2, 1);
            h.setBlock(optics, BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")));
            laser = h.getBlockEntity(optics);
            laser.inventory().setItem(0, chunks.getFirst().getItem().split(1));
            laser.inventory().setItem(1, new ItemStack(Items.QUARTZ));
            laser.inventory().setItem(2, item("entangled_element"));
        } else laser = null;

        long batch = FluidConstants.BUCKET / 10;
        int[] step = {-2};
        int[] towerPaid = {0, 0};
        int[] paid = {0, 0};
        int[] opticalPaid = {0};
        h.onEachTick(() -> {
            if (laser != null && opticalPaid[0] < 400 && laser.energy().getAmount() == 0) {
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(laser.energy().insert(4000, tx) == 4000, "Exact Laser Cooler power rejected");
                    tx.commit();
                }
                opticalPaid[0]++;
            }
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
            if (phase >= 2 || paid[phase] >= (phase == 0 ? 200 : destinationTicks)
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
        }).thenWaitUntil(() -> {
            if (laser != null) {
                h.assertTrue(EntanglementSynthesizer.matches(laser.inventory().getItem(laser.outputSlot()),
                        "optical_lattice_substrate", 2), "Fulgurite did not become two original substrates");
            }
        }).thenExecute(() -> {
            checkSpent(h, assembler, paid[0], 200);
            var assembled = assembler.inventory().removeItem(assembler.outputSlot(), 1);
            if (laser != null) {
                h.assertTrue(opticalPaid[0] == 400 && laser.energy().getAmount() == 0
                        && IntStream.range(0, 4).allMatch(i -> laser.inventory().getItem(i).isEmpty()),
                        "Laser Cooler did not spend exactly its inputs and energy");
                var substrate = laser.inventory().removeItem(laser.outputSlot(), 1);
                arrange(assembler, destination, ch -> switch (ch) {
                    case 'A' -> new ItemStack(Items.GLASS);
                    case 'B' -> substrate;
                    case 'C' -> new ItemStack(Items.REDSTONE);
                    case 'D' -> assembled;
                    case 'E' -> item("steel_plate");
                    case 'F' -> item("basic_frame");
                    default -> throw new IllegalArgumentException();
                });
            } else arrange(assembler, destination, ch -> switch (ch) {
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
            h.assertTrue(result.is(item(resultId).getItem()) && result.getCount() == 1,
                    "Construction board did not assemble from its genuine precursors");
        }).thenExecute(() -> {
            checkSpent(h, assembler, paid[1], destinationTicks);
            if (laser != null) h.assertTrue(laser.inventory().getItem(laser.outputSlot()).getCount() == 1,
                    "Fabrication consumed the unused second substrate");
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
