package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Blueprints.Kind;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.BACK;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.CONTROLLER;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.SELECT;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.SET_SIZE;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.START;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.STOP;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.WRITE;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionDesignGameTests {
    private static final BlockPos SCANNER = new BlockPos(7, 1, 3), CONTROL = SCANNER.above();
    private static final int CARD = 17, DEVICE = 22, OFFHAND = Inventory.SLOT_OFFHAND;

    private static ServerPlayer player(GameTestHelper h, String name, BlockPos pos) {
        h.setBlock(pos.below(), Blocks.STONE);
        var player = TestScope.loggedInPlayer(h, new UUID(0xDE51, h.absolutePos(pos).asLong()), name);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.moveTo(Vec3.atBottomCenterOf(h.absolutePos(pos)), Direction.SOUTH.toYRot(), 0);
        return player;
    }

    private static ConstructionScannerBlockEntity scanner(GameTestHelper h) {
        h.setBlock(SCANNER, SinguloBlocks.CONSTRUCTION_SCANNER.get());
        ConstructionScannerBlockEntity scanner = h.getBlockEntity(SCANNER);
        scanner.energy().setEnergy(ConstructionScannerBlockEntity.CAPACITY);
        return scanner;
    }

    private static ConstructionScannerMenu open(ConstructionScannerBlockEntity be, ServerPlayer player) {
        var menu = be.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        return menu;
    }

    private static ItemStack blank() {
        return new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
    }

    private static ItemStack marked(GameTestHelper h, ServerPlayer player) {
        var card = blank();
        var source = h.absolutePos(SCANNER.south(2));
        ConstructionBlueprintItem.complete(player, card, new RecordedStructure(1, 1, 1, Direction.NORTH,
                Map.of(BlockPos.ZERO, Blocks.BRICKS.defaultBlockState())));
        ConstructionBlueprintItem.mark(h.getLevel(), player, card, source);
        ConstructionBlueprintItem.mark(h.getLevel(), player, card, source.above());
        return card;
    }

    private static ConstructionScannerMenu choose(GameTestHelper h, ConstructionScannerBlockEntity be,
                                                   ServerPlayer player, Kind kind, int slot) {
        var menu = open(be, player);
        if (menu.selected() != CARD) h.assertTrue(menu.clickMenuButton(player, SELECT + CARD), "Cannot select blueprint");
        h.assertTrue(menu.controllerAt(slot) == kind && menu.clickMenuButton(player, CONTROLLER + slot)
                        && menu.controller() == kind && !menu.placedController() && menu.controllerSlot() == slot
                        && menu.selected() == CARD && menu.canWrite(), "Cannot select " + kind + " from slot " + slot);
        return menu;
    }

    /** 実際に取り出した設計図を保存・復元し、ステーションが使う向きと配置を全マス比較する。 */
    private static void write(GameTestHelper h, ServerPlayer player, ConstructionScannerMenu menu, Kind kind, int size) {
        int slot = menu.selected();
        var before = menu.card().copy();
        String label = kind + " " + size;
        h.assertTrue(menu.designSize() == size && menu.canWrite() && menu.clickMenuButton(player, WRITE)
                && player.containerMenu == player.inventoryMenu, "Could not confirm and close " + label);
        var result = player.getInventory().getItem(slot);
        h.assertTrue(result.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && result.getCount() == 1,
                "Consumed the blueprint for " + label);
        var registries = h.getLevel().registryAccess();
        var restored = ItemStack.parse(registries, result.save(registries)).orElseThrow();
        h.assertTrue(kind.id().equals(restored.get(SinguloComponents.CONSTRUCTION_KIND.get()))
                        && ConstructionBlueprintItem.recording(restored) == null && ItemStack.matches(result, restored),
                "Wrong active drawing after reload " + label);
        for (var component : java.util.List.of(SinguloComponents.CONSTRUCTION_RECORD.get(), SinguloComponents.CONSTRUCTION_CORNER.get(),
                SinguloComponents.CONSTRUCTION_END.get(), SinguloComponents.CONSTRUCTION_BACK.get())) {
            h.assertTrue(Objects.equals(before.get(component), restored.get(component)), "Lost " + component + " for " + label);
        }
        var plan = new ConstructionPlan(h.absolutePos(SCANNER), Direction.EAST, restored);
        h.assertTrue(plan.kind == kind && plan.size == size
                        && plan.drawing().equals(Blueprints.layout(kind, plan.controller, Direction.EAST, size)),
                "Wrong construction plan after reload " + label + ", got " + plan.kind + " " + plan.size);
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void allControllerItemsDesignWithoutConsumingTheTemplateOrPreviousScan(GameTestHelper h) {
        var be = scanner(h);
        var owner = player(h, "design_kinds", SCANNER.north());
        var inv = owner.getInventory();
        var previous = marked(h, owner);
        inv.setItem(inv.selected, blank());
        for (var kind : Kind.values()) {
            var template = new ItemStack(Blueprints.controllerBlock(kind));
            inv.setItem(OFFHAND, template.copy());
            inv.setItem(CARD, previous.copy());
            var menu = choose(h, be, owner, kind, OFFHAND);
            int size = kind.defaultSize();
            if (kind.sizes().length == 1) {
                h.assertTrue(!menu.clickMenuButton(owner, SET_SIZE + size - 1)
                        && !menu.clickMenuButton(owner, SET_SIZE + size + 1), "Resized fixed machine " + kind);
            }
            h.assertTrue(ItemStack.matches(previous, menu.card()), "Changed the original before confirmation " + kind);
            write(h, owner, menu, kind, size);
            h.assertTrue(ItemStack.matches(inv.getItem(OFFHAND), template) && ItemStack.matches(inv.getSelected(), blank())
                    && !be.busy(), "Changed the template, unselected card or scanner " + kind);
        }
        h.succeed();
    }

    private static void sizes(GameTestHelper h, ConstructionScannerBlockEntity be, ServerPlayer owner,
                              Kind kind, int min, int max) {
        var inv = owner.getInventory();
        var template = new ItemStack(Blueprints.controllerBlock(kind));
        inv.setItem(DEVICE, template.copy());
        for (int size = min; size <= max; size++) {
            inv.setItem(CARD, blank());
            var menu = choose(h, be, owner, kind, DEVICE);
            if (menu.designSize() != size) {
                h.assertTrue(menu.clickMenuButton(owner, SET_SIZE + size), "Rejected valid size " + kind + " " + size);
            }
            h.assertTrue(!menu.clickMenuButton(owner, SET_SIZE + min - 1)
                            && !menu.clickMenuButton(owner, SET_SIZE + max + 1)
                            && !menu.clickMenuButton(owner, Integer.MAX_VALUE) && menu.designSize() == size,
                    "Accepted an out-of-range size " + kind + " " + size);
            write(h, owner, menu, kind, size);
            h.assertTrue(ItemStack.matches(inv.getItem(DEVICE), template), "Consumed " + kind + " " + size);
        }
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void everyTowerHeightAndAcceleratorSideSurvivesReload(GameTestHelper h) {
        var be = scanner(h);
        var owner = player(h, "design_sizes", SCANNER.north());
        sizes(h, be, owner, Kind.COOLING_TOWER, 7, 15);
        sizes(h, be, owner, Kind.PARTICLE_ACCELERATOR, 8, 32);
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void usingHeldControllerOnScannerEditsOffhandWithoutPlacingIt(GameTestHelper h) {
        var machine = scanner(h);
        var owner = player(h, "design_held", SCANNER.north(2));
        var level = h.getLevel();
        var pos = machine.getBlockPos();
        var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
        ChannelAttributes.getOrCreateCommonChannels(owner.connection.getConnection(), ConnectionProtocol.PLAY)
                .add(AdvancedOpenScreenPayload.TYPE.id());
        var kind = Kind.COOLING_TOWER;
        var template = new ItemStack(Blueprints.controllerBlock(kind));
        owner.setItemInHand(InteractionHand.MAIN_HAND, template.copy());
        owner.setItemInHand(InteractionHand.OFF_HAND, blank());
        for (int previous : new int[]{7, 10}) {
            var used = owner.gameMode.useItemOn(owner, level, owner.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            h.assertTrue(used.consumesAction() && owner.containerMenu instanceof ConstructionScannerMenu,
                    "Controller bypassed the scanner");
            var menu = (ConstructionScannerMenu) owner.containerMenu;
            h.assertTrue(menu.controller() == kind && menu.controllerSlot() == owner.getInventory().selected
                    && menu.designSize() == previous && menu.selected() == OFFHAND && menu.canWrite(),
                    "Did not select the held controller and existing dimension");
            int next = previous == 7 ? 10 : 12;
            h.assertTrue(menu.clickMenuButton(owner, SET_SIZE + next), "Cannot edit a held controller");
            write(h, owner, menu, kind, next);
            h.assertTrue(ItemStack.matches(owner.getMainHandItem(), template) && level.isEmptyBlock(pos.north()),
                    "Placed or consumed a template");
        }
        // 中間の高さから従来のプリセットへ戻した場合、前の実寸が上書きしない。
        owner.setShiftKeyDown(true);
        var card = owner.getOffhandItem();
        card.getItem().use(level, owner, InteractionHand.OFF_HAND);
        owner.setShiftKeyDown(false);
        h.assertTrue(ConstructionBlueprintItem.size(card, kind) == 15
                && card.get(SinguloComponents.HOLO_SIZE.get()) == 2 && !card.has(SinguloComponents.CONSTRUCTION_SIZE.get()),
                "Stale custom size hid a preset");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void backingOutOrClosingNeverCommitsAPreview(GameTestHelper h) {
        var be = scanner(h);
        var owner = player(h, "design_back", SCANNER.north());
        var inv = owner.getInventory();
        var previous = marked(h, owner);
        var template = new ItemStack(Blueprints.controllerBlock(Kind.COOLING_TOWER));
        inv.setItem(CARD, previous.copy());
        inv.setItem(DEVICE, template.copy());
        inv.setItem(1, new ItemStack(SinguloBlocks.COOLING_TOWER_CASING.get()));
        var menu = open(be, owner);
        h.assertTrue(!menu.canWrite() && !menu.clickMenuButton(owner, WRITE) && menu.controllerAt(1) == null
                && !menu.clickMenuButton(owner, CONTROLLER + 1) && !menu.clickMenuButton(owner, CONTROLLER + 36)
                && !menu.clickMenuButton(owner, CONTROLLER + 41), "Designed with a casing or invalid slot");
        h.assertTrue(menu.clickMenuButton(owner, CONTROLLER + DEVICE) && menu.clickMenuButton(owner, SET_SIZE + 13)
                        && menu.clickMenuButton(owner, BACK) && menu.controller() == null && menu.controllerSlot() == -1
                        && !menu.canWrite() && menu.canStart() && !menu.clickMenuButton(owner, WRITE),
                "Back did not restore scan mode");
        h.assertTrue(menu.clickMenuButton(owner, CONTROLLER + DEVICE) && menu.clickMenuButton(owner, SET_SIZE + 12),
                "Cannot preview again after backing out");
        owner.closeContainer();
        h.assertTrue(ItemStack.matches(inv.getItem(CARD), previous) && ItemStack.matches(inv.getItem(DEVICE), template),
                "Cancel changed the blueprint or controller");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void designIsBoundToBothInventoryOriginals(GameTestHelper h) {
        var be = scanner(h);
        var owner = player(h, "design_swap", SCANNER.north());
        var inv = owner.getInventory();
        var previous = marked(h, owner);
        var kind = Kind.PARTICLE_ACCELERATOR;
        var template = new ItemStack(Blueprints.controllerBlock(kind));
        for (int slot : new int[]{CARD, DEVICE}) {
            var card = previous.copy();
            inv.setItem(CARD, card);
            inv.setItem(DEVICE, template.copy());
            var menu = choose(h, be, owner, kind, DEVICE);
            inv.setItem(slot, inv.getItem(slot).copy());
            h.assertTrue(!menu.clickMenuButton(owner, WRITE) && ItemStack.matches(card, previous)
                            && ItemStack.matches(inv.getItem(CARD), previous) && ItemStack.matches(inv.getItem(DEVICE), template),
                    "Write followed an identical replacement in " + slot);
            owner.closeContainer();
        }
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void anotherPlayerStartingAScanBlocksAnOpenDesign(GameTestHelper h) {
        var be = scanner(h);
        var owner = player(h, "design_scan", SCANNER.north());
        var guest = player(h, "design_guest", SCANNER.east());
        var previous = marked(h, owner);
        owner.getInventory().setItem(CARD, previous.copy());
        guest.getInventory().setItem(CARD, previous.copy());
        guest.getInventory().setItem(DEVICE, new ItemStack(Blueprints.controllerBlock(Kind.GENESIS_ENGINE)));
        var design = choose(h, be, guest, Kind.GENESIS_ENGINE, DEVICE);
        var scan = open(be, owner);
        h.assertTrue(scan.clickMenuButton(owner, START) && design.busy() && !design.canWrite()
                        && !design.clickMenuButton(guest, WRITE) && scan.ownScan() && scan.clickMenuButton(owner, STOP)
                        && ItemStack.matches(guest.getInventory().getItem(CARD), previous)
                        && ItemStack.matches(owner.getInventory().getItem(CARD), previous),
                "A design interrupted the running scan or changed a blueprint");
        guest.closeContainer();
        owner.closeContainer();
        h.succeed();
    }

    private static void clickController(GameTestHelper h, ServerPlayer player, InteractionHand hand, boolean sneak) {
        var pos = h.absolutePos(CONTROL);
        var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
        player.setShiftKeyDown(sneak);
        var stack = player.getItemInHand(hand);
        stack.getItem().onItemUseFirst(stack, new UseOnContext(player, hand, hit));
        player.setShiftKeyDown(false);
    }

    /** スキャナーなしで通常右クリック。直接使った手と実際の形成サイズを採用する。 */
    private static ConstructionScannerMenu direct(GameTestHelper h, ServerPlayer player, InteractionHand hand, Kind kind, int size) {
        var level = h.getLevel();
        var pos = h.absolutePos(CONTROL);
        Blueprints.layout(kind, pos, Direction.SOUTH, size).forEach((p, state) -> {
            if (!state.isAir()) level.setBlock(p, state, Block.UPDATE_ALL);
        });
        h.assertTrue(Blueprints.formedSize(level, pos, kind) == size, "Incomplete test structure " + kind);
        ChannelAttributes.getOrCreateCommonChannels(player.connection.getConnection(), ConnectionProtocol.PLAY)
                .add(AdvancedOpenScreenPayload.TYPE.id());
        player.setItemInHand(hand, blank());
        clickController(h, player, hand, true);
        var card = player.getItemInHand(hand);
        h.assertTrue(player.containerMenu == player.inventoryMenu && GlobalPos.of(level.dimension(), pos)
                        .equals(card.get(SinguloComponents.CONSTRUCTION_CORNER.get())),
                "Sneak use did not mark the controller as the first corner");
        var before = card.copy();
        clickController(h, player, hand, false);
        h.assertTrue(player.containerMenu instanceof ConstructionScannerMenu, "Normal use did not open the design menu");
        var menu = (ConstructionScannerMenu) player.containerMenu;
        h.assertTrue(menu.placedController() && menu.controllerSlot() == -2 && menu.controller() == kind
                        && menu.designSize() == size && menu.card() == card && menu.canWrite()
                        && !menu.clickMenuButton(player, BACK) && ItemStack.matches(card, before),
                "Wrong hand, initial size or mode for placed " + kind + " " + menu.designSize());
        return menu;
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void placedTowerOffersItsActualHeightAndRejectsReplacement(GameTestHelper h) {
        var owner = player(h, "design_tower", SCANNER.north());
        var kind = Kind.COOLING_TOWER;
        var menu = direct(h, owner, InteractionHand.MAIN_HAND, kind, 10);
        var tower = h.getLevel().getBlockEntity(h.absolutePos(CONTROL));
        write(h, owner, menu, kind, 10);
        h.assertTrue(tower != null && h.getLevel().getBlockEntity(h.absolutePos(CONTROL)) == tower,
                "Writing removed the tower");
        var before = owner.getMainHandItem().copy();
        clickController(h, owner, InteractionHand.MAIN_HAND, false);
        var stale = (ConstructionScannerMenu) owner.containerMenu;
        h.assertTrue(stale.clickMenuButton(owner, SET_SIZE + 14), "Cannot change target height");
        h.setBlock(CONTROL, Blocks.AIR);
        h.setBlock(CONTROL, Blueprints.controllerBlock(kind));
        h.assertTrue(!stale.clickMenuButton(owner, WRITE) && ItemStack.matches(owner.getMainHandItem(), before),
                "Replaced tower authorized a stale design");
        owner.closeContainer();
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void placedAcceleratorCanDesignAnotherSizeFromTheOffhand(GameTestHelper h) {
        var owner = player(h, "design_ring", SCANNER.north());
        var kind = Kind.PARTICLE_ACCELERATOR;
        owner.setItemInHand(InteractionHand.MAIN_HAND, blank());
        var menu = direct(h, owner, InteractionHand.OFF_HAND, kind, 9);
        h.assertTrue(menu.selected() == OFFHAND && menu.clickMenuButton(owner, SET_SIZE + 23), "Cannot resize offhand design");
        write(h, owner, menu, kind, 23);
        h.assertTrue(ItemStack.matches(owner.getMainHandItem(), blank())
                        && Blueprints.formedSize(h.getLevel(), h.absolutePos(CONTROL), kind) == 9,
                "Modified the other hand or the existing ring");
        h.succeed();
    }
}
