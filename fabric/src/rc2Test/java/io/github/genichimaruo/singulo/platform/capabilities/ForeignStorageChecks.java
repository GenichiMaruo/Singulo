package io.github.genichimaruo.singulo.platform.capabilities;

import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.multiblock.PortProxies;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.platform.fluids.capability.IFluidHandler.FluidAction;
import io.github.genichimaruo.singulo.platform.items.ItemHandlerHelper;
import io.github.genichimaruo.singulo.platform.items.ItemStackHandler;
import io.github.genichimaruo.singulo.storage.HorizonVaultBlockEntity;
import io.github.genichimaruo.singulo.storage.ItemOutlet;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.SingleFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;
import team.reborn.energy.api.base.SimpleEnergyStorage;

/** Exercise the reverse adapters with native Fabric and Team Reborn storages. */
public final class ForeignStorageChecks {
    private ForeignStorageChecks() {}

    /** Only the exact test block entity may expose this dynamic face. Other barrels stay vanilla. */
    public static final class SwitchableBattery {
        private static final Map<BlockEntity, Supplier<EnergyStorage>> PORTS = new IdentityHashMap<>();

        static {
            EnergyStorage.SIDED.registerFallback((level, pos, state, be, side) -> {
                var port = side == Direction.WEST && be != null ? PORTS.get(be) : null;
                return port == null ? null : port.get();
            });
        }

        public static void attach(BlockEntity be, EnergyStorage storage) { select(be, () -> storage); }
        public static void select(BlockEntity be, Supplier<EnergyStorage> storage) { PORTS.put(be, storage); }
        public static void detach(BlockEntity be) { PORTS.remove(be); }
    }

    public static void verifyClosing(GameTestHelper h) {
        var energy = new EnergyBridge.External(new SimpleEnergyStorage(10, 10, 10));
        var fluid = new FluidBridge.External(SingleFluidStorage.withFixedCapacity(10 * FluidStack.MB, () -> {}));
        var water = new FluidStack(Fluids.WATER, 1);
        var container = new SimpleContainer(new ItemStack(Items.REDSTONE, 4));
        var target = LoadedChunks.target(h.getLevel(), h.absolutePos(new BlockPos(1, 1, 1)));
        var items = ItemBridge.external(InventoryStorage.of(container, null), target);
        var stack = new ItemStack(Items.REDSTONE);
        h.assertTrue(energy.receiveEnergy(2, false) == 2 && fluid.fill(water, FluidAction.EXECUTE) == 1,
                "External transfer fixtures were not initialized");
        var phases = new ArrayList<Transaction.Lifecycle>();
        Runnable callback = () -> {
            phases.add(Transaction.getLifecycle());
            h.assertTrue(energy.extractEnergy(1, false) == 0 && energy.receiveEnergy(1, true) == 0
                            && fluid.fill(water, FluidAction.EXECUTE) == 0
                            && fluid.drainFrom(0, water, FluidAction.SIMULATE).isEmpty()
                            && fluid.drain(1, FluidAction.EXECUTE).isEmpty()
                            && ItemStack.matches(items.insertItem(0, stack, false), stack)
                            && items.extractItem(0, 1, false).isEmpty(),
                    "External transfer during " + Transaction.getLifecycle());
        };
        try (var tx = Transaction.openOuter()) {
            tx.addCloseCallback((closed, result) -> callback.run());
            tx.addOuterCloseCallback(result -> callback.run());
            tx.commit();
        }
        h.assertTrue(phases.equals(List.of(Transaction.Lifecycle.CLOSING, Transaction.Lifecycle.OUTER_CLOSING))
                        && energy.extractEnergy(10, false) == 2 && fluid.drain(10, FluidAction.EXECUTE).getAmount() == 1
                        && items.extractItem(0, 10, false).getCount() == 4 && container.isEmpty(),
                "A final notification changed storage contents or blocked the next operation");
    }

