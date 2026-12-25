package io.github.genichimaruo.singulo.fabric;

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
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

import static io.github.genichimaruo.singulo.fabric.JetForge.*;

/** Last leg of the cooled-shell test. The billet must come out of the actual assembled encapsulator. */
final class JetForgeProbe {
    private final GameTestHelper h;
    private final ServerLevel world;
    private final BlockPos p, coil;
    private JetForge forge;
    private long remaining;

    JetForgeProbe(GameTestHelper h) {
        this.h = h;
        world = h.getLevel();
        // GameTestHelper coordinates start at the structure block, NBT starts at its offset.
        var origin = h.<net.minecraft.world.level.block.entity.StructureBlockEntity>getBlockEntity(BlockPos.ZERO)
                .getStructurePos();
        p = h.absolutePos(origin.offset(16, 10, 15));
        coil = h.absolutePos(origin.offset(13, 25, 10));
        h.onEachTick(() -> {
            if (remaining == 0) return;
            long payment = Math.min(remaining, Math.min(MAX_INPUT, forge.power.getCapacity() - forge.buffer));
            if (payment > 0) {
                AcceleratorGameTests.supply(h, p, payment);
                remaining -= payment;
            }
        });
    }

    private void reload() {
        var data = forge.saveWithoutMetadata(world.registryAccess());
        world.removeBlockEntity(p);
        forge = new JetForge(p, world.getBlockState(p));
        world.setBlockEntity(forge);
        forge.loadWithComponents(data, world.registryAccess());
        h.assertTrue(!forge.formed, "Cached forge validity survived reload");
    }

