package io.github.genichimaruo.singulo.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

import static io.github.genichimaruo.singulo.fabric.FuelGenerator.Kind;
import static io.github.genichimaruo.singulo.fabric.FuelGenerator.MB;

public final class FuelGeneratorGameTests implements ModInitializer, FabricGameTest {
    private static final BlockPos CENTER = new BlockPos(2, 2, 2);

    @Override public void onInitialize() {
        for (var kind : Kind.values()) FuelGeneratorBlock.register(kind);
    }

    private static FuelGenerator place(GameTestHelper h, Kind kind) {
        var id = SinguloFabric.id(kind.id);
        h.setBlock(CENTER, BuiltInRegistries.BLOCK.getOptional(id).orElseThrow());
        var be = (FuelGenerator) h.getLevel().getBlockEntity(h.absolutePos(CENTER));
        h.assertTrue(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).equals(id), "Wrong generator identity");
        return be;
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(id)).orElseThrow());
    }

    private static void step(GameTestHelper h, FuelGenerator be) {
        FuelGenerator.tick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be);
    }

    private static FuelGenerator reload(GameTestHelper h, FuelGenerator be) {
        var registry = h.getLevel().registryAccess();
        var saved = be.saveWithoutMetadata(registry);
        var next = (FuelGenerator) be.getType().create(be.getBlockPos(), be.getBlockState());
        next.loadWithComponents(saved, registry);
        h.getLevel().setBlockEntity(next);
        return next;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void turbineConvertsOneCartridgeAtLava(GameTestHelper h) {
        var be = place(h, Kind.TURBINE);
        var port = ItemStorage.SIDED.find(h.getLevel(), be.getBlockPos(), Direction.UP);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(ItemVariant.of(item(Kind.TURBINE.input)), 1, tx) == 1, "No cartridge intake");
            tx.commit();
        }
        h.setBlock(CENTER.below(), Blocks.LAVA);
        h.runAfterDelay(17, () -> {
            h.assertTrue(be.energyPort(null).getAmount() == 22_500 && be.fluidPort(null).getAmount() == 0,
                    "Expected five 4500 FE ticks per 100 mB at 1300 K");
            var empty = ItemVariant.of(item(Kind.TURBINE.output));
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(empty, 64, tx) == 1 && port.insert(empty, 1, tx) == 0, "Bad cartridge return");
                tx.commit();
            }
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void turbineNeverPartiallyEmptiesCartridges(GameTestHelper h) {
        var be = place(h, Kind.TURBINE);
        var tank = FluidStorage.SIDED.find(h.getLevel(), be.getBlockPos(), Direction.DOWN);
        long amount = 31_900 * MB + 1;
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(tank.insert(FluidVariant.of(SinguloFabric.NITROGEN), amount, tx) == amount, "Cold supply failed");
            tx.commit();
        }
        be.slots.setItem(0, item(Kind.TURBINE.input));
        step(h, be);
        var next = reload(h, be);
        h.assertTrue(next.slots.getItem(0).getCount() == 1 && next.slots.getItem(1).isEmpty()
                && next.fluidPort(null).getAmount() == amount && next.energyPort(null).getAmount() == 0,
                "No heat or insufficient room must preserve all coolant, including a single droplet");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fusionResumesOddChargeAndReturnsExactlyOnce(GameTestHelper h) {
        var be = place(h, Kind.FUSION);
        var pos = be.getBlockPos();
        var fuel = item(Kind.FUSION.input);
        var catalyst = (PortCatalystItem) fuel.getItem();
        var used = ItemVariant.of(catalyst.spend(fuel, catalyst.lifetime - 7));
        var water = FluidVariant.of(Fluids.WATER);
        var faces = Direction.values();
        for (var side : faces) {
            var energy = EnergyStorage.SIDED.find(h.getLevel(), pos, side);
            var input = FluidStorage.SIDED.find(h.getLevel(), pos, side);
            var slots = ItemStorage.SIDED.find(h.getLevel(), pos, side);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(energy.insert(1, tx) == 0 && input.insert(FluidVariant.of(Fluids.LAVA), MB, tx) == 0
                        && input.insert(water, 2 * MB, tx) == 2 * MB && slots.insert(used, 1, tx) == 1
                        && slots.extract(used, 1, tx) == 0, "Bad port on " + side);
                if (side == faces[faces.length - 1]) tx.commit();
            }
        }
        h.assertTrue(be.fluidPort(null).getAmount() == 2 * MB, "Aborted face leaked");
        step(h, be);
        var next = reload(h, be);
        h.assertTrue(next.saveWithoutMetadata(h.getLevel().registryAccess()).getInt("burn") == 3,
                "Seven uses should buy four ticks");
        for (int i = 0; i < 4; i++) step(h, next);
        h.assertTrue(next.energyPort(null).getAmount() == 16_000 && next.fluidPort(null).getAmount() == MB
                && next.slots.getItem(0).isEmpty() && next.slots.getItem(1).is(catalyst.spent)
                && next.slots.getItem(1).getCount() == 1, "Fuel or spent casing replayed");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fusionRespectsBlockedReturnAndStandby(GameTestHelper h) {
        var be = place(h, Kind.FUSION);
        var fuel = item(Kind.FUSION.input);
        var spent = item(Kind.FUSION.output);
        be.slots.setItem(0, fuel);
        be.slots.setItem(1, spent.copyWithCount(spent.getMaxStackSize()));
        try (var tx = Transaction.openOuter()) {
            be.fluidPort(null).insert(FluidVariant.of(Fluids.WATER), 100 * MB, tx);
            tx.commit();
        }
        step(h, be);
        h.assertTrue(be.slots.getItem(0).getCount() == 1 && be.energyPort(null).getAmount() == 0, "Blocked output ate fuel");
        be.slots.setItem(1, ItemStack.EMPTY);
        for (int i = 0; i < 100; i++) step(h, be);
        var power = be.energyPort(null);
        h.assertTrue(power.getAmount() == 392_000, "Expected standby at 98%");
        try (var tx = Transaction.openOuter()) {
            for (int i = 0; i < 4; i++) h.assertTrue(power.extract(Long.MAX_VALUE, tx) == 20_000, "Export rate");
            power.extract(12_000, tx);
            tx.commit();
        }
        step(h, be);
        h.assertTrue(power.getAmount() == 300_000, "Standby ended at exactly 75%");
        try (var tx = Transaction.openOuter()) {
            power.extract(1, tx);
            tx.commit();
        }
        step(h, be);
        h.assertTrue(power.getAmount() == 303_999, "Did not restart below 75%");
        h.succeed();
    }
}
