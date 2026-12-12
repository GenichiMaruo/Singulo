package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity.validPosition;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.SELECT;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.START;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.STOP;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionScannerMenuGameTests {
    private static final BlockPos SCANNER = new BlockPos(3, 1, 7), SOURCE = SCANNER.south(2);
    private static final int BAG = 17, HAND = Inventory.SLOT_OFFHAND;

    private static ConstructionScannerBlockEntity setup(GameTestHelper h) {
        h.setBlock(SCANNER, SinguloBlocks.CONSTRUCTION_SCANNER.get());
        h.setBlock(SOURCE, Blocks.STONE);
        h.setBlock(SOURCE.above(), Blocks.SPRUCE_LOG);
        h.setBlock(SOURCE.above(2), Blocks.GLASS);
        ConstructionScannerBlockEntity scanner = h.getBlockEntity(SCANNER);
        scanner.energy().setEnergy(ConstructionScannerBlockEntity.CAPACITY);
        return scanner;
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scanChargesOnlyReadLayersIncludingEmptyCells(GameTestHelper h) {
        var scanner = setup(h);
        var owner = player(h, "scan_fe", SCANNER.north());
        var card = select(h, owner, BAG);
        var before = card.copy();
        var menu = open(scanner, owner);
        h.setBlock(SOURCE.above(), Blocks.AIR);
        int cost = 3 * ConstructionScannerBlockEntity.FE_PER_CELL;
        scanner.energy().setEnergy(cost - 1);
        h.assertTrue(menu.scanCost() == cost && !menu.canStart() && !scanner.start(owner, BAG, null)
                && !scanner.busy() && scanner.energy().getEnergyStored() == cost - 1, "Underpowered scan started");
        var port = h.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                scanner.getBlockPos(), Direction.UP);
        h.assertTrue(port != null && port.receiveEnergy(1, false) == 1 && menu.canStart()
                && menu.clickMenuButton(owner, START), "Scanner did not accept power");
        for (int i = 0; i < 2 * ConstructionScannerBlockEntity.TICKS_PER_LAYER + 1; i++) scanner.tick(h.getLevel());
        h.assertTrue(menu.clickMenuButton(owner, STOP) && scanner.energy().getEnergyStored() == cost / 3
                && ItemStack.isSameItemSameComponents(before, card), "Interrupted layer was charged or the original changed");
        var restored = new ConstructionScannerBlockEntity(scanner.getBlockPos(), scanner.getBlockState());
        restored.loadWithComponents(scanner.saveWithFullMetadata(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.assertTrue(restored.energy().getEnergyStored() == cost / 3 && !restored.busy(), "Stored FE lost on reload");
        h.assertTrue(ConstructionScannerBlockEntity.cost(BlockPos.ZERO, new BlockPos(31,31,31)) == 327680
                && port.getMaxEnergyStored() >= 327680, "Largest scan cannot fit the energy buffer");
        h.succeed();
    }

    private static ServerPlayer player(GameTestHelper h, String name, BlockPos pos) {
        h.setBlock(pos.below(), Blocks.STONE);
        var player = TestScope.loggedInPlayer(h, new UUID(0x5CA1, h.absolutePos(pos).asLong()), name);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.moveTo(Vec3.atBottomCenterOf(h.absolutePos(pos)), Direction.SOUTH.toYRot(), 0);
        return player;
    }

    /** 前の記録と回転を残したまま、新たな三層を選ぶ。 */
    private static ItemStack select(GameTestHelper h, ServerPlayer player, int slot) {
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.NORTH,
                Map.of(BlockPos.ZERO, Blocks.BRICKS.defaultBlockState())));
        card.set(SinguloComponents.HOLO_SIZE.get(), 1);
        ConstructionBlueprintItem.mark(h.getLevel(), player, card, h.absolutePos(SOURCE));
        ConstructionBlueprintItem.mark(h.getLevel(), player, card, h.absolutePos(SOURCE.above(2)));
        player.getInventory().setItem(slot, card);
        return card;
    }

    private static ConstructionScannerMenu open(ConstructionScannerBlockEntity be, ServerPlayer player) {
        var menu = be.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        return menu;
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerMeasuresNearestBlockAcrossAllAxes(GameTestHelper h) {
        var low = new BlockPos(3, 3, 3);
        var high = new BlockPos(11, 11, 11);
        var center = new BlockPos(7, 7, 7);
        for (var direction : Direction.values()) {
            var face = center.relative(direction, 4);
            h.assertTrue(!validPosition(face, low, high)
                    && validPosition(face.relative(direction), low, high)
                    && validPosition(face.relative(direction, 2), low, high)
                    && !validPosition(face.relative(direction, 3), low, high), "Wrong distance at the " + direction + " face");
        }
        h.assertTrue(!validPosition(center, low, high) && !validPosition(low, low, high)
                && validPosition(low.offset(-1, -1, -1), low, high) && validPosition(high.offset(1, 0, 1), low, high)
                && !validPosition(high.offset(1, 2, 0), low, high), "Distance must include all three axes");
        var left = new BlockPos(Integer.MIN_VALUE, 1, 0);
        var right = new BlockPos(Integer.MAX_VALUE, 1, 0);
        h.assertTrue(!validPosition(left, right, right) && !validPosition(right, left, left), "Distance wrapped at integer limits");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerRejectsInsideAndDistantSelectionsWithoutChangingTheBlueprint(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_position", SCANNER.north());
        var card = select(h, owner, owner.getInventory().selected);
        var menu = open(be, owner);
        var pos = be.getBlockPos();
        var click = new UseOnContext(owner, InteractionHand.MAIN_HAND, new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false));
        var dimension = h.getLevel().dimension();
        h.assertTrue(menu.canStart(), "A scanner two blocks away should be ready");
        // 開いた後に同じ設計図の両端を変更。開始ボタンのサーバー判定と直接使用の両方を検査する。
        for (var start : java.util.List.of(pos.west(), pos.south(3), pos.above(2).east())) {
            card.set(SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(dimension, start));
            card.set(SinguloComponents.CONSTRUCTION_END.get(), GlobalPos.of(dimension, start.east(2).above()));
            var before = card.copy();
            h.assertTrue(!menu.canStart() && !menu.clickMenuButton(owner, START)
                    && Component.translatable("message.singulo.construction.scanner_position").equals(menu.issue()),
                    "Invalid position accepted or missing preview warning at " + start);
            card.getItem().onItemUseFirst(card, click);
            h.assertTrue(!be.busy() && be.scanBounds() == null && ItemStack.matches(card, before),
                    "Direct use accepted an invalid position or changed the original");
        }
        owner.getInventory().setItem(BAG, new ItemStack(Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER)));
        h.assertTrue(menu.clickMenuButton(owner, ConstructionScannerMenu.CONTROLLER + BAG) && menu.canWrite() && menu.issue() == null
                && menu.clickMenuButton(owner, ConstructionScannerMenu.BACK) && !menu.canStart(),
                "Scan distance must not restrict machine design");
        var near = pos.offset(1, 1, 1);
        h.getLevel().setBlockAndUpdate(near, Blocks.STONE.defaultBlockState());
        card.set(SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(dimension, near.east(2)));
        card.set(SinguloComponents.CONSTRUCTION_END.get(), GlobalPos.of(dimension, near));
        h.assertTrue(menu.canStart() && menu.issue() == null && menu.clickMenuButton(owner, START),
                "Reverse corners did not use the nearest block");
        for (int i = 0; i < ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) be.tick(h.getLevel());
        var result = ConstructionBlueprintItem.recording(card);
        h.assertTrue(!be.busy() && result != null && result.width() == 3 && result.blocks().get(BlockPos.ZERO).is(Blocks.STONE),
                "Valid diagonal selection did not finish");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerOpensWithEmptyHandAndPreviewsHeldCardBeforeDirectScan(GameTestHelper h) {
        var be = setup(h);
        var player = player(h, "scan_open", SCANNER.north());
        // ログイン交渉を省くテスト用接続にも、位置付きの画面を受け取るチャネルを宣言する。
        ChannelAttributes.getOrCreateCommonChannels(player.connection.getConnection(), ConnectionProtocol.PLAY)
                .add(AdvancedOpenScreenPayload.TYPE.id());
        var pos = be.getBlockPos();
        var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
        be.getBlockState().useWithoutItem(h.getLevel(), player, hit);
        h.assertTrue(player.containerMenu instanceof ConstructionScannerMenu empty && empty.card().isEmpty(),
                "Empty hand did not open scanner");
        player.closeContainer();
        select(h, player, BAG);
        var held = select(h, player, player.getInventory().selected);
        var click = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        player.setShiftKeyDown(true);
        held.getItem().onItemUseFirst(held, click);
        h.assertTrue(player.containerMenu instanceof ConstructionScannerMenu menu && menu.card() == held
                && menu.canStart() && !be.busy(), "Sneak-use did not preview the held blueprint");
        player.closeContainer();
        player.setShiftKeyDown(false);
        held.getItem().onItemUseFirst(held, click);
        h.assertTrue(be.busy() && player.containerMenu == player.inventoryMenu, "Direct scan no longer starts");
        held.getItem().onItemUseFirst(held, click);
        h.assertTrue(player.containerMenu instanceof ConstructionScannerMenu active && active.ownScan()
                && active.clickMenuButton(player, STOP), "Could not reopen and stop a direct scan");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerWritesOnlySelectedInventorySlotAcrossReopen(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_reopen", SCANNER.north());
        var inv = owner.getInventory();
        var menu = open(be, owner);
        h.assertTrue(menu.scanner().equals(be.getBlockPos()) && !menu.canStart() && !menu.clickMenuButton(owner, START),
                "Empty inventory started a scan");
        inv.setItem(0, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
        var card = select(h, owner, BAG);
        var before = card.copy();
        inv.setItem(HAND, before.copy());
        menu.broadcastChanges();
        if (menu.selected() != 0) h.assertTrue(menu.clickMenuButton(owner, SELECT), "Could not select an empty blueprint");
        h.assertTrue(!menu.canStart() && !menu.clickMenuButton(owner, START), "Scanned without both corners");
        h.assertTrue(!menu.clickMenuButton(owner, SELECT + 1) && !menu.clickMenuButton(owner, SELECT + 36)
                && !menu.clickMenuButton(owner, SELECT + 41) && menu.selected() == 0, "Selected a missing or invalid slot");
        h.assertTrue(menu.clickMenuButton(owner, SELECT + BAG) && menu.selected() == BAG
                && ItemStack.isSameItemSameComponents(menu.card(), before) && menu.canStart()
                && menu.clickMenuButton(owner, START) && menu.busy() && menu.ownScan()
                && !menu.clickMenuButton(owner, SELECT + HAND), "Selected scan was not locked to its inventory slot");
        owner.closeContainer();
        h.startSequence().thenIdle(12).thenExecute(() -> {
            var reopened = open(be, owner);
            h.assertTrue(reopened.selected() == BAG && reopened.ownScan() && reopened.progress() > 0 && reopened.progress() < 1
                    && !reopened.canStart() && ItemStack.isSameItemSameComponents(card, before),
                    "Reopening lost the active selection or committed a partial scan");
            owner.closeContainer();
        }).thenWaitUntil(() -> h.assertFalse(be.busy(), "Closed screen did not finish scanning")).thenExecute(() -> {
            var saved = ConstructionBlueprintItem.recording(inv.getItem(BAG));
            h.assertTrue(saved != null && saved.height() == 3 && saved.blocks().size() == 3
                    && saved.blocks().get(BlockPos.ZERO).is(Blocks.STONE)
                    && saved.blocks().get(BlockPos.ZERO.above()).is(Blocks.SPRUCE_LOG)
                    && saved.blocks().get(BlockPos.ZERO.above(2)).is(Blocks.GLASS)
                    && !card.has(SinguloComponents.CONSTRUCTION_CORNER.get()) && !card.has(SinguloComponents.CONSTRUCTION_END.get())
                    && ConstructionBlueprintItem.turns(card) == 0, "Scan did not replace the previous record cleanly");
            h.assertTrue(ItemStack.isSameItemSameComponents(inv.getItem(HAND), before)
                    && ConstructionBlueprintItem.recording(inv.getItem(0)) == null, "Changed an unselected blueprint");
        }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerOnlyLetsTheOperatorCancelAndKeepsBothOriginals(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_cancel", SCANNER.north());
        var other = player(h, "scan_other", SCANNER.east());
        var card = select(h, owner, HAND);
        var second = select(h, other, HAND);
        var before = card.copy();
        var menu = open(be, owner);
        var guest = open(be, other);
        h.assertTrue(menu.selected() == HAND && menu.clickMenuButton(owner, START), "Offhand scan did not start");
        for (int i = 0; i < ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) be.tick(h.getLevel());
        guest.broadcastChanges();
        h.assertTrue(guest.busy() && !guest.ownScan() && !guest.canStart()
                && !guest.clickMenuButton(other, STOP) && !guest.clickMenuButton(other, START)
                && menu.ownScan(), "Another player interrupted or replaced an active job");
        h.assertTrue(menu.clickMenuButton(owner, STOP) && !be.busy() && !menu.clickMenuButton(owner, STOP)
                && ItemStack.isSameItemSameComponents(card, before) && ItemStack.isSameItemSameComponents(second, before),
                "Stopping changed the selection, rotation or previous build");
        guest.broadcastChanges();
        h.assertTrue(guest.clickMenuButton(other, START) && !menu.clickMenuButton(owner, STOP)
                && guest.clickMenuButton(other, STOP), "Scanner did not release ownership after cancellation");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerRejectsReplacementsDepartureAndFailedLayers(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_guard", SCANNER.north());
        var card = select(h, owner, BAG);
        var before = card.copy();
        var menu = open(be, owner);
        h.assertTrue(menu.clickMenuButton(owner, START), "Could not start inventory scan");
        var replacement = card.copy();
        owner.getInventory().setItem(BAG, replacement);
        be.tick(h.getLevel());
        h.assertTrue(!be.busy() && ItemStack.isSameItemSameComponents(card, before)
                && ItemStack.isSameItemSameComponents(replacement, before), "Job followed a replacement blueprint");
        for (int i = 0; i < 3; i++) h.setBlock(SOURCE.above(i), Blocks.AIR);
        h.assertTrue(menu.clickMenuButton(owner, START), "Could not retry with replacement");
        for (int i = 0; i < 3 * ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) be.tick(h.getLevel());
        h.assertTrue(!be.busy() && Component.translatable("message.singulo.construction.empty").equals(menu.issue())
                        && menu.failedAt() == null
                        && ItemStack.isSameItemSameComponents(replacement, before),
                "Empty selection overwrote the previous build or left no diagnostic");
        h.setBlock(SOURCE.above(), Blocks.CHEST);
        h.assertTrue(menu.clickMenuButton(owner, START) && menu.issue() == null, "Retry did not clear the error");
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(SCANNER.east(9))));
        be.tick(h.getLevel());
        h.assertTrue(!be.busy() && !menu.stillValid(owner) && !menu.clickMenuButton(owner, START)
                && ItemStack.isSameItemSameComponents(replacement, before), "Out-of-range player could scan");
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(SCANNER.north())));
        h.setBlock(SCANNER, Blocks.AIR);
        h.setBlock(SCANNER, SinguloBlocks.CONSTRUCTION_SCANNER.get());
        h.assertTrue(!menu.stillValid(owner) && !menu.clickMenuButton(owner, START), "Stale menu used a replacement scanner");
        h.succeed();
    }
}