    private void appendIgnition(GameTestSequence seq) {
        seq.thenExecute(() -> {
            h.assertTrue(world.getBlockState(coil).is(CONFINEMENT_COIL) && world.isEmptyBlock(p),
                    "Unexpected RC1 forge template");
            world.setBlockAndUpdate(coil, Blocks.AIR.defaultBlockState());
            world.setBlockAndUpdate(p, controller.defaultBlockState());
            forge = (JetForge) world.getBlockEntity(p);
            var in = ItemStorage.SIDED.find(world, p, Direction.UP);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(in.insert(ItemVariant.of(PenroseIgnition.SEED), 1, tx) == 1
                        && in.insert(ItemVariant.of(Items.STICK), 1, tx) == 0, "Seed or invalid input");
                tx.commit();
            }
        }).thenIdle(43).thenExecute(() -> {
            h.assertTrue(!forge.formed && !forge.ignite(), "Incomplete coil allowed ignition");
            world.setBlockAndUpdate(coil, CONFINEMENT_COIL.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "Original RC1 template not recognized")).thenExecute(() -> {
            var power = EnergyStorage.SIDED.find(world, p, Direction.NORTH);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(1, tx) == 0 && power.getCapacity() == 4_000_000_000L, "Dormant power");
            }
            h.assertTrue(forge.ignite() && !forge.ignite(), "Repeated ignition");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(MAX_INPUT + 1, tx) == MAX_INPUT && power.insert(1, tx) == 0, "Receipt cap");
            }
            h.assertTrue(forge.ignition == 0, "Aborted ignition payment committed");
            AcceleratorGameTests.supply(h, p, MAX_INPUT);
        }).thenWaitUntil(() -> h.assertTrue(forge.elapsed == 199, "Missing ignition deadline")).thenExecute(() ->
                h.assertTrue(forge.ignition == MAX_INPUT && forge.left == 1, "Wrong ignition window"))
                .thenWaitUntil(() -> h.assertTrue(forge.bh == NONE, "Unpaid ignition persisted")).thenExecute(() -> {
            h.assertTrue(forge.items.getItem(0).is(PenroseIgnition.SEED) && forge.ignition == 0
                    && forge.buffer == 0 && forge.ignite(), "Aborted charge leaked or seed lost");
            remaining = IGNITION - 1;
        }).thenWaitUntil(() -> h.assertTrue(forge.elapsed == 50, "No partial ignition")).thenExecute(() -> {
            var stale = forge.power;
            reload();
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(stale.insert(1, tx) == 0, "Detached power accepted");
            }
            h.assertTrue(remaining == 0 && forge.ignition == IGNITION - 1 && forge.left == 150
                    && forge.bh == IGNITING && forge.elapsed == 50, "Ignition reload");
        }).thenWaitUntil(() -> h.assertTrue(forge.formed && forge.elapsed == 180, "Ignition not resumed"))
                .thenExecute(() -> AcceleratorGameTests.supply(h, p, 1))
                .thenWaitUntil(() -> h.assertTrue(forge.elapsed == 319, "Missing charged sequence"))
                .thenExecute(() -> h.assertTrue(forge.bh == IGNITING && forge.ignition == IGNITION
                        && forge.items.getItem(0).getCount() == 1, "Seed consumed early"))
                .thenWaitUntil(() -> h.assertTrue(forge.bh == ACTIVE, "Core did not form"))
                .thenExecute(() -> h.assertTrue(forge.elapsed == 320 && forge.ignition == 0 && forge.items.isEmpty()
                        && forge.buffer == 0, "Ignition did not settle exactly once"));
    }

    void append(GameTestSequence seq, SimpleContainer billet) {
        appendIgnition(seq);
        var helium = FluidVariant.of(LaserCooler.LIQUID_HELIUM);
        var pellets = ItemVariant.of(BuiltInRegistries.ITEM.get(SinguloFabric.id("mass_pellet")));
        var ingot = BuiltInRegistries.ITEM.get(SinguloFabric.id("collapsar_ingot"));
        seq.thenExecute(() -> {
            var in = ItemStorage.SIDED.find(world, p, Direction.UP);
            h.assertTrue(StorageUtil.move(InventoryStorage.of(billet, null), in, any -> true, 1, null) == 1
                    && billet.isEmpty(), "Billet did not transfer");
            var fluid = FluidStorage.SIDED.find(world, p, Direction.DOWN);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(in.insert(pellets, 16, tx) == 16 && in.extract(pellets, 1, tx) == 0
                        && fluid.insert(FluidVariant.of(SinguloFabric.NITROGEN), 1, tx) == 0
                        && fluid.insert(helium, FluidConstants.BUCKET - 1, tx) == FluidConstants.BUCKET - 1
                        && fluid.extract(helium, 1, tx) == 0, "Incorrect feed ports");
                tx.commit();
            }
            AcceleratorGameTests.supply(h, p, 15_625_000);
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.phase == IDLE && forge.buffer == 15_625_000
                    && forge.items.countItem(pellets.getItem()) == 16, "Started one droplet short");
            world.setBlockAndUpdate(p.south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(forge.tank.insert(helium, 1, tx) == 1, "Last droplet");
                tx.commit();
            }
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.phase == IDLE && forge.tank.getAmount() == FluidConstants.BUCKET, "Redstone start hold");
            world.setBlockAndUpdate(p.south(), Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == PRIME, "Billet reservation")).thenExecute(() -> {
            h.assertTrue(forge.items.isEmpty() && forge.tank.getAmount() == 0 && forge.consumed == 0, "Partial reservation");
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == IGNITE && forge.fraction == 0.125, "Quarter power curve"))
                .thenIdle(5).thenExecute(() -> {
            h.assertTrue(forge.buffer == 0 && forge.consumed == 15_625_000 && forge.ticks == 0, "Unpaid progress");
            reload();
            h.assertTrue(forge.phase == IGNITE && forge.fraction == 0.125 && forge.consumed == 15_625_000,
                    "Lost paid fraction");
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "No reformation")).thenExecute(() -> {
            // 80 ignition ticks with the first 1/8 work paid at quarter power, then focus and 600 irradiation ticks.
            remaining = 166_257_812_500L - 15_625_000;
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == FOCUS, "No focus"))
                .thenExecute(() -> h.assertTrue(forge.consumed == 5_007_812_500L, "Wrong final fractional payment"))
                .thenWaitUntil(() -> h.assertTrue(forge.phase == IRRADIATE, "No irradiation"))
                .thenExecute(() -> h.assertTrue(forge.consumed == 16_257_812_500L, "Wrong focus cost"))
                .thenWaitUntil(() -> h.assertTrue(forge.ticks == 600, "Half irradiation")).thenExecute(() -> {
            h.assertTrue(remaining == 0 && forge.buffer == 0 && forge.consumed == 166_257_812_500L, "Wrong half debit");
            world.setBlockAndUpdate(coil, Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(!forge.formed, "Broken coil not detected")).thenExecute(() -> {
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(forge.power.insert(1, tx) == 0, "Broken forge took power");
            }
            reload();
            world.setBlockAndUpdate(coil, CONFINEMENT_COIL.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(forge.formed, "Repaired forge not recognized")).thenExecute(() -> {
            h.assertTrue(forge.bh == ACTIVE && forge.ticks == 600 && forge.phase == IRRADIATE
                    && forge.items.isEmpty() && forge.tank.getAmount() == 0, "Restart refunded the charged batch");
            remaining = 150_000_000_000L;
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == FINISH, "Missing finish")).thenExecute(() -> {
            h.assertTrue(forge.consumed == 316_257_812_500L && remaining == 0 && forge.buffer == 0, "Wrong total FE");
            forge.items.setItem(4, new ItemStack(Items.STICK, 64));
        }).thenWaitUntil(() -> h.assertTrue(forge.phase == COOL && forge.ticks == 100, "Output not held"))
                .thenExecute(() -> {
            reload();
            h.assertTrue(forge.items.removeItem(4, 64).getCount() == 64, "Blocked stack lost");
        }).thenWaitUntil(() -> h.assertTrue(forge.items.getItem(4).is(ingot), "Missing cooled ingot"))
                .thenExecute(() -> {
            AcceleratorGameTests.take(h, p, ingot);
            reload();
        }).thenIdle(12).thenExecute(() -> {
            h.assertTrue(forge.formed && forge.phase == IDLE && forge.bh == ACTIVE && forge.items.isEmpty()
                    && forge.buffer == 0 && forge.tank.getAmount() == 0 && forge.consumed == 316_257_812_500L,
                    "Duplicate result, seed or coolant");
            System.out.println("SINGULO_JET_FORGE_OK parts=726 timeout=200 ignition_FE=25000000000 sequence=320"
                    + " billet=1 pellets=16 helium_mB=1000 first_speed=0.125 process_FE=316257812500"
                    + " broken=1 reload=5 blocked=1 ingot=1");
        });
    }
}
