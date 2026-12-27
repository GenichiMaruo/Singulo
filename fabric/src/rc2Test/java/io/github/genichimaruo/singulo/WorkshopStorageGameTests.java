package io.github.genichimaruo.singulo;

import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.work.Chemicals;
import io.github.genichimaruo.singulo.android.work.FluidSamples;
import io.github.genichimaruo.singulo.android.work.ItemCount;
import io.github.genichimaruo.singulo.android.work.LiquidStores;
import io.github.genichimaruo.singulo.android.work.QioStores;
import io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity;
import io.github.genichimaruo.singulo.api.android.AndroidRecipe;
import io.github.genichimaruo.singulo.api.android.AndroidSharedStorage;
import io.github.genichimaruo.singulo.api.android.FabricAndroidStorage;
import io.github.genichimaruo.singulo.platform.fluids.FluidStack;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

/** Test providers only. No dependency on another mod or an extra registry entry. */
public final class WorkshopStorageGameTests implements FabricGameTest {
    private static final ResourceLocation GAS = ResourceLocation.parse("singulo_test:gas");

    /** The water chamber dispenses whole buckets. The lava chamber permits partial draws. */
    private record Chamber(ContainerItemContext context, String key, FluidVariant fluid, boolean whole)
            implements SingleSlotStorage<FluidVariant> {
        @Override public long getAmount() {
            return context.getItemVariant().toStack().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                    .copyTag().getLong(key);
        }
        @Override public long getCapacity() { return 1000 * FluidStack.MB; }
        @Override public boolean isResourceBlank() { return getAmount() == 0; }
        @Override public FluidVariant getResource() { return isResourceBlank() ? FluidVariant.blank() : fluid; }
        @Override public long insert(FluidVariant resource, long max, TransactionContext tx) { return 0; }
        @Override public long extract(FluidVariant resource, long max, TransactionContext tx) {
            if (!resource.equals(fluid)) return 0;
            long held = getAmount();
            if (held == 0 || max <= 0 || whole && max < held) return 0;
            long moved = Math.min(held, max);
            var copy = context.getItemVariant().toStack();
            CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> tag.putLong(key, held - moved));
            return context.exchange(ItemVariant.of(copy), 1, tx) == 1 ? moved : 0;
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidPreservesOtherFluidsInMultiTankItems(GameTestHelper h) {
        FluidStorage.ITEM.registerForItems((stack, context) -> {
            if (!stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().contains("test_water")) return null;
            return new CombinedStorage<FluidVariant, Chamber>(List.of(
                    new Chamber(context, "test_water", FluidVariant.of(Fluids.WATER), true),
                    new Chamber(context, "test_lava", FluidVariant.of(Fluids.LAVA), false)));
        }, Items.ECHO_SHARD);
        var android = new BladeAndroid(SinguloEntities.BLADE_ANDROID.get(), h.getLevel());
        android.inventory().setItem(RuinAndroid.SLOT_TANK,
                new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("android_tank_upgrade"))));
        int capacity = android.fluidCapacity();
        var water = new FluidStack(Fluids.WATER, capacity - 500);
        h.assertTrue(android.hasTank() && capacity >= 1000 && android.fillTanks(water, false) == capacity - 500,
                "Android fixture did not leave half a bucket free");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var item = new ItemStack(Items.ECHO_SHARD);
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> {
            tag.putLong("test_water", 1000 * FluidStack.MB);
            tag.putLong("test_lava", 500 * FluidStack.MB);
        });
        player.containerMenu.setCarried(item.copy());
        h.assertTrue(!android.useTankContainer(player, 0) && ItemStack.matches(player.containerMenu.getCarried(), item)
                && android.tankAmount(water) == capacity - 500, "A rejected bucket silently drained the lava chamber");
        android.drainTanks(water, 500, false);
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putLong("test_water", 0));
        h.assertTrue(android.useTankContainer(player, 0) && ItemStack.matches(player.containerMenu.getCarried(), item)
                && android.tankAmount(water) == capacity, "A full bucket should move without touching the other chamber");
        CustomData.update(DataComponents.CUSTOM_DATA, item, tag -> tag.putLong("test_lava", 0));
        h.assertTrue(android.useTankContainer(player, 1) && ItemStack.matches(player.containerMenu.getCarried(), item)
                && android.tankAmount(new FluidStack(Fluids.LAVA, 1)) == 500, "The remaining lava could not be recovered");
        player.containerMenu.setCarried(new ItemStack(Items.BUCKET));
        h.assertTrue(android.useTankContainer(player, 0) && player.containerMenu.getCarried().is(Items.WATER_BUCKET)
                && android.tankAmount(water) == capacity - 1000, "A vanilla bucket lost water on withdrawal");
        h.succeed();
    }

    private record Tank(ContainerItemContext context, ResourceLocation type, long capacity)
            implements SingleSlotStorage<ResourceLocation> {
        Tank(ContainerItemContext context) { this(context, GAS, 4_000_000_000L); }

        static Tank filled(ResourceLocation type, long quantity) {
            var stack = new ItemStack(Items.STICK);
            stack.set(SinguloComponents.VAULT_COUNT.get(), quantity);
            var contents = InventoryStorage.of(new SimpleContainer(stack), null);
            return new Tank(ContainerItemContext.ofSingleSlot(contents.getSlot(0)), type, Long.MAX_VALUE);
        }
        @Override public long getAmount() {
            return context.getItemVariant().toStack().getOrDefault(SinguloComponents.VAULT_COUNT.get(), 0L);
        }
        @Override public long getCapacity() { return capacity; }
        @Override public boolean isResourceBlank() { return getAmount() == 0; }
        @Override public ResourceLocation getResource() { return type; }
        @Override public long insert(ResourceLocation resource, long max, TransactionContext tx) {
            return resource.equals(type) ? change(Math.min(max, getCapacity() - getAmount()), tx) : 0;
        }
        @Override public long extract(ResourceLocation resource, long max, TransactionContext tx) {
            return resource.equals(type) ? change(-Math.min(max, getAmount()), tx) : 0;
        }

        private long change(long delta, TransactionContext tx) {
            var stack = context.getItemVariant().toStack();
            long next = getAmount() + delta;
            if (next == 0) stack.remove(SinguloComponents.VAULT_COUNT.get());
            else stack.set(SinguloComponents.VAULT_COUNT.get(), next);
            return context.exchange(ItemVariant.of(stack), 1, tx) == 1 ? Math.abs(delta) : 0;
        }
    }

    // Run immediately after checking the tab without a provider. Registration lasts for
    // the test server's lifetime and must not depend on the ordering of parallel tests.
    static void connectChemicalProvider(GameTestHelper h) {
        FabricAndroidStorage.registerChemical(GAS, new FabricAndroidStorage.Chemical(
                Component.literal("Test gas"), 0xFF123456, null, true));
        var container = new SimpleContainer(new ItemStack(Items.STICK));
        var tank = new Tank(ContainerItemContext.ofSingleSlot(InventoryStorage.of(container, null).getSlot(0)));
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) ->
                side == Direction.UP ? tank : null, Blocks.LAPIS_BLOCK);
        FabricAndroidStorage.CHEMICAL_ITEM.registerForItems((stack, ctx) -> new Tank(ctx), Items.STICK);
        var cell = new BlockPos(2, 1, 2);
        var at = h.absolutePos(cell);
        h.setBlock(cell, Blocks.LAPIS_BLOCK);
        var key = GAS.toString();
        h.assertTrue(Chemicals.present() && Chemicals.exists(key) && Chemicals.name(key).getString().equals("Test gas")
                && Chemicals.tint(key) == 0x123456 && Chemicals.gaseous(key), "Chemical metadata missing");
        h.assertTrue(Chemicals.store(h.getLevel(), at, Direction.DOWN) == null, "Bypassed chemical tank side");
        var port = Chemicals.store(h.getLevel(), at, Direction.UP);
        h.assertTrue(port != null && port.insert("singulo_test:unknown", 123, false) == 0, "Unknown chemical accepted");
        long amount = 3_000_000_000L;
        h.assertTrue(port.insert(key, amount, true) == amount && port.contents().isEmpty(), "Simulation mutated tank");
        h.assertTrue(port.insert(key, amount, false) == amount && port.contents().equals(Map.of(key, amount)),
                "Chemical count changed units or overflowed");
        var item = new ItemStack(Items.STICK);
        var handheld = Chemicals.itemStore(item);
        h.assertTrue(handheld != null && Chemicals.itemStore(item.copyWithCount(2)) == null, "Stacked tank accepted");
        try (var outer = Transaction.openOuter()) {
            long drained = port.extract(key, 543, false);
            h.assertTrue(drained == 543 && handheld.insert(key, drained, false) == drained
                    && Chemicals.contained(item).equals(Map.entry(key, drained)), "Item mutation not visible within transaction");
        }
        h.assertTrue(port.amount(key) == amount && handheld.amount(key) == 0 && Chemicals.contained(item) == null,
                "Nested rollback lost gas or left phantom gas in an item");
        h.assertTrue(handheld.insert(key, 100, false) == 100 && handheld.extract(key, 101, false) == 100
                && ItemStack.matches(item, new ItemStack(Items.STICK)), "Tank did not return to its empty state");
        verifyConsole(h, cell);
    }

    /** A separator with two different products, one visible through two faces, plus unlimited storage. */
    private static void verifyConsole(GameTestHelper h, BlockPos cell) {
        var other = ResourceLocation.parse("singulo_test:second");
        FabricAndroidStorage.registerChemical(other, new FabricAndroidStorage.Chemical(
                Component.literal("Second product"), 0xEAFFDD, null, false));
        var first = Tank.filled(GAS, 350);
        var second = Tank.filled(other, 712);
        var unlimited = Tank.filled(GAS, Long.MAX_VALUE);
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) -> {
            if (side == Direction.EAST || side == Direction.WEST) return first;
            return side == Direction.NORTH ? second : null;
        }, Blocks.RAW_COPPER_BLOCK);
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) -> unlimited,
                Blocks.RAW_IRON_BLOCK);
        h.setBlock(cell, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(cell);
        verifySharedPorts(h, cell, console);
        h.setBlock(cell.above(), Blocks.RAW_COPPER_BLOCK);
        var stores = LiquidStores.at(h.getLevel(), console.getBlockPos());
        var stock = console.stock();
        for (var product : java.util.List.of(first, second)) {
            long initial = product.getAmount();
            var sample = AndroidRecipe.chemicalSample(product.type().toString(), 1);
            h.assertTrue(stores.amount(sample) == initial && ItemCount.get(stock, sample) == initial
                    && stores.drain(sample, Long.MAX_VALUE, true) == initial && product.getAmount() == initial,
                    "Missing or duplicate chemical output " + product.type());
            h.assertTrue(stores.drain(sample, 5, false) == 5 && product.getAmount() == initial - 5,
                    "Console did not debit the selected tank");
        }
        h.setBlock(cell.west(), Blocks.RAW_IRON_BLOCK);
        var gas = AndroidRecipe.chemicalSample(GAS.toString(), 1);
        h.assertTrue(ItemCount.get(console.stock(), gas) == Long.MAX_VALUE
                && LiquidStores.at(h.getLevel(), console.getBlockPos()).amount(gas) == Long.MAX_VALUE,
                "Combined creative and ordinary stock overflowed");
    }

    private record Shared<T>(long sharedStorageKey, Storage<T> backing) implements Storage<T>, AndroidSharedStorage {
        @Override public Iterator<StorageView<T>> iterator() { return backing.iterator(); }
        @Override public long insert(T type, long max, TransactionContext tx) { return backing.insert(type, max, tx); }
        @Override public long extract(T type, long max, TransactionContext tx) { return backing.extract(type, max, tx); }
    }

    /** Different Fabric views of one network, plus a second network on just one chemical face. */
    private static void verifySharedPorts(GameTestHelper h, BlockPos cell, WorkConsoleBlockEntity console) {
        long network = 0x51234567A1234567L;
        var inventory = InventoryStorage.of(new SimpleContainer(new ItemStack(Items.AMETHYST_SHARD, 17)), null);
        var fluid = new SingleVariantStorage<FluidVariant>() {
            @Override protected FluidVariant getBlankVariant() { return FluidVariant.blank(); }
            @Override protected long getCapacity(FluidVariant variant) { return Long.MAX_VALUE; }
        };
        fluid.variant = FluidVariant.of(Fluids.WATER);
        fluid.amount = 350 * FluidStack.MB;
        var tank = Tank.filled(GAS, 90);
        var separate = Tank.filled(GAS, 25);
        var block = Blocks.LIME_GLAZED_TERRACOTTA;
        var east = h.absolutePos(cell.east());
        ItemStorage.SIDED.registerForBlocks((world, pos, state, be, side) -> new Shared<>(network, inventory), block);
        FluidStorage.SIDED.registerForBlocks((world, pos, state, be, side) -> new Shared<>(network, fluid), block);
        FabricAndroidStorage.CHEMICAL_BLOCK.registerForBlocks((world, pos, state, be, side) ->
                pos.equals(east) && side == Direction.UP ? new Shared<>(network ^ (1L << 40), separate)
                        : new Shared<>(network, tank), block);
        h.setBlock(cell.east(), block);
        h.setBlock(cell.west(), block);
        var stock = console.stock();
        var water = FluidSamples.of(new FluidStack(Fluids.WATER, 1));
        var gas = AndroidRecipe.chemicalSample(GAS.toString(), 1);
        var stores = LiquidStores.at(h.getLevel(), console.getBlockPos());
        h.assertTrue(ItemCount.get(stock, new ItemStack(Items.AMETHYST_SHARD)) == 17 && console.storages().size() == 1,
                "Fabric item adapters lost the shared inventory key");
        h.assertTrue(ItemCount.get(stock, water) == 350 && stores.amount(water) == 350,
                "Shared fluid tank was counted once per interface");
        h.assertTrue(ItemCount.get(stock, gas) == 115 && stores.amount(gas) == 115,
                "Shared chemical tank duplicated or the other network on the same block was lost");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(stores.drain(gas, 115, false) == 115 && tank.getAmount() == 0 && separate.getAmount() == 0,
                    "Shared chemical extraction did not use exactly the two distinct tanks");
        }
        h.assertTrue(stores.amount(gas) == 115 && tank.getAmount() == 90 && separate.getAmount() == 25,
                "Aborting the combined extraction changed one of the networks");
        h.setBlock(cell.east(), Blocks.AIR);
        h.setBlock(cell.west(), Blocks.AIR);
    }

    private record Network(String security, UUID owner, String name, Storage<ItemVariant> items)
            implements FabricAndroidStorage.Frequency {}
    private record Panel(boolean allowsPublicAutomation, Network frequency) implements FabricAndroidStorage.Dashboard {
        @Override public Direction facing() { return Direction.EAST; }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sharedStockRequiresPublicRearAccessAndRollsBack(GameTestHelper h) {
        var inventory = new SingleVariantStorage<ItemVariant>() {
            @Override protected ItemVariant getBlankVariant() { return ItemVariant.blank(); }
            @Override protected long getCapacity(ItemVariant variant) { return Long.MAX_VALUE; }
        };
        inventory.variant = ItemVariant.of(Items.COPPER_INGOT);
        long start = 3_000_000_000L;
        inventory.amount = start;
        var network = new Network("public", null, "test", inventory);
        var panel = new Panel(true, network);
        var denied = new Panel(false, network);
        FabricAndroidStorage.DASHBOARD.registerForBlocks((world, pos, state, be, side) ->
                state.is(Blocks.GOLD_BLOCK) ? denied : panel, Blocks.DIAMOND_BLOCK, Blocks.GOLD_BLOCK);
        var origin = new BlockPos(2, 1, 1);
        h.setBlock(origin, Blocks.DIAMOND_BLOCK);
        h.setBlock(origin.south(), Blocks.DIAMOND_BLOCK);
        h.setBlock(origin.south(2), Blocks.GOLD_BLOCK);
        var pos = h.absolutePos(origin);
        var level = h.getLevel();
        h.assertTrue(QioStores.dashboard(level, pos, Direction.WEST) == null
                && QioStores.dashboard(level, pos.south(2), Direction.EAST) == null, "Front or private access allowed");
        var first = QioStores.dashboard(level, pos, Direction.EAST);
        var second = QioStores.dashboard(level, pos.south(), Direction.EAST);
        h.assertTrue(first != null && second != null && QioStores.seenKey(first).equals(QioStores.seenKey(second)),
                "Shared stock counted as two suppliers");
        h.assertTrue(first == second, "Live frequency lost its handler");
        h.assertTrue(first.insertItem(0, new ItemStack(Items.COPPER_INGOT, 5), false).isEmpty()
                && second.getStoredAmount(0) == start + 5 && inventory.amount == start + 5,
                "First insertion double counted the post-transfer snapshot");
        h.assertTrue(first.extractItem(0, 5, false).getCount() == 5, "First insertion could not be reversed");
        h.assertTrue(first.getStoredAmount(0) == start && first.extractItem(0, 8, true).getCount() == 8
                && inventory.amount == start, "Stock overflowed or simulation changed supplier");
        try (var tx = Transaction.openOuter()) {
            var moved = first.extractItem(0, 17, false);
            h.assertTrue(moved.getCount() == 17 && second.getStoredAmount(0) == start - 17, "Stale count on second panel");
        }
        h.assertTrue(first.getStoredAmount(0) == start && inventory.amount == start, "Aborted stock change leaked");
        var part = first.extractItem(0, 29, false);
        h.assertTrue(inventory.amount == start - 29 && second.insertItem(0, part, false).isEmpty()
                && inventory.amount == start && first.getStoredAmount(0) == start, "Shared inventory lost items");
        h.setBlock(origin.west(), SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        WorkConsoleBlockEntity console = h.getBlockEntity(origin.west());
        var copper = new ItemStack(Items.COPPER_INGOT);
        h.assertTrue(ItemCount.get(console.stock(), copper) == start && ItemCount.get(console.available(), copper) == start,
                "The work console truncated network stock to an ItemStack count");
        h.succeed();
    }
}
