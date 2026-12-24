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
        h.assertTrue(!menu.quickMoveStack(player, 4).isEmpty() && be.slots.getItem(0).is(item("carbon_dust"))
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
}
