package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.supply;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.take;
import static io.github.genichimaruo.singulo.fabric.TimeCrystalIncubator.CATALYST;
import static io.github.genichimaruo.singulo.fabric.TimeCrystalIncubator.OUTPUT;
import static io.github.genichimaruo.singulo.fabric.VesselAssemblyGameTests.arrange;
import static io.github.genichimaruo.singulo.fabric.VesselAssemblyGameTests.recipe;

/** RC1 default rates. The independent worn-seed control and the Culture encounter use the same machines. */
final class TimeCrystalSupply {
    private static final ProcessingStation ASSEMBLER = ProcessingStation.PRECISION_ASSEMBLER;
    private final GameTestHelper h;
    private final ServerLevel world;
    private final BlockPos bench, vat;
    private final BiFunction<String, Integer, ItemStack> materials;
    private BlockPos press;
    private ProcessingMachine board;
    private TimeCrystalIncubator.Controller incubator;
    private int boardFE, vatFE, pressFE;
    private ItemStack modules, nucleus;

    TimeCrystalSupply(GameTestHelper h) {
        this(h, (id, count) -> item(id).copyWithCount(count));
    }

    TimeCrystalSupply(GameTestHelper h, BiFunction<String, Integer, ItemStack> materials) {
        this.materials = materials;
        this.h = h;
        world = h.getLevel();
        bench = h.absolutePos(new BlockPos(3, 2, 3));
        vat = bench.east(2);
        world.setBlockAndUpdate(bench, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        board = (ProcessingMachine) world.getBlockEntity(bench);
        h.onEachTick(this::power);
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)));
    }

    private void power() {
        if (boardFE > 0 && board.energy().getAmount() == 0) {
            int n = Math.min(boardFE, 100_000);
            supply(h, bench, n);
            boardFE -= n;
        }
        if (vatFE > 0 && incubator.power().getAmount() == 0) {
            int n = Math.min(vatFE, 300_000);
            supply(h, vat, n);
            vatFE -= n;
        }
        if (pressFE > 0 && ((DegenerateCompactor) world.getBlockEntity(press)).powerPort().getAmount() == 0) {
            supply(h, press, 100_000);
            pressFE -= 100_000;
        }
    }

    private void charge(int expected) {
        var saved = board.saveWithoutMetadata(world.registryAccess());
        var loaded = ItemStack.parseOptional(world.registryAccess(), saved.getCompound("magazine").getCompound("loaded"));
        h.assertTrue(loaded.is(item("time_crystal_catalyst").getItem())
                && ((PortCatalystItem) loaded.getItem()).data(loaded).remaining() == expected, "Time crystal payment");
    }

    private void checkBoard(String product, int count) {
        var grid = board.inventory();
        h.assertTrue(EntanglementSynthesizer.matches(grid.getItem(board.outputSlot()), product, count)
                && boardFE == 0 && board.energy().getAmount() == 0
                && java.util.stream.IntStream.range(0, 21).allMatch(i -> grid.getItem(i).isEmpty()), "Incomplete " + product);
    }

    void run() {
        press = AcceleratorGameTests.compactorShell(h, Direction.SOUTH, null);
        pressFE = 4_000_000;
        var compact = (DegenerateCompactor) world.getBlockEntity(press);
        compact.slots.setItem(0, item("compressed_block_2").copyWithCount(6));
        compact.slots.setItem(1, item("pressure_crystal"));
        var seq = h.startSequence();
        assembleIncubator(seq, () -> item("degenerate_nucleus"));
        restoreAndGrow(seq, () -> worn(1), new UsesData(0, 6, 1));
        makeModules(seq);
        reconstruct(seq);
        assembleStation(seq, new SimpleContainer(1), 13_500);
        seq.thenExecute(() -> System.out.println("SINGULO_CRYSTAL_SUPPLY_OK incubator_FE=4000000 repair_FE=24000000 wear=1 uses=6"
                + " growth_FE=288000000 precursor_FE=4000000 modules=4 module_FE=400000 nucleus=1 nucleus_FE=90000000"
                + " catalyst_left=13500 modules_left=2 encapsulator=1 board_FE=18000000 reload=4")).thenSucceed();
    }

    SimpleContainer fromVault(GameTestSequence seq, Supplier<ItemStack> claim, Supplier<ItemStack> withdraw) {
        assembleIncubator(seq, withdraw);
        restoreAndGrow(seq, () -> {
            var seed = claim.get();
            h.assertTrue(seed.getCount() == 1 && seed.is(item("degraded_time_crystal_seed").getItem())
                    && seed.getComponentsPatch().isEmpty(), "Expected one original unmodified vault seed");
            return seed;
        }, new UsesData(0, 8, 0));
        makeModules(seq);
        var assembled = new SimpleContainer(1);
        // A second direct drop replaces reconstruction, saving 4,500 time-crystal uses.
        seq.thenExecute(() -> nucleus = withdraw.get());
        assembleStation(seq, assembled, 18_000);
        seq.thenExecute(() -> {
            var original = incubator.inventory().getItem(0);
            h.assertTrue(original.is(item("time_crystal_seed").getItem()) && original.getCount() == 1
                    && new UsesData(1, 8, 0).equals(original.get(SinguloFabric.USES)),
                    "Vault seed did not retain seven uses");
            System.out.println("SINGULO_CULTURE_BOARDS_OK incubator_FE=4000000 restore_FE=24000000 growth_FE=288000000"
                    + " module_FE=400000 modules_left=2 catalyst_left=18000 encapsulator_FE=18000000");
        });
        return assembled;
    }

    private void assembleIncubator(GameTestSequence seq, Supplier<ItemStack> bootstrap) {
        var grid = board.inventory();
        seq.thenExecute(() -> {
            arrange(board, recipe(h, "precision_assembler/time_crystal_incubator"), ch -> switch (ch) {
                case 'A' -> item("nihonium_frame");
                case 'B' -> materials.apply("optical_lattice_substrate", 1);
                case 'C' -> materials.apply("entangled_element", 1);
                case 'D' -> materials.apply("superconducting_coil", 1);
                case 'E' -> new ItemStack(Items.CLOCK);
                case 'F' -> ItemStack.EMPTY;
                default -> throw new IllegalStateException("Incubator shape");
            });
            grid.setItem(ASSEMBLER.catalystSlot(), materials.apply("bose_condensate_catalyst", 1));
            boardFE = 4_000_000;
        }).thenIdle(6).thenExecute(() -> {
            h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 100_000, "Missing bootstrap nucleus charged");
            grid.setItem(15, bootstrap.get());
        }).thenWaitUntil(() -> checkBoard("time_crystal_incubator", 1)).thenExecute(() -> {
            var made = take(h, bench, item("time_crystal_incubator").getItem());
            h.assertTrue(grid.removeItem(ASSEMBLER.spentSlot(), 1).is(item("spent_bose_condensate_catalyst").getItem())
                    && grid.isEmpty(), "Incubator board charge or residue");
            h.assertTrue(world.isEmptyBlock(vat)
                    && world.setBlockAndUpdate(vat, ((BlockItem) made.getItem()).getBlock().defaultBlockState()), "Incubator placement");
            made.shrink(1);
            incubator = (TimeCrystalIncubator.Controller) world.getBlockEntity(vat);
        });
    }

    private static ItemStack worn(int repairs) {
        var stack = item("degraded_time_crystal_seed");
        stack.set(SinguloFabric.USES, new UsesData(0, 0, repairs));
        return stack;
    }

    private void restoreAndGrow(GameTestSequence seq, Supplier<ItemStack> source, UsesData restored) {
        seq.thenExecute(() -> {
            var slots = incubator.inventory();
            slots.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 4));
            slots.setItem(1, materials.apply("entangled_element", 1));
            slots.setItem(3, worn(4));
            slots.setItem(CATALYST, materials.apply("bose_condensate_catalyst", 1));
            vatFE = 24_000_000 - 1;
        }).thenIdle(6).thenExecute(() -> {
            h.assertTrue(incubator.progress() == 0 && incubator.power().getAmount() == 300_000
                    && ItemStack.matches(incubator.inventory().removeItem(3, 1), worn(4)), "Over-worn seed accepted");
            incubator.inventory().setItem(3, source.get());
        }).thenWaitUntil(() -> h.assertTrue(vatFE == 0 && incubator.progress() == 2399
                && incubator.power().getAmount() == 0, "Restoration did not stop one FE short")).thenExecute(() -> {
            var saved = incubator.saveWithoutMetadata(world.registryAccess());
            h.assertTrue(saved.getInt("restoration_credit") == 9999 && incubator.inventory().getItem(OUTPUT).isEmpty()
                    && incubator.inventory().getItem(0).getCount() == 4, "Premature restoration");
            world.removeBlockEntity(vat);
            var state = world.getBlockState(vat);
            incubator = (TimeCrystalIncubator.Controller) ((TimeCrystalIncubator) state.getBlock()).newBlockEntity(vat, state);
            world.setBlockEntity(incubator);
            incubator.loadWithComponents(saved, world.registryAccess());
            vatFE = 1;
        }).thenWaitUntil(() -> h.assertTrue(incubator.inventory().getItem(OUTPUT).is(item("time_crystal_seed").getItem()),
                "Missing restored seed")).thenExecute(() -> {
            // A restored seed is a distinct transfer variant. Predict it independently of the output slot.
            var expected = item("time_crystal_seed");
            expected.set(SinguloFabric.USES, restored);
            var seed = take(h, vat, ItemVariant.of(expected));
            h.assertTrue(restored.equals(seed.get(SinguloFabric.USES))
                    && incubator.inventory().isEmpty() && incubator.power().getAmount() == 0, "Seed wear or inputs");
            incubator.inventory().setItem(0, seed);
        }).thenWaitUntil(() -> h.assertTrue(incubator.inventory().getItem(OUTPUT).is(item("spent_bose_condensate_catalyst").getItem()),
                "Restoration casing")).thenExecute(() -> {
            take(h, vat, item("spent_bose_condensate_catalyst").getItem());
            var slots = incubator.inventory();
            slots.setItem(1, new ItemStack(Items.ECHO_SHARD));
            slots.setItem(2, materials.apply("entangled_element", 2));
            slots.setItem(3, materials.apply("phase_sync_plate", 1));
            slots.setItem(CATALYST, materials.apply("bose_condensate_catalyst", 1));
            vatFE = 288_000_000;
        }).thenWaitUntil(() -> h.assertTrue(incubator.inventory().getItem(OUTPUT).is(item("time_crystal_catalyst").getItem()),
                "Missing grown catalyst")).thenExecute(() -> {
            var catalyst = take(h, vat, item("time_crystal_catalyst").getItem());
            h.assertTrue(vatFE == 0 && incubator.power().getAmount() == 0 && incubator.underpoweredTicks() == 0
                    && ((PortCatalystItem) catalyst.getItem()).data(catalyst).remaining() == 54_000
                    && new UsesData(1, restored.max(), restored.repairs()).equals(incubator.inventory().getItem(0).get(SinguloFabric.USES)),
                    "Growth cost, lifespan or seed");
            board.inventory().setItem(ASSEMBLER.catalystSlot(), catalyst);
        }).thenWaitUntil(() -> h.assertTrue(incubator.inventory().getItem(OUTPUT).is(item("spent_bose_condensate_catalyst").getItem()),
                "Growth casing")).thenExecute(() -> take(h, vat, item("spent_bose_condensate_catalyst").getItem()));
    }

    private void makeModules(GameTestSequence seq) {
        seq.thenExecute(() -> {
            arrange(board, recipe(h, "precision_assembler/time_crystal_module"), ch -> switch (ch) {
                case 'B' -> materials.apply("optical_lattice_substrate", 1);
                case 'C' -> item("steel_plate");
                default -> throw new IllegalStateException("Module shape");
            });
            boardFE = 400_000;
        }).thenWaitUntil(() -> checkBoard("time_crystal_module", 4)).thenExecute(() -> {
            modules = board.inventory().removeItem(board.outputSlot(), 4);
            charge(18_000);
        });
    }

    private void reconstruct(GameTestSequence seq) {
        seq.thenExecute(() -> {
            var precursor = take(h, press, item("degenerate_precursor").getItem());
            var compact = (DegenerateCompactor) world.getBlockEntity(press);
            h.assertTrue(pressFE == 0 && compact.slots.isEmpty() && compact.powerPort().getAmount() == 0, "Precursor stock");
            arrange(board, recipe(h, "precision_assembler/degenerate_nucleus_reconstructed"), ch -> switch (ch) {
                case 'A' -> precursor;
                case 'B' -> materials.apply("phase_sync_plate", 1);
                case 'C' -> materials.apply("quantum_computing_module", 1);
                default -> throw new IllegalStateException("Nucleus shape");
            });
            boardFE = 90_000_000 - 1;
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 1799 && board.energy().getAmount() == 49_999,
                "Reconstruction final tick")).thenExecute(() -> {
            board = AcceleratorGameTests.reloadProcessor(h, bench);
            charge(18_000);
            h.assertTrue(boardFE == 0 && board.inventory().getItem(board.outputSlot()).isEmpty()
                    && board.inventory().getItem(10).is(item("degenerate_precursor").getItem()), "Early nucleus");
            supply(h, bench, 1);
        }).thenWaitUntil(() -> checkBoard("degenerate_nucleus", 1)).thenExecute(() -> {
            nucleus = take(h, bench, item("degenerate_nucleus").getItem());
            charge(13_500);
        });
    }

    private void assembleStation(GameTestSequence seq, SimpleContainer assembled, int remaining) {
        seq.thenExecute(() -> {
            arrange(board, recipe(h, "precision_assembler/singularity_encapsulator"), ch -> switch (ch) {
                case 'A' -> item("nihonium_frame");
                case 'B' -> item("exotic_matter");
                case 'C' -> materials.apply("quantum_computing_module", 1);
                case 'D' -> modules.split(1);
                case 'E' -> item("reactor_shell");
                case 'F' -> ItemStack.EMPTY;
                default -> throw new IllegalStateException("Encapsulator shape");
            });
            boardFE = 100_000;
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(board.energy().getAmount() == 100_000 && board.progress() == 0, "Missing second nucleus charged");
            board.inventory().setItem(5, nucleus.split(1));
            h.assertTrue(nucleus.isEmpty(), "Unexpected nucleus stack");
            boardFE = 17_899_999;
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 179 && board.energy().getAmount() == 99_999,
                "Last encapsulator payment")).thenExecute(() -> {
            board = AcceleratorGameTests.reloadProcessor(h, bench);
            charge(remaining);
            h.assertTrue(boardFE == 0 && board.progress() == 179 && board.energy().getAmount() == 99_999
                    && board.inventory().getItem(board.outputSlot()).isEmpty()
                    && board.inventory().getItem(5).is(item("degenerate_nucleus").getItem()), "Early encapsulator");
            supply(h, bench, 1);
        }).thenWaitUntil(() -> checkBoard("singularity_encapsulator", 1)).thenExecute(() -> {
            assembled.setItem(0, take(h, bench, VesselAssembly.ENCAPSULATOR.asItem()));
            board = AcceleratorGameTests.reloadProcessor(h, bench);
            charge(remaining);
            h.assertTrue(modules.getCount() == 2 && board.inventory().isEmpty() && incubator.pendingReturns() == 0,
                    "Encapsulator or catalyst replay");
        });
    }
}
