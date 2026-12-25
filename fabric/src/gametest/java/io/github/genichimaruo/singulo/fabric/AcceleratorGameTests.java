package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.machine.SyncedInts;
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
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.level.GameType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import team.reborn.energy.api.EnergyStorage;

public final class AcceleratorGameTests implements ModInitializer, FabricGameTest {
    @Override public void onInitialize() {
        LaserCooler.menuEnabled = true;
        Accelerator.register();
        AcceleratorContainment.register();
        DegenerateCompactor.register();
        DegenerateCompactor.registerShells();
        JetForge.register();
        ProcessingMachine.extraCompression = DegenerateCompactor::compression;
    }

    private static Item item(String name) { return BuiltInRegistries.ITEM.get(SinguloFabric.id(name)); }

    private static ItemStack craft(GameTestHelper h, String name, int count, ItemStack... grid) {
        var input = CraftingInput.of(3, grid.length / 3, List.of(grid));
        var recipe = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, h.getLevel()).orElseThrow();
        var result = recipe.value().assemble(input, h.getLevel().registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/" + name)) && result.is(item(name))
                && result.getCount() == count, "Incorrect accelerator part: " + name);
        return result;
    }

    // Fixture supplies the exact minimum number of magnets, including all four corners.
    static BlockPos build(GameTestHelper h, int y, int side) {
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

    static Accelerator reload(GameTestHelper h, BlockPos pos) {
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

    static void supply(GameTestHelper h, BlockPos pos, long amount) {
        var energy = EnergyStorage.SIDED.find(h.getLevel(), pos, Direction.DOWN);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(energy.insert(amount, tx) == amount && energy.extract(1, tx) == 0, "Accelerator power port");
            tx.commit();
        }
    }

    static void pair(GameTestHelper h, BlockPos pos, String second) {
        var port = ItemStorage.SIDED.find(h.getLevel(), pos, Direction.UP);
        var bismuth = ItemVariant.of(item("bismuth_ingot"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(bismuth, 1, tx) == 1 && port.insert(ItemVariant.of(item(second)), 1, tx) == 1
                    && port.extract(bismuth, 1, tx) == 0 && port.insert(ItemVariant.of(Items.STICK), 1, tx) == 0,
                    "Wrong accelerator slot roles");
            tx.commit();
        }
    }

    static ItemStack take(GameTestHelper h, BlockPos pos, Item product) {
        return take(h, pos, ItemVariant.of(product));
    }

    static ItemStack take(GameTestHelper h, BlockPos pos, ItemVariant variant) {
        var bag = new SimpleContainer(1);
        var sink = InventoryStorage.of(bag, null);
        var out = ItemStorage.SIDED.find(h.getLevel(), pos, Direction.SOUTH);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(StorageUtil.move(out, sink, variant::equals, 2, tx) == 1, "Transfer probe for " + variant.getItem());
        }
        h.assertTrue(bag.isEmpty() && StorageUtil.move(out, sink, variant::equals, 2, null) == 1
                && bag.getItem(0).is(variant.getItem()) && bag.getItem(0).getCount() == 1
                && variant.equals(ItemVariant.of(bag.getItem(0)))
                && StorageUtil.move(out, sink, variant::equals, 1, null) == 0, "Collision output duplicated or lost");
        return bag.removeItem(0, 1);
    }

    // Keep the first five shell batches on their original deadline. Add one batch and 22 assembly jobs.
    @GameTest(template = "singulo:pressure_chain", timeoutTicks = 11600 + 1200 + 2 * 400 + 200 + 19 * 180)
    public void acceleratorBuildsReactorShells(GameTestHelper h) {
        new ReactorShellProduction(h).run();
    }

    @GameTest(template = "singulo:pressure_chain", timeoutTicks = 8100)
    public void acceleratorBuiltFromProcessedMaterials(GameTestHelper h) {
        new AcceleratorProduction(h).run();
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
        h.assertTrue(first.menuValue(20) == 599 && Float.intBitsToFloat(first.menuValue(21)) == 599f / 600
                && Float.intBitsToFloat(first.menuValue(22)) == 599f / 600 && first.menuValue(23) == 10,
                "Fractional payment, speed, progress or ETA lost");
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

    private static AcceleratorPort install(GameTestHelper h, BlockPos pos) {
        h.getLevel().setBlockAndUpdate(pos, AcceleratorPort.block.defaultBlockState());
        return (AcceleratorPort) h.getLevel().getBlockEntity(pos);
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorPortFacesAndReplacement(GameTestHelper h) {
        var iron = new ItemStack(Items.IRON_INGOT);
        var copper = new ItemStack(Items.COPPER_INGOT);
        craft(h, "multiblock_port", 2, iron, ItemStack.EMPTY, iron,
                copper, new ItemStack(item("basic_circuit")), copper, iron, new ItemStack(item("basic_frame")), iron);
        var level = h.getLevel();
        var pos = build(h, 2, 8);
        var west = install(h, pos.west());
        var east = install(h, pos.east());
        var back = install(h, pos.north());
        var top = install(h, pos.above());
        var power = EnergyStorage.SIDED.find(level, pos.west(), Direction.EAST);
        h.assertTrue(power.getCapacity() == 0, "Port linked before ring validation");
        expectSide(h, pos, 8);
        var be = machine(h, pos);
        h.assertTrue(west.owner() == be && east.owner() == be && back.owner() == null && top.owner() == null
                && power.getCapacity() == 100_000, "Only the two lateral ports should link");
        var gold = ItemVariant.of(Items.GOLD_INGOT);
        var gas = FluidVariant.of(SinguloFabric.HYDROGEN);
        be.slots.setItem(2, new ItemStack(Items.GOLD_INGOT));
        be.slots.setItem(4, new ItemStack(Items.STICK));
        for (var dir : Direction.values()) {
            var items = ItemStorage.SIDED.find(level, pos.west(), dir);
            var feed = FluidStorage.SIDED.find(level, pos.east(), dir);
            var fe = EnergyStorage.SIDED.find(level, pos.west(), dir);
            try (var tx = Transaction.openOuter()) {
                var carbon = ItemVariant.of(item("carbon_dust"));
                h.assertTrue(items.insert(carbon, 1, tx) == 1 && items.extract(carbon, 1, tx) == 0
                        && items.extract(gold, 2, tx) == 1 && items.extract(ItemVariant.of(Items.STICK), 1, tx) == 0
                        && feed.insert(FluidVariant.of(Fluids.WATER), 1, tx) == 0
                        && feed.insert(gas, 9 * FluidConstants.BUCKET, tx) == 8 * FluidConstants.BUCKET
                        && feed.extract(gas, 1, tx) == 0 && fe.insert(12_000, tx) == 10_000 && fe.extract(1, tx) == 0,
                        "Wrong accelerator port access on " + dir);
            }
        }
        var feed = FluidStorage.SIDED.find(level, pos.east(), Direction.DOWN);
        var items = ItemStorage.SIDED.find(level, pos.west(), Direction.UP);
        var held = items.nonEmptyViews().iterator().next();
        h.assertTrue(held.getResource().equals(gold) && be.slots.getItem(0).isEmpty() && power.getAmount() == 0
                && be.menuValue(17) == 0, "Aborted port transfer left inventory, FE or fluid");
        supply(h, pos.west(), 4200);
        supply(h, pos.east(), 5800);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(be.powerPort().insert(1, tx) == 0 && feed.insert(gas, 81, tx) == 81, "Shared input limit");
            tx.commit();
        }
        var corner = pos.offset(-3, 0, 1);
        level.setBlockAndUpdate(corner, Blocks.AIR.defaultBlockState());
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(held.extract(gold, 1, tx) == 0 && items.extract(gold, 1, tx) == 0
                    && feed.insert(gas, 1, tx) == 0 && power.getCapacity() == 0, "Cached access after track break");
            tx.commit();
        }
        expectSide(h, pos, 0);
        level.setBlockAndUpdate(corner, Accelerator.magnet.defaultBlockState());
        expectSide(h, pos, 8);
        var restored = reload(h, pos);
        h.assertTrue(west.owner() == null, "Unverified replacement controller accepted");
        expectSide(h, pos, 8);
        h.assertTrue(west.owner() == restored && held.getAmount() == 0 && power.getAmount() == 10_000
                && restored.menuValue(17) == 1 && !west.saveWithoutMetadata(level.registryAccess()).contains("controller"),
                "Controller reload retained an old view or lost storage");
        level.setBlockAndUpdate(pos.west(), Blocks.AIR.defaultBlockState());
        var replacement = install(h, pos.west());
        expectSide(h, pos, 8);
        h.assertTrue(replacement.owner() == restored && west.owner() == null && power.getCapacity() == 0,
                "Port replacement reused a stale link");
        take(h, pos.west(), Items.GOLD_INGOT);
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        h.assertTrue(replacement.owner() == null && east.owner() == null, "Port survived controller removal");
        level.setBlockAndUpdate(pos, Accelerator.controller.defaultBlockState());
        expectSide(h, pos, 8);
        h.assertTrue(replacement.owner() == machine(h, pos) && machine(h, pos).slots.isEmpty()
                && machine(h, pos).menuValue(2) == 0 && machine(h, pos).menuValue(17) == 0, "Replacement inherited stock");
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        var rotated = pos.offset(-4, 0, 4);
        level.setBlockAndUpdate(rotated, Accelerator.controller.defaultBlockState());
        var south = install(h, rotated.south());
        var north = install(h, rotated.north());
        expectSide(h, rotated, 8);
        h.assertTrue(south.owner() == machine(h, rotated) && north.owner() == machine(h, rotated),
                "Port locations did not rotate with the ring");
        System.out.println("SINGULO_ACCELERATOR_PORT_OK faces=6 axes=2 lateral=2 grids=1 rollback=3 shared=10000 break=1 replaced=2");
        h.succeed();
    }

    private static SyncedInts listen(AcceleratorMenu menu) {
        var mirror = SyncedInts.client(AcceleratorMenu.WORDS);
        menu.addSlotListener(new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu m, int index, ItemStack stack) {}
            @Override public void dataChanged(AbstractContainerMenu m, int index, int value) {
                mirror.set(index, (short) value);
            }
        });
        return mirror;
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorMenuPowerAndSync(GameTestHelper h) {
        var level = h.getLevel();
        var pos = build(h, 2, 8);
        var be = machine(h, pos);
        var port = install(h, pos.east());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        h.assertTrue(AcceleratorMenu.at(1, player, pos.east()) == null, "Menu opened through unformed port");
        var old = be.saveWithoutMetadata(level.registryAccess());
        old.remove("enabled");
        be.loadWithComponents(old, level.registryAccess());
        be.tick();
        var menu = AcceleratorMenu.at(1, player, pos.east());
        player.containerMenu = menu;
        var mirror = listen(menu);
        menu.broadcastChanges();
        h.assertTrue(mirror.getInt(3) == 100_000 && mirror.getInt(5) == ProcessingMachine.IDLE
                && mirror.getInt(9) == 8 && mirror.getInt(10) == 3 && !menu.clickMenuButton(player, 2),
                "Wrong initial structure, capacity or power flags");
        player.getInventory().setItem(9, new ItemStack(item("carbon_dust")));
        h.assertTrue(!menu.quickMoveStack(player, AcceleratorMenu.PLAYER_START).isEmpty() && be.slots.getItem(0).is(item("carbon_dust"))
                && !menu.getSlot(2).mayPlace(new ItemStack(Items.GOLD_INGOT))
                && !menu.quickMoveStack(player, 0).isEmpty(), "Menu slot roles");
        var feed = FluidStorage.SIDED.find(level, pos.east(), Direction.NORTH);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(feed.insert(FluidVariant.of(SinguloFabric.HYDROGEN), FluidConstants.BUCKET / 20, tx)
                    == FluidConstants.BUCKET / 20, "Missing menu feed");
            tx.commit();
        }
        be.tick();
        menu.broadcastChanges();
        h.assertTrue(mirror.getInt(5) == ProcessingMachine.NO_POWER && mirror.getInt(1) == 80
                && mirror.getInt(16) == BuiltInRegistries.FLUID.getId(SinguloFabric.HYDROGEN) + 1
                && mirror.getInt(17) == 50, "Hydrogen or no-power sync");
        supply(h, pos.east(), 1200);
        be.tick();
        menu.broadcastChanges();
        h.assertTrue(mirror.getInt(5) == ProcessingMachine.RUNNING && mirror.getInt(0) == 1
                && mirror.getInt(20) == 300 && Float.intBitsToFloat(mirror.getInt(21)) == 1
                && mirror.getInt(22) == 0 && mirror.getInt(23) == 4
                && mirror.getInt(4) == 300 && mirror.getInt(2) == 900, "Active collision sync");
        player.setPos(pos.getX() + 44, pos.getY(), pos.getZ());
        h.assertTrue(!menu.clickMenuButton(player, 1), "Remote power edit");
        player.setPos(pos.getX() + 1, pos.getY(), pos.getZ());
        h.assertTrue(menu.clickMenuButton(player, 1), "Power stop");
        be.tick();
        menu.broadcastChanges();
        h.assertTrue(mirror.getInt(5) == ProcessingMachine.OFF && mirror.getInt(0) == 1
                && mirror.getInt(20) == 0 && mirror.getInt(21) == 0 && mirror.getInt(23) == 0
                && mirror.getInt(2) == 900 && mirror.getInt(4) == 0 && mirror.getInt(10) == 2, "Paused sync");
        var restored = reload(h, pos);
        restored.tick();
        h.assertTrue(!menu.clickMenuButton(player, 1) && port.owner() == restored, "Old menu edited replacement");
        var reopened = AcceleratorMenu.at(2, player, pos);
        player.containerMenu = reopened;
        var data = listen(reopened);
        reopened.broadcastChanges();
        h.assertTrue(data.getInt(5) == ProcessingMachine.OFF && data.getInt(0) == 1 && data.getInt(17) == 50
                && data.getInt(2) == 900 && reopened.clickMenuButton(player, 1), "Paused reload");
        restored.slots.setItem(2, new ItemStack(Items.STICK, 64));
        restored.slots.setItem(3, new ItemStack(Items.STICK, 64));
        restored.tick();
        reopened.broadcastChanges();
        h.assertTrue(data.getInt(5) == ProcessingMachine.OUTPUT_FULL && data.getInt(2) == 900
                && data.getInt(0) == 1 && !reopened.quickMoveStack(player, 3).isEmpty(), "Full outputs or withdrawal");
        restored.tick();
        reopened.broadcastChanges();
        h.assertTrue(data.getInt(0) == 2 && data.getInt(2) == 600 && data.getInt(17) == 50, "Wrong resume payment");
        level.setBlockAndUpdate(pos.offset(-3, 0, 1), Blocks.AIR.defaultBlockState());
        restored.tick();
        reopened.broadcastChanges();
        h.assertTrue(data.getInt(5) == ProcessingMachine.UNFORMED && data.getInt(9) == 0 && data.getInt(0) == 0,
                "Broken structure status");
        System.out.println("SINGULO_ACCELERATOR_MENU_OK statuses=6 pause=300 reload=1 resume=600 hydrogen=50mB stale=denied");
        h.succeed();
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorPortEjectsWhileStopped(GameTestHelper h) {
        var level = h.getLevel();
        var pos = build(h, 2, 8);
        var be = machine(h, pos);
        var p = pos.east();
        var port = install(h, p);
        be.tick();
        be.togglePower();
        pair(h, p, "carbon_dust");
        supply(h, p, 1000);
        be.slots.setItem(2, new ItemStack(Items.GOLD_INGOT, 3));
        be.slots.setItem(3, new ItemStack(CosmicMuonCollector.BUNDLE));
        var target = p.above();
        level.setBlockAndUpdate(target, Blocks.BARREL.defaultBlockState());
        var barrel = (Container) level.getBlockEntity(target);
        for (int i = 1; i < barrel.getContainerSize(); i++) barrel.setItem(i, new ItemStack(Items.STICK, 64));
        barrel.setItem(0, new ItemStack(Items.GOLD_INGOT, 63));
        port.tick();
        boolean phase = (level.getGameTime() + p.asLong()) % 8 == 0;
        h.assertTrue(barrel.getItem(0).getCount() == (phase ? 64 : 63), "Unexpected initial ejection phase");
        h.runAfterDelay(10, () -> {
            h.assertTrue(barrel.getItem(0).getCount() == 64 && be.slots.getItem(2).getCount() == 2
                    && be.slots.getItem(3).getCount() == 1, "Partial acceptance lost product");
            barrel.removeItem(1, 64);
            barrel.removeItem(2, 64);
            h.runAfterDelay(10, () -> {
                h.assertTrue(barrel.countItem(Items.GOLD_INGOT) == 66 && barrel.countItem(CosmicMuonCollector.BUNDLE) == 1
                        && be.slots.getItem(2).isEmpty() && be.slots.getItem(3).isEmpty()
                        && be.slots.getItem(0).getCount() == 1 && be.slots.getItem(1).getCount() == 1
                        && be.menuValue(2) == 1000 && be.menuValue(5) == ProcessingMachine.OFF,
                        "Stopped output transfer fed back inputs or spent power");
                System.out.println("SINGULO_ACCELERATOR_EJECT_OK interval=8 stopped=1 partial=1 gold=3 bundle=1 inputs=2");
                h.succeed();
            });
        });
    }

    private static void gas(GameTestHelper h, Accelerator be, int mb) {
        long amount = mb * (FluidConstants.BUCKET / 1000);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(be.fluidPort().insert(FluidVariant.of(SinguloFabric.HYDROGEN), amount, tx) == amount,
                    "Hydrogen fixture was not accepted");
            tx.commit();
        }
    }

    static long savedCredit(Accelerator be) {
        return be.saveWithoutMetadata(be.getLevel().registryAccess()).getLong("paid_fe");
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorUpgradeCreditAcrossSwaps(GameTestHelper h) {
        var pos = build(h, 2, 8);
        var be = machine(h, pos);
        gas(h, be, 50);
        supply(h, pos, 150);
        be.tick();
        var access = h.getLevel().registryAccess();
        var legacy = be.saveWithoutMetadata(access);
        legacy.remove("work_rate");
        be.loadWithComponents(legacy, access);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        var menu = AcceleratorMenu.at(1, player, pos);
        player.containerMenu = menu;
        var bag = player.getInventory();
        bag.setItem(9, new ItemStack(SinguloFabric.OVERCLOCK_CHIP, 2));
        bag.setItem(10, new ItemStack(Accelerator.upgrade));
        h.assertTrue(!menu.quickMoveStack(player, 6).isEmpty() && bag.getItem(9).getCount() == 1
                && be.slots.getItem(4).getCount() == 1 && menu.quickMoveStack(player, 7).isEmpty()
                && !menu.getSlot(4).mayPlace(new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1))
                && !menu.getSlot(5).mayPlace(new ItemStack(Accelerator.upgrade)), "Overlapping upgrade roles");
        be.tick();
        h.assertTrue(be.menuValue(1) == 27 && be.menuValue(4) == 1200 && savedCredit(be) == 150
                && be.menuValue(5) == ProcessingMachine.NO_POWER, "Legacy credit changed on stalled swap");
        menu.quickMoveStack(player, 4);
        be.tick();
        h.assertTrue(Float.intBitsToFloat(be.menuValue(22)) == .5f && savedCredit(be) == 150,
                "Unpowered round trip lost a fraction");
        menu.quickMoveStack(player, 6);
        supply(h, pos, 998);
        be.tick();
        // 150/24000 * 32400 = 202.5 -> 202 paid FE; 998 more completes one tick.
        h.assertTrue(savedCredit(be) == 1200 && be.menuValue(0) == 1 && be.menuValue(2) == 0, "Overclock rounding");
        be.togglePower();
        menu.quickMoveStack(player, 4);
        menu.quickMoveStack(player, 7);
        be = reload(h, pos);
        supply(h, pos, 104);
        be.tick();
        h.assertTrue(be.slots.getItem(4).is(Accelerator.upgrade) && savedCredit(be) == 1200
                && be.menuValue(2) == 104 && be.menuValue(5) == ProcessingMachine.OFF, "Offline swap changed credit");
        be.togglePower();
        be.slots.setItem(2, new ItemStack(Items.STICK, 64));
        be.slots.setItem(3, new ItemStack(Items.STICK, 64));
        be.tick();
        h.assertTrue(savedCredit(be) == 1200 && be.menuValue(5) == ProcessingMachine.OUTPUT_FULL
                && be.menuValue(2) == 104, "Blocked repricing spent energy");
        be.slots.removeItem(2, 64);
        be.tick();
        // 1200/32400 * 8000 -> 296, then 104 actual FE.
        h.assertTrue(savedCredit(be) == 400 && be.menuValue(1) == 40 && be.menuValue(4) == 200
                && be.menuValue(0) == 2 && be.menuValue(2) == 0, "Wrong monopole price or progress");
        supply(h, pos, 7599);
        for (int i = 0; i < 38; i++) be.tick();
        be = reload(h, pos);
        be.tick();
        h.assertTrue(savedCredit(be) == 7999 && be.slots.getItem(2).isEmpty() && be.menuValue(17) == 50,
                "Upgrade completed without final FE");
        supply(h, pos, 1);
        be.tick();
        take(h, pos, CosmicMuonCollector.BUNDLE);
        var restored = reload(h, pos);
        restored.tick();
        h.assertTrue(restored.menuValue(2) == 0 && restored.menuValue(17) == 0 && savedCredit(restored) == 0
                && restored.slots.getItem(2).isEmpty(), "Finished upgraded collision replayed");
        System.out.println("SINGULO_ACCELERATOR_SWAP_OK legacy=150 chip=27x1200 mono=40x200 held=7999 final=1");
        h.succeed();
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorBufferAndRateLimits(GameTestHelper h) {
        var p = new java.util.Properties();
        p.setProperty("machineEnergyMultiplier", "1.25");
        p.setProperty("machineBufferMultiplier", "1.5");
        p.setProperty("overclockPowerMultiplier", "1.2");
        p.setProperty("overclockSpeedMultiplier", "2.5");
        var rates = AcceleratorRates.parse(p);
        var chip = new ItemStack(SinguloFabric.OVERCLOCK_CHIP);
        var mono = new ItemStack(Accelerator.upgrade);
        h.assertTrue(rates.receive() == 15000 && rates.capacity(true) == 1_500_000 && rates.capacity(false) == 150_000
                && rates.duration(80, 8, chip) == 32 && rates.usage(300, chip) == 450
                && rates.usage(400, mono) == 334, "Custom multipliers or ceiling");
        p.setProperty("overclockSpeedMultiplier", "1e-6");
        p.setProperty("machineBufferMultiplier", "1e9");
        p.setProperty("machineEnergyMultiplier", "1e9");
        rates = AcceleratorRates.parse(p);
        h.assertTrue(rates.capacity(true) == Integer.MAX_VALUE && rates.receive() == Integer.MAX_VALUE
                && rates.usage(600, chip) == Integer.MAX_VALUE && rates.duration(400, 16, chip) == 200_000_000,
                "Extreme settings wrapped");
        for (String bad : List.of("NaN", "Infinity", "0.0000001", "1000000001")) {
            p.setProperty("overclockSpeedMultiplier", bad);
            boolean rejected = false;
            try { AcceleratorRates.parse(p); } catch (IllegalArgumentException expected) { rejected = true; }
            h.assertTrue(rejected, "Invalid multiplier accepted " + bad);
        }
        var pos = build(h, 2, 8);
        install(h, pos.east());
        var be = machine(h, pos);
        be.tick();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX(), pos.getY(), pos.getZ());
        var menu = AcceleratorMenu.at(1, player, pos);
        player.containerMenu = menu;
        player.getInventory().setItem(9, new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        h.assertTrue(!menu.quickMoveStack(player, 6).isEmpty() && be.menuValue(3) == 1_000_000, "Mk1 slot");
        var power = EnergyStorage.SIDED.find(h.getLevel(), pos.east(), Direction.DOWN);
        h.onEachTick(() -> {
            if (power.getAmount() < 110_000) {
                supply(h, pos.east(), 10_000);
                try (var tx = Transaction.openOuter()) {
                    h.assertTrue(be.powerPort().insert(1, tx) == 0, "Mk1 must not raise receipt");
                }
                return;
            }
            h.assertTrue(!menu.quickMoveStack(player, 5).isEmpty(), "Remove Mk1 with surplus");
            var saved = reload(h, pos);
            gas(h, saved, 50);
            var high = new AcceleratorRates(334, 1, 3, 4);
            saved.tick(high, () -> 1);
            h.assertTrue(power.getCapacity() == 100_000 && power.getAmount() == 110_000
                    && saved.menuValue(5) == ProcessingMachine.NO_POWER, "Surplus bypassed capacity requirement");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(1, tx) == 0, "Surplus accepted more power");
            }
            saved.tick();
            h.assertTrue(power.getAmount() == 109_700 && savedCredit(saved) == 300,
                    "Surplus not usable for an ordinary collision");
            int n = player.getInventory().countItem(SinguloFabric.CAPACITY_UPGRADE_1);
            h.assertTrue(n == 1 && saved.slots.getItem(5).isEmpty(), "Buffer removal duplicated item");
            System.out.println("SINGULO_ACCELERATOR_BUFFER_OK input=10000 surplus=110000 spent=300 custom=1 cap=int");
            h.succeed();
        });
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorLongRingExactDraw(GameTestHelper h) {
        // Isolate the monopole stream. A separate test drives the independent containment roll.
        var sealed = new AcceleratorRates(1, 1, 3, 4, false, 512, 8);
        var pos = build(h, 2, 32);
        var be = machine(h, pos);
        gas(h, be, 100);
        supply(h, pos, 5999);
        for (int i = 0; i < 20; i++) be.tick(AcceleratorRates.DEFAULT, () -> {
            throw new AssertionError("Rolled before completion");
        });
        h.assertTrue(be.side() == 32 && be.menuValue(1) == 20 && savedCredit(be) == 5999, "Long ring price");
        supply(h, pos, 1);
        be.tick(sealed, () -> Math.nextDown(.001));
        h.assertTrue(be.slots.getItem(3).is(Accelerator.monopole) && be.menuValue(17) == 50, "Draw below boundary");
        take(h, pos, CosmicMuonCollector.BUNDLE);
        var magnetic = be.slots.removeItem(3, 1);
        var plate = new ItemStack(item("steel_plate"));
        var air = ItemStack.EMPTY;
        var upgrade = craft(h, "monopole_upgrade", 1, plate, magnetic, plate,
                air, new ItemStack(item("superconducting_coil")), air);
        be.slots.setItem(4, upgrade);
        be = reload(h, pos);
        supply(h, pos, 2000);
        for (int i = 0; i < 10; i++) be.tick(sealed, () -> .001);
        h.assertTrue(be.slots.getItem(2).is(CosmicMuonCollector.BUNDLE) && be.slots.getItem(3).isEmpty()
                && be.menuValue(17) == 0 && be.menuValue(2) == 0, "Exact boundary gave a bonus");
        var zero = new AcceleratorRates(0, 1, 3, 4, false, 512, 8);
        gas(h, be, 50);
        for (int i = 0; i < 9; i++) be.tick(zero, () -> .5);
        be = reload(h, pos);
        h.assertTrue(be.menuValue(0) == 9 && savedCredit(be) == 0 && be.menuValue(17) == 50,
                "Explicit zero-price ticks confused with FE");
        be.tick(zero, () -> .5);
        h.assertTrue(be.slots.getItem(2).getCount() == 2 && be.menuValue(17) == 0,
                "Explicit zero tariff lost ingredient or duration checks");
        var small = build(h, 3, 8);
        var shortRing = machine(h, small);
        gas(h, shortRing, 100);
        shortRing.slots.setItem(4, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        var fast = new AcceleratorRates(1.25, 1, 1e9, 1.2);
        supply(h, small, 900);
        shortRing.tick(fast, () -> .00025);
        h.assertTrue(shortRing.menuValue(1) == 1 && shortRing.menuValue(20) == 450
                && shortRing.slots.getItem(3).isEmpty(), "Short ring exact draw or speed floor");
        shortRing.tick(fast, () -> Math.nextDown(.00025));
        h.assertTrue(shortRing.slots.getItem(3).is(Accelerator.monopole) && shortRing.menuValue(2) == 0
                && shortRing.slots.getItem(2).getCount() == 2 && shortRing.menuValue(17) == 0,
                "Short ring drew the wrong number of products");
        System.out.println("SINGULO_ACCELERATOR_DRAW_OK sides=8,32 thresholds=0.00025,0.001 below=1 equal=0 crafted=1 zero=10");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void acceleratorNihoniumFrameBoard(GameTestHelper h) {
        var level = h.getLevel();
        var id = SinguloFabric.id("precision_assembler/nihonium_frame");
        var recipe = (ProcessingMachineRecipe) level.getRecipeManager().byKey(id).orElseThrow().value();
        var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
        var ops = level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        var board = codec.encodeStart(ops, recipe).getOrThrow().getAsJsonObject();
        h.assertTrue(recipe.stage() == 3 && recipe.energy() == 400 && recipe.time() == 200
                && recipe.result().is(item("nihonium_frame")) && recipe.result().getCount() == 1
                && codec.parse(ops, board).result().isPresent(), "Original frame board failed to load");
        for (var key : List.of("stage", "time", "energy", "shape", "ingredients", "result")) {
            var changed = board.deepCopy();
            switch (key) {
                case "stage" -> changed.addProperty(key, 2);
                case "time" -> changed.addProperty(key, 199);
                case "energy" -> changed.addProperty(key, 399);
                case "shape" -> changed.getAsJsonArray(key).set(1, new com.google.gson.JsonPrimitive(" C   "));
                case "ingredients" -> changed.getAsJsonArray(key).get(1).getAsJsonObject()
                        .add("ingredient", com.google.gson.JsonParser.parseString("{\"item\":\"singulo:steel_plate\"}"));
                case "result" -> changed.getAsJsonObject(key).addProperty("count", 2);
            }
            h.assertTrue(codec.parse(ops, changed).error().isPresent(), "Incorrect frame " + key + " accepted");
        }
        System.out.println("SINGULO_NH_FRAME_BOARD_OK stage=3 time=200 rate=400 rejected=6");
        h.succeed();
    }

    static ProcessingMachine reloadProcessor(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var saved = level.getBlockEntity(pos).saveWithoutMetadata(level.registryAccess());
        level.removeBlockEntity(pos);
        var machine = new ProcessingMachine(pos, level.getBlockState(pos));
        level.setBlockEntity(machine);
        machine.loadWithComponents(saved, level.registryAccess());
        return machine;
    }

    // Independently lay out the RC1 horizontal slices, front to back, from floor to roof.
    static BlockPos compactorShell(GameTestHelper h, Direction back, CompactorAssembly parts) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(25, parts == null ? 1 : 2, 15));
        CompactorShell.build(pos, back, (part, target) -> {
            if (parts == null) level.setBlockAndUpdate(target, part.defaultBlockState());
            else if (part != Blocks.AIR && part != DegenerateCompactor.anvil) parts.place(part, target);
            else h.assertTrue(level.getBlockState(target).isAir(), "Obstructed build site");
        });
        return pos;
    }

    // Focused shape and payment tests start with a fixed input. The chain builds from stock.
    private static BlockPos compactor(GameTestHelper h, Direction back) {
        var pos = compactorShell(h, back, null);
        var port = ItemStorage.SIDED.find(h.getLevel(), pos, Direction.UP);
        var mass = ItemVariant.of(item("compressed_block_2"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(mass, 6, tx) == 6
                    && port.insert(ItemVariant.of(item("pressure_crystal")), 1, tx) == 1
                    && port.extract(mass, 1, tx) == 0, "Compactor input or slot roles");
            tx.commit();
        }
        return pos;
    }

    static DegenerateCompactor reloadCompactor(GameTestHelper h, BlockPos p) {
        var level = h.getLevel();
        var saved = level.getBlockEntity(p).saveWithoutMetadata(level.registryAccess());
        level.removeBlockEntity(p);
        var next = new DegenerateCompactor(p, level.getBlockState(p));
        level.setBlockEntity(next);
        next.loadWithComponents(saved, level.registryAccess());
        return next;
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 340)
    public void compactorPortPaymentAndEjection(GameTestHelper h) {
        var level = h.getLevel();
        var pos = compactorShell(h, Direction.SOUTH, null);
        var machine = (DegenerateCompactor) level.getBlockEntity(pos);
        var p = pos.west();
        var a = install(h, p);
        var b = install(h, p.above());
        var port = ItemStorage.SIDED.find(level, p, Direction.NORTH);
        var energy = EnergyStorage.SIDED.find(level, p, Direction.NORTH);
        var second = EnergyStorage.SIDED.find(level, p.above(), Direction.SOUTH);
        var mass = ItemVariant.of(item("compressed_block_2"));
        var crystal = ItemVariant.of(item("pressure_crystal"));
        var result = item("degenerate_precursor");
        var product = ItemVariant.of(result);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(p.getX() + .5, p.getY(), p.getZ() - 1);
        h.assertTrue(energy.getCapacity() == 0 && AcceleratorMenu.at(1, player, p) == null, "Port opened before formation");
        long[] budget = {0};
        h.onEachTick(() -> {
            if (budget[0] <= 0) return;
            supply(h, p, 400_000);
            budget[0] -= 400_000;
        });
        // The existing output stack is a partial-acceptance fixture. Manufacture exactly one more.
        machine.slots.setItem(4, new ItemStack(result, 63));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(a.owner() == machine && b.owner() == machine, "Panel links"))
                .thenExecute(() -> {
                    var menu = AcceleratorMenu.at(2, player, p);
                    h.assertTrue(menu != null && menu.compactor() && menu.value(9) == 5, "Wrong controller from port");
                    for (var face : Direction.values()) {
                        var items = ItemStorage.SIDED.find(level, p, face);
                        var fe = EnergyStorage.SIDED.find(level, p, face);
                        var fluid = FluidStorage.SIDED.find(level, p, face);
                        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
                        try (var tx = Transaction.openOuter()) {
                            h.assertTrue(items.insert(mass, 6, tx) == 6 && items.extract(mass, 1, tx) == 0
                                    && items.extract(product, 64, tx) == 63 && fe.insert(500_000, tx) == 400_000
                                    && fe.extract(1, tx) == 0 && second.insert(1, tx) == 0
                                    && machine.powerPort().insert(1, tx) == 0
                                    && fluid.supportsInsertion() && !fluid.supportsExtraction()
                                    && fluid.insert(FluidVariant.of(Fluids.WATER), 1, tx) == 0
                                    && fluid.insert(FluidVariant.of(SinguloFabric.HYDROGEN), 1, tx) == 0
                                    && fluid.insert(nitrogen, 9 * FluidConstants.BUCKET, tx) == 8 * FluidConstants.BUCKET
                                    && fluid.extract(nitrogen, 1, tx) == 0
                                    && FluidStorage.SIDED.find(level, pos, face).insert(nitrogen, 1, tx) == 0
                                    && FluidStorage.SIDED.find(level, p.above(), face).insert(nitrogen, 1, tx) == 0,
                                    "Wrong compactor port roles: " + face);
                        }
                    }
                    h.assertTrue(energy.getAmount() == 0 && energy.getCapacity() == 4_000_000
                            && machine.slots.getItem(0).isEmpty() && machine.slots.getItem(4).getCount() == 63
                            && menu.value(16) == 0 && menu.value(17) == 0,
                            "Rollback altered stock or power");
                    try (var tx = Transaction.openOuter()) {
                        var upper = ItemStorage.SIDED.find(level, p.above(), Direction.UP);
                        h.assertTrue(port.insert(mass, 6, tx) == 6 && upper.insert(crystal, 1, tx) == 1, "Port feed");
                        tx.commit();
                    }
                    budget[0] = 4_000_000;
                }).thenWaitUntil(() -> h.assertTrue(machine.slots.getItem(4).getCount() == 64, "Missing paid product"))
                .thenExecute(() -> {
                    h.assertTrue(machine.slots.countItem(result) == 64 && machine.slots.getItem(0).isEmpty()
                            && machine.slots.getItem(1).isEmpty() && budget[0] == 0 && energy.getAmount() == 0
                            && machine.paid() == 0, "Incorrect payment or feedback through the other port");
                    var held = port.nonEmptyViews().iterator().next();
                    var next = reloadCompactor(h, pos);
                    h.assertTrue(energy.getCapacity() == 0 && held.getAmount() == 0 && !next.formed()
                            && !a.saveWithoutMetadata(level.registryAccess()).contains("controller"), "Link survived reload");
                    try (var tx = Transaction.openOuter()) {
                        h.assertTrue(held.extract(product, 1, tx) == 0 && port.extract(product, 1, tx) == 0,
                                "Stale extraction");
                        tx.commit();
                    }
                }).thenWaitUntil(() -> h.assertTrue(energy.getCapacity() == 4_000_000, "Port failed to reconnect"))
                .thenExecute(() -> {
                    var next = (DegenerateCompactor) level.getBlockEntity(pos);
                    next.togglePower();
                    h.assertTrue(a.owner() == next && b.owner() == next && next.slots.getItem(4).getCount() == 64,
                            "Reconnected stock missing");
                    level.setBlockAndUpdate(p.north(), Blocks.BARREL.defaultBlockState());
                    var barrel = (Container) level.getBlockEntity(p.north());
                    for (int i = 1; i < barrel.getContainerSize(); i++) barrel.setItem(i, new ItemStack(Items.STICK, 64));
                    barrel.setItem(0, new ItemStack(result, 63));
                    boolean phase = (level.getGameTime() + p.asLong()) % 8 == 0;
                    a.tick();
                    h.assertTrue(barrel.countItem(result) == (phase ? 64 : 63), "Wrong port interval");
                }).thenIdle(10).thenExecute(() -> {
                    var barrel = (Container) level.getBlockEntity(p.north());
                    var next = (DegenerateCompactor) level.getBlockEntity(pos);
                    h.assertTrue(!next.enabled() && barrel.countItem(result) == 64 && next.slots.getItem(4).getCount() == 63
                            && next.slots.countItem(result) == 63, "Failed partial transfer or self-feed");
                    barrel.removeItem(1, 64);
                }).thenIdle(10).thenExecute(() -> {
                    var barrel = (Container) level.getBlockEntity(p.north());
                    var next = (DegenerateCompactor) level.getBlockEntity(pos);
                    h.assertTrue(barrel.countItem(result) == 127 && next.slots.isEmpty() && energy.getAmount() == 0
                            && second.getAmount() == 0 && next.paid() == 0, "Unexpected duplicate output");
                    System.out.println("SINGULO_COMPACTOR_PORT_OK faces=6 shared=400000 FE=4000000 made=1 initial=126 total=127 reload=1 stopped=1");
                }).thenSucceed();
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 290)
    public void compactorPortRotatesAndDisconnects(GameTestHelper h) {
        var level = h.getLevel();
        var pos = compactorShell(h, Direction.SOUTH, null);
        var machine = (DegenerateCompactor) level.getBlockEntity(pos);
        var old = pos.west();
        var port = install(h, old);
        var cached = EnergyStorage.SIDED.find(level, old, Direction.NORTH);
        var inlet = FluidStorage.SIDED.find(level, old, Direction.SOUTH);
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        var ram = pos.south(2).above(3);
        var wrong = install(h, ram);
        var rotated = pos.east(2).north().below();
        h.startSequence().thenIdle(43).thenExecute(() -> {
            h.assertTrue(!machine.formed() && port.owner() == null && wrong.owner() == null
                    && cached.getCapacity() == 0, "Port substituted for ram or partial shell linked");
            level.setBlockAndUpdate(ram, DegenerateCompactor.ram.defaultBlockState());
        }).thenWaitUntil(() -> h.assertTrue(port.owner() == machine, "Repair did not connect"))
                .thenExecute(() -> {
                    supply(h, old, 12_345);
                    try (var tx = Transaction.openOuter()) {
                        h.assertTrue(inlet.insert(nitrogen, 91, tx) == 91, "Initial coolant");
                        tx.commit();
                    }
                    level.setBlockAndUpdate(ram, Blocks.AIR.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(!machine.formed() && port.owner() == null, "Broken shell still linked"))
                .thenExecute(() -> {
                    try (var tx = Transaction.openOuter()) {
                        h.assertTrue(cached.getCapacity() == 0 && cached.insert(1, tx) == 0
                                && !inlet.supportsInsertion() && inlet.insert(nitrogen, 1, tx) == 0
                                && machine.powerPort().getAmount() == 12_345, "Cached port accessed broken controller");
                        tx.commit();
                    }
                    CompactorShell.build(pos, Direction.EAST, (part, target) -> {
                        if (!target.equals(pos)) level.setBlockAndUpdate(target, part.defaultBlockState());
                    });
                    install(h, rotated);
                }).thenWaitUntil(() -> h.assertTrue(machine.formed(), "Rotated shell not recognized"))
                .thenExecute(() -> {
                    var current = (AcceleratorPort) level.getBlockEntity(rotated);
                    var held = EnergyStorage.SIDED.find(level, rotated, Direction.DOWN);
                    var rotatedTank = FluidStorage.SIDED.find(level, rotated, Direction.DOWN);
                    h.assertTrue(!inlet.supportsInsertion() && rotatedTank.iterator().next().getAmount() == 91,
                            "Rotating lost fractional coolant or kept a stale inlet");
                    h.assertTrue(current.owner() == machine && port.owner() == null && cached.getCapacity() == 0
                            && held.getAmount() == 12_345, "Wrong orientation or stale side");
                    level.setBlockAndUpdate(rotated, Blocks.AIR.defaultBlockState());
                    var replacement = install(h, rotated);
                    h.assertTrue(current.owner() == null && held.getCapacity() == 0 && replacement.owner() == null
                            && !rotatedTank.supportsInsertion(),
                            "Replaced port retained stale access");
                }).thenWaitUntil(() -> h.assertTrue(((AcceleratorPort) level.getBlockEntity(rotated)).owner() == machine,
                        "Port at unchanged coordinates did not reconnect"))
                .thenExecute(() -> {
                    var current = (AcceleratorPort) level.getBlockEntity(rotated);
                    var live = EnergyStorage.SIDED.find(level, rotated, Direction.DOWN);
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    h.assertTrue(current.owner() == null && live.getCapacity() == 0, "Removed controller still accessible");
                    System.out.println("SINGULO_COMPACTOR_PORT_RELINK_OK invalid=ram break=1 repaired=1 south_to_east=1 replaced=1 removed=1");
                }).thenSucceed();
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 950)
    public void compactorLiningBoard(GameTestHelper h) {
        var level = h.getLevel();
        var pos = compactor(h, Direction.SOUTH);
        var be = (DegenerateCompactor) level.getBlockEntity(pos);
        var panels = new java.util.ArrayList<BlockPos>();
        CompactorShell.build(pos, Direction.SOUTH, (block, at) -> {
            if (block == DegenerateCompactor.plate) panels.add(at);
        });
        var ram = pos.south(2).above(3);
        var lining = DegenerateCompactor.lining;
        var bench = pos.north(5);
        level.setBlockAndUpdate(bench, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var board = (ProcessingMachine) level.getBlockEntity(bench);
        var grid = board.inventory();
        var stock = new SimpleContainer(new ItemStack(HawkingAssembly.PLATE, 6));
        arrangeFrame(grid, stock, 5);
        supply(h, bench, 80_000);
        int[] budget = {0};
        h.onEachTick(() -> {
            if (budget[0] > 0) {
                int amount = Math.min(400_000, budget[0]);
                supply(h, pos, amount);
                budget[0] -= amount;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(grid.getItem(board.outputSlot()).is(item("nihonium_frame")),
                "Missing manufactured frame")).thenExecute(() -> {
            var frame = take(h, bench, item("nihonium_frame"));
            h.assertTrue(grid.isEmpty() && board.energy().getAmount() == 0, "Frame settlement");
            for (int cell : new int[]{4, 6, 14, 16}) grid.setItem(cell, stock.removeItem(0, 1));
            for (int cell : new int[]{5, 9, 11}) grid.setItem(cell, new ItemStack(item("steel_plate")));
            grid.setItem(15, frame);
            supply(h, bench, 15_999);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(board.progress() == 0 && board.energy().getAmount() == 15_999 && stock.isEmpty(),
                    "Incomplete lining board charged");
            // This independent lining board test supplies the original stage-five ingot.
            grid.setItem(10, new ItemStack(item("collapsar_ingot")));
        }).thenWaitUntil(() -> h.assertTrue(board.progress() == 159, "Lining cost")).thenExecute(() -> {
            h.assertTrue(board.energy().getAmount() == 99 && grid.getItem(board.outputSlot()).isEmpty(), "Early lining");
            supply(h, bench, 1);
        }).thenWaitUntil(() -> h.assertTrue(grid.getItem(board.outputSlot()).getCount() == 4, "Four linings"))
                .thenExecute(() -> {
                    var made = grid.removeItem(board.outputSlot(), 4);
                    h.assertTrue(made.is(lining.asItem()) && grid.isEmpty() && board.energy().getAmount() == 0
                            && be.menuValue(15) == 0 && be.menuValue(1) == 200, "Unlined or ingredient mismatch");
                    for (int i = 0; i < 4; i++) {
                        h.assertTrue(made.split(1).is(lining.asItem()), "Missing panel");
                        level.setBlockAndUpdate(panels.get(i), lining.defaultBlockState());
                    }
                    h.assertTrue(made.isEmpty(), "Unspent panel");
                }).thenWaitUntil(() -> h.assertTrue(be.menuValue(15) == 4, "Panel count"))
                .thenExecute(() -> {
                    h.assertTrue(be.menuValue(1) == 167 && be.menuValue(4) == 20_000, "RC1 1.2x rounding");
                    level.setBlockAndUpdate(ram, lining.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(!be.formed() && be.menuValue(15) == 0, "Lining replaced a ram"))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(ram, DegenerateCompactor.ram.defaultBlockState());
                    // Supply the extra plates only for the independent saturation boundary.
                    for (int i = 4; i < 21; i++) level.setBlockAndUpdate(panels.get(i), lining.defaultBlockState());
                }).thenWaitUntil(() -> h.assertTrue(be.menuValue(15) == 21 && be.menuValue(1) == 100, "Cap above 20"))
                .thenExecute(() -> {
                    install(h, panels.get(20));
                    h.assertTrue(DegenerateCompactor.liningFactor(20) == 2, "20 panels must double speed");
                }).thenWaitUntil(() -> h.assertTrue(be.menuValue(15) == 20 && be.menuValue(1) == 100, "Port counts as lining"))
                .thenExecute(() -> budget[0] = 1_999_999)
                .thenWaitUntil(() -> h.assertTrue(be.paid() == 1_999_999 && be.slots.getItem(4).isEmpty(), "Lined debit"))
                .thenExecute(() -> supply(h, panels.get(20), 1))
                .thenWaitUntil(() -> h.assertTrue(be.slots.getItem(4).getCount() == 1, "No lined product"))
                .thenExecute(() -> {
                    take(h, panels.get(20), item("degenerate_precursor"));
                    h.assertTrue(be.paid() == 0 && be.powerPort().getAmount() == 0 && be.slots.isEmpty(), "Lined residual");
                    System.out.println("SINGULO_COMPACTOR_LINING_OK frame=80000 board=16000 made=4 ticks=200/167/100 cap=20+ FE=2000000");
                }).thenSucceed();
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 350)
    public void compactorUpgradesAndCredit(GameTestHelper h) {
        var pos = compactor(h, Direction.SOUTH);
        var level = h.getLevel();
        var machine = new DegenerateCompactor[]{(DegenerateCompactor) level.getBlockEntity(pos)};
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() - 1);
        var bag = player.getInventory();
        var menu = machine[0].createMenu(1, bag, player);
        player.containerMenu = menu;
        var chip = new ItemStack(SinguloFabric.OVERCLOCK_CHIP);
        var plate = new ItemStack(item("steel_plate"));
        var coil = new ItemStack(item("superconducting_coil"));
        var red = new ItemStack(Items.REDSTONE);
        var buffer = craft(h, "capacity_upgrade_1", 1, coil, plate, coil, red, new ItemStack(item("basic_circuit")),
                red, coil, plate, coil);
        var mono = craft(h, "monopole_upgrade", 1, plate, new ItemStack(Accelerator.monopole), plate,
                ItemStack.EMPTY, coil, ItemStack.EMPTY);
        bag.setItem(9, chip.copyWithCount(2));
        bag.setItem(10, buffer);
        bag.setItem(11, mono);
        h.assertTrue(!menu.getSlot(5).mayPlace(buffer) && !menu.getSlot(6).mayPlace(chip)
                && !menu.getSlot(5).mayPlace(new ItemStack(DegenerateCompactor.lining))
                && !menu.getSlot(6).mayPlace(new ItemStack(Items.STICK)), "Rail roles");
        supply(h, pos, 30_001);
        int[] budget = {0};
        h.onEachTick(() -> {
            if (budget[0] > 0) {
                int n = Math.min(80_000, budget[0]); // Supply only the per-tick draw to avoid saturating the 4M buffer.
                supply(h, pos, n);
                budget[0] -= n;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(machine[0].paid() == 30_001, "Unmodified debit"))
                .thenExecute(() -> {
                    h.assertTrue(!menu.quickMoveStack(player, 9).isEmpty() && !menu.quickMoveStack(player, 8).isEmpty()
                            && menu.quickMoveStack(player, 7).isEmpty(), "Upgrade priority");
                }).thenWaitUntil(() -> h.assertTrue(menu.value(1) == 100 && menu.value(4) == 13_334, "Monopole rounding"))
                .thenExecute(() -> {
                    h.assertTrue(menu.value(3) == 4_000_000 && !menu.quickMoveStack(player, 5).isEmpty()
                            && !menu.quickMoveStack(player, 7).isEmpty() && bag.getItem(9).getCount() == 1
                            && menu.quickMoveStack(player, 7).isEmpty(), "Mk1 floor or duplicate chip");
                }).thenWaitUntil(() -> h.assertTrue(menu.value(1) == 67 && menu.value(4) == 80_000, "Overclock terms"))
                .thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(be.paid() == 30_001 && be.powerPort().getAmount() == 0, "Stalled swaps rounded work");
                    be.togglePower();
                    machine[0] = reloadCompactor(h, pos);
                    supply(h, pos, 80_000);
                }).thenIdle(5).thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(!be.enabled() && be.paid() == 30_001 && be.powerPort().getAmount() == 80_000
                            && be.slots.getItem(5).is(chip.getItem()) && be.slots.getItem(6).is(SinguloFabric.CAPACITY_UPGRADE_1)
                            && menu.quickMoveStack(player, 6).isEmpty(), "Paused slots, payment or stale menu");
                    try (var tx = Transaction.openOuter()) {
                        for (var side : Direction.values()) {
                            var port = ItemStorage.SIDED.find(level, pos, side);
                            h.assertTrue(port.extract(ItemVariant.of(chip), 1, tx) == 0
                                    && port.extract(ItemVariant.of(SinguloFabric.CAPACITY_UPGRADE_1), 1, tx) == 0,
                                    "Automation extracted a manual upgrade");
                        }
                    }
                    be.togglePower();
                }).thenWaitUntil(() -> h.assertTrue(machine[0].paid() == 120_201, "Debit after exact ratio conversion"))
                .thenExecute(() -> {
                    machine[0] = reloadCompactor(h, pos);
                    budget[0] = 5_360_000 - 120_201 - 1;
                }).thenWaitUntil(() -> h.assertTrue(machine[0].paid() == 5_359_999, "Final upgraded FE"))
                .thenExecute(() -> {
                    h.assertTrue(machine[0].slots.getItem(4).isEmpty(), "Early output");
                    supply(h, pos, 1);
                }).thenWaitUntil(() -> h.assertTrue(machine[0].slots.getItem(4).getCount() == 1, "No product"))
                .thenExecute(() -> {
                    take(h, pos, item("degenerate_precursor"));
                    var be = machine[0] = reloadCompactor(h, pos);
                    var reopened = be.createMenu(2, bag, player);
                    player.containerMenu = reopened;
                    h.assertTrue(!reopened.quickMoveStack(player, 5).isEmpty() && !reopened.quickMoveStack(player, 6).isEmpty()
                            && bag.countItem(chip.getItem()) == 2 && bag.countItem(Accelerator.upgrade) == 1
                            && bag.countItem(SinguloFabric.CAPACITY_UPGRADE_1) == 1 && be.slots.isEmpty()
                            && be.powerPort().getAmount() == 0 && be.paid() == 0, "Duplicate output or upgrade");
                    System.out.println("SINGULO_COMPACTOR_UPGRADE_OK base=30001 mono=100x13334 chip=67x80000 converted=40201 debit=5319799 reload=3");
                }).thenSucceed();
    }

    @GameTest(template = "singulo:jet_forge_bay", timeoutTicks = 5600)
    public void jetForgeParallelPasta(GameTestHelper h) {
        var pos = compactorShell(h, Direction.SOUTH, null);
        new JetForgeProbe(h).parallel(pos);
    }

    @GameTest(template = "singulo:jet_forge_bay", timeoutTicks = 6300)
    public void compactorCooledShell(GameTestHelper h) { cooledShell(h, false); }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 1200)
    public void compactorStrangeShell(GameTestHelper h) { cooledShell(h, true); }

    private static ProcessingMachine compressor(GameTestHelper h, BlockPos p, String input, int count) {
        h.getLevel().setBlockAndUpdate(p, SinguloFabric.COMPRESSOR.defaultBlockState());
        var machine = (ProcessingMachine) h.getLevel().getBlockEntity(p);
        machine.inventory().setItem(0, new ItemStack(item(input), count));
        return machine;
    }

    // Real compressor and tower outputs. The alternate route starts with supplied matter and an element.
    private static void cooledShell(GameTestHelper h, boolean strange) {
        var sequence = h.startSequence();
        var shell = appendShell(h, sequence, strange, () -> new ItemStack(item("pressure_crystal"), 4));
        if (!strange) VesselAssemblyGameTests.makeBillet(h, sequence, h.absolutePos(new BlockPos(33, 1, 15)), shell);
        sequence.thenSucceed();
    }

    static SimpleContainer appendShell(GameTestHelper h, GameTestSequence sequence, boolean strange,
                                       java.util.function.Supplier<ItemStack> pressure) {
        var level = h.getLevel();
        var pos = compactorShell(h, Direction.SOUTH, null);
        var machine = new DegenerateCompactor[]{(DegenerateCompactor) level.getBlockEntity(pos)};
        var port = pos.west();
        install(h, port);
        var inlet = FluidStorage.SIDED.find(level, port, Direction.WEST);
        var tower = BlueprintBoardGameTests.sevenLevelTower(h, h.absolutePos(new BlockPos(24, 2, 31)));
        var src = FluidStorage.SIDED.find(level, tower.getBlockPos(), Direction.DOWN);
        var nitrogen = FluidVariant.of(SinguloFabric.NITROGEN);
        long mb = FluidConstants.BUCKET / 1000;
        int coolant = strange ? 600 : 1200, ticks = strange ? 800 : 900;
        int cost = ticks * 50_000;
        var metal = compressor(h, pos.north(5), "compressed_metal_block_1", 9);
        var stone = strange ? null : compressor(h, pos.north(7), "compressed_block_2", 36);
        if (!strange) {
            machine[0].slots.setItem(0, new ItemStack(item("compressed_block_2"), 24));
            sequence.thenExecute(() -> machine[0].slots.setItem(1, pressure.get()));
        }
        var product = item("degenerate_matter_shell");
        int[] batches = {coolant / 100 * 14};
        int[] budget = {strange ? 0 : 16_000_000, 800, strange ? 0 : 12_800};
        h.onEachTick(() -> {
            if (batches[0] > 0 && tower.towerHeight() == 7 && tower.energy().getAmount() == 0) {
                supply(h, tower.getBlockPos(), 1786);
                batches[0]--;
            }
            if (budget[0] > 0 && machine[0].powerPort().getAmount() == 0 && machine[0].enabled()) {
                int amount = Math.min(budget[0], 100_000);
                supply(h, pos, amount);
                budget[0] -= amount;
            }
            if (budget[1] > 0) { supply(h, metal.getBlockPos(), budget[1]); budget[1] = 0; }
            if (budget[2] > 0) {
                int amount = Math.min(2_000, budget[2]);
                supply(h, stone.getBlockPos(), amount);
                budget[2] -= amount;
            }
        });
        var shell = new SimpleContainer(1);
        sequence.thenWaitUntil(() -> h.assertTrue(tower.nitrogenAmount() == coolant * mb
                && metal.inventory().countItem(item("compressed_metal_block_2")) == 1 && machine[0].formed()
                && (strange || stone.inventory().countItem(item("compressed_block_3")) == 4
                        && machine[0].slots.countItem(item("degenerate_precursor")) == 4), "Missing manufactured inputs"))
                .thenExecute(() -> {
                    var slots = machine[0].slots;
                    h.assertTrue(batches[0] == 0 && tower.energy().getAmount() == 0 && budget[0] == 0
                            && machine[0].powerPort().getAmount() == 0 && metal.energy().getAmount() == 0
                            && (strange || stone.energy().getAmount() == 0), "Component charge mismatch");
                    var plate = take(h, metal.getBlockPos(), item("compressed_metal_block_2"));
                    if (strange) {
                        slots.setItem(0, new ItemStack(item("strange_matter"), 32));
                        slots.setItem(1, new ItemStack(item("entangled_element")));
                    } else {
                        var four = slots.removeItem(4, 4);
                        h.assertTrue(slots.isEmpty(), "Dry cost or output");
                        slots.setItem(0, stone.inventory().removeItem(stone.outputSlot(), 4));
                        slots.setItem(1, four);
                    }
                    slots.setItem(2, plate);
                    h.assertTrue(metal.inventory().isEmpty() && (strange || stone.inventory().isEmpty()),
                            "Unused compression inputs");
                    long shortByOne = coolant * mb - 1;
                    h.assertTrue(StorageUtil.move(src, inlet, nitrogen::equals, shortByOne, null) == shortByOne,
                            "Tower output did not reach the port");
                    supply(h, pos, 75_001);
                }).thenIdle(4).thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(be.menuValue(5) == ProcessingMachine.IDLE && be.paid() == 0
                            && be.powerPort().getAmount() == 75_001 && be.menuValue(17) == coolant - 1
                            && tower.nitrogenAmount() == 1, "Short fluid drew FE or rounded up");
                    h.assertTrue(StorageUtil.move(src, inlet, nitrogen::equals, 1, null) == 1 && tower.nitrogenAmount() == 0,
                            "Last droplet missing");
                    be.slots.setItem(4, new ItemStack(Items.STICK, 64));
                }).thenIdle(3).thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(be.menuValue(5) == ProcessingMachine.OUTPUT_FULL && be.paid() == 0
                            && be.powerPort().getAmount() == 75_001 && be.menuValue(17) == coolant, "Blocked output charged");
                    be.slots.removeItem(4, 64);
                }).thenWaitUntil(() -> h.assertTrue(machine[0].paid() == 75_001, "No fractional shell work"))
                .thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(be.menuValue(4) == 50_000 && be.menuValue(1) == ticks && be.menuValue(0) == 1,
                            "Wrong shell price or time");
                    be.togglePower();
                    machine[0] = reloadCompactor(h, pos);
                }).thenIdle(5).thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(!be.enabled() && be.paid() == 75_001 && be.menuValue(17) == coolant
                            && !inlet.supportsInsertion(), "Paused reload changed payment, tank or link");
                    be.togglePower();
                    budget[0] = cost - 75_002;
                }).thenWaitUntil(() -> h.assertTrue(machine[0].paid() == cost - 1, "Final FE boundary"))
                .thenExecute(() -> {
                    var be = machine[0] = reloadCompactor(h, pos);
                    h.assertTrue(be.paid() == cost - 1 && be.menuValue(17) == coolant && be.slots.getItem(4).isEmpty()
                            && be.slots.getItem(0).getCount() == (strange ? 32 : 4)
                            && be.slots.getItem(1).getCount() == (strange ? 1 : 4)
                            && be.slots.getItem(2).getCount() == 1 && budget[0] == 0, "Early settlement");
                }).thenWaitUntil(() -> h.assertTrue(machine[0].menuValue(5) == ProcessingMachine.NO_POWER
                        && inlet.supportsInsertion(), "No link after reload"))
                .thenExecute(() -> supply(h, port, 1))
                .thenWaitUntil(() -> h.assertTrue(machine[0].slots.getItem(4).is(product), "Missing shell"))
                .thenExecute(() -> {
                    shell.setItem(0, take(h, port, product));
                    machine[0] = reloadCompactor(h, pos);
                }).thenIdle(5).thenExecute(() -> {
                    var be = machine[0];
                    h.assertTrue(be.paid() == 0 && be.powerPort().getAmount() == 0 && be.slots.isEmpty()
                            && be.menuValue(16) == 0 && be.menuValue(17) == 0
                            && !inlet.nonEmptyViews().iterator().hasNext(), "Leftover or duplicated shell resources");
                    System.out.println("SINGULO_COMPACTOR_LN2_OK strange=" + strange + " FE=" + cost + " ticks=" + ticks
                            + " LN2_mB=" + coolant + " metal_FE=800 tower_FE=" + (coolant / 100 * 14 * 1786)
                            + " pause=1 reload=3 lastFE=1 extracted=1");
                });
        return shell;
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void compactorMenuAndPaidFraction(GameTestHelper h) {
        var pos = compactorShell(h, Direction.SOUTH, null);
        var machine = (DegenerateCompactor) h.getLevel().getBlockEntity(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var other = h.makeMockPlayer(GameType.SURVIVAL);
        var bag = player.getInventory();
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() - 1.5);
        other.setPos(player.getX(), player.getY(), player.getZ());
        var menu = machine.createMenu(1, bag, player);
        int power = ProcessingMachineMenu.TOGGLE_POWER;
        h.assertTrue(menu != null && menu.compactor() && menu.slots.size() == 43 && menu.stillValid(player)
                && !menu.clickMenuButton(player, power) && !menu.stillValid(other)
                && menu.getSlot(0).x == 60 && menu.getSlot(0).y == 35 && menu.getSlot(3).x == 78
                && menu.getSlot(3).y == 53 && menu.getSlot(4).x == 128 && menu.getSlot(4).y == 44
                && !menu.getSlot(4).mayPlace(new ItemStack(item("pressure_crystal"))), "Compactor slots or opener");
        player.containerMenu = menu;
        bag.setItem(9, new ItemStack(item("compressed_block_2"), 6));
        bag.setItem(10, new ItemStack(item("pressure_crystal")));
        player.setPos(pos.getX() + 14.5, pos.getY() + .5, pos.getZ() + .5);
        h.assertTrue(menu.stillValid(player) && !menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS),
                "Controller reach boundary or unsupported button");
        player.setPos(pos.getX() + 14.51, pos.getY() + .5, pos.getZ() + .5);
        h.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, power)
                && menu.quickMoveStack(player, 7).isEmpty() && machine.slots.isEmpty(), "Distant menu modified machine");
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() - 1.5);
        h.assertTrue(menu.quickMoveStack(player, 7).getCount() == 6
                && menu.quickMoveStack(player, 8).getCount() == 1 && machine.slots.getItem(4).isEmpty(),
                "Shift did not feed real materials");
        supply(h, pos, 30_000);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(menu.value(20) == 10_000, "Short payment"))
                .thenExecute(() -> h.assertTrue(menu.value(0) == 1 && menu.value(1) == 200 && menu.value(2) == 0
                        && menu.value(3) == 4_000_000 && menu.value(4) == 20_000 && menu.value(5) == ProcessingMachine.RUNNING
                        && menu.value(9) == 5 && Float.intBitsToFloat(menu.value(21)) == .5F
                        && Float.intBitsToFloat(menu.value(22)) == .5F && menu.value(23) > 0, "Fractional display"))
                .thenWaitUntil(() -> h.assertTrue(menu.value(5) == ProcessingMachine.NO_POWER, "Missing no-power status"))
                .thenExecute(() -> {
                    h.assertTrue(menu.value(20) == 0 && menu.clickMenuButton(player, power), "Pause failed");
                    var restored = reloadCompactor(h, pos);
                    h.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, power)
                            && menu.quickMoveStack(player, 0).isEmpty(), "Stale controller accepted input");
                    var reopened = restored.createMenu(2, bag, player);
                    player.containerMenu = reopened;
                    h.assertTrue(reopened.value(5) == ProcessingMachine.OFF && (reopened.value(10) & 1) == 0
                            && reopened.value(0) == 1 && Float.intBitsToFloat(reopened.value(22)) == .5F
                            && restored.paid() == 30_000, "Paid fraction lost across paused reload");
                    supply(h, pos, 10_000);
                }).thenIdle(3).thenExecute(() -> {
                    var reopened = (AcceleratorMenu) player.containerMenu;
                    h.assertTrue(reopened.value(2) == 10_000 && reopened.value(20) == 0
                            && reopened.clickMenuButton(player, power), "Disabled controller spent FE");
                }).thenWaitUntil(() -> h.assertTrue(((AcceleratorMenu) player.containerMenu).value(0) == 2, "Resume"))
                .thenExecute(() -> {
                    var restored = (DegenerateCompactor) h.getLevel().getBlockEntity(pos);
                    h.assertTrue(restored.paid() == 40_000 && restored.menuValue(2) == 0 && restored.menuValue(9) == 5
                            && restored.slots.getItem(4).isEmpty() && restored.slots.getItem(0).getCount() == 6
                            && restored.slots.getItem(1).getCount() == 1, "Reload replayed work or materials");
                    System.out.println("SINGULO_COMPACTOR_MENU_OK reach=14 stale=blocked reload=1.5 resumed=2 paid=40000");
                }).thenSucceed();
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 340)
    public void compactorPaymentAndRestart(GameTestHelper h) {
        var level = h.getLevel();
        var pos = compactor(h, Direction.SOUTH);
        var machines = new DegenerateCompactor[]{(DegenerateCompactor) level.getBlockEntity(pos)};
        var before = EnergyStorage.SIDED.find(level, pos, Direction.DOWN);
        var second = EnergyStorage.SIDED.find(level, pos, Direction.EAST);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(before.getCapacity() == 4_000_000 && before.insert(500_000, tx) == 400_000
                    && second.insert(1, tx) == 0, "Receive budget was not shared");
        }
        h.assertTrue(before.getAmount() == 0 && machines[0].enabled(), "Aborted insertion or default power");
        long[] budget = {3_999_999};
        h.onEachTick(() -> {
            if (budget[0] == 0) return;
            long amount = Math.min(400_000, budget[0]);
            supply(h, pos, amount);
            budget[0] -= amount;
        });
        var result = item("degenerate_precursor");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(machines[0].paid() == 1_000_000,
                "Expected 50 ticks of work")).thenExecute(() -> {
            var old = machines[0].saveWithoutMetadata(level.registryAccess());
            old.remove("work_recipe");
            old.remove("work_rate");
            old.remove("nitrogen_droplets");
            var legacy = new DegenerateCompactor(pos, level.getBlockState(pos));
            legacy.loadWithComponents(old, level.registryAccess());
            h.assertTrue(legacy.paid() == 1_000_000 && legacy.menuValue(17) == 0, "Legacy precursor payment");
            old.putString("work_recipe", "singulo:degenerate_compactor/degenerate_matter_shell");
            legacy.loadWithComponents(old, level.registryAccess());
            h.assertTrue(legacy.paid() == 0, "Dry work carried over to a different job duration");
            machines[0].togglePower();
            machines[0] = reloadCompactor(h, pos);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(before.insert(1, tx) == 0, "Removed controller accepted power");
            }
        }).thenIdle(45).thenExecute(() -> {
            var be = machines[0];
            h.assertTrue(!be.enabled() && be.paid() == 1_000_000 && budget[0] == 0
                    && EnergyStorage.SIDED.find(level, pos, Direction.DOWN).getAmount() == 2_999_999
                    && be.slots.countItem(item("compressed_block_2")) == 6
                    && be.slots.countItem(item("pressure_crystal")) == 1 && be.slots.getItem(4).isEmpty(),
                    "Paused work changed after reload");
            be.togglePower();
        }).thenWaitUntil(() -> h.assertTrue(machines[0].paid() == 3_999_999, "Last FE was not required"))
                .thenExecute(() -> {
            var be = machines[0] = reloadCompactor(h, pos);
            h.assertTrue(be.enabled() && be.paid() == 3_999_999 && be.slots.getItem(4).isEmpty(),
                    "Partial payment lost or rounded up");
            be.slots.setItem(4, new ItemStack(result, 64));
            supply(h, pos, 1);
        }).thenIdle(4).thenExecute(() -> {
            var be = machines[0];
            h.assertTrue(be.paid() == 3_999_999 && be.slots.getItem(4).getCount() == 64
                    && EnergyStorage.SIDED.find(level, pos, Direction.NORTH).getAmount() == 1,
                    "Blocked output consumed power");
            be.slots.removeItem(4, 64);
        }).thenWaitUntil(() -> h.assertTrue(machines[0].slots.countItem(result) == 1, "No paid precursor"))
                .thenExecute(() -> {
            take(h, pos, result);
            machines[0] = reloadCompactor(h, pos);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(machines[0].slots.isEmpty() && machines[0].paid() == 0
                    && EnergyStorage.SIDED.find(level, pos, Direction.NORTH).getAmount() == 0, "Payment replay");
            System.out.println("SINGULO_COMPACTOR_PAYMENT_OK FE=4000000 paused=50 missing=1 full=64 reloads=3 repeat=0");
        }).thenSucceed();
    }

    @GameTest(template = "singulo:accelerator_bay", timeoutTicks = 235)
    public void compactorRotatedShell(GameTestHelper h) {
        var pos = compactor(h, Direction.EAST);
        var level = h.getLevel();
        var be = (DegenerateCompactor) level.getBlockEntity(pos);
        var interior = pos.east(2).above();
        var ram = interior.above(2);
        var energy = EnergyStorage.SIDED.find(level, pos, Direction.WEST);
        level.setBlockAndUpdate(interior, Blocks.STONE.defaultBlockState());
        supply(h, pos, 400_000);
        h.startSequence().thenIdle(44).thenExecute(() -> {
            h.assertTrue(!be.formed() && be.paid() == 0 && energy.getAmount() == 400_000, "Obstructed cavity");
            level.removeBlock(interior, false);
            be.slots.removeItem(0, 1);
        }).thenWaitUntil(() -> h.assertTrue(be.formed(), "Rotated furnace did not form")).thenIdle(3).thenExecute(() -> {
            h.assertTrue(be.paid() == 0 && energy.getAmount() == 400_000, "Five blocks sufficed");
            be.slots.setItem(3, new ItemStack(item("compressed_block_2")));
        }).thenWaitUntil(() -> h.assertTrue(be.paid() > 0, "Split inputs did not start")).thenExecute(() -> {
            level.setBlockAndUpdate(ram, DegenerateCompactor.plate.defaultBlockState());
        }).thenIdle(43).thenExecute(() -> {
            h.assertTrue(!be.formed() && be.paid() == 0 && be.slots.countItem(item("compressed_block_2")) == 6
                    && be.slots.countItem(item("pressure_crystal")) == 1 && be.slots.getItem(4).isEmpty(),
                    "Broken furnace retained work or consumed inputs");
            level.setBlockAndUpdate(ram, DegenerateCompactor.ram.defaultBlockState());
            supply(h, pos, 20_000);
        }).thenWaitUntil(() -> h.assertTrue(be.formed() && be.paid() == 20_000, "Repair did not restart"))
                .thenExecute(() -> System.out.println("SINGULO_COMPACTOR_SHAPE_OK rotated=1 obstructed=1 short=1 broken=1 repaired=1"))
                .thenSucceed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 220)
    public void compactorControllerBoard(GameTestHelper h) {
        for (var suffix : List.of("frame", "frame_pair", "plate", "ram", "anvil", "window", "vent", "controller")) {
            var recipe = h.getLevel().getRecipeManager().byKey(SinguloFabric.id(
                    "precision_assembler/degenerate_compactor_" + suffix)).orElseThrow().value();
            h.assertTrue(AcceleratorContainment.matchesBoard(recipe), "Wrong compactor board " + suffix);
        }
        var pos = new BlockPos(2, 2, 1);
        h.setBlock(pos, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler = h.getBlockEntity(pos);
        var cells = assembler.inventory();
        var station = ProcessingStation.PRECISION_ASSEMBLER;
        var catalyst = (PortCatalystItem) item("bose_condensate_catalyst");
        cells.setItem(10, new ItemStack(item("nihonium_frame")));
        cells.setItem(5, new ItemStack(item("quantum_computing_module")));
        for (int slot : new int[]{4, 6, 14, 16}) cells.setItem(slot, new ItemStack(item("superconducting_coil")));
        for (int slot : new int[]{9, 11}) cells.setItem(slot, new ItemStack(item("optical_lattice_substrate")));
        cells.setItem(15, new ItemStack(item("topological_wire")));
        cells.setItem(19, new ItemStack(DegenerateCompactor.frame));
        var abs = h.absolutePos(pos);
        long[] budget = {3_200_000};
        h.onEachTick(() -> {
            if (budget[0] == 0 || assembler.energy().getAmount() > 0) return;
            supply(h, abs, 20_000);
            budget[0] -= 20_000;
        });
        h.startSequence().thenIdle(4).thenExecute(() -> {
            h.assertTrue(assembler.progress() == 0 && assembler.energy().getAmount() == 20_000, "Ran without catalyst");
            cells.setItem(station.catalystSlot(), new ItemStack(catalyst));
        }).thenWaitUntil(() -> h.assertTrue(cells.getItem(assembler.outputSlot()).is(DegenerateCompactor.controller.asItem()),
                "No compactor controller")).thenExecute(() -> {
            h.assertTrue(budget[0] == 0 && assembler.energy().getAmount() == 0
                    && cells.getItem(station.spentSlot()).is(catalyst.spent)
                    && cells.getItem(station.spentSlot()).getCount() == 1
                    && cells.getItem(station.catalystSlot()).isEmpty()
                    && java.util.stream.IntStream.range(0, 21).allMatch(i -> cells.getItem(i).isEmpty()),
                    "Wrong controller cost, catalyst or board");
            take(h, abs, DegenerateCompactor.controller.asItem());
            System.out.println("SINGULO_COMPACTOR_BOARD_OK boards=8 stage=4 FE=3200000 uses=36000 spent=1");
        }).thenSucceed();
    }

    // The second compressor holds all six products until the controller has been built.
    private static GameTestSequence compressForFurnace(GameTestHelper h, BlockPos second) {
        var level = h.getLevel();
        var first = second.west(2);
        level.setBlockAndUpdate(first, SinguloFabric.COMPRESSOR.defaultBlockState());
        level.setBlockAndUpdate(second, SinguloFabric.COMPRESSOR.defaultBlockState());
        var mass = (ProcessingMachine) level.getBlockEntity(first);
        var dry = new ProcessingMachine[]{(ProcessingMachine) level.getBlockEntity(second)};
        h.assertTrue(mass.cycleMassMode(), "Missing original Lv1 mass mode");
        var lv1 = ItemVariant.of(item("compressed_block_1"));
        var fromMass = ItemStorage.SIDED.find(level, first, Direction.DOWN);
        var toDry = ItemStorage.SIDED.find(level, second, Direction.UP);
        int[] stone = {486};
        int[] budget = {10_800, 4_800};
        h.onEachTick(() -> {
            if (stone[0] > 0 && mass.inventory().getItem(0).isEmpty()) {
                mass.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 54));
                stone[0] -= 54;
            }
            for (int i = 0; i < 2; i++) {
                if (budget[i] == 0) continue;
                int amount = Math.min(2_000, budget[i]);
                supply(h, i == 0 ? first : second, amount);
                budget[i] -= amount;
            }
        });
        return h.startSequence().thenWaitUntil(() -> h.assertTrue(mass.inventory().getItem(1).getCount() == 8,
                "Eight ordinary Lv1 blocks required")).thenExecute(() -> {
            h.assertTrue(StorageUtil.move(fromMass, toDry, lv1::equals, 8, null) == 8, "First Lv1 transfer");
        }).thenWaitUntil(() -> h.assertTrue(mass.inventory().getItem(1).getCount() == 46,
                "Missing remaining Lv1 blocks")).thenExecute(() -> {
            h.assertTrue(stone[0] == 0 && budget[0] == 0 && budget[1] == 0 && mass.energy().getAmount() == 0
                    && mass.saveWithoutMetadata(level.registryAccess()).getDouble("mass") == 0
                    && dry[0].progress() == 0 && dry[0].energy().getAmount() == 4_800
                    && dry[0].inventory().getItem(0).getCount() == 8 && dry[0].inventory().getItem(1).isEmpty(),
                    "Incorrect mass balance or unmarked blocks received the discount");
            h.assertTrue(StorageUtil.move(fromMass, toDry, lv1::equals, 46, null) == 46
                    && mass.inventory().isEmpty(), "Lv1 output duplicated or stranded");
        }).thenWaitUntil(() -> h.assertTrue(dry[0].progress() == 11, "No normal-mode Lv2 work")).thenExecute(() -> {
            dry[0] = reloadProcessor(h, second);
            h.assertTrue(dry[0].progress() == 11 && dry[0].energy().getAmount() == 4_360
                    && dry[0].inventory().getItem(0).getCount() == 54, "Lost paid Lv2 work");
        }).thenWaitUntil(() -> h.assertTrue(dry[0].inventory().getItem(1).getCount() == 6, "Expected six Lv2 blocks"));
    }

    private static void feedBlocks(GameTestHelper h, BlockPos second, BlockPos furnace) {
        var level = h.getLevel();
        var dry = (ProcessingMachine) level.getBlockEntity(second);
        var lv2 = ItemVariant.of(item("compressed_block_2"));
        var source = ItemStorage.SIDED.find(level, second, Direction.DOWN);
        var target = ItemStorage.SIDED.find(level, furnace, Direction.UP);
        h.assertTrue(dry.energy().getAmount() == 0 && dry.progress() == 0
                && StorageUtil.move(source, target, lv2::equals, 6, null) == 6 && dry.inventory().isEmpty(),
                "Unpaid, missing or extra Lv2 blocks");
        dry = reloadProcessor(h, second);
        h.assertTrue(dry.inventory().isEmpty() && dry.energy().getAmount() == 0
                && StorageUtil.move(ItemStorage.SIDED.find(level, second, Direction.DOWN),
                target, lv2::equals, 1, null) == 0, "Reload replayed Lv2 output");
        System.out.println("SINGULO_COMPACTOR_LV2_OK cobble=486 lv1=54 lv2=6 FE=15600 short=8 saved=11 repeat=0");
    }

    static void arrangeFrame(Container cells, SimpleContainer bag, int wireSlot) {
        cells.setItem(10, new ItemStack(item("basic_frame")));
        cells.setItem(9, bag.removeItem(0, 1));
        cells.setItem(11, bag.removeItem(0, 1));
        cells.setItem(15, new ItemStack(item("superconducting_wire")));
        cells.setItem(wireSlot, new ItemStack(item("superconducting_wire")));
    }

    @GameTest(template = "singulo:pressure_chain", timeoutTicks = 4800)
    public void acceleratorNihoniumFrameChain(GameTestHelper h) {
        var level = h.getLevel();
        var control = build(h, 2, 16);
        var ring = machine(h, control);
        var kilnPos = h.absolutePos(new BlockPos(22, 2, 2));
        var pressPos = kilnPos.east(2);
        var boardPos = pressPos.east(2);
        level.setBlockAndUpdate(kilnPos, SinguloFabric.KILN.defaultBlockState());
        level.setBlockAndUpdate(pressPos, SinguloFabric.COMPRESSOR.defaultBlockState());
        level.setBlockAndUpdate(boardPos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var kiln = (ProcessingMachine) level.getBlockEntity(kilnPos);
        var press = (ProcessingMachine) level.getBlockEntity(pressPos);
        for (int i = 0; i < 8; i++) pair(h, control, "zinc_ingot");

        // Supply only the three upstream FE budgets through the actual ports. All products
        // must travel through the live machines before the player can arrange the board.
        long[] remaining = {960_000, 160_000, 12_800};
        var sources = new BlockPos[]{control, kilnPos, pressPos};
        var power = new EnergyStorage[]{ring.powerPort(), kiln.energy(), press.energy()};
        h.onEachTick(() -> {
            for (int i = 0; i < sources.length; i++) {
                if (remaining[i] == 0 || power[i].getAmount() != 0) continue;
                long amount = Math.min(remaining[i], i == 0 ? 10_000 : 2_000);
                supply(h, sources[i], amount);
                remaining[i] -= amount;
            }
        });

        var raw = ItemVariant.of(HawkingAssembly.RAW);
        var ingot = ItemVariant.of(HawkingAssembly.INGOT);
        var plate = ItemVariant.of(HawkingAssembly.PLATE);
        var frame = item("nihonium_frame");
        var bag = new SimpleContainer(1);
        var board = new ProcessingMachine[]{(ProcessingMachine) level.getBlockEntity(boardPos)};
        var parts = new CompactorAssembly(h);
        var second = h.absolutePos(new BlockPos(24, 2, 6));
        var furnace = h.absolutePos(new BlockPos(25, 2, 15));
        long[] furnaceBudget = {0};
        long[] collectorBudget = {0};
        h.onEachTick(() -> {
            if (furnaceBudget[0] > 0) {
                supply(h, furnace, 400_000);
                furnaceBudget[0] -= 400_000;
            }
            if (collectorBudget[0] > 0 && board[0].energy().getAmount() == 0) {
                supply(h, boardPos, 20_000);
                collectorBudget[0] -= 20_000;
            }
        });
        compressForFurnace(h, second).thenWaitUntil(() -> h.assertTrue(
                ring.slots.countItem(HawkingAssembly.RAW) == 8,
                "Expected eight actual zinc/bismuth collisions")).thenExecute(() -> {
            h.assertTrue(ring.side() == 16 && remaining[0] == 0 && power[0].getAmount() == 0
                    && ring.slots.getItem(0).isEmpty() && ring.slots.getItem(1).isEmpty() && savedCredit(ring) == 0,
                    "Unexpected collision cost or unconsumed ingot");
            h.assertTrue(StorageUtil.move(ItemStorage.SIDED.find(level, control, Direction.SOUTH),
                    ItemStorage.SIDED.find(level, kilnPos, Direction.UP), raw::equals, 8, null) == 8,
                    "Failed to transfer accelerator output to kiln");
        }).thenWaitUntil(() -> h.assertTrue(kiln.inventory().getItem(kiln.outputSlot()).getCount() == 4,
                "Kiln did not produce four ingots")).thenExecute(() -> {
            h.assertTrue(remaining[1] == 0 && power[1].getAmount() == 0
                    && StorageUtil.move(ItemStorage.SIDED.find(level, kilnPos, Direction.DOWN),
                    ItemStorage.SIDED.find(level, pressPos, Direction.UP), ingot::equals, 4, null) == 4
                    && kiln.inventory().isEmpty(), "Wrong kiln charge, ingredients or transfer");
        }).thenWaitUntil(() -> h.assertTrue(press.inventory().getItem(press.outputSlot()).getCount() == 4,
                "Compressor did not produce four plates")).thenExecute(() -> {
            h.assertTrue(remaining[2] == 0 && power[2].getAmount() == 0
                    && StorageUtil.move(ItemStorage.SIDED.find(level, pressPos, Direction.DOWN),
                    InventoryStorage.of(bag, null), plate::equals, 4, null) == 4 && press.inventory().isEmpty(),
                    "Wrong compressor charge, ingredients or transfer");
            arrangeFrame(board[0].inventory(), bag, 4);
            supply(h, boardPos, 79_999);
        }).thenIdle(3).thenExecute(() -> {
            var cells = board[0].inventory();
            h.assertTrue(bag.countItem(HawkingAssembly.PLATE) == 2 && board[0].progress() == 0 && board[0].energy().getAmount() == 79_999
                    && cells.getItem(board[0].outputSlot()).isEmpty(), "Misplaced wire accepted");
            cells.setItem(5, cells.removeItem(4, 1));
        }).thenWaitUntil(() -> h.assertTrue(board[0].progress() == 97, "Missing paid frame work")).thenExecute(() -> {
            var tag = board[0].saveWithoutMetadata(level.registryAccess());
            h.assertTrue(tag.getString("recipe").equals("singulo:precision_assembler/nihonium_frame")
                    && tag.getInt("paid_duration") == 200 && tag.getLong("paid_usage") == 400
                    && tag.getInt("energy") == 41_199, "Wrong saved assembly terms");
            board[0] = reloadProcessor(h, boardPos);
            h.assertTrue(board[0].progress() == 97 && board[0].energy().getAmount() == 41_199
                    && board[0].inventory().countItem(HawkingAssembly.PLATE) == 2, "Partial work lost");
        }).thenWaitUntil(() -> h.assertTrue(board[0].state() == ProcessingMachine.NO_POWER,
                "Expected a one-FE shortfall")).thenExecute(() -> {
            var m = board[0];
            h.assertTrue(m.progress() == 199 && m.energy().getAmount() == 399
                    && m.inventory().getItem(m.outputSlot()).isEmpty()
                    && m.inventory().countItem(HawkingAssembly.PLATE) == 2, "Underpaid frame or lost plates");
            m.inventory().setItem(m.outputSlot(), new ItemStack(Items.STICK, 64));
            supply(h, boardPos, 1);
        }).thenIdle(3).thenExecute(() -> {
            var m = board[0];
            h.assertTrue(m.state() == ProcessingMachine.OUTPUT_FULL && m.progress() == 199
                    && m.energy().getAmount() == 400 && m.inventory().countItem(HawkingAssembly.PLATE) == 2
                    && m.inventory().removeItem(m.outputSlot(), 64).getCount() == 64, "Blocked frame consumed inputs or FE");
        }).thenWaitUntil(() -> h.assertTrue(board[0].inventory().getItem(board[0].outputSlot()).is(frame),
                "Frame did not finish after payment")).thenExecute(() -> {
            var m = board[0];
            h.assertTrue(m.progress() == 0 && m.energy().getAmount() == 0 && m.inventory().countItem(frame) == 1
                    && java.util.stream.IntStream.range(0, 21).allMatch(i -> m.inventory().getItem(i).isEmpty()),
                    "Wrong finished board or remaining payment");
            parts.add(take(h, boardPos, frame)); // aborted transfer, committed transfer, empty second pull
            board[0] = reloadProcessor(h, boardPos);
        }).thenIdle(3).thenExecute(() -> {
            var port = ItemStorage.SIDED.find(level, boardPos, Direction.WEST);
            h.assertTrue(board[0].inventory().isEmpty() && board[0].progress() == 0 && board[0].energy().getAmount() == 0
                    && StorageUtil.move(port, InventoryStorage.of(new SimpleContainer(1), null), ItemVariant.of(frame)::equals, 1, null) == 0,
                    "Reload replayed the finished frame");
            arrangeFrame(board[0].inventory(), bag, 5);
            supply(h, boardPos, 80_000);
        }).thenWaitUntil(() -> h.assertTrue(board[0].inventory().getItem(board[0].outputSlot()).is(frame),
                "Second frame missing")).thenExecute(() -> {
            h.assertTrue(bag.isEmpty() && board[0].energy().getAmount() == 0, "Second frame payment");
            bag.setItem(0, take(h, boardPos, frame));
            h.assertTrue(board[0].inventory().isEmpty(), "Unconsumed second frame inputs");
            System.out.println("SINGULO_NH_FRAME_CHAIN_OK side=16 raw=8 ingots=4 plates=4 frames=2 upstreamFE=1132800"
                    + " boardFE=160000 saved=97 stalled=199 held=399 blocked=1 repeat=0");
        }).thenWaitUntil(() -> h.assertTrue(parts.ready, "Shell stock incomplete")).thenExecute(() -> {
            h.assertTrue(compactorShell(h, Direction.SOUTH, parts).equals(furnace), "Controller location");
            feedBlocks(h, second, furnace);
            furnaceBudget[0] = 4_000_000;
        }).thenWaitUntil(() -> h.assertTrue(furnaceBudget[0] == 0
                && ((VoidCollector) level.getBlockEntity(parts.site)).getItem(0).getCount() == 1,
                "Waiting for pressure and power")).thenExecute(() ->
                DeepSeaCollectorGameTests.feedFurnace(h, furnace, parts.site)).thenIdle(45).thenExecute(() -> {
            var be = (DegenerateCompactor) level.getBlockEntity(furnace);
            h.assertTrue(!be.formed() && be.paid() == 0 && be.slots.countItem(item("compressed_block_2")) == 6
                    && be.slots.countItem(VoidCollector.Kind.DEEP_SEA.product) == 1 && be.slots.getItem(4).isEmpty()
                    && EnergyStorage.SIDED.find(level, furnace, Direction.UP).getAmount() == 4_000_000,
                    "Missing anvil allowed work or lost resources");
            parts.finish(furnace.south(2).below());
        }).thenWaitUntil(() -> h.assertTrue(((DegenerateCompactor) level.getBlockEntity(furnace)).paid() == 2_000_000,
                "Manufactured shell did not start")).thenExecute(() -> {
            var saved = reloadCompactor(h, furnace);
            h.assertTrue(saved.paid() == 2_000_000 && saved.slots.countItem(item("compressed_block_2")) == 6
                    && saved.slots.countItem(VoidCollector.Kind.DEEP_SEA.product) == 1
                    && EnergyStorage.SIDED.find(level, furnace, Direction.UP).getAmount() == 2_000_000,
                    "Lost half-paid precursor");
        }).thenWaitUntil(() -> h.assertTrue(
                ((DegenerateCompactor) level.getBlockEntity(furnace)).slots.countItem(item("degenerate_precursor")) == 1,
                "Manufactured Lv2 and collected crystal did not yield a precursor")).thenExecute(() -> {
            var precursor = take(h, furnace, item("degenerate_precursor"));
            var reloaded = reloadCompactor(h, furnace);
            h.assertTrue(furnaceBudget[0] == 0 && reloaded.slots.isEmpty() && reloaded.paid() == 0
                    && EnergyStorage.SIDED.find(level, furnace, Direction.UP).getAmount() == 0, "Unsettled compactor");
            arrangeCollector(board[0].inventory(), bag.removeItem(0, 1), precursor, parts.recoveryCoils);
            h.assertTrue(parts.recoveryCoils.isEmpty(), "Recovery board left a coil");
            collectorBudget[0] = 4_800_000;
        }).thenWaitUntil(() -> h.assertTrue(board[0].inventory().getItem(board[0].outputSlot())
                .is(AcceleratorCollector.block.asItem()), "Live products did not assemble")).thenExecute(() -> {
            take(h, boardPos, AcceleratorCollector.block.asItem());
            board[0] = reloadProcessor(h, boardPos);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(collectorBudget[0] == 0 && board[0].energy().getAmount() == 0
                    && board[0].inventory().isEmpty() && board[0].progress() == 0 && bag.isEmpty(),
                    "Collector duplicated or not fully paid");
            h.assertTrue(((DegenerateCompactor) level.getBlockEntity(furnace)).slots.isEmpty(), "Replayed precursor");
            System.out.println("SINGULO_COMPACTOR_CHAIN_OK frames=2 precursor=1 collector=1 crystal=3 FE=23842392 repeat=0");
        }).thenSucceed();
    }

    private static void arrangeCollector(Container inv, ItemStack frame, ItemStack precursor, ItemStack coils) {
        var pattern = List.of("     ", " CBC ", " AFA ", " EDE ", "     ");
        for (int cell = 0; cell < 21; cell++) {
            int square = ProcessingStation.assemblySquare(cell);
            char symbol = pattern.get(square / 5).charAt(square % 5);
            if (symbol == ' ') continue;
            ItemStack part = switch (symbol) {
                case 'A' -> coils.split(1);
                case 'B' -> new ItemStack(Accelerator.magnet.asItem());
                case 'C' -> new ItemStack(Items.GLASS);
                case 'D' -> precursor;
                case 'E' -> new ItemStack(HawkingAssembly.PLATE);
                case 'F' -> frame;
                default -> throw new AssertionError("Unexpected part");
            };
            inv.setItem(cell, part);
        }
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 280)
    public void acceleratorCollectorBoard(GameTestHelper h) {
        var pos = new BlockPos(2, 2, 1);
        h.setBlock(pos, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine assembler = h.getBlockEntity(pos);
        var recipe = (ProcessingMachineRecipe) h.getLevel().getRecipeManager()
                .byKey(SinguloFabric.id("precision_assembler/strange_matter_collector")).orElseThrow().value();
        h.assertTrue(AcceleratorContainment.matchesBoard(recipe), "Wrong RC1 collector board");
        var inv = assembler.inventory();
        arrangeCollector(inv, new ItemStack(item("nihonium_frame")), new ItemStack(item("degenerate_precursor")),
                new ItemStack(item("superconducting_coil"), 2));
        int out = assembler.outputSlot();
        var power = assembler.energy();
        long[] sent = {0};
        long price = 240L * 20_000;
        h.onEachTick(() -> {
            if (!inv.getItem(out).isEmpty()) {
                h.assertTrue(inv.getItem(out).is(AcceleratorCollector.block.asItem()) && inv.getItem(out).getCount() == 1
                        && sent[0] == price && power.getAmount() == 0 && assembler.progress() == 0
                        && java.util.stream.IntStream.range(0, 21).allMatch(i -> inv.getItem(i).isEmpty()),
                        "Collector count, board consumption or FE mismatch");
                System.out.println("SINGULO_ACCELERATOR_BOARD_OK stage=4 ticks=240 FE=4800000 missing=1 output=1");
                h.succeed();
                return;
            }
            if (sent[0] == price) return;
            long amount = Math.min(20_000, price - 1 - sent[0]);
            if (amount == 0) {
                h.assertTrue(assembler.progress() == 239 && power.getAmount() == 19_999 && inv.getItem(10).is(item("nihonium_frame")),
                        "Unpaid final assembly tick consumed inputs or FE");
                amount = 1;
            }
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(power.insert(amount, tx) == amount, "Assembler rejected payment");
                tx.commit();
                sent[0] += amount;
            }
        });
    }

    // An allowed high-speed setting makes each completed 50 mB collision cost exactly 300 FE.
    private static final AcceleratorRates ONE_TICK = new AcceleratorRates(1, 1, 1e9, 1);

    private static AcceleratorCollector placeCollector(GameTestHelper h, BlockPos p) {
        h.getLevel().setBlockAndUpdate(p, AcceleratorCollector.block.defaultBlockState());
        return (AcceleratorCollector) h.getLevel().getBlockEntity(p);
    }

    private static AcceleratorCollector reloadCollector(GameTestHelper h, BlockPos p) {
        var level = h.getLevel();
        var saved = level.getBlockEntity(p).saveWithoutMetadata(level.registryAccess());
        level.removeBlockEntity(p);
        var next = new AcceleratorCollector(p, level.getBlockState(p));
        level.setBlockEntity(next);
        next.loadWithComponents(saved, level.registryAccess());
        return next;
    }

    private static AcceleratorContainment guard(Accelerator machine) {
        var exterior = (AcceleratorContainment) machine.exterior;
        exterior.draw = () -> { throw new AssertionError("Leak roll without an eligible collision"); };
        return exterior;
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorCollectionAndSeal(GameTestHelper h) {
        var world = h.getLevel();
        var pos = build(h, 2, 24);
        var a = pos.west(3);
        var b = a.south(25);
        var first = placeCollector(h, a);
        var second = placeCollector(h, b);
        var machine = machine(h, pos);
        guard(machine);
        machine.slots.setItem(4, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        gas(h, machine, 550);
        supply(h, pos, 2399);
        for (int i = 0; i < 8; i++) machine.tick(ONE_TICK, () -> .5);
        h.assertTrue(first.progress() == 7 && second.progress() == 0 && first.output.isEmpty()
                && first.ringSize() == 24 && second.ringSize() == 24 && savedCredit(machine) == 299
                && machine.menuValue(17) == 200, "Partial collision collected or credited twice");
        first = reloadCollector(h, a);
        h.assertTrue(first.progress() == 7 && first.ringSize() == 0, "Lost count or persisted a stale connection");
        machine = reload(h, pos);
        guard(machine);
        machine.tick(ONE_TICK, () -> .5);
        h.assertTrue(first.progress() == 7 && savedCredit(machine) == 299, "Replayed collision on reload");
        supply(h, pos, 1);
        machine.tick(ONE_TICK, () -> .5);
        var product = AcceleratorContainment.matter.asItem();
        h.assertTrue(first.progress() == 0 && first.output.countItem(product) == 1 && second.progress() == 0
                && machine.menuValue(2) == 0 && machine.menuValue(17) == 150 && savedCredit(machine) == 0,
                "Eighth collision did not settle once");
        var packed = net.minecraft.world.level.block.Block.getDrops(world.getBlockState(a), world, a, first);
        h.assertTrue(packed.size() == 1 && packed.getFirst().is(AcceleratorCollector.block.asItem())
                && packed.getFirst().has(net.minecraft.core.component.DataComponents.BLOCK_ENTITY_DATA),
                "Collector drop lost its stored output");
        var stale = ItemStorage.SIDED.find(world, a, Direction.DOWN);
        first = reloadCollector(h, a);
        var live = ItemStorage.SIDED.find(world, a, Direction.UP);
        var variant = ItemVariant.of(product);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(stale.extract(variant, 1, tx) == 0 && live.insert(variant, 1, tx) == 0
                    && live.extract(variant, 1, tx) == 1, "Collector access roles or stale handle");
        }
        take(h, a, product);
        // Supply full stacks to test fallback and containment independently of the draw rate.
        first.output.setItem(0, new ItemStack(product, 64));
        supply(h, pos, 900);
        machine.tick(ONE_TICK, () -> .5);
        h.assertTrue(first.progress() == 0 && second.progress() == 1, "Full collector did not yield");
        second.output.setItem(0, new ItemStack(product, 64));
        machine.tick(ONE_TICK, () -> .5);
        h.assertTrue(first.full() && second.full() && first.progress() == 0 && second.progress() == 1
                && machine.menuValue(17) == 50 && machine.menuValue(2) == 300, "Full pair lost containment");
        first.output.removeItem(0, 1);
        machine.tick(ONE_TICK, () -> .5);
        h.assertTrue(first.progress() == 1 && second.progress() == 1 && first.output.countItem(product) == 63
                && machine.menuValue(17) == 0 && machine.menuValue(2) == 0 && machine.slots.getItem(2).getCount() == 11,
                "Recovery from full or total collision accounting");
        System.out.println("SINGULO_ACCELERATOR_SEAL_OK side=24 collisions=11 FE=3300 gas=550 saved=7 held=299 output=1 full=2");
        h.succeed();
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorLeakBoundary(GameTestHelper h) {
        var world = h.getLevel();
        var pos = build(h, 2, 24);
        var be = machine(h, pos);
        var small = build(h, 1, 23);
        var shortRing = machine(h, small);
        guard(shortRing);
        shortRing.slots.setItem(4, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        gas(h, shortRing, 50);
        supply(h, small, 300);
        shortRing.tick(ONE_TICK, () -> .25);
        h.assertTrue(shortRing.side() == 23 && shortRing.menuValue(2) == 0 && shortRing.menuValue(17) == 0
                && shortRing.slots.getItem(2).is(CosmicMuonCollector.BUNDLE), "Side 23 did not finish");
        var diagonal = placeCollector(h, pos.west(4));
        var inner = placeCollector(h, pos.south(2));
        var guard = guard(be);
        be.slots.setItem(4, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        gas(h, be, 250);
        // A saved charge above one tick's receipt cap exercises the real post-debit threshold.
        var tag = be.saveWithoutMetadata(world.registryAccess());
        tag.putInt("energy", 20_300);
        be.loadWithComponents(tag, world.registryAccess());
        be.tick(ONE_TICK, () -> .25);
        h.assertTrue(be.menuValue(2) == 20_000 && !AcceleratorContainment.eligible(23, true, 0, 100_000)
                && AcceleratorContainment.eligible(24, true, 19_999, 100_000)
                && !AcceleratorContainment.eligible(32, true, 200_000, 1_000_000)
                && diagonal.ringSize() == 0 && inner.ringSize() == 0, "Outer border or 20 percent threshold");
        be.tick(new AcceleratorRates(1, 1, 1e9, 1, false, 512, 8), () -> .25);
        int[] draws = {0}, calls = {0};
        guard.draw = () -> ++draws[0] == 1 ? .0025 : Math.nextDown(.0025);
        // Pick the occupied controller for all 16 tries.
        guard.offset = bound -> { calls[0]++; return bound == 9 ? 4 : 0; };
        be.tick(ONE_TICK, () -> .25);
        h.assertTrue(draws[0] == 1 && calls[0] == 0, "Equal leak draw must not place");
        be.tick(ONE_TICK, () -> .25);
        h.assertTrue(draws[0] == 2 && calls[0] == 48 && world.getBlockEntity(pos) == be,
                "Air search exceeded 16 or replaced the controller");
        var target = pos.south(3).above();
        h.assertTrue(world.getBlockState(target).isAir(), "Expected a free leak site");
        int[] coords = {4, 1, 7};
        guard.offset = bound -> coords[calls[0]++ - 48];
        be.tick(ONE_TICK, () -> .25);
        h.assertTrue(draws[0] == 3 && calls[0] == 51 && world.getBlockState(target).is(AcceleratorStrangelet.block)
                && be.menuValue(2) == 18_800 && be.menuValue(17) == 0 && be.slots.getItem(2).getCount() == 5,
                "Missing real leak, wrong energy, or duplicate reward");
        var leak = (AcceleratorStrangelet) world.getBlockEntity(target);
        var limited = new AcceleratorRates(1, 1, 3, 4, true, 1, 1);
        var stone = target.east();
        world.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        var cursor = new int[1];
        leak.step(limited, bound -> cursor[0]++ % 3 == 0 ? 2 : 1);
        var state = world.getBlockState(target);
        var saved = leak.saveWithoutMetadata(world.registryAccess());
        h.assertTrue(saved.getInt("converted") == 1 && world.getBlockState(stone).is(AcceleratorContainment.matter),
                "Bounded conversion lost its count");
        world.removeBlockEntity(target);
        var restored = new AcceleratorStrangelet(target, state);
        world.setBlockEntity(restored);
        restored.loadWithComponents(saved, world.registryAccess());
        restored.step(limited, n -> { throw new AssertionError("Replayed conversion after reload"); });
        h.assertTrue(world.getBlockState(target).is(AcceleratorContainment.matter), "Leak did not decay at its limit");
        System.out.println("SINGULO_ACCELERATOR_LEAK_OK sides=23,24 threshold=20000 equal=0 below=1 tries=16 converted=1 reload=1");
        h.succeed();
    }

    @GameTest(template = "singulo:accelerator_bay")
    public void acceleratorCollectorLinkExpires(GameTestHelper h) {
        var level = h.getLevel();
        var pos = build(h, 2, 8);
        var be = machine(h, pos);
        guard(be);
        var p = pos.west(3);
        var collector = placeCollector(h, p);
        be.slots.setItem(4, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        gas(h, be, 150);
        supply(h, pos, 900);
        be.tick(ONE_TICK, () -> .5);
        be.togglePower();
        h.assertTrue(collector.progress() == 1 && collector.ringSize() == 8, "Small ring cannot collect");
        h.runAfterDelay(23, () -> {
            h.assertTrue(collector.ringSize() == 0 && collector.progress() == 1 && be.menuValue(2) == 600,
                    "Stopped controller renewed a link or spent energy");
            be.togglePower();
            be.tick(ONE_TICK, () -> .5);
            h.assertTrue(collector.ringSize() == 8 && collector.progress() == 2, "Missing relink");
            level.setBlockAndUpdate(pos.south().west(3), Blocks.AIR.defaultBlockState());
            be.tick(ONE_TICK, () -> .5);
            h.assertTrue(be.side() == 0 && be.menuValue(2) == 300 && be.menuValue(17) == 50
                    && collector.progress() == 2, "Broken ring collected or consumed resources");
            h.runAfterDelay(23, () -> {
                h.assertTrue(collector.ringSize() == 0, "Broken ring kept its link");
                level.setBlockAndUpdate(pos.south().west(3), Accelerator.magnet.defaultBlockState());
                level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
                var replacement = placeCollector(h, p);
                be.tick(ONE_TICK, () -> .5);
                h.assertTrue(collector.isRemoved() && collector.progress() == 2 && replacement.progress() == 1
                        && be.menuValue(2) == 0 && be.menuValue(17) == 0, "Stale collector or lost relink");
                System.out.println("SINGULO_ACCELERATOR_LINK_OK side=8 stopped=1 broken=1 expired=2 replacement=1");
                h.succeed();
            });
        });
    }
}
