package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;

import io.github.genichimaruo.singulo.item.UsesData;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Actual controller inputs for the existing pressure-chain GameTest. The fragment is supplied. */
final class CompactorElectronics {
    private static final long MB = FluidConstants.BUCKET / 1000;
    private final GameTestHelper h;
    private final CompactorAssembly parts;
    private final ProcessingMachine tower, archive, synth;
    private ProcessingMachine laser, board;
    private int towerTicks, towerRate, archiveTicks = 600, pairTicks, opticsTicks, total;
    private ItemStack cartridges, elements, fourth;

    static void start(GameTestHelper h, CompactorAssembly parts) {
        new CompactorElectronics(h, parts).run();
    }

    private CompactorElectronics(GameTestHelper h, CompactorAssembly parts) {
        this.h = h;
        this.parts = parts;
        tower = BlueprintBoardGameTests.sevenLevelTower(h, h.absolutePos(new BlockPos(24, 2, 31)));
        archive = place("archive_terminal", 21);
        synth = place("entanglement_synthesizer", 23);
        board = place("precision_assembler", 27);
        laser = place("laser_cooler", 29);
        laser.inventory().setItem(0, BlueprintBoardGameTests.strikeSand(h, h.absolutePos(new BlockPos(13, 2, 27))));
        laser.inventory().setItem(1, new ItemStack(Items.QUARTZ));
        var fragment = item("quantum_data_fragment");
        fragment.set(SinguloFabric.USES, new UsesData(13, 16, 0));
        archive.inventory().setItem(0, fragment);
        archive.inventory().setItem(1, item("blank_data_card").copyWithCount(3));
        var steel = item("steel_plate");
        var air = ItemStack.EMPTY;
        cartridges = BlueprintBoardGameTests.craft(h, "empty_coolant_cartridge", 4,
                air, steel, air, steel, new ItemStack(Items.GLASS), steel, air, steel, air);
        towerJob(3 * 14, 1786);
    }

    private ProcessingMachine place(String name, int z) {
        var at = new BlockPos(20, 2, z);
        h.setBlock(at, BuiltInRegistries.BLOCK.get(SinguloFabric.id(name)));
        return h.getBlockEntity(at);
    }

    private boolean pay(ProcessingMachine machine, int amount) {
        if (machine.energy().getAmount() != 0) return false;
        AcceleratorGameTests.supply(h, machine.getBlockPos(), amount);
        total += amount;
        return true;
    }

    private void towerJob(int ticks, int rate) {
        h.assertTrue(towerTicks == 0 && tower.energy().getAmount() == 0, "Unpaid tower work");
        towerTicks = ticks;
        towerRate = rate;
    }

    private void tick() {
        if (towerTicks > 0 && tower.towerHeight() == 7 && pay(tower, towerRate)) towerTicks--;
        if (archiveTicks > 0 && pay(archive, 40)) archiveTicks--;
        if (pairTicks > 0 && pay(synth, 4000)) pairTicks--;
        if (opticsTicks > 0 && pay(laser, 4000)) opticsTicks--;
    }

    private static boolean has(ProcessingMachine machine, String id, int count) {
        return EntanglementSynthesizer.matches(machine.inventory().getItem(machine.outputSlot()), id, count);
    }

    private static ItemStack pull(ProcessingMachine machine) {
        return machine.inventory().removeItem(machine.outputSlot(), 64);
    }

