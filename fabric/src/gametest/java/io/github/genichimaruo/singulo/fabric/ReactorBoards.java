package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.reloadProcessor;
import static io.github.genichimaruo.singulo.fabric.AcceleratorGameTests.supply;
import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.arrange;
import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;
import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.recipe;

import com.mojang.serialization.JsonOps;
import java.util.List;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Reuse the frame assembler, its catalyst magazine and the compactor's actual shell stock. */
final class ReactorBoards {
    private final GameTestHelper h;
    private final SimpleContainer shells;
    private ProcessingMachine board;
    private int budget, delivered;
    private ItemStack fields, modules;
    ItemStack drives, stabilizers, controller;

    ReactorBoards(GameTestHelper h, ProcessingMachine board, SimpleContainer shells) {
        this.h = h;
        this.board = board;
        this.shells = shells;
        h.onEachTick(() -> {
            if (budget > 0 && this.board.energy().getAmount() == 0) {
                int offer = Math.min(100_000, budget);
                supply(h, this.board.getBlockPos(), offer);
                delivered += offer;
                budget -= offer;
            }
        });
    }

    private void checkRecipes() {
        var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
        var ops = h.getLevel().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        for (var name : List.of("reactor_core_controller", "reactor_gyro_drive", "reactor_stabilizer")) {
            var r = recipe(h, name);
            var json = codec.encodeStart(ops, r).getOrThrow().getAsJsonObject();
            h.assertTrue(AcceleratorContainment.matchesBoard(r) && codec.parse(ops, json).result().isPresent(), name);
            switch (name) {
                case "reactor_core_controller" -> json.addProperty("energy", 100); // old generated price
                case "reactor_gyro_drive" -> json.getAsJsonArray("ingredients").get(5).getAsJsonObject()
                        .addProperty("uses", 1124);
                case "reactor_stabilizer" -> json.addProperty("stage", 2);
            }
            h.assertTrue(codec.parse(ops, json).error().isPresent(), "Changed board admitted " + name);
        }
    }

    private void charge(int remaining) {
        var access = h.getLevel().registryAccess();
        var magazine = board.saveWithoutMetadata(access).getCompound("magazine");
        var loaded = ItemStack.parseOptional(access, magazine.getCompound("loaded"));
        h.assertTrue(loaded.is(item("time_crystal_catalyst").getItem())
                && ((PortCatalystItem) loaded.getItem()).data(loaded).remaining() == remaining, "Wrong catalyst debit");
    }

    private void finished(String name, int count) {
        h.assertTrue(EntanglementSynthesizer.matches(board.inventory().getItem(board.outputSlot()), name, count)
                && budget == 0 && board.energy().getAmount() == 0, "Incomplete assembly " + name);
    }

    private ItemStack collect(int count) {
        var stack = board.inventory().removeItem(board.outputSlot(), count);
        h.assertTrue(stack.getCount() == count && board.inventory().isEmpty(), "Unspent stock or duplicate board");
        return stack;
    }

