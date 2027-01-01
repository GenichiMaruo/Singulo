package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import team.reborn.energy.api.EnergyStorage;

public final class QuantumKeyGameTests implements FabricGameTest {
    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id))); }

    private static void feed(GameTestHelper h, EnergyStorage power) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(power.insert(2000, tx) == 2000, "Did not accept the original quantum-key working tick");
            tx.commit();
        }
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 265)
    public void originalQuantumKeyUsesExactBoardAndCryogenicParts(GameTestHelper h) {
        var pos = new BlockPos(3, 2, 3);
        h.setBlock(pos, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine machine = h.getBlockEntity(pos);
        var level = h.getLevel();
        var port = EnergyStorage.SIDED.find(level, h.absolutePos(pos), Direction.DOWN);
        h.assertTrue(port != null, "Original power intake was unavailable");
        var board = machine.inventory();
        var original = level.getRecipeManager().getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r -> r.id().equals(SinguloFabric.id("precision_assembler/quantum_key"))).findFirst().orElseThrow().value();
        h.assertTrue(original.stage() == 3 && original.time() == 200 && original.energy() == 2000,
                "Key's original stage, processing time or FE was changed");
        board.setItem(5, item("entangled_element"));   // Incorrect cell; should be the left A.
        board.setItem(6, item("entangled_element"));
        board.setItem(9, item("cold_atoms"));
        board.setItem(10, item("data_card_quantum_fragment"));
        board.setItem(11, item("cold_atoms"));
        feed(h, port);
        boolean[] enabled = {false};
        int[] paid = {1};
        h.onEachTick(() -> {
            if (enabled[0] && board.getItem(machine.outputSlot()).isEmpty() && machine.energy().getAmount() == 0) {
                feed(h, port);
                paid[0]++;
            }
        });
        h.startSequence().thenIdle(5).thenExecute(() -> {
            h.assertTrue(machine.progress() == 0 && machine.energy().getAmount() == 2000 && board.getItem(machine.outputSlot()).isEmpty(),
                    "A misplaced genuine component started the original shaped assembly");
            board.setItem(4, board.removeItem(5, 1));
            enabled[0] = true;
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(board.getItem(machine.outputSlot()), "quantum_key", 1),
                "Original powered stage-three Quantum Key did not finish"))
          .thenExecute(() -> {
            h.assertTrue(paid[0] == 200 && machine.energy().getAmount() == 0
                    && java.util.stream.IntStream.range(0, machine.outputSlot()).allMatch(i -> board.getItem(i).isEmpty()),
                    "Board did not consume the original two entangled elements, two cold atoms and one quantum card at 200×2000FE");
        }).thenSucceed();
    }
}
