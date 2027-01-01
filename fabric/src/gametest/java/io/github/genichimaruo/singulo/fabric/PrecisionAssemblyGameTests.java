package io.github.genichimaruo.singulo.fabric;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.item.NeutrinoScannerItem;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import team.reborn.energy.api.EnergyStorage;

public final class PrecisionAssemblyGameTests implements FabricGameTest {
    private static final ProcessingStation ASSEMBLER = ProcessingStation.PRECISION_ASSEMBLER;

    private static ProcessingMachine prepareBoard(GameTestHelper h, BlockPos pos, String output, ItemStack catalyst) {
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var recipe = (ProcessingMachineRecipe) level.getRecipeManager().byKey(
                SinguloFabric.id("precision_assembler/" + output)).orElseThrow().value();
        if (output.equals("laser_cooler")) {
            CosmicMuonGameTests.loadCoolerBoard(h, machine, item("sentinel_core", 1), catalyst, item("superconducting_coil", 1));
            return machine;
        }
        boolean sea = output.equals("deep_sea_collector");
        var cells = String.join("", recipe.shape());
        for (int i = 0; i < 21; i++) {
            machine.inventory().setItem(i, switch (cells.charAt(ProcessingStation.assemblySquare(i))) {
                case 'A' -> item("basic_frame", 1);
                case 'B' -> item(sea ? "steel_plate" : "superconducting_coil", 1);
                case 'C' -> sea ? new ItemStack(Items.PISTON) : item("ceramic_substrate", 1);
                case 'D' -> new ItemStack(Items.DIAMOND);
                case 'E' -> new ItemStack(Items.GLASS);
                case ' ' -> ItemStack.EMPTY;
                default -> throw new IllegalArgumentException("Unexpected assembly part");
            });
        }
        machine.inventory().setItem(ASSEMBLER.catalystSlot(), catalyst);
        return machine;
    }

