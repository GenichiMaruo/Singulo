package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import team.reborn.energy.api.EnergyStorage;

public final class ConstructionScannerGameTests implements FabricGameTest, ModInitializer {
    private static ConstructionBlueprintItem blueprint;
    private static ConstructionScannerBlock scannerBlock;

    @Override public void onInitialize() {
        blueprint = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("construction_blueprint"), new ConstructionBlueprintItem());
        // Independent explicit permission fixture; production still requires the original shield lock.
        scannerBlock = ConstructionScannerBlock.registerIsolated((level, actor) -> !actor.getTags().contains("scanner-denied"), ConstructionScannerMenu.registerIsolated());
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void scannerMenuBindsOriginalSlotAndRejectsStaleActors(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(1, 2, 1);
        h.setBlock(pos, scannerBlock);
        var abs = h.absolutePos(pos);
        var actor = h.makeMockServerPlayerInLevel();
        var other = h.makeMockServerPlayerInLevel();
        actor.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2);
        other.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2.5);
        ConstructionScannerBlockEntity be = h.getBlockEntity(pos);
        var inv = actor.getInventory();
        var card = new ItemStack(blueprint);
        BlueprintSelection.mark(level, card, abs.east(), Direction.EAST);
        BlueprintSelection.mark(level, card, abs.east().above(), Direction.EAST);
        inv.setItem(0, card);
        var menu = be.createMenu(1, inv, actor);
        h.assertTrue(menu != null && menu.slots.size() == 38 && !menu.stillValid(other), "Original scanner menu layout/viewer mismatch");
        h.assertTrue(menu.quickMoveStack(actor, 27).isEmpty() && !menu.clickMenuButton(actor, ConstructionScannerMenu.START),
                "A menu that isn't currently open accepted a request");
        actor.containerMenu = menu;
        h.assertTrue(menu.quickMoveStack(actor, 27).getItem() == blueprint && inv.getItem(0).isEmpty()
                && menu.getSlot(ConstructionScannerMenu.CARD_SLOT).getItem().getItem() == blueprint
                && menu.scanCost() == 20 && menu.capacity() == 500_000,
                "The real slot does not move or reflect the original card, cost and full-width capacity");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(be.power().insert(30_000, tx) == 30_000, "Could not charge menu test scanner");
            tx.commit();
        }
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(be.power().insert(30_001, tx) == 30_001, "Could not charge above the menu short range");
            tx.commit();
        }
        h.assertTrue(menu.energy() == 60_001 && menu.clickMenuButton(actor, ConstructionScannerMenu.START)
                && menu.ownScan() && !menu.clickMenuButton(other, ConstructionScannerMenu.STOP)
                && !menu.getSlot(ConstructionScannerMenu.CARD_SLOT).mayPickup(actor),
                "Menu truncates power, or allowed another viewer to cancel or remove a locked slot");
        actor.addTag("scanner-denied");
        h.assertTrue(!menu.stillValid(actor) && !menu.clickMenuButton(actor, ConstructionScannerMenu.STOP),
                "Revoked permission did not close a previously authorized path");
        be.tick(level);
        h.assertTrue(!be.busy(), "Revoked viewer retained scan authority");
        actor.removeTag("scanner-denied");
        h.assertTrue(menu.quickMoveStack(actor, ConstructionScannerMenu.CARD_SLOT).getItem() == blueprint && be.cardCopy().isEmpty(),
                "Unlocked original card could not be retrieved via the real menu slot");
        var replacement = be.createMenu(2, inv, actor);
        actor.containerMenu = replacement;
        h.assertTrue(menu.quickMoveStack(actor, 27).isEmpty() && !menu.clickMenuButton(actor, ConstructionScannerMenu.START),
                "A superseded menu retained action authority");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void poweredScannerLocksOriginalAndPreservesPaidLayersOnReload(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(1, 2, 1);
        h.setBlock(pos, scannerBlock);
        var abs = h.absolutePos(pos);
        var actor = h.makeMockServerPlayerInLevel();
        var other = h.makeMockServerPlayerInLevel();
        actor.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2.0);
        other.setPos(abs.getX() + 0.5, abs.getY(), abs.getZ() + 2.5);
        actor.addTag("scanner-denied");
        ConstructionScannerBlockEntity be = h.getBlockEntity(pos);
        var held = new ItemStack(blueprint);
        var old = new RecordedStructure(1, 1, 1, Direction.NORTH, Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        held.set(ConstructionComponents.RECORD, old);
        var near = abs.east();
        level.setBlockAndUpdate(near, Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(near.above(), Blocks.GLASS.defaultBlockState());
        BlueprintSelection.mark(level, held, near, Direction.SOUTH);
        BlueprintSelection.mark(level, held, near.above(2), Direction.SOUTH);
        h.assertTrue(!be.insert(actor, held) && !held.isEmpty(), "Forbidden actor inserted a card");
        actor.removeTag("scanner-denied");
        h.assertTrue(!be.insert(actor, new ItemStack(Items.PAPER)) && be.insert(actor, held) && held.isEmpty(),
                "A wrong paper was accepted or insertion failed to transfer exactly one original card");

        var input = EnergyStorage.SIDED.find(level, abs, Direction.WEST);
        h.assertTrue(input != null && input.getCapacity() == 500_000, "Original scanner capability is missing");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(50, tx) == 50 && input.extract(1, tx) == 0, "Scanner should accept but not export FE");
        }
        h.assertTrue(input.getAmount() == 0 && !be.start(actor), "Rolled-back FE or unpowered scan was accepted");
        try (Transaction tx = Transaction.openOuter()) {
            h.assertTrue(input.insert(50, tx) == 50, "Unable to charge scanner"); tx.commit();
        }

        h.assertTrue(be.start(actor) && !be.start(other) && !be.cancel(other) && be.take(other).isEmpty(),
                "Scan did not lock the owner and card");
        for (int i = 0; i < 10; i++) be.tick(level);
        h.assertTrue(be.busy() && input.getAmount() == 40 && old.equals(be.cardCopy().get(ConstructionComponents.RECORD)),
                "First layer did not charge exactly 10 FE or overwrote the previous record");
        h.assertTrue(be.cancel(actor) && !be.busy() && input.getAmount() == 40, "Cancel refunded or retained the live scan");

        h.assertTrue(be.start(actor), "Unable to restart selected scan");
        for (int i = 0; i < 10; i++) be.tick(level);
        var saved = be.saveWithoutMetadata(level.registryAccess());
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, scannerBlock);
        ConstructionScannerBlockEntity restored = h.getBlockEntity(pos);
        restored.loadWithComponents(saved, level.registryAccess());
        h.assertTrue(!restored.busy() && restored.power().getAmount() == 30
                && old.equals(restored.cardCopy().get(ConstructionComponents.RECORD)),
                "Restored scanner resumed a transient job or lost its exact paid energy/card");
        h.assertTrue(restored.start(actor), "Saved selection did not permit manual restart");
        for (int i = 0; i < 30; i++) restored.tick(level);
        var result = restored.take(actor).get(ConstructionComponents.RECORD);
        h.assertTrue(!restored.busy() && restored.power().getAmount() == 0 && result != null
                && result.height() == 3 && result.back() == Direction.SOUTH && result.blocks().size() == 2
                && result.blocks().get(BlockPos.ZERO).is(Blocks.OAK_PLANKS)
                && result.blocks().get(BlockPos.ZERO.above()).is(Blocks.GLASS),
                "Complete scan did not charge for air or commit authentic states to the card");
        h.succeed();
    }
}
