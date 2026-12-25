package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.JsonOps;
import io.github.genichimaruo.singulo.item.UsesData;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;

public final class ArchiveTerminalGameTests implements FabricGameTest {
    private static final BlockPos CENTER = new BlockPos(2, 2, 2), RESTART = new BlockPos(129, -57, 129);

    @GameTest(template = EMPTY_STRUCTURE, batch = "archive_reload")
    public void archiveKeepsOnlyUnchangedPaidRecipe(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        var machine = place(level, pos);
        machine.inventory().setItem(0, new ItemStack(RuinCaches.OBSERVATION_LOG));
        machine.inventory().setItem(1, item("blank_data_card"));
        power(h, machine, 400);
        tick(level, pos, machine, 2);
        h.assertTrue(machine.progress() == 2 && machine.energy().getAmount() == 320, "Expected two paid ticks");

        var manager = level.getRecipeManager();
        var recipes = List.copyOf(manager.getRecipes());
        var original = manager.getAllRecipesFor(SinguloFabric.MACHINE_RECIPE).stream()
                .filter(r -> r.id().equals(SinguloFabric.id("archive_terminal/data_card_observation_log")))
                .findFirst().orElseThrow();
        var ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        var codec = SinguloFabric.MACHINE_SERIALIZER.codec().codec();
        var json = codec.encodeStart(ops, original.value()).getOrThrow().getAsJsonObject();
        // Replace the server snapshot synchronously in an isolated batch. Never yield with it installed.
        try {
            manager.replaceRecipes(List.of(new RecipeHolder<>(original.id(), codec.parse(ops, json).getOrThrow())));
            tick(level, pos, machine, 1);
            h.assertTrue(machine.progress() == 3 && machine.energy().getAmount() == 280,
                    "Reloading the same recipe discarded paid work");
            json.addProperty("energy", 80);
            manager.replaceRecipes(List.of(new RecipeHolder<>(original.id(), codec.parse(ops, json).getOrThrow())));
            tick(level, pos, machine, 1);
            h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 200,
                    "A changed recipe inherited paid ticks or the old rate");
            manager.replaceRecipes(List.of());
            tick(level, pos, machine, 1);
            h.assertTrue(machine.progress() == 0 && machine.state() == ProcessingMachine.IDLE
                    && machine.energy().getAmount() == 200 && machine.inventory().getItem(1).getCount() == 1
                    && RuinCaches.logUses(machine.inventory().getItem(0)).remaining() == 16,
                    "A removed recipe continued processing or spent inputs");
        } finally {
            manager.replaceRecipes(recipes);
        }
        tick(level, pos, machine, 1);
        h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 160, "Deleted work was revived");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveLimitsManualOriginals(GameTestHelper h) {
        var machine = place(h.getLevel(), h.absolutePos(CENTER));
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var menu = machine.createMenu(1, player.getInventory(), player);
        for (var original : List.of(new ItemStack(RuinCaches.OBSERVATION_LOG), item("quantum_data_fragment"))) {
            menu.setCarried(original.copyWithCount(3));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(machine.inventory().getItem(0).getCount() == 1 && menu.getCarried().getCount() == 2,
                    "Manual insertion must leave two originals on the cursor");
            machine.inventory().setItem(0, ItemStack.EMPTY);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveLimitsShiftClickedOriginals(GameTestHelper h) {
        var machine = place(h.getLevel(), h.absolutePos(CENTER));
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var menu = machine.createMenu(1, player.getInventory(), player);
        for (var original : List.of(new ItemStack(RuinCaches.OBSERVATION_LOG), item("quantum_data_fragment"))) {
            player.getInventory().setItem(9, original.copyWithCount(3));
            menu.clicked(menu.slots.size() - 36, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(machine.inventory().getItem(0).getCount() == 1 && player.getInventory().getItem(9).getCount() == 2,
                    "Shift-click must leave two originals and room for the blank card");
            machine.inventory().setItem(0, ItemStack.EMPTY);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveLimitsAutomatedOriginals(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        var machine = place(level, pos);
        var port = ItemStorage.SIDED.find(level, pos, Direction.UP);
        power(h, machine, 80);
        for (var original : List.of(new ItemStack(RuinCaches.OBSERVATION_LOG), item("quantum_data_fragment"))) {
            var variant = ItemVariant.of(original);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(variant, 3, tx) == 1, "Automation accepted multiple originals");
            }
            h.assertTrue(machine.inventory().getItem(0).isEmpty(), "Aborted insertion retained the original");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(variant, 3, tx) == 1 && port.insert(variant, 1, tx) == 0
                        && port.insert(ItemVariant.of(item("blank_data_card")), 3, tx) == 3,
                        "Repeated inserts must not stack originals or limit blank cards");
                tx.commit();
            }
            tick(level, pos, machine, 1);
            h.assertTrue(machine.progress() == 1 && machine.inventory().getItem(0).getCount() == 1
                    && machine.inventory().getItem(1).getCount() == 3, "Inserted items must start the real card recipe");
            machine.inventory().setItem(0, ItemStack.EMPTY);
            machine.inventory().setItem(1, ItemStack.EMPTY);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveRecoversStackedOriginals(GameTestHelper h) {
        var level = h.getLevel();
        var machine = place(level, h.absolutePos(CENTER));
        var originals = new ItemStack(RuinCaches.OBSERVATION_LOG, 3);
        originals.set(SinguloFabric.USES, new UsesData(2, 16, 0));
        machine.inventory().setItem(0, originals.copy());
        var saved = machine.saveWithoutMetadata(level.registryAccess());
        machine.inventory().setItem(0, ItemStack.EMPTY);
        machine.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(ItemStack.matches(machine.inventory().getItem(0), originals), "Loading truncated a legacy stack");
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var menu = machine.createMenu(1, player.getInventory(), player);
        menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
        h.assertTrue(machine.inventory().getItem(0).isEmpty() && ItemStack.matches(player.getInventory().getItem(8), originals),
                "Legacy originals must all be recoverable with their uses intact");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveCraftsButRequiresRestorableUnit(GameTestHelper h) {
        var level = h.getLevel();
        var glass = new ItemStack(Items.GLASS);
        var input = CraftingInput.of(3, 3, List.of(glass, new ItemStack(Items.GLOWSTONE_DUST), glass,
                glass, item("basic_frame"), glass, ItemStack.EMPTY, item("basic_circuit"), ItemStack.EMPTY));
        var craft = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow();
        h.assertTrue(craft.id().equals(SinguloFabric.id("crafting/archive_terminal"))
                && craft.value().assemble(input, level.registryAccess()).is(SinguloFabric.ARCHIVE_TERMINAL.asItem()),
                "Archive terminal missed the original shaped recipe");
        var p = h.absolutePos(CENTER);
        var machine = place(level, p);
        power(h, machine, 40);
        supply(machine, new ItemStack(SinguloFabric.CONTROL_UNIT));
        tick(level, p, machine, 1);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 40,
                "Terminal consumed FE without a degraded unit");
        var worn = new ItemStack(SinguloFabric.DEGRADED_CONTROL_UNIT);
        worn.set(SinguloFabric.USES, new UsesData(0, 0, 4));
        machine.inventory().setItem(3, worn);
        tick(level, p, machine, 1);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 40,
                "Terminal accepted a unit beyond the repair limit");
        worn = new ItemStack(SinguloFabric.DEGRADED_CONTROL_UNIT);
        machine.inventory().setItem(3, worn);
        machine.inventory().setItem(4, new ItemStack(Items.STONE));
        tick(level, p, machine, 1);
        h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && machine.progress() == 0
                && machine.energy().getAmount() == 40 && machine.inventory().getItem(3).is(SinguloFabric.DEGRADED_CONTROL_UNIT),
                "Full output must not consume materials or power");
        machine.inventory().setItem(4, ItemStack.EMPTY);
        tick(level, p, machine, 1);
        h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 0,
                "Unblocking the output should start one paid tick");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveResumesExactRestorationAfterRestart(GameTestHelper h) {
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var level = h.getLevel();
        var p = phase.equals("standard") ? h.absolutePos(CENTER) : RESTART;
        level.getChunkAt(p);
        if (!phase.equals("reopen")) {
            var machine = place(level, p);
            var worn = new ItemStack(SinguloFabric.DEGRADED_CONTROL_UNIT);
            worn.set(SinguloFabric.USES, new UsesData(0, 0, 2));
            supply(machine, worn);
            power(h, machine, 40);
            tick(level, p, machine, 1);
            h.assertTrue(machine.progress() == 1 && machine.energy().getAmount() == 0, "Could not seed restoration");
            if (phase.equals("standard")) h.runAfterDelay(2, () -> finish(h, p, machine, 399));
            else h.succeed();
        } else {
            var machine = (ProcessingMachine) level.getBlockEntity(p);
            h.assertTrue(machine != null && machine.progress() == 1 && machine.energy().getAmount() == 0
                    && ControlUnitItem.repairs(machine.inventory().getItem(3)) == 2, "World reload lost restoration state");
            finish(h, p, machine, 399);
        }
    }

    private static void finish(GameTestHelper h, BlockPos p, ProcessingMachine machine, int remaining) {
        int batch = Math.min(50, remaining);
        power(h, machine, batch * 40);
        tick(h.getLevel(), p, machine, batch);
        if (batch < remaining) {
            h.assertTrue(machine.energy().getAmount() == 0 && machine.inventory().getItem(4).isEmpty()
                    && machine.inventory().getItem(2).getCount() == 2, "Partial execution spent items or created an early result");
            h.runAfterDelay(2, () -> finish(h, p, machine, remaining - batch));
            return;
        }
        var out = machine.inventory().getItem(4);
        h.assertTrue(machine.energy().getAmount() == 0 && machine.progress() == 0
                && out.is(SinguloFabric.CONTROL_UNIT) && out.getCount() == 1
                && new UsesData(0, 9, 2).equals(out.get(SinguloFabric.USES)), "Expected one restored unit with nine uses");
        for (int i = 0; i < 4; i++) h.assertTrue(machine.inventory().getItem(i).isEmpty(), "Input not consumed exactly once");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveSpendsAndRepairsObservationLog(GameTestHelper h) {
        var pos = h.absolutePos(CENTER);
        var machine = place(h.getLevel(), pos);
        var slots = machine.inventory();
        slots.setItem(0, new ItemStack(RuinCaches.OBSERVATION_LOG, 2));
        slots.setItem(1, item("blank_data_card"));
        power(h, machine, 40);
        tick(h.getLevel(), pos, machine, 1);
        h.assertTrue(machine.state() == ProcessingMachine.IDLE && machine.energy().getAmount() == 40,
                "Use-based recipe must reject a stack of originals");
        var log = new ItemStack(RuinCaches.OBSERVATION_LOG);
        log.set(SinguloFabric.USES, new UsesData(15, 16, 0));
        slots.setItem(0, log);
        slots.setItem(4, new ItemStack(Items.STONE));
        tick(h.getLevel(), pos, machine, 1);
        h.assertTrue(machine.state() == ProcessingMachine.OUTPUT_FULL && RuinCaches.logUses(slots.getItem(0)).remaining() == 1,
                "Blocked output must not spend the last use");
        slots.setItem(4, ItemStack.EMPTY);
        tick(h.getLevel(), pos, machine, 1);
        h.runAfterDelay(2, () -> processTicks(h, pos, machine, 199, 40, () -> {
            var spent = slots.getItem(0);
            h.assertTrue(slots.getItem(4).is(item("data_card_observation_log").getItem())
                    && slots.getItem(1).isEmpty() && spent.is(RuinCaches.OBSERVATION_LOG)
                    && new UsesData(16, 16, 0).equals(spent.get(SinguloFabric.USES))
                    && spent.getMaxStackSize() == 1, "Expected one card and an exhausted, retained original");
            var saved = machine.saveWithoutMetadata(h.getLevel().registryAccess());
            h.assertTrue(java.util.Arrays.equals(saved.getIntArray("pending_returns"), new int[]{0}),
                    "Only the exhausted original may be returned");
            machine.loadWithComponents(saved, h.getLevel().registryAccess());
            var card = slots.removeItem(4, 64);
            h.assertTrue(EntanglementSynthesizer.matches(card, "data_card_observation_log", 1), "Lost the paid card");
            slots.setItem(1, new ItemStack(Items.REDSTONE, 4));
            slots.setItem(2, new ItemStack(Items.GLOWSTONE_DUST, 2));
            slots.setItem(3, item("ceramic_substrate"));
            tick(h.getLevel(), pos, machine, 1);
            h.assertTrue(slots.getItem(0).isEmpty() && ItemStack.matches(slots.getItem(4), spent)
                    && machine.progress() == 0 && machine.energy().getAmount() == 0,
                    "Cleared output must receive the same original before any repair");
            var player = h.makeMockPlayer(GameType.SURVIVAL);
            var menu = machine.createMenu(1, player.getInventory(), player);
            menu.clicked(4, 0, ClickType.PICKUP, player);
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().isEmpty() && ItemStack.matches(slots.getItem(0), spent)
                    && slots.getItem(4).isEmpty(), "Could not put the returned log back for repair");
            h.runAfterDelay(2, () -> processTicks(h, pos, machine, 400, 40, () -> {
                var repaired = slots.getItem(4);
                h.assertTrue(repaired.is(RuinCaches.OBSERVATION_LOG)
                        && new UsesData(0, 12, 1).equals(repaired.get(SinguloFabric.USES))
                        && slots.getItem(0).isEmpty() && slots.getItem(1).isEmpty()
                        && slots.getItem(2).isEmpty() && slots.getItem(3).isEmpty(),
                        "Original restoration should consume materials and return one 12-use repaired log");
                System.out.println("SINGULO_ARCHIVE_LOG_RETURN_OK card=1 pending=reload output=1 reinsert=menu restored=12");
                h.succeed();
            }));
        }));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveReturnsOnlyItsOwnExhaustedFragment(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(CENTER);
        var machine = place(level, pos);
        var slots = machine.inventory();
        var port = ItemStorage.SIDED.find(level, pos, Direction.DOWN);
        var fragment = item("quantum_data_fragment");
        fragment.set(SinguloFabric.USES, new UsesData(15, 16, 0));
        slots.setItem(2, fragment);
        slots.setItem(1, item("blank_data_card"));
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.extract(ItemVariant.of(fragment), 1, tx) == 0, "Automation removed an active original");
        }
        processTicks(h, pos, machine, 200, 40, () -> {
            var spent = slots.getItem(2).copy();
            var variant = ItemVariant.of(spent);
            var card = slots.getItem(4).copy();
            h.assertTrue(EntanglementSynthesizer.matches(card, "data_card_quantum_fragment", 1)
                    && slots.getItem(1).isEmpty() && new UsesData(16, 16, 0).equals(spent.get(SinguloFabric.USES))
                    && !slots.canPlaceItem(2, item("blank_data_card")), "Last use did not reserve the spent original");
            var saved = machine.saveWithoutMetadata(level.registryAccess());
            var legacy = saved.copy();
            legacy.remove("pending_returns");
            machine.loadWithComponents(legacy, level.registryAccess());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(variant, 1, tx) == 0, "Legacy input was reclassified as a return");
            }
            machine.loadWithComponents(saved, level.registryAccess());
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(variant, 1, tx) == 1 && slots.getItem(2).isEmpty(), "Blocked return unavailable");
            }
            h.assertTrue(ItemStack.matches(slots.getItem(2), spent) && ItemStack.matches(slots.getItem(4), card),
                    "Aborted extraction changed items");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(variant, 2, tx) == 1, "Return lost on rollback or extracted twice");
                tx.commit();
            }
            h.assertTrue(slots.getItem(2).isEmpty() && slots.canPlaceItem(2, fragment)
                    && ItemStack.matches(slots.removeItem(4, 64), card), "Committed return did not free the input");
            machine.loadWithComponents(machine.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            tick(level, pos, machine, 2);
            h.assertTrue(slots.isEmpty() && machine.energy().getAmount() == 0, "Return replayed across save");
            System.out.println("SINGULO_ARCHIVE_FRAGMENT_RETURN_OK paid=8000 legacy=input rollback=1 extract=1 replay=0");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void archiveDecodesMemoryAndLearnsRecord(GameTestHelper h) {
        var pos = h.absolutePos(CENTER);
        var machine = place(h.getLevel(), pos);
        machine.inventory().setItem(0, item("crystal_memory"));
        processTicks(h, pos, machine, 300, 60, () -> {
            var result = machine.inventory().getItem(4);
            h.assertTrue(result.is(item("decoded_record").getItem()) && machine.inventory().getItem(0).isEmpty(),
                    "Decoding should consume one crystal and return one readable record");
            var player = h.makeMockServerPlayerInLevel();
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, result.copy());
            result.getItem().use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND).isEmpty()
                    && "r02".equals(io.github.genichimaruo.singulo.ruin.AncientRecords.learnNext(player)),
                    "Reading should consume the record and unlock the first entry in order");
            h.succeed();
        });
    }

    /** Shared with the authored Research Building test; receives an actual looted fragment. */
    public static void verifyRecoveredQuantumFragment(GameTestHelper h, BlockPos pos, ItemStack looted, Runnable done) {
        var machine = place(h.getLevel(), pos);
        var inv = machine.inventory();
        var originalUses = looted.getOrDefault(SinguloFabric.USES, new UsesData(0, 16, 0));
        h.assertTrue(looted.getCount() == 1 && originalUses.remaining() == 16,
                "The newly looted Research fragment must have its original sixteen uses");
        inv.setItem(0, looted);
        inv.setItem(1, item("blank_data_card"));
        processTicks(h, pos, machine, 200, 40, () -> {
            var retained = inv.getItem(0);
            var result = inv.getItem(machine.outputSlot());
            h.assertTrue(result.is(item("data_card_quantum_fragment").getItem()) && result.getCount() == 1
                            && inv.getItem(1).isEmpty() && retained.is(looted.getItem()) && retained.getCount() == 1
                            && new UsesData(1, 16, 0).equals(retained.get(SinguloFabric.USES))
                            && machine.energy().getAmount() == 0,
                    "The exact Archive recipe must spend one use, one blank card and 8,000 FE for a single copied card");
            done.run();
        });
    }

    private static void processTicks(GameTestHelper h, BlockPos pos, ProcessingMachine machine,
                                     int remaining, int energy, Runnable done) {
        int batch = Math.min(30, remaining);
        power(h, machine, batch * energy);
        tick(h.getLevel(), pos, machine, batch);
        h.assertTrue(machine.energy().getAmount() == 0, "Wrong energy use for archive recipe");
        if (remaining == batch) done.run();
        else h.runAfterDelay(2, () -> processTicks(h, pos, machine, remaining - batch, energy, done));
    }

    private static void supply(ProcessingMachine machine, ItemStack restore) {
        machine.inventory().setItem(0, item("basic_circuit"));
        machine.inventory().setItem(1, item("ceramic_substrate"));
        machine.inventory().setItem(2, new ItemStack(Items.COPPER_INGOT, 2));
        machine.inventory().setItem(3, restore);
    }
    private static ItemStack item(String id) { return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id))); }
    private static ProcessingMachine place(ServerLevel level, BlockPos p) {
        level.setBlockAndUpdate(p, SinguloFabric.ARCHIVE_TERMINAL.defaultBlockState());
        return (ProcessingMachine) level.getBlockEntity(p);
    }
    private static void tick(ServerLevel level, BlockPos p, ProcessingMachine machine, int n) {
        for (int i = 0; i < n; i++) ProcessingMachine.tick(level, p, level.getBlockState(p), machine);
    }
    private static void power(GameTestHelper h, ProcessingMachine machine, int amount) {
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(machine.energy().insert(amount, tx) == amount, "Fixture did not accept exact energy");
            tx.commit();
        }
    }
}