    void assemble(GameTestSequence seq, SimpleContainer frames, SimpleContainer plates) {
        seq.thenExecute(() -> {
            checkRecipes();
            arrange(board, recipe(h, "reactor_gyro_drive"), ch -> switch (ch) {
                case 'A' -> plates.removeItem(0, 6);
                case 'B' -> item("meteoric_iron_ingot").copyWithCount(6);
                case 'C' -> item("superconducting_coil").copyWithCount(6);
                case 'D' -> item("entangled_element").copyWithCount(6);
                case 'E' -> shells.removeItem(0, 6);
                default -> throw new IllegalStateException("Drive board");
            });
            budget = 108_000;
        }).thenIdle(3).thenExecute(() -> {
            h.assertTrue(plates.isEmpty() && board.progress() == 0 && board.energy().getAmount() == 100_000
                    && board.inventory().getItem(board.outputSlot()).isEmpty(), "Drive ran without catalyst");
            board.inventory().setItem(ProcessingStation.PRECISION_ASSEMBLER.catalystSlot(), item("time_crystal_catalyst"));
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 90, "First drive charge")).thenExecute(() -> {
            board = reloadProcessor(h, board.getBlockPos());
            h.assertTrue(board.progress() == 90 && board.energy().getAmount() == 91_000, "Paid drive lost on reload");
            charge(54_000);
        }).thenWaitUntil(() -> finished("reactor_gyro_drive", 6)).thenExecute(() -> {
            drives = collect(6);
            charge(47_250);
            arrange(board, recipe(h, "reactor_stabilizer"), ch -> switch (ch) {
                case 'A' -> shells.removeItem(0, 12);
                case 'B' -> item("superconducting_coil").copyWithCount(12);
                case 'C' -> item("entangled_element").copyWithCount(12);
                case 'D' -> new ItemStack(Items.GOLD_NUGGET, 12);
                case 'E' -> item("white_ceramic_composite").copyWithCount(12);
                case 'F' -> item("cold_atoms").copyWithCount(12);
                default -> throw new IllegalStateException("Stabilizer board");
            });
            budget = 216_000;
        }).thenWaitUntil(() -> finished("reactor_stabilizer", 12)).thenExecute(() -> {
            stabilizers = collect(12);
            charge(47_250);
            arrange(board, recipe(h, "gravity_field_stabilizer"), ch -> switch (ch) {
                case 'A' -> item("exotic_matter").copyWithCount(2);
                case 'B' -> item("optical_lattice_substrate").copyWithCount(2);
                case 'C' -> item("void_dust").copyWithCount(2);
                case 'D' -> item("cold_atoms").copyWithCount(2);
                default -> throw new IllegalStateException("Gravity board");
            });
            budget = 80_000;
        }).thenWaitUntil(() -> finished("gravity_field_stabilizer", 2)).thenExecute(() -> {
            fields = collect(2);
            arrange(board, recipe(h, "time_crystal_module"), ch -> switch (ch) {
                case 'B' -> item("optical_lattice_substrate");
                case 'C' -> item("steel_plate");
                default -> throw new IllegalStateException("Module board");
            });
            budget = 400_000;
        }).thenWaitUntil(() -> finished("time_crystal_module", 4)).thenExecute(() -> {
            modules = collect(4);
            charge(11_250);
            arrange(board, recipe(h, "reactor_core_controller"), ch -> switch (ch) {
                case 'A' -> frames.removeItem(0, 1);
                case 'B' -> item("quantum_computing_module");
                case 'C' -> modules.split(1);
                case 'D' -> fields.split(1);
                case 'E' -> shells.removeItem(0, 1);
                default -> throw new IllegalStateException("Controller board");
            });
            h.assertTrue(frames.isEmpty() && modules.isEmpty() && fields.isEmpty(), "Controller left intermediates");
            budget = 17_999_999;
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 179 && board.energy().getAmount() == 99_999,
                "Last controller FE")).thenExecute(() -> {
            board = reloadProcessor(h, board.getBlockPos());
            h.assertTrue(budget == 0 && board.inventory().getItem(board.outputSlot()).isEmpty()
                    && board.progress() == 179 && board.energy().getAmount() == 99_999, "Controller payment lost");
            // A partially filled buffer cannot take the normal empty-buffer top-up.
            supply(h, board.getBlockPos(), 1);
            delivered++;
        }).thenWaitUntil(() -> finished("reactor_core_controller", 1)).thenExecute(() -> {
            controller = collect(1);
            board = reloadProcessor(h, board.getBlockPos());
            charge(11_250);
            h.assertTrue(delivered == 18_804_000 && board.inventory().isEmpty() && board.progress() == 0
                    && board.energy().getAmount() == 0, "Replayed board or wrong FE");
        });
    }
}
