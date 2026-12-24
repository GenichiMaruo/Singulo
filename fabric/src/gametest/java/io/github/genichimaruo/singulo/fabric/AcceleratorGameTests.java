package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

public final class AcceleratorGameTests implements ModInitializer, FabricGameTest {
    @Override public void onInitialize() { Accelerator.register(); }

    private static Item item(String name) { return BuiltInRegistries.ITEM.get(SinguloFabric.id(name)); }

    private static ItemStack craft(GameTestHelper h, String name, int count, ItemStack... grid) {
        var input = CraftingInput.of(3, 3, List.of(grid));
        var recipe = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, h.getLevel()).orElseThrow();
        var result = recipe.value().assemble(input, h.getLevel().registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/" + name)) && result.is(item(name))
                && result.getCount() == count, "Incorrect accelerator part: " + name);
        return result;
    }

    // Fixture supplies the exact minimum number of magnets, including all four corners.
    private static BlockPos build(GameTestHelper h, int y, int side) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(2, y, 2));
        int last = side - 1;
        for (int x = 0; x <= last; x++) for (int z = 0; z <= last; z++) {
            boolean edgeX = x == 0 || x == last, edgeZ = z == 0 || z == last;
            if (!edgeX && !edgeZ) continue;
            boolean magnetic = edgeX && edgeZ || z == 0 && x <= side - 5;
            level.setBlockAndUpdate(origin.offset(x, 0, z),
                    (magnetic ? Accelerator.magnet : Accelerator.tube).defaultBlockState());
        }
        var pos = origin.offset(3, 0, -1);
        level.setBlockAndUpdate(pos, Accelerator.controller.defaultBlockState());
        return pos;
    }

    private static Accelerator machine(GameTestHelper h, BlockPos pos) {
        return (Accelerator) h.getLevel().getBlockEntity(pos);
    }

    private static Accelerator reload(GameTestHelper h, BlockPos pos) {
        var world = h.getLevel();
        var saved = machine(h, pos).saveWithoutMetadata(world.registryAccess());
        world.removeBlockEntity(pos);
        var be = new Accelerator(pos, world.getBlockState(pos));
        world.setBlockEntity(be);
        be.loadWithComponents(saved, world.registryAccess());
        return be;
    }

    private static void expectSide(GameTestHelper h, BlockPos pos, int size) {
        var be = machine(h, pos);
        be.tick();
        h.assertTrue(be.side() == size, "Accelerator expected side " + size + ", got " + be.side());
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorPartsAndRingLimits(GameTestHelper h) {
        var plate = new ItemStack(item("steel_plate"));
        var frame = new ItemStack(item("basic_frame"));
        var coil = new ItemStack(item("superconducting_coil"));
        var glass = new ItemStack(Items.GLASS);
        var ceramic = new ItemStack(item("ceramic_substrate"));
        var air = ItemStack.EMPTY;
        var tube = craft(h, "accelerator_tube", 2, plate, new ItemStack(item("superconducting_wire")), plate,
                glass, frame, glass, plate, air, plate);
        craft(h, "accelerator_focusing_magnet", 2, air, frame, air, plate, coil, plate,
                air, new ItemStack(item("meteoric_iron_ingot")), air);
        craft(h, "accelerator_controller", 1, ceramic, new ItemStack(Items.DIAMOND), ceramic,
                coil, tube.split(1), coil, air, new ItemStack(item("basic_circuit")), air);
        expectSide(h, build(h, 1, 7), 0);
        var pos = build(h, 2, 8);
        expectSide(h, pos, 8);
        var level = h.getLevel();
        var origin = pos.offset(-3, 0, 1);
        level.setBlockAndUpdate(origin.east(), Accelerator.tube.defaultBlockState());
        expectSide(h, pos, 0);
        level.setBlockAndUpdate(origin.east(), Accelerator.magnet.defaultBlockState());
        level.setBlockAndUpdate(origin.east(4), Accelerator.magnet.defaultBlockState());
        level.setBlockAndUpdate(origin, Accelerator.tube.defaultBlockState());
        expectSide(h, pos, 0);
        level.setBlockAndUpdate(origin, Accelerator.magnet.defaultBlockState());
        expectSide(h, pos, 8);
        var inner = origin.offset(1, 0, 1);
        level.setBlockAndUpdate(inner, Accelerator.controller.defaultBlockState());
        expectSide(h, pos, 0);
        expectSide(h, inner, 0);
        level.setBlockAndUpdate(inner, Blocks.AIR.defaultBlockState());
        expectSide(h, pos, 8);
        level.setBlockAndUpdate(inner, Accelerator.tube.defaultBlockState());
        expectSide(h, pos, 0);
        expectSide(h, build(h, 3, 32), 32);
        expectSide(h, build(h, 4, 33), 0);
        System.out.println("SINGULO_ACCELERATOR_RING_OK grids=3 valid=8,32 invalid=7,33,corner,magnets,branch,dual");
        h.succeed();
    }

    private static void supply(GameTestHelper h, BlockPos pos, long amount) {
        var energy = EnergyStorage.SIDED.find(h.getLevel(), pos, Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(amount, tx) == amount && energy.extract(1, tx) == 0, "Accelerator power port");
            tx.commit();
        }
    }

    private static void pair(GameTestHelper h, BlockPos pos, String second) {
        var port = ItemStorage.SIDED.find(h.getLevel(), pos, Direction.UP);
        var bismuth = ItemVariant.of(item("bismuth_ingot"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(bismuth, 1, tx) == 1 && port.insert(ItemVariant.of(item(second)), 1, tx) == 1
                    && port.extract(bismuth, 1, tx) == 0 && port.insert(ItemVariant.of(Items.STICK), 1, tx) == 0,
                    "Wrong accelerator slot roles");
            tx.commit();
        }
    }

    private static void take(GameTestHelper h, BlockPos pos, Item product) {
        var bag = new SimpleContainer(1);
        var sink = InventoryStorage.of(bag, null);
        var out = ItemStorage.SIDED.find(h.getLevel(), pos, Direction.SOUTH);
        var variant = ItemVariant.of(product);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(StorageUtil.move(out, sink, variant::equals, 2, tx) == 1, "Collision transfer probe");
        }
        h.assertTrue(bag.isEmpty() && StorageUtil.move(out, sink, variant::equals, 2, null) == 1
                && bag.getItem(0).is(product) && bag.getItem(0).getCount() == 1
                && StorageUtil.move(out, sink, variant::equals, 1, null) == 0, "Collision output duplicated or lost");
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 260)
    public void acceleratorPaysAndExportsNihonium(GameTestHelper h) {
        var level = h.getLevel();
        var pos = build(h, 2, 16);
        var first = machine(h, pos);
        pair(h, pos, "zinc_ingot");
        var power = EnergyStorage.SIDED.find(level, pos, Direction.NORTH);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(power.getCapacity() == 100_000 && power.insert(100_000, tx) == 10_000,
                    "Wrong accelerator capacity or receipt");
        }
        supply(h, pos, 599);
        first.tick();
        h.assertTrue(first.side() == 16 && power.getAmount() == 0
                && first.saveWithoutMetadata(level.registryAccess()).getInt("paid_fe") == 599, "Fractional FE lost");
        var current = reload(h, pos);
        var energy = EnergyStorage.SIDED.find(level, pos, Direction.EAST);
        supply(h, pos, 9401);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(1, tx) == 0 && power.insert(1, tx) == 0, "Reload or second face reset receipt");
        }
        current.slots.setItem(2, new ItemStack(Items.STICK, 64));
        current.slots.setItem(3, new ItemStack(Items.STICK, 64));
        current.tick();
        h.assertTrue(energy.getAmount() == 9401 && current.slots.getItem(0).getCount() == 1
                && current.saveWithoutMetadata(level.registryAccess()).getInt("paid_fe") == 599, "Blocked collision spent FE");
        current.slots.removeItem(3, 64);
        long[] funded = {10_000};
        h.onEachTick(() -> {
            if (energy.getAmount() > 0) return;
            if (funded[0] < 119_999) {
                long n = Math.min(10_000, 119_999 - funded[0]);
                supply(h, pos, n);
                funded[0] += n;
                return;
            }
            h.assertTrue(current.slots.getItem(3).isEmpty() && current.slots.getItem(1).getCount() == 1
                    && current.saveWithoutMetadata(level.registryAccess()).getInt("paid_fe") == 119_999,
                    "Side 16 must charge 200 x 600 FE before consuming either ingot");
            supply(h, pos, 1);
            current.tick();
            h.assertTrue(current.slots.getItem(3).is(HawkingAssembly.RAW) && current.slots.getItem(0).isEmpty()
                    && current.slots.getItem(1).isEmpty() && energy.getAmount() == 0, "Wrong Nihonium collision");
            take(h, pos, HawkingAssembly.RAW);
            var restored = reload(h, pos);
            restored.tick();
            h.assertTrue(restored.slots.getItem(3).isEmpty() && restored.slots.getItem(2).getCount() == 64,
                    "Nihonium replayed after extraction");
            System.out.println("SINGULO_ACCELERATOR_NH_OK side=16 energy=120000 reload=599 held=119999 output=1");
            h.succeed();
        });
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 350)
    public void acceleratorResetsBrokenRingsAndCollidesHydrogen(GameTestHelper h) {
        var level = h.getLevel();
        var pos = build(h, 2, 8);
        var be = machine(h, pos);
        var energy = EnergyStorage.SIDED.find(level, pos, Direction.UP);
        pair(h, pos, "zinc_ingot");
        supply(h, pos, 10_000);
        be.tick();
        h.assertTrue(be.side() == 8 && energy.getAmount() == 10_000, "Small ring ran Nihonium");
        be.slots.clearContent();
        pair(h, pos, "carbon_dust");
        be.tick();
        h.assertTrue(energy.getAmount() == 9600, "Gold did not charge 400 FE");
        var corner = pos.offset(-3, 0, 1);
        level.setBlockAndUpdate(corner, Blocks.AIR.defaultBlockState());
        be.tick();
        h.assertTrue(be.side() == 0 && energy.getAmount() == 9600 && be.slots.getItem(0).getCount() == 1
                && !be.saveWithoutMetadata(level.registryAccess()).contains("recipe"), "Broken ring retained work or lost input");
        level.setBlockAndUpdate(corner, Accelerator.magnet.defaultBlockState());
        long[] remaining = {70_400};
        boolean[] gold = {true};
        h.onEachTick(() -> {
            if (energy.getAmount() != 0) return;
            if (remaining[0] > 0) {
                long n = Math.min(10_000, remaining[0]);
                supply(h, pos, n);
                remaining[0] -= n;
                return;
            }
            if (gold[0]) {
                take(h, pos, Items.GOLD_INGOT);
                var port = FluidStorage.SIDED.find(level, pos, Direction.WEST);
                var gas = FluidVariant.of(SinguloFabric.HYDROGEN);
                long dose = FluidConstants.BUCKET / 20;
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(port.insert(FluidVariant.of(Fluids.WATER), dose, tx) == 0
                            && port.insert(gas, dose - 1, tx) == dose - 1 && port.extract(gas, 1, tx) == 0,
                            "Hydrogen port allowed mixed feed or extraction");
                    tx.commit();
                }
                supply(h, pos, 300);
                be.tick();
                h.assertTrue(energy.getAmount() == 300, "Short hydrogen dose started");
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(port.insert(gas, 1, tx) == 1, "Final hydrogen droplet refused");
                    tx.commit();
                }
                be.tick();
                h.assertTrue(energy.getAmount() == 0, "Hydrogen collision did not start");
                gold[0] = false;
                remaining[0] = 23_700;
                return;
            }
            take(h, pos, CosmicMuonCollector.BUNDLE);
            h.assertTrue(be.saveWithoutMetadata(level.registryAccess()).getLong("hydrogen_droplets") == 0,
                    "Muon collision did not consume exactly 50 mB");
            System.out.println("SINGULO_ACCELERATOR_FEED_OK side=8 lost_on_break=400 gold=80000 hydrogen=50mB muon=24000");
            h.succeed();
        });
    }
}
