package io.github.genichimaruo.singulo.food;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public final class FoodPrinterGameTests implements FabricGameTest {

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 220)
    public void foodPrinterResumesPaidJob(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, SinguloFabric.FOOD_PRINTER);
        FoodPrinterBlockEntity original = helper.getBlockEntity(pos);
        var selected = PrintedFood.NUTRIENT_BAR;
        original.select(selected.ordinal());
        original.items().setItem(0, new ItemStack(Items.EGG));
        original.items().setItem(1, new ItemStack(Items.WHEAT, 2));
        original.items().setItem(3, new ItemStack(FoodItems.CARTRIDGE));
        original.items().setItem(4, new ItemStack(FoodItems.CARTRIDGE));
        var current = new java.util.concurrent.atomic.AtomicReference<>(original);
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var center = helper.absolutePos(pos).getCenter();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(original.printing() == selected.ordinal(),
                        "The original ingredient conversion failed to start the selected print"))
                .thenExecute(() -> {
                    helper.assertTrue(original.progress() == 0 && original.paste(0) == 0 && original.paste(1) == 0,
                            "The printer must reserve paste at start and not progress with no power");
                    try (var tx = Transaction.openOuter()) {
                        helper.assertTrue(original.energy().insert(200, tx) == 200, "Could not simulate power delivery");
                    }
                    helper.assertTrue(original.energy().getAmount() == 0, "Rolled-back power remained");
                    givePower(original, 200);
                })
                .thenWaitUntil(() -> helper.assertTrue(original.progress() == 10 && original.energy().getAmount() == 0,
                        "200 FE should advance exactly ten ticks"))
                .thenExecute(() -> {
                    var level = helper.getLevel();
                    player.setPos(center.x + 7.5, center.y, center.z);
                    var menu = original.createMenu(1, player.getInventory(), player);
                    player.containerMenu = menu;
                    player.setPos(center.x + 8, center.y, center.z);
                    helper.assertTrue(!menu.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER)
                                    && !menu.stillValid(player) && original.enabled(),
                            "RC1 rejects pausing a paid job at exactly eight blocks");
                    player.setPos(center.x + 7.5, center.y, center.z);
                    helper.assertTrue(menu.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER) && !original.enabled(),
                            "A nearby viewer could not pause the paid job");
                    var saved = original.saveWithoutMetadata(level.registryAccess());
                    original.items().clearContent();
                    helper.setBlock(pos, Blocks.AIR);
                    helper.setBlock(pos, SinguloFabric.FOOD_PRINTER);
                    FoodPrinterBlockEntity restored = helper.getBlockEntity(pos);
                    restored.loadWithComponents(saved, level.registryAccess());
                    helper.assertTrue(restored.printing() == selected.ordinal() && restored.progress() == 10
                            && restored.paste(0) == 0 && restored.paste(1) == 0 && restored.energy().getAmount() == 0,
                            "A half-printed paid job lost saved progress or charged paste again");
                    helper.assertTrue(!restored.enabled() && !menu.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER),
                            "Replaced printer retained a stale control or lost its pause");
                    current.set(restored);
                    for (int i = 0; i < 11; i++) givePower(restored, 200);
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    var restored = current.get();
                    helper.assertTrue(restored.progress() == 10 && restored.energy().getAmount() == 2200
                                    && restored.state() == FoodPrinterBlockEntity.S_OFF,
                            "Restored power advanced the paused job before it was resumed");
                    var reopened = restored.createMenu(2, player.getInventory(), player);
                    player.containerMenu = reopened;
                    helper.assertTrue(reopened.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER) && restored.enabled(),
                            "Reopened menu could not resume the paid job");
                })
                .thenWaitUntil(() -> helper.assertTrue(current.get().items().getItem(FoodPrinterBlockEntity.OUTPUT)
                        .is(selected.item()), "The original printed food did not complete after reload"))
                .thenExecute(() -> helper.assertTrue(current.get().items().getItem(FoodPrinterBlockEntity.OUTPUT).getCount() == 1
                        && current.get().energy().getAmount() == 0, "Output was duplicated or used the wrong FE"))
                .thenSucceed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void foodPrinterBlockedOutputKeepsPaste(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, SinguloFabric.FOOD_PRINTER);
        FoodPrinterBlockEntity printer = helper.getBlockEntity(pos);
        printer.select(PrintedFood.NUTRIENT_BAR.ordinal());
        var protein = new ItemStack(FoodItems.CARTRIDGE);
        var carb = protein.copy();
        FoodPaste.set(protein, FoodPaste.PROTEIN, 2);
        FoodPaste.set(carb, FoodPaste.CARB, 4);
        helper.assertTrue(printer.items().canPlaceItem(3, protein) && !printer.items().canPlaceItem(4, protein)
                && printer.items().canPlaceItem(4, carb) && !printer.items().canPlaceItem(6, protein),
                "Typed cartridge or output insertion checks changed");
        printer.items().setItem(3, protein);
        printer.items().setItem(4, carb);
        printer.items().setItem(6, new ItemStack(PrintedFood.PRINTED_STEAK.item()));
        givePower(printer, 200);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(printer.printing() == -1 && printer.paste(0) == 2 && printer.paste(1) == 4
                    && printer.energy().getAmount() == 200 && printer.state() == FoodPrinterBlockEntity.S_FULL,
                    "A blocked output paid paste or energy for an impossible job");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void foodPrinterAutomationAndMenu(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, SinguloFabric.FOOD_PRINTER);
        FoodPrinterBlockEntity printer = helper.getBlockEntity(pos);
        var storage = net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.SIDED.find(
                helper.getLevel(), helper.absolutePos(pos), net.minecraft.core.Direction.UP);
        helper.assertTrue(storage != null, "Missing printer automation port");
        var cartridge = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(FoodItems.CARTRIDGE);
        var egg = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.EGG);
        var food = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(PrintedFood.NUTRIENT_BAR.item());
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.insert(cartridge, 16, tx) == 3 && storage.insert(egg, 4, tx) == 4
                            && storage.insert(food, 1, tx) == 0 && storage.extract(egg, 1, tx) == 0,
                    "Automation must cap cartridges, route ingredients and only extract output");
        }
        helper.assertTrue(printer.items().isEmpty(), "Aborted insertion changed the printer inventory");
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.insert(egg, 4, tx) == 4 && storage.insert(cartridge, 16, tx) == 3,
                    "Could not commit printer ingredients");
            tx.commit();
        }
        printer.items().setItem(FoodPrinterBlockEntity.OUTPUT, food.toStack(2));
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.iterator().next().extract(food, 1, tx) == 1, "Output view did not extract food");
        }
        helper.assertTrue(printer.items().getItem(FoodPrinterBlockEntity.OUTPUT).getCount() == 2, "Output rollback lost food");
        try (var tx = Transaction.openOuter()) {
            helper.assertTrue(storage.extract(food, 1, tx) == 1, "Output port did not extract food");
            tx.commit();
        }
        helper.assertTrue(printer.items().getItem(FoodPrinterBlockEntity.OUTPUT).getCount() == 1, "Output extraction duplicated food");
        var player = helper.makeMockServerPlayerInLevel();
        var center = net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(pos));
        player.setPos(center.x, center.y, center.z);
        var menu = printer.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        helper.assertTrue(menu.stillValid(player) && !menu.getSlot(6).mayPlace(food.toStack())
                && menu.getSlot(3).getMaxStackSize() == 1 && menu.value(FoodPrinterBlockEntity.D_ENABLED) == 1,
                "Printer menu failed to expose the original data and slot rules");
        helper.assertTrue(menu.clickMenuButton(player, PrintedFood.NUTRIENT_BAR.ordinal())
                && printer.selected() == PrintedFood.NUTRIENT_BAR.ordinal()
                && !menu.clickMenuButton(player, 999)
                && menu.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER) && !printer.enabled(),
                "Printer buttons did not validate and apply changes");
        player.setPos(center.x + 9, center.y, center.z);
        helper.assertTrue(!menu.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER), "A distant player controlled the printer");
        player.setPos(center.x, center.y, center.z);
        helper.setBlock(pos, Blocks.AIR);
        helper.assertTrue(!menu.stillValid(player) && !menu.clickMenuButton(player, FoodPrinterMenu.BUTTON_POWER),
                "A removed printer still accepted menu input");
        helper.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void foodPrinterOriginalCrafting(GameTestHelper helper) {
        var level = helper.getLevel();
        var plate = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_plate")));
        var circuit = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("basic_circuit")));
        var glass = new ItemStack(Blocks.GLASS);
        var grid = CraftingInput.of(3, 3, List.of(plate, new ItemStack(Blocks.HOPPER), plate, glass,
                new ItemStack(Blocks.PISTON), glass, plate, circuit, plate));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var result = recipe.value().assemble(grid, level.registryAccess());
        helper.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/food_printer"))
                && result.is(SinguloFabric.FOOD_PRINTER.asItem()) && result.getCount() == 1,
                "The original grid did not craft one production food printer");
        helper.succeed();
    }

    private static void givePower(FoodPrinterBlockEntity printer, int amount) {
        try (var tx = Transaction.openOuter()) {
            if (printer.energy().insert(amount, tx) != amount) throw new IllegalStateException("Printer rejected test power");
            tx.commit();
        }
    }
}
