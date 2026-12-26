package io.github.genichimaruo.singulo.fabric;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import net.minecraft.nbt.CompoundTag;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class CompressorGameTests implements FabricGameTest {
    private static final BlockPos COMPRESSOR = new BlockPos(3, 2, 3);
    private static final BlockPos RESTART = new BlockPos(30, -57, 52);

    private static Item item(String id) { return BuiltInRegistries.ITEM.get(SinguloFabric.id(id)); }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pelletPressUsesCompressorRecipeAndCarriesRemainder(GameTestHelper h) {
        var level = h.getLevel();
        var press = new PelletPress();
        var out = new ArrayList<ItemStack>();
        var first = new ItemStack(Items.DIRT, 31);
        var second = new ItemStack(Items.DIRT, 3);
        h.assertTrue(PelletPress.pelletMass(level) == 16.0 && PelletPress.massOf(level, first) == 15.5,
                "Pellet threshold and material values must come from the loaded compressor data");
        h.assertTrue(press.press(level, first, out::add) && out.isEmpty() && press.mass() == 15.5,
                "Sub-threshold conversion must only accumulate mass");
        h.assertTrue(press.forecast(level, List.of(second)) == 1 && press.mass() == 15.5 && press.converted() == 31,
                "Forecast should reserve output slots without mutating the press");
        var save = new CompoundTag();
        press.saveMass(save);
        press.saveCounts(save);
        var loaded = new PelletPress();
        loaded.load(save);
        h.assertTrue(loaded.mass() == 15.5 && loaded.converted() == 31 && loaded.pellets() == 0,
                "Reload must preserve the fractional remainder and job counts");
        h.assertTrue(loaded.press(level, second, out::add) && out.size() == 1 && out.getFirst().is(item("mass_pellet"))
                        && out.getFirst().getCount() == 1 && loaded.mass() == 1.0
                        && loaded.converted() == 34 && loaded.pellets() == 1 && second.getCount() == 3,
                "Conversion must emit one original pellet and preserve exactly the remainder");
        h.assertTrue(!loaded.press(level, new ItemStack(Items.DEBUG_STICK), out::add)
                        && loaded.mass() == 1.0 && out.size() == 1,
                "An unrecognized item's mass must not be consumed");
        loaded.restart();
        h.assertTrue(loaded.mass() == 1.0 && loaded.converted() == 0 && loaded.pellets() == 0,
                "A new job clears counters but retains unused mass");
        save.putDouble("pellet_mass", Double.NaN);
        loaded.load(save);
        h.assertTrue(loaded.mass() == 0, "Corrupt saved mass must not poison the next job");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorLoadsOriginalStageOneAndIsolatedHeliumRecipes(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        var all = recipes.getAllRecipesFor(SinguloFabric.MACHINE_RECIPE);
        long count = all.stream().filter(r -> r.value().station().equals("compressor") && r.value().stage() == 1 && r.value().mass().isEmpty()).count();
        helper.assertTrue(count == 28, "Expected 28 enabled stage-one compressor recipes, got " + count);
        for (String name : new String[]{"crafting/compressor", "crafting/unfired_phosphor", "compressor/carbon_dust",
                "compressor/zinc_dust", "kiln/zinc_ingot", "kiln/glowstone_dust_from_phosphor"}) {
            helper.assertTrue(recipes.byKey(SinguloFabric.id(name)).isPresent(), "Missing " + name);
        }
        var late = all.stream().filter(r -> r.value().station().equals("compressor") && r.value().stage() > 1).toList();
        var lateIds = late.stream().map(r -> r.id()).collect(java.util.stream.Collectors.toSet());
        var metalId = SinguloFabric.id("compressor/compressed_metal_block_1");
        helper.assertTrue(lateIds.equals(java.util.Set.of(SinguloFabric.id("compressor/helium"),
                SinguloFabric.id("compressor/nihonium_plate"), metalId, SinguloFabric.id("compressor/compressed_block_2"),
                SinguloFabric.id("compressor/compressed_block_2_mixed"), SinguloFabric.id("compressor/compressed_block_3"),
                SinguloFabric.id("compressor/compressed_metal_block_2")))
                && late.stream().allMatch(r -> r.id().equals(metalId) ? r.value().metalCompression()
                        : r.value().stage() == 3 || DegenerateCompactor.compression(r))
                && late.stream().filter(DegenerateCompactor::compression).count() == 4,
                "Expected metal Lv1, helium, Nihonium Plate and the four isolated compression routes");
        var metal = late.stream().filter(r -> r.id().equals(metalId)).findFirst().orElseThrow().value();
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            var codec = SinguloFabric.MACHINE_SERIALIZER.streamCodec();
            codec.encode(buf, metal);
            helper.assertTrue(codec.decode(buf).metalCompression() && buf.readableBytes() == 0,
                    "Metal-only restriction or output lost in server recipe synchronization");
        } finally {
            buf.release();
        }
        var compressed = SinguloFabric.COMPRESSED_BLOCK_1.defaultBlockState();
        helper.assertTrue(compressed.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)
                && compressed.is(net.minecraft.tags.BlockTags.NEEDS_IRON_TOOL)
                && compressed.requiresCorrectToolForDrops(), "Compressed block must preserve the upstream mining tier");
        var carbon = recipes.byKey(SinguloFabric.id("crafting/steel_blend")).orElseThrow().value().getIngredients();
        helper.assertTrue(carbon.stream().anyMatch(i -> i.test(new ItemStack(item("carbon_dust"))) && i.test(new ItemStack(Items.COAL))),
                "Carbon dust was not restored as a vanilla-coal alternative");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
    public void compressorDoesNotConsumeUntilItCanFinish(GameTestHelper helper) {
        var press = place(helper, COMPRESSOR);
        int out = press.outputSlot();
        press.inventory().setItem(0, new ItemStack(Items.CHARCOAL, 4));
        press.inventory().setItem(out, new ItemStack(item("carbon_dust"), 63));
        helper.assertTrue(setEnergy(press.energy(), 900, true) == 900, "Cannot supply exact power");
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(press.state() == ProcessingMachine.OUTPUT_FULL && press.progress() == 0
                    && press.energy().getAmount() == 900 && press.inventory().getItem(0).getCount() == 4,
                    "Output needs two free spaces before it spends power or ingredients");
            press.inventory().removeItem(out, 1);
            helper.runAfterDelay(41, () -> {
                helper.assertTrue(press.inventory().getItem(out).getCount() == 64
                        && press.inventory().getItem(0).getCount() == 1
                        && press.energy().getAmount() == 100 && press.progress() == 0,
                        "Dry charcoal processing disagrees with upstream counts or energy");
                helper.succeed();
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 220)
    public void generatorAndCompressorUnlockZinc(GameTestHelper helper) {
        var level = helper.getLevel();
        var pressAt = COMPRESSOR.east();
        var press = place(helper, pressAt);
        var gen = COMPRESSOR.west(2);
        var junction = gen.east();
        var pressWire = junction.east();
        var kilnAt = junction.north(3);
        helper.setBlock(gen, SinguloFabric.GENERATOR);
        helper.setBlock(gen.north(), Blocks.MAGMA_BLOCK);
        helper.setBlock(gen.south(), Blocks.BLUE_ICE);
        for (var wire : List.of(junction, pressWire, junction.north(), junction.north(2))) {
            helper.setBlock(wire, SinguloFabric.COPPER_WIRE);
        }
        helper.setBlock(kilnAt, SinguloFabric.KILN);
        var kiln = (ProcessingMachine) level.getBlockEntity(helper.absolutePos(kilnAt));
        press.inventory().setItem(0, new ItemStack(Blocks.TUFF, 8));
        helper.startSequence().thenWaitUntil(() -> {
            var product = press.inventory().getItem(press.outputSlot());
            helper.assertTrue(product.is(item("zinc_dust")) && product.getCount() == 1,
                    "Generator has not powered the original tuff compression recipe");
        }).thenExecute(() -> {
            // Disconnect the shorter branch so the idle compressor cannot fill
            // its buffer before the more distant kiln gets a turn.
            helper.setBlock(pressWire, Blocks.AIR);
            var pos = helper.absolutePos(pressAt);
            var pressPort = ItemStorage.SIDED.find(level, pos, Direction.UP);
            var kilnPort = ItemStorage.SIDED.find(level, helper.absolutePos(kilnAt), Direction.UP);
            try (Transaction tx = Transaction.openOuter()) {
                var zinc = ItemVariant.of(item("zinc_dust"));
                helper.assertTrue(pressPort != null && kilnPort != null && pressPort.extract(zinc, 1, tx) == 1
                        && kilnPort.insert(zinc, 1, tx) == 1, "Cannot move produced zinc via the two Fabric ports");
                tx.commit();
            }
            helper.assertTrue(press.inventory().isEmpty() && kiln.inventory().getItem(0).is(item("zinc_dust")),
                    "Transfer did not preserve the one produced item");
        }).thenWaitUntil(() -> {
            helper.assertTrue(kiln.inventory().getItem(kiln.outputSlot()).is(item("zinc_ingot")),
                    "Kiln has not turned the compressor's zinc dust into an ingot");
        }).thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 110)
    public void kilnFiresOriginalPhosphorRecipe(GameTestHelper helper) {
        var level = helper.getLevel();
        var input = CraftingInput.of(2, 2, List.of(new ItemStack(item("zinc_dust")), new ItemStack(item("zinc_dust")),
                new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.GUNPOWDER)));
        var crafted = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level)
                .orElseThrow(() -> new IllegalStateException("Unfired phosphor recipe missing"));
        var mixture = crafted.value().assemble(input, level.registryAccess());
        helper.assertTrue(mixture.is(item("unfired_phosphor")) && mixture.getCount() == 1,
                "Shapeless zinc recipe made the wrong item");
        var pos = helper.absolutePos(COMPRESSOR);
        helper.setBlock(COMPRESSOR, SinguloFabric.KILN);
        var kiln = (ProcessingMachine) level.getBlockEntity(pos);
        kiln.inventory().setItem(0, mixture);
        helper.assertTrue(setEnergy(kiln.energy(), 2_000, true) == 2_000, "Cannot charge the kiln");
        helper.runAfterDelay(2, () -> {
            helper.assertTrue(setEnergy(kiln.energy(), 2_000, true) == 2_000, "Cannot supply the remaining power");
        });
        helper.succeedWhen(() -> {
            var glowstone = kiln.inventory().getItem(kiln.outputSlot());
            helper.assertTrue(glowstone.is(Items.GLOWSTONE_DUST) && glowstone.getCount() == 4
                    && kiln.inventory().getItem(0).isEmpty() && kiln.energy().getAmount() == 0,
                    "Phosphor must yield four glowstone dust in 100 ticks, costing 4,000 FE");
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
    public void compressorMenuAlignsSingleInputAndProtectsOutput(GameTestHelper helper) {
        var press = place(helper, COMPRESSOR);
        var pos = helper.absolutePos(COMPRESSOR);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 1.5);
        var server = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            ProcessingMachineMenu.Opening.STREAM_CODEC.encode(buf, press.getScreenOpeningData(null));
            var opening = ProcessingMachineMenu.Opening.STREAM_CODEC.decode(buf);
            var client = ProcessingMachineMenu.client(1, player.getInventory(), opening);
            helper.assertTrue(opening.pos().equals(pos) && opening.station() == ProcessingStation.COMPRESSOR,
                    "The packet sent the wrong machine or coordinates");
            helper.assertTrue(server.stillValid(player) && server.outputSlot() == 1 && client.outputSlot() == 1
                    && server.slots.size() == 40 && client.slots.size() == 40
                    && !client.getSlot(1).mayPlace(new ItemStack(Items.CHARCOAL)),
                    "Server and client disagree on the one-input slot layout");
            for (var view : List.of(server, client)) {
                helper.assertTrue(view.screenHeight() == 184 && view.getSlot(0).x == 50 && view.getSlot(1).x == 100
                        && view.getSlot(0).y == 44 && view.getSlot(1).y == 44 && view.upgradeSlot() == view.getSlot(2)
                        && view.upgradeSlot().x == 178 && view.upgradeSlot().y == 31
                        && !view.upgradeSlot().mayPlace(new ItemStack(Items.IRON_INGOT)), "Incorrect compressor rail or slot order");
            }
            press.inventory().setItem(1, new ItemStack(Items.GOLD_NUGGET, 2));
            player.getInventory().setItem(9, new ItemStack(Items.CHARCOAL, 3));
            helper.assertTrue(server.quickMoveStack(player, 3).is(Items.CHARCOAL)
                    && press.inventory().getItem(0).getCount() == 3 && press.inventory().getItem(1).getCount() == 2,
                    "Shift-click routed input over the existing output");
            player.getInventory().setItem(9, new ItemStack(SinguloFabric.OVERCLOCK_CHIP, 2));
            helper.assertTrue(server.quickMoveStack(player, 3).is(SinguloFabric.OVERCLOCK_CHIP)
                    && press.inventory().getItem(2).getCount() == 1 && player.getInventory().getItem(9).getCount() == 1,
                    "An upgrade slot must accept exactly one chip");
            helper.assertTrue(server.quickMoveStack(player, 2).is(SinguloFabric.OVERCLOCK_CHIP)
                    && press.inventory().getItem(2).isEmpty(), "Shift-click cannot remove the rail chip");
            helper.assertTrue(server.quickMoveStack(player, 1).is(Items.GOLD_NUGGET)
                    && press.inventory().getItem(1).isEmpty(), "Shift-click cannot take the output");
            helper.succeed();
        } finally {
            buf.release();
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorCapacityRailPreservesSlotsAndShiftMoves(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var press = place(h, COMPRESSOR);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var server = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        var client = ProcessingMachineMenu.client(1, player.getInventory(), press.getScreenOpeningData(null));
        var mk1 = SinguloFabric.CAPACITY_UPGRADE_1;
        for (var menu : List.of(server, client)) {
            h.assertTrue(menu.slots.size() == 40 && menu.getSlot(3).getContainerSlot() == 9
                    && menu.getSlot(38).getContainerSlot() == 8 && menu.capacity() == 20_000,
                    "Capacity must follow the original compressor and player slots");
            var rail = menu.getSlot(39);
            h.assertTrue(rail.getContainerSlot() == 3 && rail.x == 178 && rail.y == 55
                    && rail.getMaxStackSize() == 1 && rail.mayPlace(new ItemStack(mk1))
                    && !rail.mayPlace(new ItemStack(SinguloFabric.OVERCLOCK_CHIP))
                    && !menu.upgradeSlot().mayPlace(new ItemStack(mk1)), "Incorrect capacity rail");
        }
        var inv = press.inventory();
        for (Direction face : Direction.values()) {
            h.assertTrue(java.util.Arrays.equals(inv.getSlotsForFace(face), new int[]{0, 1})
                    && !inv.canPlaceItemThroughFace(3, new ItemStack(mk1), face)
                    && !inv.canTakeItemThroughFace(3, new ItemStack(mk1), face), "Exposed capacity to automation");
        }
        player.getInventory().setItem(9, new ItemStack(mk1, 2));
        h.assertTrue(server.quickMoveStack(player, 3).is(mk1) && inv.getItem(3).getCount() == 1
                && inv.getItem(0).isEmpty() && player.getInventory().countItem(mk1) == 1
                && server.capacity() == 1_000_000 && press.energy().getCapacity() == server.capacity(), "Mk1 installation");
        client.setItem(39, 1, inv.getItem(3).copy());
        h.assertTrue(client.capacity() == server.capacity(), "Client ignored capacity slot");
        h.assertTrue(server.quickMoveStack(player, 3).is(mk1) && inv.getItem(3).getCount() == 1
                && inv.getItem(0).is(mk1) && inv.getItem(0).getCount() == 1, "Occupied rail must route to input");
        h.assertTrue(server.quickMoveStack(player, 39).is(mk1) && inv.getItem(3).isEmpty()
                && player.getInventory().countItem(mk1) == 1 && server.capacity() == 20_000, "Mk1 removal");
        player.setPos(pos.getX() + 10, pos.getY(), pos.getZ());
        h.assertTrue(!server.stillValid(player), "Distant compressor menu remained valid");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorCapacityDowngradePreservesSurplusAfterReload(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var press = place(h, COMPRESSOR);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var menu = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        var inv = press.inventory();
        var port = EnergyStorage.SIDED.find(level, pos, Direction.UP);
        var mk1 = SinguloFabric.CAPACITY_UPGRADE_1;
        var legacy = press.saveWithoutMetadata(level.registryAccess());
        legacy.putInt("energy", 20_000);
        press.loadWithComponents(legacy, level.registryAccess());
        h.assertTrue(inv.getContainerSize() == 4 && inv.getItem(3).isEmpty() && port.getAmount() == 20_000
                && setEnergy(port, 1, true) == 0, "Old save must start at base capacity");
        player.getInventory().setItem(9, new ItemStack(mk1));
        h.assertTrue(menu.quickMoveStack(player, 3).is(mk1) && setEnergy(port, 100_000, true) == 2_000
                && setEnergy(port, 1, true) == 0, "Upgrade must not increase reception");
        press.loadWithComponents(press.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(port.getCapacity() == 1_000_000 && port.getAmount() == 22_000 && inv.getItem(3).is(mk1),
                "Lost capacity or charge on reload");
        h.assertTrue(menu.quickMoveStack(player, 39).is(mk1) && port.getCapacity() == 20_000
                && port.getAmount() == 22_000, "Downgrade destroyed stored energy");
        press.loadWithComponents(press.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(port.getAmount() == 22_000 && setEnergy(port, 1, true) == 0
                && inv.getItem(3).isEmpty(), "Surplus lost or charged above limit after reload");
        inv.setItem(0, new ItemStack(Items.DEEPSLATE, 16));
        step(level, pos, press, 100);
        h.assertTrue(port.getAmount() == 20_000 && setEnergy(port, 1, true) == 0, "Recharged at capacity");
        step(level, pos, press, 1);
        h.assertTrue(port.getAmount() == 19_980 && setEnergy(port, 2_000, true) == 20, "Failed to refill only free space");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorMenuSyncsPaidRateAndHelium(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var press = place(h, COMPRESSOR);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var server = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        var client = ProcessingMachineMenu.client(1, player.getInventory(), press.getScreenOpeningData(null));
        // Forward the actual split data words, including the vanilla signed-short conversion.
        server.addSlotListener(new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {}
            @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {
                client.setData(index, (short) value);
            }
        });
        press.inventory().setItem(0, new ItemStack(Items.DEEPSLATE, 16));
        h.assertTrue(setEnergy(press.energy(), 1600, true) == 1600, "Cannot power compressor");
        step(level, pos, press, 1);
        server.broadcastChanges();
        h.assertTrue(client.value(ProcessingMachineMenu.ENERGY) == 1580 && client.capacity() == 20000
                && client.value(ProcessingMachineMenu.POWER_USAGE) == 20 && client.gasAmountMb() == 0,
                "Incorrect running energy or premature helium");
        step(level, pos, press, 80);
        player.getInventory().setItem(9, new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        h.assertTrue(server.quickMoveStack(player, 3).is(SinguloFabric.OVERCLOCK_CHIP), "Cannot fit chip during pause");
        var saved = press.saveWithoutMetadata(level.registryAccess());
        press.loadWithComponents(saved, level.registryAccess());
        step(level, pos, press, 1);
        server.broadcastChanges();
        h.assertTrue(press.state() == ProcessingMachine.NO_POWER && server.upgradeSlot().hasItem()
                && client.value(ProcessingMachineMenu.PROGRESS) == 80 && client.value(ProcessingMachineMenu.DURATION) == 160
                && client.value(ProcessingMachineMenu.POWER_USAGE) == 20 && client.value(ProcessingMachineMenu.ENERGY) == 0
                && client.gasAmountMb() == 0, "Chip changed the saved job or its displayed cost");
        h.assertTrue(setEnergy(press.energy(), 1600, true) == 1600, "Cannot resume compressor");
        step(level, pos, press, 79);
        server.broadcastChanges();
        h.assertTrue(client.gasAmountMb() == 0 && client.value(ProcessingMachineMenu.ENERGY) == 20
                && server.getSlot(0).getItem().getCount() == 16, "Helium credited before last payment");
        step(level, pos, press, 2);
        server.broadcastChanges();
        long batch = 20 * (FluidConstants.BUCKET / 1000);
        h.assertTrue(client.gasAmountMb() == 20 && client.waterCapacityMb() == 8000 && server.gasAmountMb() == 20
                && client.value(ProcessingMachineMenu.ENERGY) == 0 && client.value(ProcessingMachineMenu.POWER_USAGE) == 0
                && server.getSlot(0).getItem().isEmpty() && server.getSlot(1).getItem().isEmpty()
                && press.saveWithoutMetadata(level.registryAccess()).getLong("helium_gas_droplets") == batch,
                "Expected exactly 20 mB gas and no item output after 3200 FE");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(press.fluidPort().extract(FluidVariant.of(LaserCooler.HELIUM), batch, tx) == batch, "Cannot drain real helium");
            tx.commit();
        }
        server.broadcastChanges();
        h.assertTrue(client.gasAmountMb() == 0, "Drained tank still displays helium");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorPowerSavesPaidWorkAndResumesOnce(GameTestHelper h) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = h.getLevel();
        var pos = phase.equals("standard") ? h.absolutePos(COMPRESSOR) : RESTART.east(12);
        level.getChunkAt(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.COMPRESSOR.defaultBlockState());
            var press = (ProcessingMachine) level.getBlockEntity(pos);
            var old = press.saveWithoutMetadata(level.registryAccess());
            old.remove("enabled");
            press.loadWithComponents(old, level.registryAccess());
            press.inventory().setItem(0, new ItemStack(Items.GOLDEN_CHESTPLATE));
            h.assertTrue(setEnergy(press.energy(), 800, true) == 800, "Cannot supply the exact job cost");
            step(level, pos, press, 10);
            var menu = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
            h.assertTrue(press.progress() == 10 && press.energy().getAmount() == 600
                    && level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT), "Old compressor must run by default");
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Power button did not pause paid work");
            step(level, pos, press, 50);
            var saved = press.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.contains("enabled") && !saved.getBoolean("enabled")
                    && !level.getBlockState(pos).getValue(ProcessingMachineBlock.LIT), "Did not save an unlit, stopped press");
            if (phase.equals("standard")) press.loadWithComponents(saved, level.registryAccess());
        }
        var press = (ProcessingMachine) level.getBlockEntity(pos);
        var menu = (ProcessingMachineMenu) press.createMenu(2, player.getInventory(), player);
        var client = ProcessingMachineMenu.client(2, player.getInventory(), press.getScreenOpeningData(null));
        menu.addSlotListener(new ContainerListener() {
            @Override public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {}
            @Override public void dataChanged(AbstractContainerMenu menu, int index, int value) {
                client.setData(index, (short) value);
            }
        });
        step(level, pos, press, 50);
        menu.broadcastChanges();
        h.assertTrue(client.statusKey().equals("gui.singulo.status.off") && StatusProbe.read(level, pos) == StatusProbe.Status.STOP
                && client.value(ProcessingMachineMenu.POWER_USAGE) == 0 && client.value(ProcessingMachineMenu.ENERGY) == 600
                && client.value(ProcessingMachineMenu.PROGRESS) == 10 && client.value(ProcessingMachineMenu.DURATION) == 40
                && press.inventory().getItem(0).is(Items.GOLDEN_CHESTPLATE) && press.inventory().getItem(1).isEmpty(),
                "Paused work must survive ticks, save and menu synchronization");
        if (!phase.equals("seed")) {
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Could not resume");
            step(level, pos, press, 29);
            menu.broadcastChanges();
            h.assertTrue(client.statusKey().equals("gui.singulo.status.running") && client.value(ProcessingMachineMenu.PROGRESS) == 39
                    && client.value(ProcessingMachineMenu.POWER_USAGE) == 20 && client.value(ProcessingMachineMenu.ENERGY) == 20
                    && press.inventory().getItem(1).isEmpty(), "Resuming changed the payment schedule");
            step(level, pos, press, 3);
            var output = press.inventory().getItem(1);
            h.assertTrue(press.energy().getAmount() == 0 && press.inventory().getItem(0).isEmpty()
                    && output.is(Items.GOLD_NUGGET) && output.getCount() == 48, "Expected one job costing 800 FE");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorPausedModeRoundTripKeepsPaidRecipe(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var press = place(h, COMPRESSOR);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var menu = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        press.inventory().setItem(0, new ItemStack(Items.GOLDEN_CHESTPLATE));
        h.assertTrue(setEnergy(press.energy(), 800, true) == 800, "Exact normal job cost");
        step(level, pos, press, 10);
        h.assertTrue(press.progress() == 10 && menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER)
                && menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Pause and inspect Lv1");
        step(level, pos, press, 3);
        var saved = press.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(saved.getInt("progress") == 10 && saved.getInt("paid_duration") == 40
                && saved.getLong("paid_usage") == 20 && saved.contains("mass_recipe"),
                "Browsing modes while off erased paid normal work");
        press.loadWithComponents(saved, level.registryAccess());
        for (int i = 0; i < 3; i++) {
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Return to normal");
            step(level, pos, press, 2);
        }
        press.inventory().setItem(1, new ItemStack(Items.GOLD_NUGGET, 64));
        menu.upgradeSlot().set(new ItemStack(SinguloFabric.OVERCLOCK_CHIP));
        h.assertTrue(menu.value(ProcessingMachineMenu.MASS_TARGET) == 0
                && menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Resume normal");
        step(level, pos, press, 4);
        h.assertTrue(press.state() == ProcessingMachine.OUTPUT_FULL && press.progress() == 10
                && press.energy().getAmount() == 600 && press.inventory().getItem(0).is(Items.GOLDEN_CHESTPLATE),
                "Full output changed the paid job");
        press.inventory().removeItem(1, 64);
        step(level, pos, press, 29);
        h.assertTrue(press.progress() == 39 && press.energy().getAmount() == 20
                && press.inventory().getItem(1).isEmpty(), "Chip repriced the old job");
        step(level, pos, press, 2);
        var out = press.inventory().getItem(1);
        h.assertTrue(press.energy().getAmount() == 0 && press.inventory().getItem(0).isEmpty()
                && out.is(Items.GOLD_NUGGET) && out.getCount() == 48, "Expected one 800 FE job");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorResumingAnotherModeCannotReusePayment(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var press = place(h, COMPRESSOR);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var menu = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        press.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 9));
        h.assertTrue(setEnergy(press.energy(), 300, true) == 300
                && menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Start regular Lv1");
        step(level, pos, press, 6);
        h.assertTrue(press.progress() == 5 && press.energy().getAmount() == 200
                && menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER)
                && menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Select metal while off");
        press.inventory().setItem(0, new ItemStack(Items.IRON_BLOCK, 3));
        press.loadWithComponents(press.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Resume on metal");
        step(level, pos, press, 9);
        h.assertTrue(press.progress() == 9 && press.energy().getAmount() == 20
                && press.inventory().getItem(1).isEmpty(), "Old payment transferred to the metal job");
        step(level, pos, press, 1);
        var out = press.inventory().getItem(1);
        var saved = press.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(out.is(item("compressed_metal_block_1")) && out.getCount() == 1
                && saved.getDouble("mass") == 9 && saved.getDouble("metal_mass") == 0
                && press.energy().getAmount() == 0, "Metal job must spend its own 200 FE and mass");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorPowerStopsMassIntakeAndChecksMenu(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var press = place(h, COMPRESSOR);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var menu = (ProcessingMachineMenu) press.createMenu(1, player.getInventory(), player);
        player.setPos(pos.getX() + 10, pos.getY(), pos.getZ());
        h.assertTrue(!menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Remote power change");
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS)
                && menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS)
                && menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Could not stop metal mode");
        press.inventory().setItem(0, new ItemStack(Items.IRON_BLOCK, 3));
        h.assertTrue(setEnergy(press.energy(), 200, true) == 200, "Switch should not disconnect the FE input");
        step(level, pos, press, 15);
        h.assertTrue(press.inventory().getItem(0).getCount() == 3 && menu.value(ProcessingMachineMenu.MASS) == 0
                && press.energy().getAmount() == 200, "Stopped press absorbed input");
        h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Resume metal");
        step(level, pos, press, 5);
        h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Pause metal");
        step(level, pos, press, 15);
        h.assertTrue(press.progress() == 5 && menu.value(ProcessingMachineMenu.MASS) == 900
                && press.energy().getAmount() == 100 && press.inventory().getItem(1).isEmpty(), "Lost paid metal buffer");
        h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Resume paid metal");
        step(level, pos, press, 6);
        var output = press.inventory().getItem(1);
        h.assertTrue(output.is(item("compressed_metal_block_1")) && output.getCount() == 1
                && press.energy().getAmount() == 0 && menu.value(ProcessingMachineMenu.MASS) == 0, "Metal cost changed");
        h.setBlock(COMPRESSOR, SinguloFabric.KILN);
        h.assertTrue(!menu.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER), "Stale compressor menu changed power");
        h.setBlock(COMPRESSOR, SinguloFabric.ELECTROLYZER);
        var other = (ProcessingMachine) level.getBlockEntity(pos);
        var inactive = (ProcessingMachineMenu) other.createMenu(2, player.getInventory(), player);
        h.assertTrue(inactive.supportsPowerSwitch() && inactive.powered()
                && !inactive.clickMenuButton(player, ProcessingMachineMenu.TOGGLE_POWER)
                && other.saveWithoutMetadata(level.registryAccess()).getBoolean("enabled"),
                "Replacement electrolyzer must stay enabled when its menu is inactive");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorResumesInSavedWorld(GameTestHelper helper) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = helper.getLevel();
        var pos = phase.equals("standard") ? helper.absolutePos(COMPRESSOR) : RESTART;
        level.getChunkAt(pos);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.COMPRESSOR.defaultBlockState()
                    .setValue(ProcessingMachineBlock.FACING, Direction.SOUTH));
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            machine.inventory().setItem(0, new ItemStack(Items.GOLDEN_CHESTPLATE));
            machine.inventory().setItem(1, new ItemStack(Items.GOLD_NUGGET, 4));
            helper.assertTrue(setEnergy(machine.energy(), 200, true) == 200, "Cannot seed restart fixture");
            for (int i = 0; i < 10; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
            helper.assertTrue(machine.progress() == 10 && machine.energy().getAmount() == 0,
                    "Fixture must preserve ten paid ticks");
            SinguloFabric.LOGGER.info("Compressor restart fixture {}: 10/40 ticks paid, chestplate and four nuggets saved", phase);
        } else {
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            helper.assertTrue(machine != null && machine.outputSlot() == 1
                    && level.getBlockState(pos).getValue(ProcessingMachineBlock.FACING) == Direction.SOUTH
                    && machine.progress() == 10 && machine.energy().getAmount() == 0
                    && machine.inventory().getItem(0).is(Items.GOLDEN_CHESTPLATE)
                    && machine.inventory().getItem(1).getCount() == 4,
                    "Restart lost saved direction, input, output or partial progress");
            helper.assertTrue(setEnergy(machine.energy(), 600, true) == 600, "Cannot power the remaining 30 ticks");
            for (int i = 0; i < 30; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
            helper.assertTrue(machine.energy().getAmount() == 0 && machine.inventory().getItem(0).isEmpty()
                    && machine.inventory().getItem(1).is(Items.GOLD_NUGGET) && machine.inventory().getItem(1).getCount() == 52,
                    "Expected the existing four plus exactly 48 newly recycled gold nuggets");
            SinguloFabric.LOGGER.info("Compressor reopened at 10/40 ticks and recycled one chestplate with the remaining 600 FE");
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorMassModeConsumesOnlyRecognizedMassAndPaysExactCost(GameTestHelper helper) {
        var machine = place(helper, COMPRESSOR);
        var level = helper.getLevel();
        var pos = helper.absolutePos(COMPRESSOR);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var menu = (ProcessingMachineMenu) machine.createMenu(1, player.getInventory(), player);
        machine.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 17));
        machine.inventory().setItem(1, new ItemStack(Items.DIAMOND));
        step(level, pos, machine, 1);
        helper.assertTrue(machine.inventory().getItem(0).getCount() == 17, "Normal mode absorbed ordinary material");
        helper.assertTrue(!menu.clickMenuButton(player, 77) && menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS),
                "Only the valid compressor menu button should cycle mode");
        helper.assertTrue(menu.value(ProcessingMachineMenu.MASS_TARGET) == 900, "First original recipe should require nine mass");
        helper.assertTrue(setEnergy(machine.energy(), 1000, true) == 1000, "Cannot charge compressor");
        step(level, pos, machine, 3);
        helper.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.energy().getAmount() == 1000
                && machine.inventory().getItem(0).getCount() == 8, "Reserved mass may not be spent with a blocked output");
        machine.inventory().removeItemNoUpdate(1);
        step(level, pos, machine, 10);
        helper.assertTrue(machine.inventory().getItem(1).is(item("compressed_block_1"))
                && machine.inventory().getItem(1).get(SinguloFabric.MIXED_SOURCE) == null
                && machine.energy().getAmount() == 800, "Nine cobblestone should make a normal block for 200 FE");
        machine.inventory().removeItemNoUpdate(1);
        helper.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS)
                && menu.value(ProcessingMachineMenu.MASS_TARGET) == 900
                && menu.value(ProcessingMachineMenu.MASS_OUTPUT) == BuiltInRegistries.ITEM.getId(item("compressed_metal_block_1")), "Second mode must be metal Lv1");
        helper.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS)
                && menu.value(ProcessingMachineMenu.MASS_TARGET) == 1600, "Pellet recipe should require sixteen mass");
        machine.inventory().setItem(0, new ItemStack(Items.STICK, 3));
        step(level, pos, machine, 3);
        helper.assertTrue(machine.energy().getAmount() == 800 && machine.inventory().getItem(0).getCount() == 3,
                "Unpriced items must remain in the input");
        machine.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 17));
        step(level, pos, machine, 41);
        helper.assertTrue(machine.inventory().getItem(1).is(item("mass_pellet"))
                && machine.inventory().getItem(0).getCount() == 1
                && machine.energy().getAmount() == 0, "Sixteen cobblestone and 800 FE should make one pellet");
        helper.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS)
                && menu.value(ProcessingMachineMenu.MASS_TARGET) == 0, "Mode must return to normal processing");
        player.setPos(pos.getX() + 10, pos.getY(), pos.getZ());
        helper.assertTrue(!menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Distant interaction must fail");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorMetalResumesWithoutUsingOrdinaryMass(GameTestHelper h) {
        var level = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(COMPRESSOR) : RESTART.east(10);
        level.getChunkAt(pos);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.COMPRESSOR.defaultBlockState());
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            var menu = (ProcessingMachineMenu) machine.createMenu(1, player.getInventory(), player);
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Select ordinary mass");
            machine.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 32));
            step(level, pos, machine, 2);
            var legacy = machine.saveWithoutMetadata(level.registryAccess());
            legacy.remove("metal_mass");
            machine.loadWithComponents(legacy, level.registryAccess());
            h.assertTrue(menu.value(ProcessingMachineMenu.MASS) == 900 && menu.value(ProcessingMachineMenu.MASS_OUTPUT) == BuiltInRegistries.ITEM.getId(item("compressed_block_1")),
                    "Previous Fabric mode or mass changed");
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS), "Select metal");
            step(level, pos, machine, 2);
            h.assertTrue(menu.value(ProcessingMachineMenu.MASS_OUTPUT) == BuiltInRegistries.ITEM.getId(item("compressed_metal_block_1")) && menu.value(ProcessingMachineMenu.MASS) == 0
                    && machine.inventory().getItem(0).getCount() == 23, "Metal mode consumed cobblestone or borrowed mass");
            machine.inventory().removeItem(0, 23);
            machine.inventory().setItem(1, new ItemStack(Items.DIAMOND));
            machine.inventory().setItem(0, new ItemStack(Items.IRON_BLOCK, 3));
            h.assertTrue(setEnergy(machine.energy(), 100, true) == 100, "Cannot power metal compression");
            step(level, pos, machine, 2);
            h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.energy().getAmount() == 100
                    && menu.value(ProcessingMachineMenu.MASS) == 900 && machine.inventory().getItem(0).isEmpty(),
                    "Blocked output spent power or lost the metal buffer");
            machine.inventory().removeItem(1, 1);
            step(level, pos, machine, 5);
            var saved = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(saved.getDouble("mass") == 9 && saved.getDouble("metal_mass") == 9
                    && machine.progress() == 5 && machine.energy().getAmount() == 0, "Payment or counters lost before save");
            if (phase.equals("standard")) {
                level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(pos, SinguloFabric.COMPRESSOR.defaultBlockState());
                ((ProcessingMachine) level.getBlockEntity(pos)).loadWithComponents(saved, level.registryAccess());
            }
        }
        if (phase.equals("standard") || phase.equals("reopen")) {
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            var menu = (ProcessingMachineMenu) machine.createMenu(2, player.getInventory(), player);
            h.assertTrue(menu.value(ProcessingMachineMenu.MASS_OUTPUT) == BuiltInRegistries.ITEM.getId(item("compressed_metal_block_1")) && menu.value(ProcessingMachineMenu.MASS) == 900
                    && machine.progress() == 5 && machine.energy().getAmount() == 0, "Metal mode did not resume");
            h.assertTrue(setEnergy(machine.energy(), 100, true) == 100, "Cannot finish metal compression");
            step(level, pos, machine, 5);
            var out = machine.inventory().getItem(1);
            h.assertTrue(out.is(item("compressed_metal_block_1")) && out.getCount() == 1 && machine.energy().getAmount() == 0
                    && menu.value(ProcessingMachineMenu.MASS) == 0, "Expected one metal Lv1 for three iron blocks and 200 FE");
            h.assertTrue(menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS) && menu.value(ProcessingMachineMenu.MASS_OUTPUT) == BuiltInRegistries.ITEM.getId(item("mass_pellet"))
                    && menu.value(ProcessingMachineMenu.MASS) == 900 && menu.value(ProcessingMachineMenu.MASS_TARGET) == 1600
                    && menu.clickMenuButton(player, ProcessingMachineMenu.CYCLE_MASS) && menu.value(ProcessingMachineMenu.MASS_TARGET) == 0,
                    "Ordinary mass, pellet mode or return to normal broken");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorMassModeResumesMixedInputsAfterRestart(GameTestHelper helper) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = helper.getLevel();
        var pos = phase.equals("standard") ? helper.absolutePos(COMPRESSOR) : RESTART.east(8);
        level.getChunkAt(pos);
        if (!phase.equals("reopen")) {
            level.setBlockAndUpdate(pos, SinguloFabric.COMPRESSOR.defaultBlockState());
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            helper.assertTrue(machine.cycleMassMode(), "Cannot select compressed block");
            machine.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 5));
            step(level, pos, machine, 1);
            machine.inventory().setItem(0, new ItemStack(Items.GRANITE, 2));
            step(level, pos, machine, 1);
            machine.inventory().setItem(0, new ItemStack(Items.DIRT, 4));
            helper.assertTrue(setEnergy(machine.energy(), 100, true) == 100, "Cannot fund five initial ticks");
            step(level, pos, machine, 5);
            helper.assertTrue(machine.progress() == 5 && machine.inventory().isEmpty()
                    && machine.energy().getAmount() == 0, "Expected five paid ticks after absorbing three materials");
        } else {
            var machine = (ProcessingMachine) level.getBlockEntity(pos);
            helper.assertTrue(machine != null && machine.progress() == 5 && machine.inventory().isEmpty()
                    && machine.energy().getAmount() == 0, "World reopen lost buffer or partial progress");
            helper.assertTrue(setEnergy(machine.energy(), 100, true) == 100, "Cannot fund remaining ticks");
            step(level, pos, machine, 5);
            var output = machine.inventory().getItem(1);
            helper.assertTrue(output.is(item("compressed_block_1")) && output.getCount() == 1
                    && output.getOrDefault(SinguloFabric.MIXED_SOURCE, false)
                    && machine.energy().getAmount() == 0, "Reload lost provenance or charged an incorrect amount");
        }
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compressorMixedLevelTwoUsesRealProvenance(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(COMPRESSOR);
        var source = place(h, COMPRESSOR);
        var dry = place(h, COMPRESSOR.east());
        var dest = pos.east();
        h.assertTrue(source.cycleMassMode() && setEnergy(source.energy(), 1_800, true) == 1_800
                && setEnergy(dry.energy(), 799, true) == 799, "Mixed Lv2 setup");
        for (int i = 0; i < 9; i++) {
            source.inventory().setItem(0, new ItemStack(Items.COBBLESTONE, 5));
            step(level, pos, source, 1);
            source.inventory().setItem(0, new ItemStack(Items.GRANITE, 2));
            step(level, pos, source, 1);
            source.inventory().setItem(0, new ItemStack(Items.DIRT, 4));
            step(level, pos, source, 10);
            var product = source.inventory().getItem(1);
            h.assertTrue(source.inventory().getItem(0).isEmpty() && product.is(item("compressed_block_1"))
                    && product.getCount() == i + 1 && product.getOrDefault(SinguloFabric.MIXED_SOURCE, false),
                    "Three actual source materials must yield marked Lv1");
        }
        var marked = source.inventory().getItem(1);
        h.assertTrue(source.energy().getAmount() == 0, "Lv1 charge");
        var mixedId = SinguloFabric.id("compressor/compressed_block_2_mixed");
        var mixed = (ProcessingMachineRecipe) level.getRecipeManager().byKey(mixedId).orElseThrow().value();
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var codec = SinguloFabric.MACHINE_SERIALIZER.streamCodec();
            codec.encode(buf, mixed);
            var copy = codec.decode(buf);
            var plain = new ItemStack(item("compressed_block_1"), 8);
            var plan = copy.plan(new ProcessingMachineRecipe.Input(java.util.List.of(marked.copyWithCount(8))));
            h.assertTrue(buf.readableBytes() == 0 && plan != null && plan.consumed()[0] == 8
                    && copy.plan(new ProcessingMachineRecipe.Input(java.util.List.of(plain))) == null,
                    "Mixed-only component requirement lost in recipe sync");
        } finally {
            buf.release();
        }
        dry.inventory().setItem(0, source.inventory().removeItem(1, 7));
        step(level, dest, dry, 3);
        h.assertTrue(dry.progress() == 0 && dry.energy().getAmount() == 799
                && dry.inventory().getItem(0).getCount() == 7, "Seven mixed blocks were enough");
        // With nine present both recipes match. RC1 priority 1 must still consume just eight.
        h.assertTrue(dry.inventory().addItem(source.inventory().removeItem(1, 2)).isEmpty()
                && source.inventory().isEmpty(), "Could not merge remaining marked inputs");
        step(level, dest, dry, 21);
        var saved = dry.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(saved.getString("recipe").equals(mixedId.toString()) && !saved.contains("mass_recipe")
                && dry.progress() == 19 && dry.energy().getAmount() == 39 && dry.inventory().getItem(1).isEmpty(),
                "Mixed priority or last FE");
        dry.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(setEnergy(dry.energy(), 1, true) == 1, "Missing final FE");
        step(level, dest, dry, 1);
        var output = dry.inventory().removeItem(1, 64);
        dry.loadWithComponents(dry.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        step(level, dest, dry, 3);
        h.assertTrue(output.is(item("compressed_block_2")) && output.getCount() == 1
                && !output.has(SinguloFabric.MIXED_SOURCE) && dry.energy().getAmount() == 0 && dry.progress() == 0
                && dry.inventory().getItem(1).isEmpty() && dry.inventory().getItem(0).getCount() == 1
                && dry.inventory().getItem(0).getOrDefault(SinguloFabric.MIXED_SOURCE, false),
                "Mixed route lost the remainder or replayed the output");
        System.out.println("SINGULO_LV2_MIXED_OK marked=9 used=8 remainder=1 lv1FE=1800 lv2FE=800 missing=1 repeat=0");
        h.succeed();
    }

    private static void step(net.minecraft.world.level.Level level, BlockPos pos, ProcessingMachine machine, int count) {
        for (int i = 0; i < count; i++) ProcessingMachine.tick(level, pos, level.getBlockState(pos), machine);
    }

    private static ProcessingMachine place(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, SinguloFabric.COMPRESSOR);
        return (ProcessingMachine) helper.getLevel().getBlockEntity(helper.absolutePos(pos));
    }

    private static long setEnergy(EnergyStorage storage, long limit, boolean commit) {
        try (Transaction tx = Transaction.openOuter()) {
            long n = storage.insert(limit, tx);
            if (commit) tx.commit();
            return n;
        }
    }
}