    public static void verify(GameTestHelper h) {
        verifyChangingItemPort(h);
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

    public static void verifyFluidViewLifetime(GameTestHelper h) {
        long mb = FluidStack.MB;
        var water = SingleFluidStorage.withFixedCapacity(3 * mb, () -> {});
        var lava = SingleFluidStorage.withFixedCapacity(3 * mb, () -> {});
        try (var tx = Transaction.openOuter()) {
            water.insert(FluidVariant.of(Fluids.WATER), 1, tx);
            lava.insert(FluidVariant.of(Fluids.LAVA), 2 * mb + 1, tx);
            tx.commit();
        }
        // This provider permits nested rollbacks but discards old handles at every outer close.
        class Network extends CombinedStorage<FluidVariant, SingleFluidStorage> {
            int generation;
            Runnable onFirstExtraction;
            Network() { super(List.of(water, lava)); }

            private long track(long amount, TransactionContext tx) {
                if (amount > 0) {
                    tx.addOuterCloseCallback(result -> generation++);
                    var callback = onFirstExtraction;
                    onFirstExtraction = null;
                    if (callback != null) callback.run();
                }
                return amount;
            }
            @Override public long extract(FluidVariant fluid, long amount, TransactionContext tx) {
                return track(super.extract(fluid, amount, tx), tx);
            }
            @Override public Iterator<StorageView<FluidVariant>> iterator() {
                int initial = generation;
                var entries = super.iterator();
                return new Iterator<>() {
                    private void check() { h.assertTrue(initial == generation, "Read an expired fluid iterator or view"); }
                    @Override public boolean hasNext() { check(); return entries.hasNext(); }
                    @Override public StorageView<FluidVariant> next() {
                        check();
                        var view = entries.next();
                        return new StorageView<>() {
                            @Override public long extract(FluidVariant fluid, long amount, TransactionContext tx) {
                                check();
                                return track(view.extract(fluid, amount, tx), tx);
                            }
                            @Override public boolean isResourceBlank() { check(); return view.isResourceBlank(); }
                            @Override public FluidVariant getResource() { check(); return view.getResource(); }
                            @Override public long getAmount() { check(); return view.getAmount(); }
                            @Override public long getCapacity() { check(); return view.getCapacity(); }
                        };
                    }
                };
            }
        }
        var network = new Network();
        var port = new FluidBridge.External(network);
        var request = new FluidStack(Fluids.LAVA, 3);
        var expected = request.copyWithAmount(2);
        network.onFirstExtraction = () -> h.assertTrue(port.drainFrom(1, request.copyWithAmount(1),
                FluidAction.EXECUTE).getAmount() == 1, "Reentrant extraction could not join the active probe");
        h.assertTrue(FluidStack.matches(port.drain(3, FluidAction.SIMULATE), expected)
                && network.onFirstExtraction == null && water.amount == 1 && lava.amount == 2 * mb + 1,
                "A failed fractional probe retained a nested withdrawal");
        int previous = network.generation;
        try (var outer = Transaction.openOuter()) {
            h.assertTrue(FluidStack.matches(port.drain(3, FluidAction.EXECUTE), expected)
                    && water.amount == 1 && lava.amount == 1 && network.generation == previous,
                    "An internal scan closed its caller's transaction");
        }
        h.assertTrue(lava.amount == 2 * mb + 1, "The caller's abort did not restore the second fluid");
        h.assertTrue(FluidStack.matches(port.drainFrom(1, request, FluidAction.EXECUTE), expected)
                && water.amount == 1 && lava.amount == 1, "The indexed retry spent a fractional balance");
        h.assertTrue(port.drain(1, FluidAction.EXECUTE).isEmpty() && water.amount == 1 && lava.amount == 1,
                "A failed transfer consumed a partial mB");
    }

    public static void verifyUnslotted(GameTestHelper h, BlockPos pos, Consumer<Storage<ItemVariant>> publish) {
        var level = h.getLevel();
        var console = (WorkConsoleBlockEntity) level.getBlockEntity(pos.north());
        class Cell extends SingleVariantStorage<ItemVariant> {
            private final boolean accessible;
            Cell(ItemVariant resource, long count, boolean accessible) {
                this.variant = resource;
                this.amount = count;
                this.accessible = accessible;
            }
            @Override protected ItemVariant getBlankVariant() { return ItemVariant.blank(); }
            @Override protected long getCapacity(ItemVariant type) { return Math.max(5, amount); }
            @Override protected boolean canExtract(ItemVariant type) { return accessible; }
        }
        var cells = new ArrayList<Cell>();
        long large = (long) Integer.MAX_VALUE + 37;
        cells.add(new Cell(ItemVariant.of(Items.DIAMOND), 7, false));
        cells.add(new Cell(ItemVariant.of(Items.IRON_INGOT), large, true));
        cells.add(new Cell(ItemVariant.of(Items.COPPER_INGOT), 3, true));
        for (int i = 0; i < 256; i++) cells.add(new Cell(ItemVariant.blank(), 0, true));
        cells.add(new Cell(ItemVariant.of(Items.IRON_INGOT), 9, true));
        var input = new Cell(ItemVariant.blank(), 0, true);
        cells.add(input);
        class Network extends CombinedStorage<ItemVariant, Cell> {
            int offers, scans, visits;
            Runnable afterInsert;
            Network() { super(cells); }
            @Override public long insert(ItemVariant item, long count, TransactionContext transaction) {
                offers++;
                long accepted = input.insert(item, count, transaction);
                if (accepted > 0 && afterInsert != null) afterInsert.run();
                return accepted;
            }
            @Override public Iterator<StorageView<ItemVariant>> iterator() {
                scans++;
                var entries = super.iterator();
                return new Iterator<>() {
                    @Override public boolean hasNext() { return entries.hasNext(); }
                    @Override public StorageView<ItemVariant> next() { visits++; return entries.next(); }
                };
            }
        }
        var network = new Network();
        publish.accept(network);
        var stock = console.stock();
        h.assertTrue(stock.size() == 2 && stock.getFirst().item.is(Items.IRON_INGOT)
                && stock.getFirst().count == large + 9 && stock.getLast().item.is(Items.COPPER_INGOT)
                && stock.getLast().count == 3 && network.scans == 1 && network.visits == cells.size(),
                "Stock reordered, exposed a locked cell, truncated a long count, or rescanned the network");
        h.assertTrue(cells.get(1).amount == large && cells.get(2).amount == 3,
                "Stock inspection committed an extraction probe");
        var handler = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        var outlet = ItemOutlet.Target.at(level, pos, handler);
        var batch = new ItemStack(Items.GOLD_INGOT, 8);
        h.assertTrue(ItemHandlerHelper.insertItemStacked(handler, batch, true).getCount() == 3
                && input.amount == 0 && network.offers == 1, "A simulated insertion changed the backing store");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(outlet.insert(batch).getCount() == 3 && input.amount == 5 && network.offers == 2,
                    "Automatic ejection offered the batch more than once");
        }
        h.assertTrue(input.amount == 0 && batch.getCount() == 8, "The outer abort kept a partial delivery");
        h.assertTrue(ItemHandlerHelper.insertItem(handler, batch, false).getCount() == 3
                && input.amount == 5 && network.offers == 3 && network.scans == 1,
                "A direct offer walked the visible resources or changed its amount");

        // Slotted consumers still have two different insertion orders.
        var slots = new SimpleContainer(2);
        slots.setItem(1, batch.copy());
        publish.accept(InventoryStorage.of(slots, null));
        var ordered = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        h.assertTrue(ItemHandlerHelper.insertItemStacked(ordered, batch, false).isEmpty()
                && slots.getItem(0).isEmpty() && slots.getItem(1).getCount() == 16, "Skipped the partial stack");
        h.assertTrue(ItemOutlet.Target.at(level, pos, ordered).insert(batch).isEmpty()
                && slots.getItem(0).getCount() == 8, "Ejection skipped the first available slot");

        publish.accept(network);
        var live = Capabilities.get(level, Capabilities.ItemHandler.BLOCK, pos, Direction.NORTH);
        h.assertTrue(live.extractItem(cells.size() - 1, 5, false).getCount() == 5 && input.amount == 0,
                "The original view index no longer selected the expected resource");
        network.afterInsert = () -> level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        h.assertTrue(ItemOutlet.Target.at(level, pos, live).insert(batch).getCount() == 8 && input.amount == 0
                && network.offers == 4, "A disconnected port retained items");
    }

