package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;
import static io.github.genichimaruo.singulo.fabric.EntanglementSynthesizer.matches;

import io.github.genichimaruo.singulo.item.UsesData;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Two parallel production lines from one actual encounter. Only the three reward stacks cross the arena boundary. */
public final class RecoveredColdChain {
    private static final long MB = FluidConstants.BUCKET / 1000;
    private final GameTestHelper h;
    private ProcessingMachine board, laser, archive, synth;
    private ItemStack worn, card;
    private int boardTicks, laserTicks, archiveTicks, synthTicks, paid;

    public RecoveredColdChain(GameTestHelper h) {
        this.h = h;
        h.onEachTick(() -> {
            if (boardTicks > 0 && pay(board, 2000)) boardTicks--;
            if (laserTicks > 0 && pay(laser, 4000)) laserTicks--;
            if (archiveTicks > 0 && pay(archive, 40)) archiveTicks--;
            if (synthTicks > 0 && pay(synth, 4000)) synthTicks--;
        });
    }

    private boolean pay(ProcessingMachine machine, int fe) {
        if (machine.energy().getAmount() != 0) return false;
        AcceleratorGameTests.supply(h, machine.getBlockPos(), fe);
        paid += fe;
        return true;
    }

    private ProcessingMachine place(String id, int x) {
        var pos = new BlockPos(x, 2, 1);
        h.setBlock(pos, BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id(id)).orElseThrow());
        return h.getBlockEntity(pos);
    }

    private void fill(ProcessingMachine machine, Fluid fluid, int amount) {
        var port = FluidStorage.SIDED.find(h.getLevel(), machine.getBlockPos(), Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port != null && port.insert(FluidVariant.of(fluid), amount * MB, tx) == amount * MB,
                    "Coolant transfer failed");
            tx.commit();
        }
    }

    public void load(ItemStack core, ItemStack trap, ItemStack original) {
        h.assertTrue(matches(trap, "degraded_cold_atom_trap", 1) && !trap.has(SinguloFabric.USES)
                && matches(original, "quantum_data_fragment", 1) && !original.has(SinguloFabric.USES),
                "Expected untouched cache originals");
        worn = trap;
        board = place("precision_assembler", 1);
        CosmicMuonGameTests.loadCoolerBoard(h, board, core, item("muon_catalyst"), item("superconducting_coil"));
        boardTicks = 240;
        archive = place("archive_terminal", 3);
        archive.inventory().setItem(0, original);
        archive.inventory().setItem(1, item("blank_data_card").copyWithCount(2));
        // At 399 consumed ticks the first card already occupies the output. Reserve the final payment.
        archiveTicks = 399;
    }

    private ItemStack pull(ProcessingMachine machine, String id, int count) {
        var stack = machine.inventory().removeItem(machine.outputSlot(), 64);
        h.assertTrue(matches(stack, id, count) && machine.energy().getAmount() == 0 && machine.progress() == 0,
                "Wrong output or unpaid work for " + id);
        return stack;
    }

    private void installCooler() {
        var made = pull(board, "laser_cooler", 1);
        var spent = board.inventory().removeItem(ProcessingStation.PRECISION_ASSEMBLER.spentSlot(), 64);
        var catalyst = (PortCatalystItem) item("muon_catalyst").getItem();
        h.assertTrue(spent.is(catalyst.spent) && spent.getCount() == 1 && board.inventory().isEmpty(),
                "Cooler did not settle its board and full catalyst");
        var pos = h.absolutePos(new BlockPos(5, 2, 1));
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, made);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        h.assertTrue(h.getLevel().getBlockState(pos).isAir() && made.getItem() instanceof BlockItem block
                && block.place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, made, hit)).consumesAction()
                && made.isEmpty(), "Could not place the assembled cooler");
        laser = (ProcessingMachine) h.getLevel().getBlockEntity(pos);
        laser.inventory().setItem(0, worn);
        laser.inventory().setItem(1, item("steel_plate").copyWithCount(2));
        laser.inventory().setItem(2, new ItemStack(Items.DIAMOND));
        fill(laser, LaserCooler.LIQUID_HELIUM, 50);
        laserTicks = 300;
    }

    private void pair() {
        var cards = pull(archive, "data_card_quantum_fragment", 2);
        archive = AcceleratorGameTests.reloadProcessor(h, archive.getBlockPos());
        var retained = archive.inventory().removeItem(0, 64);
        h.assertTrue(matches(retained, "quantum_data_fragment", 1)
                && new UsesData(2, 16, 0).equals(retained.get(SinguloFabric.USES)) && archive.inventory().isEmpty(),
                "Archive replayed a card or lost the original");
        synth = place("entanglement_synthesizer", 7);
        var cells = synth.inventory();
        cells.setItem(0, new ItemStack(Items.QUARTZ, 2));
        cells.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 2));
        cells.setItem(2, new ItemStack(Items.DIAMOND));
        cells.setItem(3, item("superconducting_wire"));
        cells.setItem(4, cards.split(1));
        card = cards;
        fill(synth, SinguloFabric.NITROGEN, 10);
        synthTicks = 600;
    }

    private void cool() {
        var restored = pull(laser, "cold_atom_trap", 1);
        h.assertTrue(new UsesData(0, 32, 0).equals(restored.get(SinguloFabric.USES))
                && laser.inventory().isEmpty() && laser.heliumAmount() == 0, "First repair lost life or duplicated materials");
        laser.inventory().setItem(0, restored);
        laser.inventory().setItem(1, item("stardust"));
        laser.inventory().setItem(2, new ItemStack(Items.QUARTZ));
        fill(laser, LaserCooler.LIQUID_HELIUM, 10);
        laserTicks = 200;
    }

    private void key() {
        var atoms = pull(laser, "cold_atoms", 2);
        var pair = pull(synth, "entangled_element", 2);
        laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
        var trap = laser.inventory().removeItem(0, 64);
        h.assertTrue(matches(trap, "cold_atom_trap", 1) && new UsesData(1, 32, 0).equals(trap.get(SinguloFabric.USES))
                && laser.inventory().isEmpty() && laser.heliumAmount() == 0
                && synth.inventory().isEmpty() && synth.nitrogenAmount() == 0, "Cryogenic inputs or output replay");
        var cells = board.inventory();
        cells.setItem(4, pair.split(1));
        cells.setItem(6, pair);
        cells.setItem(9, atoms.split(1));
        cells.setItem(11, atoms);
        // Withhold the second archive card until the powered board has rejected the incomplete pattern.
        boardTicks = 200;
    }

    public void finish(GameTestSequence sequence) {
        sequence.thenWaitUntil(() -> h.assertTrue(done(board, boardTicks), "Cooler assembly"))
                .thenExecute(this::installCooler)
                .thenWaitUntil(() -> h.assertTrue(archiveTicks == 0 && archive.energy().getAmount() == 0,
                        "First 399 archive payments"))
                .thenExecute(() -> {
                    var cells = archive.inventory();
                    h.assertTrue(archive.progress() == 199 && matches(cells.getItem(archive.outputSlot()), "data_card_quantum_fragment", 1)
                            && matches(cells.getItem(1), "blank_data_card", 1)
                            && new UsesData(1, 16, 0).equals(cells.getItem(0).get(SinguloFabric.USES)),
                            "Expected one settled card and one pending copy at 399 ticks");
                    archiveTicks = 1;
                }).thenWaitUntil(() -> h.assertTrue(archiveTicks == 0
                        && matches(archive.inventory().getItem(archive.outputSlot()), "data_card_quantum_fragment", 2),
                        "Second archive copy"))
                .thenExecute(this::pair)
                .thenWaitUntil(() -> h.assertTrue(laserTicks == 0 && laser.progress() == 300, "Half-paid repair"))
                .thenExecute(() -> {
                    laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
                    h.assertTrue(laser.progress() == 300 && laser.energy().getAmount() == 0 && laser.heliumAmount() == 50 * MB
                            && ItemStack.matches(laser.inventory().getItem(0), worn)
                            && laser.inventory().getItem(laser.outputSlot()).isEmpty(), "Incomplete repair changed on reload");
                    laserTicks = 300;
                }).thenWaitUntil(() -> h.assertTrue(done(laser, laserTicks), "First trap restoration"))
                .thenExecute(this::cool)
                .thenWaitUntil(() -> h.assertTrue(done(laser, laserTicks) && done(synth, synthTicks), "Cryogenic products"))
                .thenExecute(this::key)
                .thenWaitUntil(() -> h.assertTrue(board.energy().getAmount() == 2000, "Incomplete board power"))
                .thenIdle(3).thenExecute(() -> {
                    h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 2000
                            && board.inventory().getItem(board.outputSlot()).isEmpty(), "Key started without the second card");
                    board.inventory().setItem(10, card);
                }).thenWaitUntil(() -> h.assertTrue(done(board, boardTicks), "Final key"))
                .thenExecute(() -> {
                    var key = AcceleratorGameTests.take(h, board.getBlockPos(), item("quantum_key").getItem());
                    board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
                    h.assertTrue(matches(key, "quantum_key", 1) && board.inventory().isEmpty() && board.progress() == 0
                            && board.energy().getAmount() == 0 && paid == 6_496_000, "Key replay or wrong total cost");
                    System.out.println("SINGULO_EARNED_COLD_CHAIN_OK solo=2 reopened=1 cooler=1 repair=300+300"
                            + " trapRemaining=31 archive=399+1 cards=2 usesRemaining=14 heliumMB=60 nitrogenMB=10 atoms=2 pair=2"
                            + " missingCard=blocked key=1 replay=0 FE=" + paid);
                }).thenSucceed();
    }

    private static boolean done(ProcessingMachine machine, int ticks) {
        return ticks == 0 && !machine.inventory().getItem(machine.outputSlot()).isEmpty();
    }
}