    private void run() {
        h.onEachTick(this::tick);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(tower.nitrogenAmount() == 300 * MB,
                "Three nitrogen batches missing")).thenExecute(() -> {
            var cells = tower.inventory();
            cells.setItem(0, new ItemStack(Items.COPPER_INGOT, 16));
            cells.setItem(1, new ItemStack(Items.REDSTONE, 8));
            cells.setItem(2, item("steel_plate").copyWithCount(4));
            cells.setItem(3, item("ceramic_substrate").copyWithCount(4));
            var unit = new ItemStack(SinguloFabric.CONTROL_UNIT);
            unit.set(SinguloFabric.USES, new UsesData(14, 16, 0));
            cells.setItem(4, unit);
            towerJob(2 * 429, 300);
        }).thenWaitUntil(() -> h.assertTrue(has(tower, "superconducting_coil", 8), "Missing live coils"))
                .thenExecute(() -> {
            var coils = pull(tower);
            var spent = tower.inventory().removeItem(4, 1);
            h.assertTrue(spent.is(SinguloFabric.DEGRADED_CONTROL_UNIT) && tower.inventory().isEmpty()
                    && tower.nitrogenAmount() == 220 * MB, "Coil material, nitrogen or control-unit cost");
            parts.add(coils.split(5));
            parts.recoveryCoils = coils.split(2);
            tower.inventory().setItem(0, coils);
            towerJob(143, 200);
        }).thenWaitUntil(() -> h.assertTrue(has(tower, "superconducting_wire", 3), "Missing wire"))
                .thenExecute(() -> {
            synth.inventory().setItem(3, pull(tower));
            h.assertTrue(tower.inventory().isEmpty() && tower.nitrogenAmount() == 220 * MB, "Wire cost");
            tower.inventory().setItem(0, cartridges.split(1));
            towerJob(14, 20);
        }).thenWaitUntil(() -> h.assertTrue(has(tower, "coolant_cartridge", 1)
                && has(archive, "data_card_quantum_fragment", 3), "No coolant or encoded cards"))
                .thenExecute(this::synthesize)
                .thenWaitUntil(() -> h.assertTrue(has(synth, "entangled_element", 6), "Missing three pairs"))
                .thenExecute(this::arrange)
                .thenIdle(4).thenExecute(() -> {
            h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 20_000
                    && board.inventory().countItem(elements.getItem()) == 3 && board.inventory().getItem(board.outputSlot()).isEmpty()
                    && laser.progress() == 0 && laser.energy().getAmount() == 4000
                    && laser.inventory().getItem(laser.outputSlot()).isEmpty(), "Incomplete electronics consumed power");
            board.inventory().setItem(4, fourth);
            laser.inventory().setItem(2, elements.split(1));
            opticsTicks = 399;
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 100, "Module not half paid")).thenExecute(() -> {
            board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
            h.assertTrue(board.progress() == 100 && board.energy().getAmount() == 10_000
                    && board.inventory().countItem(elements.getItem()) == 4
                    && board.inventory().getItem(5).is(item("coolant_cartridge").getItem()), "Lost module work");
        }).thenWaitUntil(() -> h.assertTrue(laser.progress() == 200, "Optics not half paid")).thenExecute(() -> {
            laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
            h.assertTrue(laser.progress() == 200 && opticsTicks * 4000L + laser.energy().getAmount() == 800_000
                    && laser.inventory().getItem(2).is(elements.getItem()), "Lost substrate work");
        }).thenWaitUntil(() -> h.assertTrue(has(board, "quantum_computing_module", 1)
                && has(laser, "optical_lattice_substrate", 2), "Missing controller electronics"))
                .thenExecute(this::deliver);
    }

    private void synthesize() {
        h.assertTrue(archiveTicks == 0 && archive.energy().getAmount() == 0
                && archive.inventory().getItem(0).get(SinguloFabric.USES).remaining() == 0
                && archive.inventory().getItem(1).isEmpty() && towerTicks == 0 && tower.energy().getAmount() == 0
                && cartridges.getCount() == 3 && tower.nitrogenAmount() == 120 * MB, "Card or cartridge accounting");
        var cells = synth.inventory();
        cells.setItem(0, new ItemStack(Items.QUARTZ, 6));
        cells.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 6));
        cells.setItem(2, new ItemStack(Items.DIAMOND, 3));
        cells.setItem(4, pull(archive));
        var inlet = FluidStorage.SIDED.find(h.getLevel(), synth.getBlockPos(), Direction.DOWN);
        var source = FluidStorage.SIDED.find(h.getLevel(), tower.getBlockPos(), Direction.DOWN);
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        h.assertTrue(StorageUtil.move(source, inlet, nitrogen::equals, 30 * MB, null) == 30 * MB, "Nitrogen transfer");
        pairTicks = 3 * 600;
    }

    private void arrange() {
        elements = pull(synth);
        h.assertTrue(pairTicks == 0 && synth.energy().getAmount() == 0 && synth.inventory().isEmpty()
                && synth.nitrogenAmount() == 0 && tower.nitrogenAmount() == 90 * MB, "Unsettled element batches");
        var module = BlueprintBoardGameTests.recipe(h, "quantum_computing_module");
        h.assertTrue(module.stage() == 3 && module.time() == 200 && module.energy() == 100
                && module.shape().equals(List.of("     ", " ACA ", "  B  ", " A A ", "     ")), "RC1 module board");
        BlueprintBoardGameTests.arrange(board, module, ch -> switch (ch) {
            case 'A' -> elements.split(1);
            case 'B' -> item("basic_circuit");
            case 'C' -> pull(tower);
            default -> throw new IllegalArgumentException();
        });
        fourth = board.inventory().removeItem(4, 1);
        h.assertTrue(pay(board, 20_000) && pay(laser, 4000), "Initial electronics power");
    }

    private void deliver() {
        h.assertTrue(total == 9_205_292 && opticsTicks == 0 && laser.energy().getAmount() == 0
                && board.energy().getAmount() == 0 && laser.nitrogenAmount() == 0 && laser.heliumAmount() == 0
                && EntanglementSynthesizer.matches(elements, "entangled_element", 1), "Power, fluid or surplus mismatch");
        var module = pull(board);
        var optics = pull(laser);
        board = AcceleratorGameTests.reloadProcessor(h, board.getBlockPos());
        laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
        h.assertTrue(board.inventory().isEmpty() && laser.inventory().isEmpty() && tower.inventory().isEmpty()
                && board.progress() == 0 && laser.progress() == 0 && pull(board).isEmpty() && pull(laser).isEmpty(),
                "Controller inputs duplicated after withdrawal");
        parts.add(module);
        parts.add(optics);
        System.out.println("SINGULO_COMPACTOR_ELECTRONICS_OK cards=3 coils=8 wires=3 nitrogen=300 leftMB=90 pairs=3"
                + " surplus=1 module=1 optics=2 FE=9205292 missing=blocked saved=100+200 repeat=0");
    }
}
