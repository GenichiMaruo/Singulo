package io.github.genichimaruo.singulo.fabric;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** One live precision assembler and a finite inventory shared with the pressure and Nihonium lines. */
final class CompactorAssembly {
    private static final ProcessingStation STATION = ProcessingStation.PRECISION_ASSEMBLER;
    private final GameTestHelper h;
    private final BlockPos pos;
    private final Player builder;
    private final SimpleContainer stock = new SimpleContainer(24);
    private ProcessingMachine board;
    private int rate, budget, total, placed;
    final BlockPos site;
    boolean ready;
    ItemStack recoveryCoils = ItemStack.EMPTY;

    CompactorAssembly(GameTestHelper h) {
        this.h = h;
        builder = h.makeMockPlayer(GameType.SURVIVAL);
        pos = h.absolutePos(new BlockPos(29, 2, 10));
        h.getLevel().setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        board = (ProcessingMachine) h.getLevel().getBlockEntity(pos);
        board.inventory().setItem(STATION.catalystSlot(), new ItemStack(item("bose_condensate_catalyst"), 2));
        add(new ItemStack(item("steel_plate"), 64));
        add(new ItemStack(item("steel_plate"), 14));
        add(new ItemStack(Items.OBSIDIAN, 27));
        add(new ItemStack(item("basic_frame"), 16));
        add(new ItemStack(Items.GLASS, 6));
        add(new ItemStack(Items.PISTON, 2));
        add(new ItemStack(Items.COPPER_INGOT, 3));
        add(new ItemStack(item("topological_wire")));
        site = DeepSeaCollectorGameTests.collectForAssembly(h, stock);
        CompactorElectronics.start(h, this);
        h.onEachTick(() -> {
            if (budget > 0 && board.energy().getAmount() == 0) {
                AcceleratorGameTests.supply(h, pos, rate);
                budget -= rate;
                total += rate;
            }
        });

        var seq = h.startSequence();
        batch(seq, "frame_pair", 5);
        batch(seq, "frame", 6);
        batch(seq, "plate", 9);
        batch(seq, "window", 2);
        batch(seq, "vent", 3);
        seq.thenWaitUntil(() -> h.assertTrue(stock.countItem(item("superconducting_coil")) == 5,
                "Missing manufactured coils for ram and controller"));
        batch(seq, "ram", 1);
        seq.thenWaitUntil(() -> h.assertTrue(stock.countItem(VoidCollector.Kind.DEEP_SEA.product) == 2,
                "No harvested crystals for the anvil"));
        batch(seq, "anvil", 1);
        seq.thenWaitUntil(() -> h.assertTrue(stock.countItem(item("nihonium_frame")) == 1
                && stock.countItem(item("quantum_computing_module")) == 1
                && stock.countItem(item("optical_lattice_substrate")) == 2, "Missing controller inputs"));
        batch(seq, "controller", 1);
        seq.thenExecute(() -> {
            board = AcceleratorGameTests.reloadProcessor(h, pos);
            var access = h.getLevel().registryAccess();
            var magazine = board.saveWithoutMetadata(access).getCompound("magazine");
            var loaded = ItemStack.parse(access, magazine.getCompound("loaded")).orElseThrow();
            var catalyst = (PortCatalystItem) item("bose_condensate_catalyst");
            var cells = board.inventory();
            h.assertTrue(total == 3_520_000 && loaded.is(catalyst) && catalyst.data(loaded).remaining() == 12_000
                    && cells.getItem(STATION.spentSlot()).is(catalyst.spent)
                    && cells.getItem(STATION.spentSlot()).getCount() == 1
                    && cells.getItem(STATION.catalystSlot()).isEmpty() && cells.getItem(board.outputSlot()).isEmpty(),
                    "Wrong shell power, catalyst settlement or replayed controller");
            h.assertTrue(stock.countItem(item("quantum_computing_module")) == 0
                    && stock.countItem(item("optical_lattice_substrate")) == 0
                    && stock.countItem(item("superconducting_coil")) == 0, "Controller inputs replayed");
            ready = true;
        });
    }

    private static Item item(String name) { return BuiltInRegistries.ITEM.get(SinguloFabric.id(name)); }