    private static void verifyChangingItemPort(GameTestHelper h) {
        boolean[] changed = {false};
        var original = new ItemStackHandler() {
            @Override public ItemStack getStackInSlot(int slot) {
                changed[0] = true;
                return super.getStackInSlot(slot);
            }
        };
        var replacement = new ItemStackHandler();
        var named = new ItemStack(Items.DIAMOND, 9);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Replacement"));
        original.setStackInSlot(0, new ItemStack(Items.DIAMOND, 3));
        replacement.setStackInSlot(0, named.copy());
        changed[0] = false;
        var forwarding = new PortProxies.Items(() -> changed[0] ? replacement : original);
        var items = new ItemBridge(() -> forwarding);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(items.extract(ItemVariant.of(Items.DIAMOND), 3, tx) == 0
                    && ItemStack.matches(named, replacement.getStackInSlot(0)) && original.getStackInSlot(0).getCount() == 3,
                    "A controller swap credited plain diamonds while consuming named ones");
            h.assertTrue(items.extract(ItemVariant.of(named), 2, tx) == 2, "The replacement controller was inaccessible");
            tx.commit();
        }
        h.assertTrue(ItemStack.matches(named.copyWithCount(7), replacement.getStackInSlot(0)),
                "Committing the valid transfer also committed the mismatched extraction");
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
