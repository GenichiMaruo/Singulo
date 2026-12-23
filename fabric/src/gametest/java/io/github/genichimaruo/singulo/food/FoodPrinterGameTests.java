package io.github.genichimaruo.singulo.food;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public final class FoodPrinterGameTests implements FabricGameTest, ModInitializer {
    private static FoodPrinterBlock block;

    @Override public void onInitialize() { block = FoodPrinterBlock.registerIsolated(); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 220)
    public void foodPrinterResumesPaidJob(GameTestHelper helper) {
        var pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, block);
        FoodPrinterBlockEntity original = helper.getBlockEntity(pos);
        var selected = PrintedFood.NUTRIENT_BAR;
        original.select(selected.ordinal());
        original.items().setItem(0, new ItemStack(Items.EGG));
        original.items().setItem(1, new ItemStack(Items.WHEAT, 2));
        original.items().setItem(3, new ItemStack(FoodItems.CARTRIDGE));
        original.items().setItem(4, new ItemStack(FoodItems.CARTRIDGE));
        var current = new java.util.concurrent.atomic.AtomicReference<>(original);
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
                    var saved = original.saveWithoutMetadata(level.registryAccess());
                    original.items().clearContent();
                    helper.setBlock(pos, Blocks.AIR);
                    helper.setBlock(pos, block);
                    FoodPrinterBlockEntity restored = helper.getBlockEntity(pos);
                    restored.loadWithComponents(saved, level.registryAccess());
                    helper.assertTrue(restored.printing() == selected.ordinal() && restored.progress() == 10
                            && restored.paste(0) == 0 && restored.paste(1) == 0 && restored.energy().getAmount() == 0,
                            "A half-printed paid job lost saved progress or charged paste again");
                    current.set(restored);
                    for (int i = 0; i < 11; i++) givePower(restored, 200);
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
        helper.setBlock(pos, block);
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

    private static void givePower(FoodPrinterBlockEntity printer, int amount) {
        try (var tx = Transaction.openOuter()) {
            if (printer.energy().insert(amount, tx) != amount) throw new IllegalStateException("Printer rejected test power");
            tx.commit();
        }
    }
}