    void add(ItemStack stack) {
        h.assertTrue(!stack.isEmpty() && stock.addItem(stack).isEmpty(), "Invalid or overflowing shell stock");
    }

    private ItemStack withdraw(Predicate<ItemStack> accepts, int count) {
        ItemStack result = ItemStack.EMPTY;
        for (int i = 0; i < stock.getContainerSize() && result.getCount() < count; i++) {
            var slot = stock.getItem(i);
            if (slot.isEmpty() || !accepts.test(slot)) continue;
            if (!result.isEmpty() && !ItemStack.isSameItemSameComponents(result, slot)) continue;
            var taken = stock.removeItem(i, count - result.getCount());
            if (result.isEmpty()) result = taken;
            else result.grow(taken.getCount());
        }
        h.assertTrue(result.getCount() == count, "Short shell stock, expected " + count + ", got " + result);
        return result;
    }

    private void batch(GameTestSequence seq, String name, int runs) {
        var id = SinguloFabric.id("precision_assembler/degenerate_compactor_" + name);
        var recipe = (ProcessingMachineRecipe) h.getLevel().getRecipeManager().byKey(id).orElseThrow().value();
        h.assertTrue(AcceleratorContainment.matchesBoard(recipe), "Wrong RC1 board " + id);
        seq.thenExecute(() -> {
            for (int cell = 0; cell < 21; cell++) {
                int square = ProcessingStation.assemblySquare(cell);
                char letter = recipe.shape().get(square / 5).charAt(square % 5);
                if (letter == ' ') continue;
                var part = recipe.ingredients().get(letter - 'A');
                board.inventory().setItem(cell, withdraw(part.ingredient()::test, runs));
            }
            rate = recipe.energy();
            budget = rate * recipe.time() * runs;
        });
        if (name.equals("anvil")) {
            seq.thenWaitUntil(() -> h.assertTrue(board.progress() == 50, "Anvil never started")).thenExecute(() -> {
                board = AcceleratorGameTests.reloadProcessor(h, pos);
                h.assertTrue(board.progress() == 50 && board.inventory().countItem(VoidCollector.Kind.DEEP_SEA.product) == 2
                        && budget + board.energy().getAmount() == 5_000, "Anvil payment or crystals lost");
            });
        }
        seq.thenWaitUntil(() -> h.assertTrue(board.inventory().getItem(board.outputSlot()).getCount()
                == recipe.result().getCount() * runs, "Unfinished batch " + id)).thenExecute(() -> {
            var cells = board.inventory();
            var made = cells.removeItem(board.outputSlot(), 64);
            h.assertTrue(made.is(recipe.result().getItem()) && budget == 0 && board.energy().getAmount() == 0
                    && board.progress() == 0 && cells.getItem(board.outputSlot()).isEmpty()
                    && java.util.stream.IntStream.range(0, 21).allMatch(i -> cells.getItem(i).isEmpty()),
                    "Unsettled shell batch " + id);
            add(made);
        });
    }

    void place(Block part, BlockPos target) {
        var stack = withdraw(s -> s.is(part.asItem()), 1);
        builder.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(target), Direction.UP, target, false);
        h.assertTrue(h.getLevel().getBlockState(target).isAir()
                && ((BlockItem) stack.getItem()).place(new BlockPlaceContext(builder, InteractionHand.MAIN_HAND, stack, hit))
                    .consumesAction() && stack.isEmpty() && h.getLevel().getBlockState(target).is(part),
                "Failed to place manufactured " + part + " at " + target);
        placed++;
    }

    void finish(BlockPos anvil) {
        place(DegenerateCompactor.anvil, anvil);
        withdraw(s -> s.is(DegenerateCompactor.frame.asItem()), 3);
        withdraw(s -> s.is(DegenerateCompactor.plate.asItem()), 1);
        h.assertTrue(placed == 98 && stock.isEmpty() && board.inventory().getItem(board.outputSlot()).isEmpty(),
                "Shell placement, surplus or duplicate assembly");
        System.out.println("SINGULO_COMPACTOR_PARTS_OK boards=8 frames=64 plates=36 placed=98 surplus=3+1"
                + " FE=3520000 Bose=60000 left=12000 spent=1 anvilSaved=50 missing=blocked");
    }
}
