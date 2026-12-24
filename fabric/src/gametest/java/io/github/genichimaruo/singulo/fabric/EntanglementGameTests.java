package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.item.UsesData;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

public final class EntanglementGameTests implements FabricGameTest, ModInitializer {
    private static final long MB = FluidConstants.BUCKET / 1000;

    @Override public void onInitialize() { EntanglementSynthesizer.registerIsolatedQuantumKey(); }

    private static ItemStack item(String id, int count) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count); }

    private static ProcessingMachine placeSynthesizer(GameTestHelper h, BlockPos pos, Block synth) {
        h.setBlock(pos, synth);
        h.assertTrue(h.getLevel().getBlockState(h.absolutePos(pos)).is(synth),
                "Ordinary Entanglement Synthesizer block was not placed");
        ProcessingMachine machine = h.getBlockEntity(pos);
        h.assertTrue(machine.getType() == EntanglementSynthesizer.TYPE,
                "Expected the registered Entanglement Synthesizer block entity");
        return machine;
    }

    private static void feed(EnergyStorage power, int amount, GameTestHelper h) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(power.insert(amount, tx) == amount, "Original FE intake did not accept a paid tick");
            tx.commit();
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 1300)
    public void originalEntanglementArchiveWireAndNitrogenProducePair(GameTestHelper h) {
        var level = h.getLevel();
        // The separate test mod can initialize before the normal block is registered.
        var synth = BuiltInRegistries.BLOCK.get(SinguloFabric.id("entanglement_synthesizer"));
        h.assertTrue(synth instanceof ProcessingMachineBlock && EntanglementSynthesizer.TYPE != null,
                "Ordinary Entanglement Synthesizer was not registered");
        var tower = SinguloFabric.COOLING_TOWER_CONTROLLER;
        var tp = h.absolutePos(new BlockPos(4, 2, 5));
        var ap = new BlockPos(1, 2, 1);
        var sp = new BlockPos(3, 2, 1);
        var back = Direction.EAST;
        level.setBlockAndUpdate(tp, tower.defaultBlockState().setValue(ProcessingMachineBlock.FACING, back.getOpposite()));
        for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var part = CoolingTower.expected(x, y, z, 7, tower);
            if (part != null && part != tower)
                level.setBlockAndUpdate(CoolingTower.position(tp, back, x, y, z), part.defaultBlockState());
        }
        ProcessingMachine cooler = (ProcessingMachine) level.getBlockEntity(tp);
        h.setBlock(ap, SinguloFabric.ARCHIVE_TERMINAL);
        ProcessingMachine archive = h.getBlockEntity(ap);
        var machine = new java.util.concurrent.atomic.AtomicReference<>(placeSynthesizer(h, sp, synth));

        // Natural source isn't activated in this profile: give the real research fragment with exactly one use left.
        var fragment = item("quantum_data_fragment", 1);
        fragment.set(SinguloFabric.USES, new UsesData(15, 16, 0));
        archive.inventory().setItem(0, fragment);
        archive.inventory().setItem(1, item("blank_data_card", 1));
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        var towerPort = FluidStorage.SIDED.find(level, tp, Direction.DOWN);
        var dest = h.absolutePos(sp);
        var port = FluidStorage.SIDED.find(level, dest, Direction.DOWN);
        h.assertTrue(towerPort != null && port != null && port.supportsInsertion() && !port.supportsExtraction()
                && machine.get().energy().getCapacity() == 400_000 && machine.get().inventory().getContainerSize() == 8,
                "Expected original five slots plus output and two upgrade cells, and one nitrogen input");
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5);
        var menu = (ProcessingMachineMenu) machine.get().createMenu(1, player.getInventory(), player);
        int firstPlayerSlot = menu.slots.size() - 36;
        h.assertTrue(menu.stillValid(player) && firstPlayerSlot == 7
                        && !menu.getSlot(menu.outputSlot()).mayPlace(new ItemStack(Items.QUARTZ)),
                "Normal menu exposes the wrong slots or is inaccessible to a nearby player");
        menu.getSlot(firstPlayerSlot).set(new ItemStack(Items.QUARTZ, 2));
        h.assertTrue(!menu.quickMoveStack(player, firstPlayerSlot).isEmpty()
                        && !menu.getSlot(firstPlayerSlot).hasItem()
                        && machine.get().inventory().getItem(0).is(Items.QUARTZ)
                        && machine.get().inventory().getItem(0).getCount() == 2,
                "First player slot was confused with the reserved machine cell during quick-move");
        machine.get().inventory().removeItem(0, 2);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(FluidVariant.of(Fluids.WATER), 11 * MB, tx) == 0, "A non-nitrogen input was accepted");
        }
        int[] phase = {0};
        int[] paid = {0};
        h.onEachTick(() -> {
            if (phase[0] == 0 && archive.energy().getAmount() == 0 && archive.inventory().getItem(archive.outputSlot()).isEmpty()) feed(archive.energy(), 40, h);
            if (cooler.energy().getAmount() == 0) {
                if (phase[0] == 0 && cooler.nitrogenAmount() == 0)
                    feed(cooler.energy(), 1786, h);
                if (phase[0] == 1 && cooler.inventory().getItem(cooler.outputSlot()).isEmpty()) feed(cooler.energy(), 200, h);
            }
            var m = machine.get();
            if ((phase[0] == 2 || phase[0] == 4) && m.energy().getAmount() == 0 && m.inventory().getItem(m.outputSlot()).isEmpty()) {
                var side = EnergyStorage.SIDED.find(level, dest, Direction.DOWN);
                feed(side, 4000, h);
                paid[0]++;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(!archive.inventory().getItem(archive.outputSlot()).isEmpty(), "No original archive card")).thenExecute(() -> {
            var reader = archive.inventory();
            h.assertTrue(reader.getItem(1).isEmpty() && reader.getItem(0).is(fragment.getItem())
                    && reader.getItem(0).get(SinguloFabric.USES).remaining() == 0
                    && archive.energy().getAmount() == 0, "Archive did not retain the exhausted original or pay exactly 200×40 FE");
            h.assertTrue(cooler.towerHeight() == 7 && cooler.nitrogenAmount() == 100 * MB,
                    "Original formed tower did not provide nitrogen");
            // The existing verified coil recipe is tested elsewhere; use one exact coil to exercise its original wire recipe.
            cooler.inventory().setItem(0, item("superconducting_coil", 1));
            phase[0] = 1;
        }).thenWaitUntil(() -> h.assertTrue(!cooler.inventory().getItem(cooler.outputSlot()).isEmpty(), "Tower did not draw original wire")).thenExecute(() -> {
            var spool = cooler.inventory().removeItem(cooler.outputSlot(), 1);
            h.assertTrue(EntanglementSynthesizer.matches(spool, "superconducting_wire", 1)
                    && cooler.inventory().getItem(cooler.outputSlot()).getCount() == 2 && cooler.inventory().getItem(0).isEmpty(),
                    "Tower did not consume one coil for exactly three wire");
            var inv = machine.get().inventory();
            inv.setItem(0, new ItemStack(Items.QUARTZ, 2));
            inv.setItem(1, new ItemStack(Items.AMETHYST_SHARD, 2));
            inv.setItem(2, new ItemStack(Items.DIAMOND));
            inv.setItem(3, spool);
            inv.setItem(4, archive.inventory().removeItem(archive.outputSlot(), 1));
            h.assertTrue(EntanglementSynthesizer.matches(inv.getItem(4), "data_card_quantum_fragment", 1), "Archive returned a wrong card");
            feed(machine.get().energy(), 4000, h);
        }).thenIdle(5).thenExecute(() -> {
            var old = machine.get();
            h.assertTrue(old.progress() == 0 && old.energy().getAmount() == 4000, "Unpaid nitrogen consumed FE or ran");
            h.assertTrue(StorageUtil.move(towerPort, port, nitrogen::equals, 11 * MB, null) == 11 * MB, "Genuine nitrogen transfer failed");
            paid[0] = 1;
            phase[0] = 2;
        }).thenWaitUntil(() -> h.assertTrue(machine.get().progress() >= 280, "Synth process didn't start")).thenExecute(() -> {
            var old = machine.get();
            var save = old.saveWithoutMetadata(level.registryAccess());
            int progress = old.progress();
            h.assertTrue(save.getLong("nitrogen_droplets") == 11 * MB, "Input drained before completion");
            h.setBlock(sp, Blocks.AIR);
            for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(dest).inflate(1))) drop.discard();
            ProcessingMachine restored = placeSynthesizer(h, sp, synth);
            restored.loadWithComponents(save, level.registryAccess());
            machine.set(restored);
            h.assertTrue(restored.progress() == progress && restored.nitrogenAmount() == 11 * MB,
                    "Exact in-progress saved nitrogen or paid progress did not restore");
        }).thenWaitUntil(() -> h.assertTrue(machine.get().progress() >= 599, "Restored job did not reach final tick")).thenExecute(() -> {
            var m = machine.get();
            m.inventory().setItem(m.outputSlot(), new ItemStack(Items.STONE, 64));
            phase[0] = 3;
        }).thenIdle(4).thenExecute(() -> {
            var m = machine.get();
            h.assertTrue(m.state() == ProcessingMachine.OUTPUT_FULL && m.progress() == 599
                    && m.nitrogenAmount() == 11 * MB
                    && !m.inventory().getItem(4).isEmpty(), "Blocked output drained gas or materials");
            m.inventory().removeItemNoUpdate(m.outputSlot());
            phase[0] = 4;
        }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(machine.get().inventory().getItem(5), "entangled_element", 2), "Exactly one original pair not produced")).thenExecute(() -> {
            var m = machine.get();
            h.assertTrue(m.energy().getAmount() == 0 && paid[0] == 600
                    && m.nitrogenAmount() == MB
                    && java.util.stream.IntStream.range(0, 5).allMatch(i -> m.inventory().getItem(i).isEmpty()),
                    "Completion was not an exact 600×4000 FE + 10 mB + item transaction; paid ticks=" + paid[0]);
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1050)
    public void ordinaryDryRecipesUseOriginalCostsWithoutNitrogen(GameTestHelper h) {
        var pos = new BlockPos(1, 1, 1);
        var synth = BuiltInRegistries.BLOCK.get(SinguloFabric.id("entanglement_synthesizer"));
        h.assertTrue(synth instanceof ProcessingMachineBlock && EntanglementSynthesizer.TYPE != null,
                "Ordinary Entanglement Synthesizer was not registered");
        var machine = placeSynthesizer(h, pos, synth);
        var inv = machine.inventory();
        var energy = EnergyStorage.SIDED.find(h.getLevel(), h.absolutePos(pos), Direction.NORTH);
        h.assertTrue(energy != null && machine.nitrogenAmount() == 0, "Missing production energy port or unexpected nitrogen");
        inv.setItem(0, new ItemStack(Items.AMETHYST_SHARD, 2));
        inv.setItem(1, item("cold_atoms", 1));
        inv.setItem(2, item("optical_lattice_substrate", 1));
        int[] paid = {0};
        int[] phase = {0};
        h.onEachTick(() -> {
            if (energy.getAmount() == 0 && inv.getItem(machine.outputSlot()).isEmpty()) {
                feed(energy, phase[0] == 0 ? 4000 : 2000, h);
                paid[0]++;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                EntanglementSynthesizer.matches(inv.getItem(machine.outputSlot()), "phase_sync_plate", 1),
                "Ordinary dry Phase Sync Plate recipe did not finish")).thenExecute(() -> {
            h.assertTrue(paid[0] == 800 && energy.getAmount() == 0 && machine.nitrogenAmount() == 0
                    && inv.getItem(0).isEmpty() && inv.getItem(1).isEmpty() && inv.getItem(2).isEmpty(),
                    "Wrong Phase Sync Plate payment");
            inv.removeItem(machine.outputSlot(), 1);
            inv.setItem(0, item("entangled_element", 1));
            inv.setItem(1, new ItemStack(Items.SLIME_BALL));
            paid[0] = 0;
            phase[0] = 1;
        }).thenWaitUntil(() -> h.assertTrue(inv.getItem(machine.outputSlot()).is(Items.ENDER_PEARL),
                "Original pearl conversion did not finish")).thenExecute(() ->
            h.assertTrue(paid[0] == 200 && energy.getAmount() == 0 && machine.nitrogenAmount() == 0
                    && inv.getItem(0).isEmpty() && inv.getItem(1).isEmpty()
                    && inv.getItem(machine.outputSlot()).getCount() == 1, "Wrong pearl conversion payment")).thenSucceed();
    }
}
