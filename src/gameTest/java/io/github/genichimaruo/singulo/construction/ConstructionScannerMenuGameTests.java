package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.test.harness.TestEnergy;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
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
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity.validPosition;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.CARD_SLOT;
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
        ConstructionScannerBlockEntity scanner = TestBlocks.get(h, SCANNER);
        scanner.energy().setEnergy(ConstructionScannerBlockEntity.CAPACITY);
        return scanner;
    }

    private static ItemStack insert(GameTestHelper h, ConstructionScannerMenu menu, ServerPlayer player, int slot) {
        var original = player.getInventory().getItem(slot).copy();
        int index = slot == HAND ? 36 : slot >= 9 ? slot - 9 : slot + 27;
        h.assertTrue(!menu.quickMoveStack(player, index).isEmpty() && player.getInventory().getItem(slot).isEmpty()
                && ItemStack.matches(menu.card(), original), "Shift-click did not install exactly one blueprint");
        return menu.card();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scanChargesOnlyReadLayersIncludingEmptyCells(GameTestHelper h) {
        var scanner = setup(h);
        var owner = player(h, "scan_fe", SCANNER.north());
        select(h, owner, BAG);
        var menu = open(scanner, owner);
        var card = insert(h, menu, owner, BAG);
        var before = card.copy();
        h.setBlock(SOURCE.above(), Blocks.AIR);
        int cost = 3 * ConstructionScannerBlockEntity.FE_PER_CELL;
        scanner.energy().setEnergy(cost - 1);
        h.assertTrue(menu.scanCost() == cost && !menu.canStart() && !scanner.start(owner)
                && !scanner.busy() && scanner.energy().getEnergyStored() == cost - 1, "Underpowered scan started");
        var port = TestEnergy.find(h.getLevel(),
                scanner.getBlockPos(), Direction.UP);
        h.assertTrue(port != null && port.receiveEnergy(1, false) == 1 && menu.canStart()
                && menu.clickMenuButton(owner, START), "Scanner did not accept power");
        for (int i = 0; i < 2 * ConstructionScannerBlockEntity.TICKS_PER_LAYER + 1; i++) scanner.tick(h.getLevel());
        h.assertTrue(menu.clickMenuButton(owner, STOP) && scanner.energy().getEnergyStored() == cost / 3
                && ItemStack.isSameItemSameComponents(before, card), "Interrupted layer was charged or the original changed");
        var restored = new ConstructionScannerBlockEntity(scanner.getBlockPos(), scanner.getBlockState());
        TestNbt.load(restored, scanner.saveWithFullMetadata(h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.assertTrue(restored.energy().getEnergyStored() == cost / 3 && !restored.busy()
                && ItemStack.matches(restored.inventory().getStackInSlot(0), before), "Stored FE or card lost on reload");
        h.assertTrue(ConstructionScannerBlockEntity.cost(BlockPos.ZERO, new BlockPos(31,31,31)) == 327680
                && port.getMaxEnergyStored() >= 327680, "Largest scan cannot fit the energy buffer");
        h.succeed();
    }

    /** 同じサーバーtick内で設定を戻し、並行する他の装置に設定変更を持ち越さない。 */
    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerFixesPriceAndSpeedUntilTheNextScan(GameTestHelper h) {
        var scanner = setup(h);
        var owner = player(h, "scan_config", SCANNER.north());
        select(h, owner, BAG);
        var menu = open(scanner, owner);
        var card = insert(h, menu, owner, BAG);
        int oldPrice = ServerConfig.SCAN_FE_PER_CELL.get();
        int oldTicks = ServerConfig.SCAN_TICKS_PER_LAYER.get();
        try {
            ServerConfig.SCAN_FE_PER_CELL.set(15);
            ServerConfig.SCAN_TICKS_PER_LAYER.set(200);
            int maxCost = ConstructionScannerBlockEntity.cost(BlockPos.ZERO, new BlockPos(31, 31, 31));
            h.assertTrue(maxCost == 491_520 && maxCost <= scanner.energy().getMaxEnergyStored(),
                    "Largest configuration exceeds scanner capacity");
            scanner.energy().setEnergy(44);
            h.assertTrue(menu.scanCost() == 45 && !menu.canStart(), "Did not require all three layers up front");
            scanner.energy().setEnergy(45);
            h.assertTrue(menu.clickMenuButton(owner, START), "Cannot start slow scan");
            ServerConfig.SCAN_FE_PER_CELL.set(0);
            ServerConfig.SCAN_TICKS_PER_LAYER.set(1);
            var mirror = new ConstructionScannerBlockEntity(scanner.getBlockPos(), scanner.getBlockState());
            mirror.setLevel(h.getLevel());
            var registries = h.getLevel().registryAccess();
            var visible = scanner.getUpdateTag(registries);
            h.assertTrue(visible.keySet().equals(Set.of("scanning", "scanMin", "scanMax", "started", "layerTicks")),
                    "Custom speed sync must contain only the animation data");
            TestNbt.load(mirror, visible, registries);
            h.assertTrue(mirror.totalTicks() == 600 && mirror.scanProgress(0.5f) == 0.5f / 600,
                    "Renderer lost the active duration");
            visible.remove("layerTicks");
            TestNbt.load(mirror, visible, registries);
            h.assertTrue(mirror.totalTicks() == 3 * ConstructionScannerBlockEntity.TICKS_PER_LAYER,
                    "Default speed sync retained the previous custom duration");
            for (int i = 0; i < 199; i++) scanner.tick(h.getLevel());
            h.assertTrue(menu.scanCost() == 45 && menu.progress() == 199f / 600 && menu.energy() == 45,
                    "In-flight config change altered the quote, progress or charge");
            scanner.tick(h.getLevel());
            h.assertTrue(menu.energy() == 30 && menu.clickMenuButton(owner, STOP), "Wrong layer cost or cancel failed");
            scanner.energy().setEnergy(0);
            h.assertTrue(menu.scanCost() == 0 && menu.clickMenuButton(owner, START), "Free scan required energy");
            for (int i = 0; i < 3; i++) scanner.tick(h.getLevel());
            var result = ConstructionBlueprintItem.recording(card);
            h.assertTrue(!menu.busy() && menu.energy() == 0 && result != null && result.height() == 3,
                    "Free single-tick layers did not complete correctly");
        } finally {
            ServerConfig.SCAN_FE_PER_CELL.set(oldPrice);
            ServerConfig.SCAN_TICKS_PER_LAYER.set(oldTicks);
        }
        h.succeed();
    }

    @GameTest(template = "accelerator", batch = "construction_scanner_menu")
    public static void scannerRetainsHighPriceChargeAcrossCapacityChanges(GameTestHelper h) {
        var scanner = setup(h);
        var owner = player(h, "scan_high", SCANNER.north());
        var level = h.getLevel();
        var original = select(h, owner, BAG);
        ConstructionBlueprintItem.mark(level, owner, original, h.absolutePos(SOURCE.offset(31, 1, 31)));
        var menu = open(scanner, owner);
        insert(h, menu, owner, BAG);
        var port = TestEnergy.find(level,
                scanner.getBlockPos(), Direction.UP);
        int oldPrice = ServerConfig.SCAN_FE_PER_CELL.get();
        try {
            int layer = 65_535 * 32 * 32;
            int full = layer * 32;
            scanner.energy().setEnergy(0);
            h.assertTrue(port != null && port.getMaxEnergyStored() == 500_000
                    && port.receiveEnergy(Integer.MAX_VALUE, true) == 32_000, "Changed default scanner limits");
            ServerConfig.SCAN_FE_PER_CELL.set(65_535);
            h.assertTrue(ConstructionScannerBlockEntity.cost(BlockPos.ZERO, new BlockPos(31, 31, 31)) == full
                    && menu.capacity() == full && port.getMaxEnergyStored() == full
                    && port.receiveEnergy(Integer.MAX_VALUE, true) == layer && menu.energy() == 0,
                    "High price overflowed or cached input did not resize");
            for (int i = 0; i < 32; i++) {
                h.assertTrue(port.receiveEnergy(Integer.MAX_VALUE, false) == layer, "Short charge at layer " + i);
            }
            h.assertTrue(menu.energy() == full && port.receiveEnergy(Integer.MAX_VALUE, false) == 0, "Overcharged scanner");
            var registries = level.registryAccess();
            var saved = scanner.saveWithoutMetadata(registries);
            ServerConfig.SCAN_FE_PER_CELL.set(oldPrice);
            TestNbt.load(scanner, saved, registries);
            h.assertTrue(menu.capacity() == 500_000 && menu.energy() == full && port.receiveEnergy(1, false) == 0,
                    "Lost surplus on reload or accepted charge above reduced capacity");

            // 実機ではテスト領域に収まる32×2×32を走査。開始後に単価を下げても2段分を正確に引く。
            ServerConfig.SCAN_FE_PER_CELL.set(65_535);
            scanner.energy().setEnergy(2 * layer - 1);
            h.assertTrue(menu.scanCost() == 2 * layer && !menu.canStart() && !scanner.start(owner)
                    && port.receiveEnergy(1, false) == 1 && menu.clickMenuButton(owner, START), "Wrong quote or start threshold");
            ServerConfig.SCAN_FE_PER_CELL.set(oldPrice);
            for (int i = 0; i < ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) scanner.tick(level);
            h.assertTrue(menu.scanCost() == 2 * layer && menu.energy() == layer && port.receiveEnergy(1, false) == 0,
                    "Wrong charge for the first layer");
            for (int i = 0; i < ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) scanner.tick(level);
            var result = ConstructionBlueprintItem.recording(menu.card());
            h.assertTrue(!menu.busy() && result != null && result.width() == 32 && result.height() == 2 && result.depth() == 32
                    && menu.energy() == 0 && port.receiveEnergy(Integer.MAX_VALUE, false) == 32_000,
                    "Did not finish the high-price scan or restore normal charging");
        } finally {
            ServerConfig.SCAN_FE_PER_CELL.set(oldPrice);
        }
        h.succeed();
    }

    private static ServerPlayer player(GameTestHelper h, String name, BlockPos pos) {
        h.setBlock(pos.below(), Blocks.STONE);
        var player = TestScope.loggedInPlayer(h, new UUID(0x5CA1, h.absolutePos(pos).asLong()), name);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.snapTo(Vec3.atBottomCenterOf(h.absolutePos(pos)), Direction.SOUTH.toYRot(), 0);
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
        select(h, owner, owner.getInventory().getSelectedSlot());
        var menu = open(be, owner);
        var card = insert(h, menu, owner, owner.getInventory().getSelectedSlot());
        var pos = be.getBlockPos();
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
            h.assertFalse(be.start(owner), "Scanner itself accepted invalid bounds");
            h.assertTrue(!be.busy() && be.scanBounds() == null && ItemStack.matches(card, before),
                    "Direct use accepted an invalid position or changed the original");
        }
        owner.getInventory().setItem(BAG, new ItemStack(Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER)));
        h.assertTrue(!menu.clickMenuButton(owner, ConstructionScannerMenu.CONTROLLER + BAG) && !menu.canWrite()
                && !menu.clickMenuButton(owner, ConstructionScannerMenu.WRITE), "Scanner accepted a machine design");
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
    public static void scannerRequiresAnInstalledCardEvenWhenHoldingASelection(GameTestHelper h) {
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
        var held = select(h, player, player.getInventory().getSelectedSlot());
        var click = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        player.setShiftKeyDown(true);
        held.getItem().onItemUseFirst(held, click);
        h.assertTrue(player.containerMenu instanceof ConstructionScannerMenu menu && menu.card().isEmpty()
                && !menu.canStart() && !be.busy(), "Sneak-use moved or scanned a held blueprint");
        player.closeContainer();
        player.setShiftKeyDown(false);
        held.getItem().onItemUseFirst(held, click);
        h.assertTrue(!be.busy() && player.containerMenu instanceof ConstructionScannerMenu
                && player.getMainHandItem() == held, "Direct use started a scan");
        var active = (ConstructionScannerMenu) player.containerMenu;
        insert(h, active, player, player.getInventory().getSelectedSlot());
        h.assertTrue(active.clickMenuButton(player, START) && active.ownScan()
                && active.clickMenuButton(player, STOP), "Could not start and stop with the installed card");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerLocksInstalledCardAcrossReopen(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_reopen", SCANNER.north());
        var inv = owner.getInventory();
        var menu = open(be, owner);
        h.assertTrue(menu.scanner().equals(be.getBlockPos()) && !menu.canStart() && !menu.clickMenuButton(owner, START),
                "Empty inventory started a scan");
        inv.setItem(0, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
        var before = select(h, owner, BAG).copy();
        inv.setItem(HAND, before.copy());
        insert(h, menu, owner, 0);
        h.assertTrue(!menu.canStart() && !menu.clickMenuButton(owner, START), "Scanned without both corners");
        h.assertTrue(!menu.quickMoveStack(owner, CARD_SLOT).isEmpty() && menu.card().isEmpty(), "Cannot remove blank");
        var card = insert(h, menu, owner, BAG);
        h.assertTrue(menu.canStart() && menu.clickMenuButton(owner, START) && menu.ownScan()
                && menu.quickMoveStack(owner, CARD_SLOT).isEmpty() && be.inventory().extractItem(0, 1, false).isEmpty()
                && !menu.getSlot(CARD_SLOT).mayPickup(owner), "Selected scan was not locked to its scanner slot");
        inv.setItem(BAG, new ItemStack(Blocks.STONE));
        owner.closeContainer();
        h.startSequence().thenIdle(12).thenExecute(() -> {
            var reopened = open(be, owner);
            h.assertTrue(reopened.card() == card && reopened.ownScan() && reopened.progress() > 0 && reopened.progress() < 1
                    && !reopened.canStart() && ItemStack.isSameItemSameComponents(card, before),
                    "Reopening lost the active selection or committed a partial scan");
            owner.closeContainer();
        }).thenWaitUntil(() -> h.assertFalse(be.busy(), "Closed screen did not finish scanning")).thenExecute(() -> {
            var saved = ConstructionBlueprintItem.recording(be.inventory().getStackInSlot(0));
            h.assertTrue(saved != null && saved.height() == 3 && saved.blocks().size() == 3
                    && saved.blocks().get(BlockPos.ZERO).is(Blocks.STONE)
                    && saved.blocks().get(BlockPos.ZERO.above()).is(Blocks.SPRUCE_LOG)
                    && saved.blocks().get(BlockPos.ZERO.above(2)).is(Blocks.GLASS)
                    && !card.has(SinguloComponents.CONSTRUCTION_CORNER.get()) && !card.has(SinguloComponents.CONSTRUCTION_END.get())
                    && ConstructionBlueprintItem.turns(card) == 0, "Scan did not replace the previous record cleanly");
            h.assertTrue(ItemStack.isSameItemSameComponents(inv.getItem(HAND), before)
                    && inv.getItem(BAG).is(Blocks.STONE.asItem()), "Changed an unselected blueprint");
            var finished = open(be, owner);
            h.assertTrue(!finished.quickMoveStack(owner, CARD_SLOT).isEmpty() && finished.card().isEmpty()
                    && finished.quickMoveStack(owner, CARD_SLOT).isEmpty(), "Finished card not available exactly once");
        }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerOnlyLetsTheOperatorCancelAndKeepsBothOriginals(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_cancel", SCANNER.north());
        var other = player(h, "scan_other", SCANNER.east());
        select(h, owner, HAND);
        var second = select(h, other, HAND);
        var menu = open(be, owner);
        var card = insert(h, menu, owner, HAND);
        var before = card.copy();
        var guest = open(be, other);
        h.assertTrue(menu.clickMenuButton(owner, START), "Offhand scan did not start");
        for (int i = 0; i < ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) be.tick(h.getLevel());
        guest.broadcastChanges();
        h.assertTrue(guest.busy() && !guest.ownScan() && !guest.canStart()
                && guest.quickMoveStack(other, CARD_SLOT).isEmpty() && !guest.clickMenuButton(other, STOP) && !guest.clickMenuButton(other, START)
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
    public static void harvestingBusyScannerPreservesOriginalCardAndRemainingPower(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_harvest", SCANNER.north());
        var original = select(h, owner, BAG).copy();
        var menu = open(be, owner);
        insert(h, menu, owner, BAG);
        h.assertTrue(menu.clickMenuButton(owner, START), "Failed to start scan");
        for (int i = 0; i < ConstructionScannerBlockEntity.TICKS_PER_LAYER; i++) be.tick(h.getLevel());
        var level = h.getLevel();
        int remaining = be.energy().getEnergyStored();
        var drops = net.minecraft.world.level.block.Block.getDrops(be.getBlockState(), level, be.getBlockPos(), be);
        h.assertTrue(drops.size() == 1 && drops.getFirst().is(SinguloBlocks.CONSTRUCTION_SCANNER.get().asItem()),
                "Scanner must keep its contents inside a single drop");
        h.setBlock(SCANNER, Blocks.AIR);
        h.setBlock(SCANNER, SinguloBlocks.CONSTRUCTION_SCANNER.get());
        ConstructionScannerBlockEntity placed = TestBlocks.get(h, SCANNER);
        net.minecraft.world.item.BlockItem.updateCustomBlockEntityTag(level, null, placed.getBlockPos(), drops.getFirst());
        h.assertTrue(!menu.stillValid(owner) && menu.quickMoveStack(owner, CARD_SLOT).isEmpty()
                && !placed.busy() && placed.scanBounds() == null && placed.energy().getEnergyStored() == remaining
                && ItemStack.matches(placed.inventory().extractItem(0, 1, false), original)
                && placed.inventory().extractItem(0, 1, false).isEmpty(), "Scanner lost power or duplicated its card");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_scanner_menu")
    public static void scannerRejectsReplacementsDepartureAndFailedLayers(GameTestHelper h) {
        var be = setup(h);
        var owner = player(h, "scan_guard", SCANNER.north());
        select(h, owner, BAG);
        var menu = open(be, owner);
        var card = insert(h, menu, owner, BAG);
        var before = card.copy();
        h.assertTrue(menu.clickMenuButton(owner, START), "Could not start inventory scan");
        var replacement = card.copy();
        be.inventory().setStackInSlot(0, replacement);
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
