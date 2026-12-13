package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.compat.NbtCompat;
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
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.CARD_SLOT;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.CONTROLLER;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.SET_SIZE;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.START;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.STOP;
import static io.github.genichimaruo.singulo.construction.ConstructionScannerMenu.WRITE;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionDesignGameTests {
    private static final BlockPos TABLE = new BlockPos(7, 1, 3);
    private static final int DEVICE = 22, OFFHAND = Inventory.SLOT_OFFHAND, OFFHAND_MENU_SLOT = 36;

    private static ServerPlayer player(GameTestHelper h, String name, BlockPos pos) {
        h.setBlock(pos.below(), Blocks.STONE);
        var player = TestScope.loggedInPlayer(h, new UUID(0xDE51, h.absolutePos(pos).asLong()), name);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.snapTo(Vec3.atBottomCenterOf(h.absolutePos(pos)), Direction.SOUTH.toYRot(), 0);
        return player;
    }

    private static BlueprintTableBlockEntity table(GameTestHelper h) {
        h.setBlock(TABLE, SinguloBlocks.BLUEPRINT_TABLE.get());
        return TestBlocks.get(h, TABLE);
    }

    private static ConstructionScannerMenu open(BlueprintTableBlockEntity table, ServerPlayer player) {
        var menu = table.createMenu(1, player.getInventory(), player);
        player.containerMenu = menu;
        return menu;
    }

    private static ItemStack blank() {
        return new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
    }

    private static ItemStack marked(GameTestHelper h, ServerPlayer player) {
        var card = blank();
        var source = h.absolutePos(TABLE.south(2));
        ConstructionBlueprintItem.complete(player, card, new RecordedStructure(1, 1, 1, Direction.NORTH,
                Map.of(BlockPos.ZERO, Blocks.BRICKS.defaultBlockState())));
        ConstructionBlueprintItem.mark(h.getLevel(), player, card, source);
        ConstructionBlueprintItem.mark(h.getLevel(), player, card, source.above());
        return card;
    }

    /** 登録した原本を保存・復元し、ステーションが使う向きと配置を全マス比較する。 */
    private static void write(GameTestHelper h, BlueprintTableBlockEntity table, ServerPlayer player,
                              ConstructionScannerMenu menu, Kind kind, int size) {
        var before = menu.card().copy();
        String label = kind + " " + size;
        h.assertTrue(menu.table() && menu.controller() == kind && menu.designSize() == size && menu.canWrite()
                        && menu.clickMenuButton(player, WRITE) && player.containerMenu == menu,
                "Could not write in place and keep the table open " + label);
        var result = table.inventory().getStackInSlot(0);
        h.assertTrue(menu.card() == result && result.is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()) && result.getCount() == 1,
                "Lost the blueprint in the table " + label);
        var registries = h.getLevel().registryAccess();
        var restored = NbtCompat.parse(registries, NbtCompat.save(result, registries)).orElseThrow();
        h.assertTrue(kind.id().equals(restored.get(SinguloComponents.CONSTRUCTION_KIND.get()))
                        && ConstructionBlueprintItem.recording(restored) == null && ItemStack.matches(result, restored),
                "Wrong active drawing after reload " + label);
        for (var component : java.util.List.of(SinguloComponents.CONSTRUCTION_RECORD.get(), SinguloComponents.CONSTRUCTION_CORNER.get(),
                SinguloComponents.CONSTRUCTION_END.get(), SinguloComponents.CONSTRUCTION_BACK.get())) {
            h.assertTrue(Objects.equals(before.get(component), restored.get(component)), "Lost " + component + " for " + label);
        }
        var plan = new ConstructionPlan(h.absolutePos(TABLE), Direction.EAST, restored);
        h.assertTrue(plan.kind == kind && plan.size == size
                        && plan.drawing().equals(Blueprints.layout(kind, plan.controller, Direction.EAST, size)),
                "Wrong construction plan after reload " + label + ", got " + plan.kind + " " + plan.size);
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void allControllerItemsDesignWithoutConsumingTheTemplateOrPreviousScan(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_kinds", TABLE.north());
        var inv = owner.getInventory();
        var previous = marked(h, owner);
        inv.setItem(inv.getSelectedSlot(), blank());
        for (var kind : Kind.values()) {
            var template = new ItemStack(Blueprints.controllerBlock(kind));
            inv.setItem(OFFHAND, template.copy());
            be.inventory().setStackInSlot(0, previous.copy());
            var menu = open(be, owner);
            h.assertTrue(menu.controllerSlot() == OFFHAND && menu.controllerAt(OFFHAND) == kind,
                    "Did not select offhand controller " + kind);
            int size = kind.defaultSize();
            if (kind.sizes().length == 1) {
                h.assertTrue(!menu.clickMenuButton(owner, SET_SIZE + size - 1)
                        && !menu.clickMenuButton(owner, SET_SIZE + size + 1), "Resized fixed machine " + kind);
            }
            h.assertTrue(ItemStack.matches(previous, menu.card()), "Changed the original before confirmation " + kind);
            write(h, be, owner, menu, kind, size);
            h.assertTrue(ItemStack.matches(inv.getItem(OFFHAND), template) && ItemStack.matches(inv.getSelectedItem(), blank()),
                    "Changed the template or the blueprint in hand " + kind);
            owner.closeContainer();
        }
        h.succeed();
    }

    private static void sizes(GameTestHelper h, BlueprintTableBlockEntity be, ServerPlayer owner,
                              Kind kind, int min, int max) {
        var template = new ItemStack(Blueprints.controllerBlock(kind));
        owner.getInventory().setItem(DEVICE, template.copy());
        var menu = open(be, owner);
        h.assertTrue(menu.controllerSlot() == DEVICE && menu.designSize() == kind.defaultSize(),
                "Did not select inventory controller " + kind);
        for (int size = min; size <= max; size++) {
            if (menu.designSize() != size) {
                h.assertTrue(menu.clickMenuButton(owner, SET_SIZE + size), "Rejected valid size " + kind + " " + size);
            }
            h.assertTrue(!menu.clickMenuButton(owner, SET_SIZE + min - 1)
                            && !menu.clickMenuButton(owner, SET_SIZE + max + 1)
                            && !menu.clickMenuButton(owner, Integer.MAX_VALUE) && menu.designSize() == size,
                    "Accepted an out-of-range size " + kind + " " + size);
            write(h, be, owner, menu, kind, size);
            h.assertTrue(ItemStack.matches(owner.getInventory().getItem(DEVICE), template), "Consumed " + kind + " " + size);
        }
        owner.closeContainer();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void everyTowerHeightAndAcceleratorSideSurvivesReload(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_sizes", TABLE.north());
        be.inventory().setStackInSlot(0, blank());
        sizes(h, be, owner, Kind.COOLING_TOWER, 7, 15);
        sizes(h, be, owner, Kind.PARTICLE_ACCELERATOR, 8, 32);
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void heldControllerUsesTableAndOnlyEditsInsertedBlueprint(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_held", TABLE.north(2));
        var level = h.getLevel();
        var pos = be.getBlockPos();
        var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
        ChannelAttributes.getOrCreateCommonChannels(owner.connection.getConnection(), ConnectionProtocol.PLAY)
                .add(AdvancedOpenScreenPayload.TYPE.id());
        var kind = Kind.COOLING_TOWER;
        var template = new ItemStack(Blueprints.controllerBlock(kind));
        owner.setItemInHand(InteractionHand.MAIN_HAND, template.copy());
        owner.setItemInHand(InteractionHand.OFF_HAND, blank());
        int previous = kind.defaultSize();
        for (int next : new int[]{10, 12, 15}) {
            var used = owner.gameMode.useItemOn(owner, level, owner.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            h.assertTrue(used.consumesAction() && owner.containerMenu instanceof ConstructionScannerMenu,
                    "Controller bypassed the table");
            var menu = (ConstructionScannerMenu) owner.containerMenu;
            if (next == 10) {
                h.assertTrue(menu.card().isEmpty() && !menu.canWrite() && !menu.clickMenuButton(owner, WRITE)
                                && ItemStack.matches(owner.getOffhandItem(), blank()),
                        "Edited a blueprint outside the table");
                h.assertTrue(!menu.quickMoveStack(owner, OFFHAND_MENU_SLOT).isEmpty() && owner.getOffhandItem().isEmpty()
                                && ItemStack.matches(menu.card(), blank()), "Could not insert the offhand blueprint");
            }
            h.assertTrue(menu.controllerSlot() == owner.getInventory().getSelectedSlot() && menu.designSize() == previous
                            && menu.clickMenuButton(owner, SET_SIZE + next),
                    "Did not select the held controller and existing size " + previous);
            write(h, be, owner, menu, kind, next);
            h.assertTrue(ItemStack.matches(owner.getMainHandItem(), template) && level.isEmptyBlock(pos.north()),
                    "Placed or consumed a template");
            previous = next;
            owner.closeContainer();
        }
        var card = be.inventory().getStackInSlot(0);
        h.assertTrue(card.get(SinguloComponents.HOLO_SIZE.get()) == 2 && !card.has(SinguloComponents.CONSTRUCTION_SIZE.get()),
                "Stale custom size hid a preset");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void tableRejectsScanButtonsAndClosingNeverCommitsAPreview(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_back", TABLE.north());
        var inv = owner.getInventory();
        var previous = marked(h, owner);
        var template = new ItemStack(Blueprints.controllerBlock(Kind.COOLING_TOWER));
        be.inventory().setStackInSlot(0, previous.copy());
        inv.setItem(1, new ItemStack(SinguloBlocks.COOLING_TOWER_CASING.get()));
        var menu = open(be, owner);
        h.assertTrue(!menu.canWrite() && !menu.clickMenuButton(owner, WRITE) && menu.controllerAt(1) == null
                && !menu.clickMenuButton(owner, CONTROLLER + 1) && !menu.clickMenuButton(owner, CONTROLLER + 36)
                && !menu.clickMenuButton(owner, CONTROLLER + 41), "Designed with a casing or invalid slot");
        h.assertTrue(!menu.canStart() && !menu.clickMenuButton(owner, START) && !menu.clickMenuButton(owner, STOP),
                "Accepted a scanner operation on the table");
        inv.setItem(DEVICE, template.copy());
        h.assertTrue(menu.clickMenuButton(owner, CONTROLLER + DEVICE) && menu.controllerSlot() == DEVICE
                        && menu.clickMenuButton(owner, SET_SIZE + 13) && menu.canWrite(), "Cannot preview a design");
        owner.closeContainer();
        h.assertTrue(ItemStack.matches(be.inventory().getStackInSlot(0), previous) && ItemStack.matches(inv.getItem(DEVICE), template),
                "Closing the preview changed the blueprint or controller");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void designRequiresTheOriginalTableCardAndInventoryController(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_swap", TABLE.north());
        var inv = owner.getInventory();
        var previous = marked(h, owner);
        var template = new ItemStack(Blueprints.controllerBlock(Kind.PARTICLE_ACCELERATOR));
        for (boolean replaceCard : new boolean[]{false, true}) {
            var card = previous.copy();
            be.inventory().setStackInSlot(0, card);
            inv.setItem(DEVICE, template.copy());
            var menu = open(be, owner);
            h.assertTrue(menu.canWrite(), "Original pair was not valid");
            if (replaceCard) be.inventory().setStackInSlot(0, previous.copy());
            else inv.setItem(DEVICE, template.copy());
            h.assertTrue(!menu.canWrite() && !menu.clickMenuButton(owner, WRITE) && ItemStack.matches(card, previous)
                            && ItemStack.matches(be.inventory().getStackInSlot(0), previous) && ItemStack.matches(inv.getItem(DEVICE), template),
                    "Write followed an identical replacement of the " + (replaceCard ? "card" : "controller"));
            owner.closeContainer();
        }
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void anotherPlayerCannotOverwriteANewerDesign(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_owner", TABLE.north());
        var guest = player(h, "design_guest", TABLE.east());
        be.inventory().setStackInSlot(0, blank());
        var kind = Kind.PARTICLE_ACCELERATOR;
        owner.getInventory().setItem(DEVICE, new ItemStack(Blueprints.controllerBlock(kind)));
        owner.getInventory().setItem(OFFHAND, new ItemStack(Blueprints.controllerBlock(Kind.GENESIS_ENGINE)));
        guest.getInventory().setItem(DEVICE, new ItemStack(Blueprints.controllerBlock(Kind.COOLING_TOWER)));
        var stale = open(be, guest);
        var menu = open(be, owner);
        h.assertTrue(stale.canWrite() && menu.controllerSlot() == OFFHAND && menu.clickMenuButton(owner, CONTROLLER + DEVICE)
                        && menu.clickMenuButton(owner, SET_SIZE + 23), "Cannot override automatic controller selection");
        write(h, be, owner, menu, kind, 23);
        var saved = menu.card().copy();
        h.assertTrue(!stale.canWrite() && !stale.clickMenuButton(guest, WRITE) && !menu.clickMenuButton(guest, WRITE)
                        && ItemStack.matches(saved, stale.card()), "A stale or foreign edit replaced the new design");
        h.assertTrue(ItemStack.matches(menu.quickMoveStack(owner, CARD_SLOT), saved) && be.inventory().getStackInSlot(0).isEmpty()
                        && stale.quickMoveStack(guest, CARD_SLOT).isEmpty() && !menu.clickMenuButton(owner, WRITE),
                "Two menus could retrieve or edit the same card after extraction");
        guest.closeContainer();
        owner.closeContainer();
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void tableRetainsOneBlueprintOnReloadAndReinstallation(GameTestHelper h) {
        var be = table(h);
        var owner = player(h, "design_save", TABLE.north());
        var level = h.getLevel();
        var registries = level.registryAccess();
        var previous = marked(h, owner);
        var kind = Kind.COOLING_TOWER;
        var template = new ItemStack(Blueprints.controllerBlock(kind));
        owner.getInventory().setItem(DEVICE, template.copy());
        var slots = be.inventory();
        h.assertTrue(!slots.insertItem(0, template, false).isEmpty() && slots.insertItem(0, previous.copy(), false).isEmpty()
                        && !slots.insertItem(0, blank(), false).isEmpty(), "Table accepted another item or multiple cards");
        var menu = open(be, owner);
        h.assertTrue(menu.clickMenuButton(owner, SET_SIZE + 10), "Could not set custom height");
        write(h, be, owner, menu, kind, 10);
        var card = menu.card().copy();
        owner.closeContainer();
        var saved = be.saveWithoutMetadata(registries);
        var tableState = be.getBlockState();
        h.assertTrue(RecordedPlacement.placement(tableState) == tableState
                && RecordedPlacement.stack(tableState.getBlock()).getComponentsPatch().isEmpty(),
                "A design should require a plain table, without its stored card");
        slots.extractItem(0, 1, false);
        TestNbt.load(be, saved, registries);
        h.assertTrue(ItemStack.matches(slots.getStackInSlot(0), card), "Reload lost the inserted blueprint");
        var stale = open(be, owner);
        h.assertTrue(stale.canWrite() && stale.clickMenuButton(owner, SET_SIZE + 14), "Could not edit after reload");
        var drops = Block.getDrops(be.getBlockState(), level, be.getBlockPos(), be);
        h.assertTrue(drops.size() == 1 && drops.getFirst().is(SinguloBlocks.BLUEPRINT_TABLE.get().asItem()),
                "Harvest must retain the blueprint inside the table");
        h.setBlock(TABLE, Blocks.AIR);
        var placed = table(h);
        BlockItem.updateCustomBlockEntityTag(level, null, placed.getBlockPos(), drops.getFirst());
        h.assertTrue(!stale.stillValid(owner) && !stale.clickMenuButton(owner, WRITE)
                        && ItemStack.matches(placed.inventory().extractItem(0, 64, false), card)
                        && placed.inventory().getStackInSlot(0).isEmpty(), "Reinstallation lost, duplicated or edited the card");
        owner.closeContainer();
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_design")
    public static void placedControllerCanBeMarkedButCannotRegisterABlueprint(GameTestHelper h) {
        var owner = player(h, "design_mark", TABLE.north());
        h.setBlock(TABLE, Blueprints.controllerBlock(Kind.COOLING_TOWER));
        var pos = h.absolutePos(TABLE);
        var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
        for (var hand : InteractionHand.values()) {
            owner.getInventory().clearContent();
            var card = blank();
            owner.setItemInHand(hand, card);
            card.getItem().onItemUseFirst(card, new UseOnContext(owner, hand, hit));
            h.assertTrue(owner.containerMenu == owner.inventoryMenu && ItemStack.matches(card, blank()),
                    "Using a blueprint on a placed controller bypassed the table");
            owner.setShiftKeyDown(true);
            card.getItem().onItemUseFirst(card, new UseOnContext(owner, hand, hit));
            owner.setShiftKeyDown(false);
            h.assertTrue(ConstructionBlueprintItem.isBlank(card) && GlobalPos.of(h.getLevel().dimension(), pos)
                            .equals(card.get(SinguloComponents.CONSTRUCTION_CORNER.get())),
                    "Sneak use did not mark a controller without assigning a design");
        }
        h.succeed();
    }
}