    private static void supply(GameTestHelper h, ProcessingMachine machine, long amount) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(amount, tx) == amount, "Missing assembly budget");
            tx.commit();
        }
    }

    private static ProcessingMachine chargedBoard(GameTestHelper h, BlockPos pos, String output, ItemStack catalyst) {
        var machine = prepareBoard(h, pos, output, catalyst);
        machine.inventory().setItem(ASSEMBLER.capacitySlot(), new ItemStack(SinguloFabric.CAPACITY_UPGRADE_1));
        supply(h, machine, 400_000);
        return machine;
    }

    private static ProcessingMachine reload(GameTestHelper h, BlockPos pos, net.minecraft.nbt.CompoundTag saved) {
        var level = h.getLevel();
        level.removeBlockEntity(pos);
        var machine = new ProcessingMachine(pos, level.getBlockState(pos));
        level.setBlockEntity(machine);
        machine.loadWithComponents(saved, level.registryAccess());
        return machine;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void rc1AssemblyCanRefillAndPauseAtLastTick(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var machine = prepareBoard(h, pos, "deep_sea_collector", item("muon_catalyst", 1));
        h.assertTrue(machine.capacity() == 100_000, "This board must work without a capacity chip");
        for (int batch = 0; batch < 4; batch++) {
            supply(h, machine, batch == 3 ? 99_999 : 100_000);
            for (int t = 0; t < 50; t++) tick(h, pos, machine);
        }
        h.assertTrue(machine.state() == ProcessingMachine.NO_POWER && machine.progress() == 199
                && machine.energy().getAmount() == 1_999, "A partial payment advanced the board");
        var slots = machine.inventory();
        slots.setItem(machine.outputSlot(), new ItemStack(Items.STONE, 64));
        supply(h, machine, 1);
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.progress() == 199
                && machine.energy().getAmount() == 2_000 && !slots.getItem(10).isEmpty()
                && slots.getItem(ASSEMBLER.spentSlot()).isEmpty(), "Blocked result debited the board");
        machine = reload(h, pos, machine.saveWithoutMetadata(h.getLevel().registryAccess()));
        slots = machine.inventory();
        tick(h, pos, machine);
        h.assertTrue(machine.progress() == 199 && machine.energy().getAmount() == 2_000
                && slots.getItem(machine.outputSlot()).getCount() == 64, "Reload changed blocked work");
        slots.setItem(machine.outputSlot(), ItemStack.EMPTY);
        tick(h, pos, machine);
        tick(h, pos, machine);
        h.assertTrue(machine.energy().getAmount() == 0 && machine.progress() == 0
                && EntanglementSynthesizer.matches(slots.getItem(machine.outputSlot()), "deep_sea_collector", 1)
                && slots.getItem(10).isEmpty() && slots.getItem(ASSEMBLER.spentSlot()).getCount() == 1,
                "Expected one collector and one casing for exactly 400,000 FE");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void legacyAssemblyRateExpiresAfterOneJob(GameTestHelper h) {
        var outputs = java.util.List.of("entanglement_synthesizer", "deep_sea_collector", "laser_cooler");
        for (int i = 0; i < 2 * outputs.size(); i++) {
            var pos = h.absolutePos(new BlockPos(2 + i % outputs.size(), 2, 2 + i / outputs.size()));
            String id = outputs.get(i % outputs.size());
            boolean chip = i >= outputs.size();
            int rate = chip ? 400 : 100;
            int ticks = id.equals("laser_cooler") ? 240 : 200;
            int duration = chip ? Math.round(ticks / 3.0f) : ticks;
            var machine = prepareBoard(h, pos, id, item("muon_catalyst", 1));
            var slots = machine.inventory();
            for (int cell = 0; cell < 21; cell++) {
                var stack = slots.getItem(cell);
                if (!stack.isEmpty()) slots.setItem(cell, stack.copyWithCount(2));
            }
            // Load the real catalyst and select the recipe without paying any new-rate tick.
            tick(h, pos, machine);
            var saved = machine.saveWithoutMetadata(h.getLevel().registryAccess());
            h.assertTrue(saved.getString("recipe").equals("singulo:precision_assembler/" + id),
                    "Legacy fixture missing its original recipe ID");
            // Pre-RC1 snapshot after 10 paid ticks. The chip may already have been removed.
            saved.putInt("progress", 10);
            saved.putInt("paid_duration", duration);
            saved.putLong("paid_usage", rate);
            saved.putInt("energy", (duration - 10) * rate);
            machine = reload(h, pos, saved);
            tick(h, pos, machine);
            saved = machine.saveWithoutMetadata(h.getLevel().registryAccess());
            h.assertTrue(machine.progress() == 11 && saved.getInt("paid_duration") == duration
                    && saved.getLong("paid_usage") == rate && machine.energy().getAmount() == (duration - 11) * rate,
                    "Legacy chip speed or paid FE/t changed");
            machine = reload(h, pos, saved);
            slots = machine.inventory();
            for (int t = 11; t < duration; t++) tick(h, pos, machine);
            h.assertTrue(machine.progress() == 0 && machine.energy().getAmount() == 0
                    && EntanglementSynthesizer.matches(slots.getItem(machine.outputSlot()), id, 1)
                    && slots.getItem(10).getCount() == 1 && slots.getItem(ASSEMBLER.spentSlot()).getCount() == 1,
                    "Expected one legacy job without retroactive charges");
            slots.removeItem(machine.outputSlot(), 1);
            slots.removeItem(ASSEMBLER.spentSlot(), 1);
            slots.setItem(ASSEMBLER.catalystSlot(), item("muon_catalyst", 1));
            supply(h, machine, 1_999);
            tick(h, pos, machine);
            h.assertTrue(machine.state() == ProcessingMachine.NO_POWER && machine.progress() == 0
                    && machine.energy().getAmount() == 1_999, "Next job reused a legacy rate");
            supply(h, machine, 1);
            tick(h, pos, machine);
            h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 0,
                    "Next job must start at 2,000 FE/t");
        }
        System.out.println("SINGULO_RC1_ASSEMBLY_LEGACY_OK boards=3 oldRates=100+400 next=2000");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tieredAssemblyResumesAtOriginalCost(GameTestHelper h) {
        var level = h.getLevel();
        for (int i = 0; i < 2; i++) {
            var pos = h.absolutePos(new BlockPos(2 + i, 2, 2));
            String output = i == 0 ? "entanglement_synthesizer" : "deep_sea_collector";
            var recipe = (ProcessingMachineRecipe) level.getRecipeManager().byKey(
                    SinguloFabric.id("precision_assembler/" + output)).orElseThrow().value();
            var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
            var ops = level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
            var json = codec.encodeStart(ops, recipe).getOrThrow().getAsJsonObject();
            h.assertTrue(codec.parse(ops, json).result().isPresent(), "RC1 assembly failed to round-trip");
            json.addProperty("energy", 100);
            h.assertTrue(codec.parse(ops, json).error().isPresent(), "Legacy price allowed on a new assembly");
            var bose = item("bose_condensate_catalyst", 1);
            var catalyst = (PortCatalystItem) bose.getItem();
            var machine = chargedBoard(h, pos, output, bose);
            for (int t = 0; t < 80; t++) tick(h, pos, machine);
            var saved = machine.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(machine.progress() == 80 && machine.energy().getAmount() == 240_000
                    && saved.getInt("paid_duration") == 160 && saved.getLong("paid_usage") == 2_000,
                    "Tier-three catalyst must run " + output + " at 1.25x and 2,000 FE/t");
            machine = reload(h, pos, saved);
            for (int t = 80; t < 159; t++) tick(h, pos, machine);
            var slots = machine.inventory();
            h.assertTrue(machine.progress() == 159 && slots.getItem(machine.outputSlot()).isEmpty()
                    && slots.getItem(10).is(item("basic_frame", 1).getItem()), "Assembly finished early");
            tick(h, pos, machine);
            var magazine = machine.saveWithoutMetadata(level.registryAccess()).getCompound("magazine");
            var left = ItemStack.parse(level.registryAccess(), magazine.getCompound("loaded")).orElseThrow();
            h.assertTrue(EntanglementSynthesizer.matches(slots.getItem(machine.outputSlot()), output, 1)
                    && machine.energy().getAmount() == 80_000 && left.is(catalyst) && catalyst.data(left).remaining() == 16_800
                    && slots.getItem(ASSEMBLER.spentSlot()).isEmpty() && slots.getItem(ASSEMBLER.catalystSlot()).isEmpty()
                    && java.util.stream.IntStream.range(0, 21).allMatch(n -> slots.getItem(n).isEmpty()),
                    "Expected one assembly, 320,000 FE and exactly 19,200 catalyst uses across reload");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tieredAssemblyRequiresFullDiscountedCharge(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var bose = item("bose_condensate_catalyst", 1);
        var catalyst = (PortCatalystItem) bose.getItem();
        var machine = chargedBoard(h, pos, "entanglement_synthesizer", catalyst.spend(bose, 16_801));
        tick(h, pos, machine);
        var slots = machine.inventory();
        h.assertTrue(machine.progress() == 0 && machine.energy().getAmount() == 400_000 && !slots.getItem(10).isEmpty(),
                "19,199 uses must not start a paid tick");
        slots.setItem(ASSEMBLER.catalystSlot(), catalyst.spend(bose, 35_999));
        for (int t = 0; t < 160; t++) tick(h, pos, machine);
        h.assertTrue(EntanglementSynthesizer.matches(slots.getItem(machine.outputSlot()), "entanglement_synthesizer", 1)
                && machine.energy().getAmount() == 80_000 && slots.getItem(ASSEMBLER.spentSlot()).is(catalyst.spent)
                && slots.getItem(ASSEMBLER.spentSlot()).getCount() == 2, "Exact pooled charge must return both casings");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void assemblerReturnsLoadedCatalystWithoutReplay(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var level = h.getLevel();
        var muon = item("muon_catalyst", 1);
        var kind = (PortCatalystItem) muon.getItem();
        var machine = chargedBoard(h, pos, "deep_sea_collector", muon.copyWithCount(2));
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var bag = player.getInventory();
        var menu = (ProcessingMachineMenu) machine.createMenu(1, bag, player);
        player.containerMenu = menu;
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        int eject = ProcessingMachineMenu.EJECT_CATALYST;
        tick(h, pos, machine);
        h.assertTrue(machine.progress() == 1 && menu.catalystSlot().hasItem()
                && !menu.clickMenuButton(player, eject), "Ejected through an occupied reserve");
        var spare = machine.inventory().removeItem(ASSEMBLER.catalystSlot(), 1);
        menu.setCarried(spare);
        h.assertTrue(!menu.clickMenuButton(player, eject), "Ejected through a held stack");
        menu.setCarried(ItemStack.EMPTY);
        player.setPos(pos.getX() + 10, pos.getY(), pos.getZ());
        h.assertTrue(!menu.clickMenuButton(player, eject), "Remote ejection");
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        player.containerMenu = player.inventoryMenu;
        h.assertTrue(!menu.clickMenuButton(player, eject), "Closed menu ejection");
        player.containerMenu = menu;
        h.assertTrue(menu.clickMenuButton(player, eject) && !menu.clickMenuButton(player, eject)
                && bag.countItem(kind) == 1 && ItemStack.matches(spare, muon), "Did not recover exactly one loaded unit");
        tick(h, pos, machine);
        h.assertTrue(machine.progress() == 0 && machine.energy().getAmount() == 398_000
                && machine.inventory().getItem(machine.outputSlot()).isEmpty()
                && !machine.inventory().getItem(10).isEmpty(), "Missing catalyst paid, refunded or consumed the board");
        machine = reload(h, pos, machine.saveWithoutMetadata(level.registryAccess()));
        h.assertTrue(!menu.clickMenuButton(player, eject) && machine.loadedCatalyst().isEmpty(),
                "Replaced machine retained an ejected unit");
        var reopened = (ProcessingMachineMenu) machine.createMenu(2, bag, player);
        player.containerMenu = reopened;
        int slot = reopened.slots.stream().filter(s -> s.container == bag && s.getItem().is(kind))
                .findFirst().orElseThrow().index;
        h.assertTrue(!reopened.quickMoveStack(player, slot).isEmpty() && reopened.catalystSlot().hasItem()
                && bag.countItem(kind) == 0, "Recovered unit did not transfer back to reserve");
        supply(h, machine, 2_000);
        for (int t = 0; t < 200; ++t) tick(h, pos, machine);
        var cells = machine.inventory();
        h.assertTrue(EntanglementSynthesizer.matches(cells.removeItem(machine.outputSlot(), 64), "deep_sea_collector", 1)
                && EntanglementSynthesizer.matches(cells.removeItem(ASSEMBLER.spentSlot(), 64), "spent_muon_catalyst", 1)
                && machine.energy().getAmount() == 0 && !reopened.clickMenuButton(player, eject),
                "Reinserted catalyst didn't settle once at the full cost");

        var last = kind.spend(spare, 23_993);
        cells.setItem(ASSEMBLER.catalystSlot(), last.copy());
        tick(h, pos, machine);
        machine = reload(h, pos, machine.saveWithoutMetadata(level.registryAccess()));
        var partial = (ProcessingMachineMenu) machine.createMenu(3, bag, player);
        player.containerMenu = partial;
        h.assertTrue(partial.value(ProcessingMachineMenu.LOADED_USES) == 7 && partial.clickMenuButton(player, eject)
                && partial.value(ProcessingMachineMenu.LOADED_ITEM) == -1 && bag.countItem(kind) == 1
                && bag.items.stream().anyMatch(stack -> ItemStack.matches(stack, last)),
                "Reload or ejection changed remaining charge or components");
        machine = reload(h, pos, machine.saveWithoutMetadata(level.registryAccess()));
        tick(h, pos, machine);
        h.assertTrue(machine.loadedCatalyst().isEmpty() && machine.inventory().getItem(ASSEMBLER.spentSlot()).isEmpty()
                && bag.countItem(kind) == 1, "Reload replayed a catalyst");
        System.out.println("SINGULO_ASSEMBLER_EJECT_OK reserve=blocked carried=blocked stale=blocked remote=blocked"
                + " interruptedFE=2000 craftFE=400000 returned=7ticks spent=1 replay=0");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void assemblyRechecksTierWhenLoadedCatalystChanges(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var machine = chargedBoard(h, pos, "deep_sea_collector", item("muon_catalyst", 1));
        for (int t = 0; t < 160; t++) tick(h, pos, machine);
        var slots = machine.inventory();
        h.assertTrue(machine.progress() == 160 && machine.energy().getAmount() == 80_000,
                "Same-tier job should still need 40 ticks");
        slots.setItem(ASSEMBLER.catalystSlot(), item("bose_condensate_catalyst", 1));
        tick(h, pos, machine);
        h.assertTrue(slots.removeItem(machine.outputSlot(), 1).is(item("muon_catalyst", 1).getItem()),
                "Changing tiers lost the original catalyst");
        tick(h, pos, machine);
        h.assertTrue(EntanglementSynthesizer.matches(slots.getItem(machine.outputSlot()), "deep_sea_collector", 1)
                && machine.energy().getAmount() == 80_000, "Already paid 160 ticks must cover the new duration");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void wholeMuonIngredientRejectsTierSubstitution(GameTestHelper h) {
        var recipe = (ProcessingMachineRecipe) h.getLevel().getRecipeManager().byKey(
                SinguloFabric.id("laser_cooler/bose_condensate_catalyst")).orElseThrow().value();
        long mb = net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET / 1_000;
        for (String id : java.util.List.of("muon_catalyst", "spent_muon_catalyst", "bose_condensate_catalyst")) {
            var parts = java.util.List.of(item("cold_atoms", 4), item("superconducting_wire", 2), item(id, 1));
            var plan = recipe.plan(new ProcessingMachineRecipe.Input(parts, 0, 20 * mb, 0, 25 * mb, 0, 0));
            h.assertTrue(id.equals("bose_condensate_catalyst") ? plan == null
                    : plan != null && plan.consumed()[2] == 1 && plan.uses()[2] == 0,
                    "Whole-item muon tag must not use tiered catalyst rules for " + id);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void magneticKeyNeedsExactBoardAndPower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var board = machine.inventory();
        int out = machine.outputSlot();
        h.assertTrue(out == 21 && machine.energy().getCapacity() == 100_000, "Incorrect stage-two assembler capacity");
        h.assertTrue(!board.canPlaceItemThroughFace(9, item("meteoric_iron_ingot", 1), Direction.UP),
                "Sided automation may not fill board cells");
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(32_000, tx) == 32_000, "Could not load 160 ticks of power");
            tx.commit();
        }
        board.setItem(8, item("meteoric_iron_ingot", 2));
        board.setItem(10, item("data_card_observation_log", 1));
        board.setItem(11, item("steel_plate", 1));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 32_000L, "Accepted a shifted ingredient");
        board.setItem(8, ItemStack.EMPTY);
        board.setItem(9, item("meteoric_iron_ingot", 2));
        board.setItem(0, new ItemStack(Items.STONE));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 32_000L, "Accepted an extra ingredient");
        board.setItem(0, ItemStack.EMPTY);
        board.setItem(out, new ItemStack(Items.STONE));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.energy().getAmount() == 32_000L, "Spent energy despite blocked output");
        board.setItem(out, ItemStack.EMPTY);
        for (int i = 0; i < 159; i++) tick(h, pos, machine);
        h.assertTrue(machine.progress() == 159 && board.getItem(out).isEmpty(), "Completed assembly before the required time");
        tick(h, pos, machine);
        h.assertTrue(board.getItem(out).is(item("magnetic_key", 1).getItem()) && board.getItem(out).getCount() == 1
                && machine.energy().getAmount() == 0 && board.getItem(9).getCount() == 1
                && board.getItem(10).isEmpty() && board.getItem(11).isEmpty(), "Assembly did not spend the original time, energy and items");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void overclockFinishesFasterWithoutFreePower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var board = machine.inventory();
        int upgrade = ProcessingStation.PRECISION_ASSEMBLER.upgradeSlot();
        var chip = new ItemStack(SinguloFabric.OVERCLOCK_CHIP);
        h.assertTrue(board.canPlaceItem(upgrade, chip) && !board.canPlaceItemThroughFace(upgrade, chip, Direction.UP)
                && !board.canPlaceItem(upgrade, new ItemStack(Items.STONE)), "Invalid upgrade slot access");
        board.setItem(upgrade, chip);
        board.setItem(9, item("meteoric_iron_ingot", 1));
        board.setItem(10, item("data_card_observation_log", 1));
        board.setItem(11, item("steel_plate", 1));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(42_400, tx) == 42_400, "Could not supply 53 ticks at 800 FE/t");
            tx.commit();
        }
        tick(h, pos, machine);
        h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 41_600, "Incorrect first overclock tick");
        board.setItem(upgrade, ItemStack.EMPTY);
        for (int i = 1; i < 52; i++) tick(h, pos, machine);
        h.assertTrue(machine.progress() == 52 && machine.energy().getAmount() == 800
                && board.getItem(machine.outputSlot()).isEmpty(), "Changing the chip made the active job free or finish early");
        tick(h, pos, machine);
        h.assertTrue(machine.energy().getAmount() == 0 && board.getItem(machine.outputSlot()).is(item("magnetic_key", 1).getItem()),
                "Expected the original default overclock rate and one key");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidKitAndProductionUpgradeKeepOriginalPrecisionCost(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var board = machine.inventory();
        for (int round = 0; round < 2; round++) {
            board.setItem(1, item("basic_circuit", 1));
            for (int slot : new int[]{4, 6, 14, 16}) board.setItem(slot, item("white_ceramic_composite", 1));
            for (int slot : new int[]{5, 15}) board.setItem(slot, item("ceramic_substrate", 1));
            for (int slot : new int[]{9, 11}) board.setItem(slot, item("steel_plate", 1));
            board.setItem(10, item("superconducting_coil", 1));
            payExactAndroidAssembly(h, pos, machine, "android_kit", 10);
            board.setItem(machine.outputSlot(), ItemStack.EMPTY);
        }
        board.setItem(4, item("android_kit", 1));
        board.setItem(5, new ItemStack(Items.REDSTONE));
        board.setItem(6, item("android_kit", 1));
        board.setItem(9, item("basic_circuit", 1));
        board.setItem(10, item("ceramic_substrate", 1));
        board.setItem(11, item("basic_circuit", 1));
        board.setItem(14, item("superconducting_coil", 1));
        board.setItem(16, item("superconducting_coil", 1));
        payExactAndroidAssembly(h, pos, machine, "android_production_upgrade", 8);
        board.setItem(machine.outputSlot(), ItemStack.EMPTY);
        for (int slot : new int[]{4, 6}) board.setItem(slot, new ItemStack(Items.GLASS));
        for (int slot : new int[]{5, 15}) board.setItem(slot, item("basic_circuit", 1));
        for (int slot : new int[]{9, 11}) board.setItem(slot, item("superconducting_coil", 1));
        for (int slot : new int[]{14, 16}) board.setItem(slot, item("ceramic_substrate", 1));
        board.setItem(10, item("basic_frame", 1));
        payExactAndroidAssembly(h, pos, machine, "android_station", 9, 200);
        h.assertTrue(board.getItem(machine.outputSlot()).getItem() instanceof net.minecraft.world.item.BlockItem placed
                        && placed.getBlock() == io.github.genichimaruo.singulo.android.OwnedAndroidStationMenus.block(),
                "Original stage-two recipe did not produce the functional runtime station");
        h.succeed();
    }

    private static void payExactAndroidAssembly(GameTestHelper h, BlockPos pos, ProcessingMachine machine,
                                                 String expected, int count) {
        payExactAndroidAssembly(h, pos, machine, expected, count, 160);
    }

    private static void payExactAndroidAssembly(GameTestHelper h, BlockPos pos, ProcessingMachine machine,
                                                 String expected, int count, int ticks) {
        var board = machine.inventory();
        int output = machine.outputSlot();
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(100L * ticks, tx) == 100L * ticks, "Wrong initial FE");
            tx.commit();
        }
        for (int i = 0; i < ticks - 1; i++) tick(h, pos, machine);
        int inputCount = 0;
        for (int slot = 0; slot < output; slot++) inputCount += board.getItem(slot).getCount();
        h.assertTrue(machine.progress() == ticks - 1 && machine.energy().getAmount() == 100 && board.getItem(output).isEmpty()
                && inputCount == count, "Original Android job completed early or consumed parts before completion: " + expected);
        tick(h, pos, machine);
        for (int slot = 0; slot < output; slot++) {
            h.assertTrue(board.getItem(slot).isEmpty(), "Android assembly left an unexpected ingredient at " + slot);
        }
        h.assertTrue(machine.energy().getAmount() == 0 && board.getItem(output).is(item(expected, 1).getItem())
                && board.getItem(output).getCount() == 1, "Wrong original Android assembly output or power: " + expected);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidEquipmentKeepsOriginalEnchantmentCategories(GameTestHelper h) {
        var enchantments = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE);
        var silk = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH);
        var luck = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA);
        var protection = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION);
        var sharpness = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS);
        var looting = enchantments.getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING);
        var mining = item("android_mining_upgrade", 1);
        var plate = item("android_armor_plate", 1);
        var amplifier = item("android_weapon_module", 1);
        h.assertTrue(mining.getMaxStackSize() == 1 && mining.getItem().getEnchantmentValue() == 10
                && fortune.isSupportedItem(mining) && silk.isSupportedItem(mining) && !luck.isSupportedItem(mining),
                "Mining upgrade lost its original enchantment behavior");
        h.assertTrue(protection.isSupportedItem(plate) && !sharpness.isSupportedItem(plate)
                && io.github.genichimaruo.singulo.android.AndroidArmorPlateItem.tierOf(plate).armor == 8,
                "Original Mk1 armor or enchantment support changed");
        h.assertTrue(amplifier.getMaxStackSize() == 1 && amplifier.is(net.minecraft.tags.ItemTags.SWORD_ENCHANTABLE) && !sharpness.isSupportedItem(amplifier) && looting.isSupportedItem(amplifier)
                && !fortune.isSupportedItem(amplifier) && luck.isSupportedItem(item("android_fishing_upgrade", 1)),
                "Combat/fishing support did not match original categories");
        h.succeed();
    }

    private static void arrangeExtraction(ProcessingMachine machine, String grid, ItemStack... ingredients) {
        for (int cell = 0; cell < 21; cell++) {
            char part = grid.charAt(ProcessingStation.assemblySquare(cell));
            machine.inventory().setItem(cell, part == ' ' ? ItemStack.EMPTY : ingredients[part - 'A'].copy());
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalScannerFeedsOreExtractionBoard(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var level = h.getLevel();
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var matter = item("entangled_element", 1);
        arrangeExtraction(machine, "     " + " ABA " + " DCD " + " D D " + "     ", matter,
                item("superconducting_coil", 1), new ItemStack(Items.ENDER_EYE), item("steel_plate", 1));
        supply(h, machine, 40_000);
        for (int i = 0; i < 160; i++) tick(h, pos, machine);
        var scanner = machine.inventory().removeItem(machine.outputSlot(), 1);
        h.assertTrue(scanner.getItem() instanceof NeutrinoScannerItem && scanner.getMaxStackSize() == 1
                && scanner.getRarity() == net.minecraft.world.item.Rarity.RARE && NeutrinoScannerItem.energy(scanner) == 0
                && machine.inventory().isEmpty() && machine.energy().getAmount() == 24_000, "Scanner board or 16,000 FE cost");
        var module = "     " + " DAD " + " CBC " + " E E " + "     ";
        var upgrade = item("android_mining_upgrade", 1);
        var sync = item("phase_sync_plate", 1);
        arrangeExtraction(machine, module, scanner, upgrade, matter, new ItemStack(Items.ENDER_EYE), sync);
        tick(h, pos, machine);
        h.assertTrue(machine.progress() == 0 && machine.energy().getAmount() == 24_000, "Eye substituted for pearls");
        arrangeExtraction(machine, module, scanner, upgrade, matter, new ItemStack(Items.ENDER_PEARL), sync);
        for (int i = 0; i < 239; i++) tick(h, pos, machine);
        var slots = machine.inventory();
        h.assertTrue(machine.progress() == 239 && machine.energy().getAmount() == 100
                && slots.countItem(scanner.getItem()) == 1, "Scanner consumed before settlement");
        slots.setItem(machine.outputSlot(), new ItemStack(Items.STONE, 64));
        tick(h, pos, machine);
        h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.energy().getAmount() == 100,
                "Blocked module spent its last payment");
        machine = reload(h, pos, machine.saveWithoutMetadata(level.registryAccess()));
        slots = machine.inventory();
        slots.setItem(machine.outputSlot(), ItemStack.EMPTY);
        tick(h, pos, machine);
        tick(h, pos, machine);
        var result = slots.removeItem(machine.outputSlot(), 1);
        h.assertTrue(EntanglementSynthesizer.matches(result, "ore_extraction_module", 1)
                && slots.isEmpty() && machine.energy().getAmount() == 0, "Lost or duplicated module after reload");
        io.github.genichimaruo.singulo.construction.StationModuleGameTests.checkAssembledOreModule(h, result);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void scannerChargesFromSmesAndFindsLoadedTargets(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        var cell = new BlockPos(2, 2, 2);
        var pos = h.absolutePos(cell);
        h.setBlock(cell, SinguloFabric.SMES_CELL);
        var source = EnergyStorage.SIDED.find(level, pos, Direction.SOUTH);
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(source.insert(20_000, tx) == 20_000, "SMES input");
            tx.commit();
        }
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "ScannerTest"), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() - 1.5);
            var hand = InteractionHand.MAIN_HAND;
            player.setItemInHand(hand, item("neutrino_scanner", 1));
            var scanner = player.getMainHandItem().getItem();
            h.assertTrue(player.gameMode.useItem(player, level, player.getMainHandItem(), hand) == InteractionResult.FAIL
                    && !player.getCooldowns().isOnCooldown(scanner), "Empty scanner fired");
            var battery = ContainerItemContext.ofPlayerHand(player, hand).find(EnergyStorage.ITEM);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(battery.insert(210_000, tx) == 200_000, "Wrong scanner capacity");
            }
            h.assertTrue(NeutrinoScannerItem.energy(player.getMainHandItem()) == 0, "Cancelled charge escaped");
            player.setShiftKeyDown(true);
            var hit = new BlockHitResult(pos.getCenter().add(0, 0, -.5), Direction.NORTH, pos, false);
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), hand, hit);
            player.setShiftKeyDown(false);
            h.assertTrue(source.getAmount() == 0 && NeutrinoScannerItem.energy(player.getMainHandItem()) == 20_000,
                    "Sneak-use did not transfer exactly the stored charge");
            h.setBlock(cell.east(), Blocks.IRON_ORE);
            h.setBlock(cell.west(), Blocks.DIAMOND_ORE);
            h.setBlock(cell.above(), BuiltInRegistries.BLOCK.get(SinguloFabric.id("ruin_panel")));
            var center = player.blockPosition();
            var scan = NeutrinoScannerItem.scan(level, center, NeutrinoScannerItem.tier(player.getMainHandItem()));
            h.assertTrue(scan.ores().contains(pos.east()) && !scan.ores().contains(pos.west())
                    && scan.hidden() > 0 && scan.ruins().contains(pos.above())
                    && NeutrinoScannerItem.scan(level, center, 2).ores().contains(pos.west()), "Ore tiers or ruin tag");
            player.gameMode.useItem(player, level, player.getMainHandItem(), hand);
            player.gameMode.useItem(player, level, player.getMainHandItem(), hand);
            var saved = player.getMainHandItem().save(level.registryAccess());
            var loaded = ItemStack.parse(level.registryAccess(), saved).orElseThrow();
            h.assertTrue(player.getCooldowns().isOnCooldown(scanner) && NeutrinoScannerItem.energy(loaded) == 10_000
                    && NeutrinoScannerItem.tier(loaded) == 1, "Scan charge, cooldown or component round-trip");
        } finally {
            server.getPlayerList().remove(player);
            channel.finishAndReleaseAll();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void assemblerDistinguishesEmptyAndCorruptCatalysts(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var level = h.getLevel();
        var registries = level.registryAccess();
        level.setBlockAndUpdate(pos, SinguloFabric.PRECISION_ASSEMBLER.defaultBlockState());
        var machine = (ProcessingMachine) level.getBlockEntity(pos);
        var empty = machine.saveWithoutMetadata(registries);
        var muon = item("muon_catalyst", 1);
        var used = ((PortCatalystItem) muon.getItem()).spend(muon, 17);
        machine.inventory().setItem(ASSEMBLER.catalystSlot(), used.copy());
        tick(h, pos, machine);
        var full = machine.saveWithoutMetadata(registries);

        // Both errors and legitimate empty slots yield EMPTY. Observe just this synchronous
        // load on the server thread without filtering or replacing any existing appenders.
        var thread = Thread.currentThread();
        var root = (org.apache.logging.log4j.core.Logger) org.apache.logging.log4j.LogManager.getRootLogger();
        var diagnostics = new java.util.ArrayList<String>();
        var observer = new org.apache.logging.log4j.core.appender.AbstractAppender("assembly-load-test",
                null, null, true, org.apache.logging.log4j.core.config.Property.EMPTY_ARRAY) {
            @Override public void append(org.apache.logging.log4j.core.LogEvent event) {
                if (Thread.currentThread() == thread && event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN))
                    diagnostics.add(event.getMessage().getFormattedMessage());
            }
        };
        observer.start();
        root.addAppender(observer);
        try {
            machine = reload(h, pos, full);
            h.assertTrue(ItemStack.matches(used, machine.loadedCatalyst())
                    && machine.inventory().getItem(ASSEMBLER.catalystSlot()).isEmpty(), "Changed or duplicated catalyst");
            var legacy = empty.copy();
            legacy.remove("magazine");
            var explicit = empty.copy();
            explicit.getCompound("magazine").put("loaded", new CompoundTag());
            for (var saved : java.util.List.of(empty, legacy, explicit)) {
                machine.loadWithComponents(full.copy(), registries);
                machine.loadWithComponents(saved, registries);
                h.assertTrue(machine.loadedCatalyst().isEmpty() && diagnostics.isEmpty(),
                        "Empty magazine retained a catalyst or logged an error: " + diagnostics);
            }

            var queued = empty.copy();
            var returns = new net.minecraft.nbt.ListTag();
            returns.add(used.save(registries));
            queued.getCompound("magazine").put("returns", returns);
            machine.loadWithComponents(queued, registries);
            h.assertTrue(queued.getCompound("magazine").equals(machine.saveWithoutMetadata(registries).getCompound("magazine"))
                    && diagnostics.isEmpty(), "Empty loaded slot lost a queued return");

            var missingId = new CompoundTag();
            missingId.putInt("count", 1);
            for (var bad : java.util.List.<net.minecraft.nbt.Tag>of(missingId, net.minecraft.nbt.StringTag.valueOf("invalid"))) {
                var saved = empty.copy();
                saved.getCompound("magazine").put("loaded", bad);
                diagnostics.clear();
                machine.loadWithComponents(saved, registries);
                h.assertTrue(machine.loadedCatalyst().isEmpty()
                        && diagnostics.stream().anyMatch(s -> s.contains("Tried to load invalid item")),
                        "Corrupt loaded stack lost its diagnostic: " + diagnostics);
            }
            var broken = empty.copy();
            broken.putInt("magazine", 1);
            diagnostics.clear();
            machine.loadWithComponents(broken, registries);
            h.assertTrue(machine.loadedCatalyst().isEmpty()
                    && diagnostics.stream().anyMatch(s -> s.contains("Invalid assembler magazine")),
                    "Wrong magazine type was treated as an empty slot");
        } finally {
            root.removeAppender(observer);
            observer.stop();
        }
        h.succeed();
    }

    private static void tick(GameTestHelper h, BlockPos pos, ProcessingMachine machine) {
        ProcessingMachine.tick(h.getLevel(), pos, h.getLevel().getBlockState(pos), machine);
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count);
    }
}
