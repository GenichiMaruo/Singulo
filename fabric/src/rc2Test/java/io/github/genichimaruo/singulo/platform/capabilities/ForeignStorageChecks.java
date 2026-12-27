package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.multiblock.PortProxies;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Exercise the reverse adapters with native Fabric and Team Reborn storages. */
public final class ForeignStorageChecks {
    private ForeignStorageChecks() {}

    /** Only the exact test block entity may expose this dynamic face. Other barrels stay vanilla. */
    public static final class SwitchableBattery {
        private static final Map<BlockEntity, EnergyStorage> PORTS = new IdentityHashMap<>();

        static {
            EnergyStorage.SIDED.registerFallback((level, pos, state, be, side) ->
                    side == Direction.WEST && be != null ? PORTS.get(be) : null);
        }

        public static void attach(BlockEntity be, EnergyStorage storage) { PORTS.put(be, storage); }
        public static void detach(BlockEntity be) { PORTS.remove(be); }
    }

    public static void verify(GameTestHelper h) {
        long large = 4_000_000_000L;
        var battery = new SimpleEnergyStorage(large, large, large);
        var energy = new EnergyBridge.External(battery);
        h.assertTrue(energy.receiveLong(large, true) == large && battery.getAmount() == 0,
                "External FE simulation mutated storage or truncated to an int");
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(energy.receiveLong(large, false) == large && battery.getAmount() == large,
                    "External battery rejected an exact long transfer");
        }
        h.assertTrue(battery.getAmount() == 0, "External FE ignored the enclosing transaction");
        h.assertTrue(energy.receiveLong(large, false) == large && energy.extractLong(11, false) == 11
                && energy.getStoredLong() == large - 11, "External battery lost FE");

        // Exercise both directions through the public Fabric view of a multiblock port.
        var proxy = new PortProxies.Energy(() -> energy);
        var output = new EnergyBridge(() -> proxy);
        h.assertTrue(output.getCapacity() == large && output.getAmount() == large - 11,
                "Multiblock power view truncated the external buffer");
        try (var outer = Transaction.openOuter()) {
            try (var nested = outer.openNested()) {
                h.assertTrue(output.extract(large, nested) == large - 11 && battery.getAmount() == 0,
                        "The long extraction path fell back to int FE");
                nested.commit();
            }
            h.assertTrue(output.insert(large, outer) == large && battery.getAmount() == large,
                    "The long insertion path fell back to int FE");
        }
        h.assertTrue(battery.getAmount() == large - 11, "Crossing two energy adapters lost the outer rollback");

        long mb = FluidStack.MB;
        var tank = SingleFluidStorage.withFixedCapacity(5 * mb + 1, () -> {});
        var fluid = new FluidBridge.External(tank);
        var water = new FluidStack(Fluids.WATER, 6);
        h.assertTrue(fluid.fill(water, FluidAction.SIMULATE) == 5 && tank.getAmount() == 0,
                "Fractional receiver simulation consumed fluid");
        h.assertTrue(fluid.fill(water, FluidAction.EXECUTE) == 5 && tank.getAmount() == 5 * mb,
                "A foreign tank accepted a non-integral mB");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(tank.insert(FluidVariant.of(Fluids.WATER), 1, tx) == 1, "Foreign tank lost one droplet");
            tx.commit();
        }
        h.assertTrue(fluid.drain(6, FluidAction.EXECUTE).getAmount() == 5 && tank.getAmount() == 1,
                "The machine rounded off a foreign droplet balance");
        var second = SingleFluidStorage.withFixedCapacity(9 * mb, () -> {});
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(tank.insert(water.variant(), 4 * mb, tx) == 4 * mb
                    && second.insert(water.variant(), 6 * mb - 1, tx) == 6 * mb - 1, "Could not seed both native tanks");
            tx.commit();
        }
        var combined = new CombinedStorage<FluidVariant, SingleFluidStorage>(List.of(tank, second));
        var external = new FluidBridge.External(combined);
        var port = new PortProxies.Fluids(() -> external);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.drainFrom(1, water, FluidAction.EXECUTE).getAmount() == 5
                    && second.getAmount() == mb - 1 && tank.getAmount() == 4 * mb + 1,
                    "The second tank borrowed droplets from the first one");
        }
        h.assertTrue(second.getAmount() == 6 * mb - 1 && tank.getAmount() == 4 * mb + 1,
                "A multi-tank abort changed a fractional balance");
    }

    public static void verifyVaultProxy(GameTestHelper h, HorizonVaultBlockEntity vault, ItemVariant tool) {
        var proxy = new PortProxies.Items(vault::items);
        var items = new ItemBridge(() -> proxy);
        var view = items.getSlot(0);
        h.assertTrue(view.getAmount() == Long.MAX_VALUE - 2 && view.getCapacity() == Long.MAX_VALUE,
                "Multiblock item view truncated a long count");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.insert(tool, 13, tx) == 2 && items.insert(tool, 1, tx) == 0
                    && view.getAmount() == Long.MAX_VALUE, "Vault overflowed the signed long limit");
            try (var child = tx.openNested()) {
                h.assertTrue(items.extract(tool, 7, child) == 1 && view.getAmount() == Long.MAX_VALUE - 1,
                        "Vault ignored the tool's single-item extraction limit");
            }
            h.assertTrue(view.getAmount() == Long.MAX_VALUE && tool.equals(view.getResource()),
                    "Nested rollback changed the full vault");
            tx.commit();
        }
        h.assertTrue(vault.count() == Long.MAX_VALUE, "Vault could not commit the final two items");
    }
}
