package io.github.genichimaruo.singulo.fabric;

import static io.github.genichimaruo.singulo.fabric.BlueprintBoardGameTests.item;
import static io.github.genichimaruo.singulo.fabric.EntanglementSynthesizer.matches;

import io.github.genichimaruo.singulo.item.UsesData;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Reuse the saved cooler during shell production. The two recipes share seven two-atom batches. */
final class CultureColdSupply {
    private static final long MB = FluidConstants.BUCKET / 1000;
    private final GameTestHelper h;
    private ProcessingMachine laser, tower, synth;
    private ItemStack coils, substrate, spare, worn;
    private int nitrogen, wire, atoms, plate, bose, paid;

    CultureColdSupply(GameTestHelper h) {
        this.h = h;
        h.onEachTick(this::feed);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(tower != null && tower.nitrogenAmount() == 100 * MB,
                "Cold supply nitrogen")).thenExecute(() -> {
            h.assertTrue(nitrogen == 0 && tower.energy().getAmount() == 0, "Nitrogen cost");
            tower.inventory().setItem(0, coils);
            wire = 2 * 143;
        }).thenWaitUntil(() -> h.assertTrue(matches(laser.inventory().getItem(4), "cold_atoms", 14),
                "Seven cold atom batches")).thenExecute(this::split)
        .thenIdle(6).thenExecute(() -> {
            h.assertTrue(laser.progress() == 0 && laser.energy().getAmount() == 8000
                    && laser.nitrogenAmount() == 60 * MB && laser.heliumAmount() == 24 * MB
                    && LaserCooler.activeMuon(laser.loadedCatalyst()) && laser.inventory().getItem(4).isEmpty()
                    && matches(laser.inventory().getItem(0), "cold_atoms", 12), "Short helium spent inputs or FE");
            helium(51);
            bose = 3 * 800 - 1;
        }).thenWaitUntil(() -> h.assertTrue(laser.progress() == 400, "First catalyst midway")).thenExecute(() -> {
            laser = AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos());
            h.assertTrue(laser.progress() == 400 && laser.energy().getAmount() + 8000L * bose == 16_000_000
                    && laser.nitrogenAmount() == 60 * MB && laser.heliumAmount() == 75 * MB
                    && LaserCooler.activeMuon(laser.loadedCatalyst()) && matches(laser.inventory().getItem(5), "muon_catalyst", 2),
                    "Lost cold payment, fluids or Muon reserve");
        });
    }

    void start(BlockPos site, ItemStack coils, ItemStack substrate) {
        this.coils = coils;
        this.substrate = substrate;
        laser = (ProcessingMachine) h.getLevel().getBlockEntity(site);
        h.assertTrue(laser.getType() == LaserCooler.TYPE && laser.inventory().isEmpty() && laser.loadedCatalyst().isEmpty()
                && laser.energy().getAmount() == 0 && laser.nitrogenAmount() == 0 && laser.heliumAmount() == 0
                && matches(coils, "superconducting_coil", 2) && matches(substrate, "optical_lattice_substrate", 1),
                "Expected the original emptied cooler and saved materials");
        tower = BlueprintBoardGameTests.sevenLevelTower(h, h.absolutePos(new BlockPos(14, 2, 31)));
        var pos = new BlockPos(18, 2, 27);
        h.setBlock(pos, BuiltInRegistries.BLOCK.get(SinguloFabric.id("entanglement_synthesizer")));
        synth = h.getBlockEntity(pos);
        var trap = item("cold_atom_trap");
        trap.set(SinguloFabric.USES, new UsesData(25, 32, 0));
        laser.inventory().setItem(0, item("stardust").copyWithCount(7));
        laser.inventory().setItem(1, new ItemStack(Items.QUARTZ, 7));
        laser.inventory().setItem(2, trap);
        helium(70);
        nitrogen = 14;
        atoms = 7 * 200;
    }

    private void helium(int mb) {
        var tank = FluidStorage.SIDED.find(h.getLevel(), laser.getBlockPos(), Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(tank.insert(FluidVariant.of(LaserCooler.LIQUID_HELIUM), mb * MB, tx) == mb * MB, "Helium inlet");
            tx.commit();
        }
    }

    private boolean pay(ProcessingMachine machine, int amount) {
        if (machine.energy().getAmount() != 0) return false;
        AcceleratorGameTests.supply(h, machine.getBlockPos(), amount);
        paid += amount;
        return true;
    }

    private void feed() {
        if (nitrogen > 0 && tower.towerHeight() == 7 && pay(tower, 1786)) nitrogen--;
        if (wire > 0 && pay(tower, 200)) wire--;
        if (atoms > 0 && pay(laser, 4000)) atoms--;
        if (plate > 0 && pay(synth, 4000)) plate--;
        if (bose > 0 && pay(laser, 8000)) bose--;
    }

    private void split() {
        var slots = laser.inventory();
        var trap = slots.getItem(2);
        h.assertTrue(atoms == 0 && laser.heliumAmount() == 0 && laser.energy().getAmount() == 0
                && LaserCooler.isWornTrap(trap) && new UsesData(0, 0, 1).equals(trap.get(SinguloFabric.USES))
                && wire == 0 && tower.energy().getAmount() == 0 && matches(tower.inventory().getItem(tower.outputSlot()),
                "superconducting_wire", 6), "Wrong cold atom or wire cost");
        worn = AcceleratorGameTests.take(h, laser.getBlockPos(), ItemVariant.of(trap));
        spare = slots.removeItem(4, 14);
        h.assertTrue(slots.isEmpty(), "Unspent atom ingredients");
        synth.inventory().setItem(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        synth.inventory().setItem(1, spare.split(1));
        synth.inventory().setItem(2, substrate);
        plate = 800;
        slots.setItem(0, spare.split(12));
        slots.setItem(1, tower.inventory().removeItem(tower.outputSlot(), 6));
        slots.setItem(5, item("muon_catalyst").copyWithCount(3));
        var src = FluidStorage.SIDED.find(h.getLevel(), tower.getBlockPos(), Direction.DOWN);
        var tank = FluidStorage.SIDED.find(h.getLevel(), laser.getBlockPos(), Direction.DOWN);
        h.assertTrue(StorageUtil.move(src, tank, FluidVariant.of(SinguloFabric.NITROGEN)::equals, 60 * MB, null) == 60 * MB,
                "Nitrogen delivery");
        helium(24);
        h.assertTrue(pay(laser, 8000), "Initial Bose payment");
    }

    boolean complete() {
        return matches(laser.inventory().getItem(4), "bose_condensate_catalyst", 3)
                && matches(synth.inventory().getItem(synth.outputSlot()), "phase_sync_plate", 1);
    }

    void deposit(Container stock) {
        var out = laser.inventory().getItem(4);
        h.assertTrue(plate == 0 && bose == 0 && paid == 28_082_204 && synth.energy().getAmount() == 0
                && laser.energy().getAmount() == 0 && laser.heliumAmount() == 0 && laser.nitrogenAmount() == 0
                && laser.loadedCatalyst().isEmpty() && tower.inventory().isEmpty() && tower.nitrogenAmount() == 40 * MB
                && matches(spare, "cold_atoms", 1) && out.getItem() instanceof PortCatalystItem catalyst
                && catalyst.data(out).remaining() == 36_000, "Wrong reserve, FE, tier or fluid settlement");
        var source = ItemStorage.SIDED.find(h.getLevel(), laser.getBlockPos(), Direction.DOWN);
        var bag = new SimpleContainer(1);
        var sink = InventoryStorage.of(bag, null);
        var type = ItemVariant.of(out);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(StorageUtil.move(source, sink, type::equals, 4, tx) == 3, "Catalyst withdrawal simulation");
        }
        h.assertTrue(bag.isEmpty() && StorageUtil.move(source, sink, type::equals, 4, null) == 3
                && AcceleratorGameTests.reloadProcessor(h, laser.getBlockPos()).inventory().isEmpty(), "Catalyst replay");
        for (int i = 6; i <= 9; i++) h.assertTrue(stock.getItem(i).isEmpty(), "Occupied cold delivery slot");
        stock.setItem(6, AcceleratorGameTests.take(h, synth.getBlockPos(), item("phase_sync_plate").getItem()));
        stock.setItem(7, bag.removeItem(0, 3));
        stock.setItem(8, spare);
        stock.setItem(9, worn);
        h.assertTrue(synth.inventory().isEmpty() && synth.nitrogenAmount() == 0 && bag.isEmpty(), "Plate inputs or delivery");
        System.out.println("SINGULO_CULTURE_COLD_OK atoms=14 left=1 trap=7 wires=6 plate=1 bose=3x36000"
                + " heliumMB=145 nitrogenMB=60 short=blocked saved=400 rollback=1 FE=" + paid);
    }
}
