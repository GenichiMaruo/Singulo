package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.compat.NbtCompat;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionBlueprintEditGameTests {
    private static final BlockPos STATION = new BlockPos(7, 1, 3);

    private static ItemStack blank() {
        return new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
    }

    private static ItemStack recording() {
        var card = blank();
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(4, 1, 2, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH),
                        new BlockPos(3, 0, 1), Blocks.GLASS.defaultBlockState())));
        return card;
    }

    @GameTest(template = "huge")
    public static void unwrittenBlueprintDoesNotSelectAMachineOrStartConstruction(GameTestHelper h) {
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        var player = TestScope.loggedInPlayer(h, new UUID(0xCE11, h.absolutePos(STATION).asLong()), "blank_plan");
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        var card = blank();
        player.setItemInHand(InteractionHand.MAIN_HAND, card);
        var label = Component.translatable("item.singulo.empty_construction_blueprint");
        h.assertTrue(card.getHoverName().equals(label) && ConstructionBlueprintItem.description(card).equals(label)
                && ConstructionBlueprintItem.kind(card) == null && ConstructionBlueprintItem.isBlank(card),
                "An unwritten card displayed a default machine");
        player.setShiftKeyDown(true);
        card.getItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        card.getItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        h.assertTrue(card.getComponentsPatch().isEmpty(), "Using a card in the air wrote a free machine design");
        ConstructionStationBlockEntity station = TestBlocks.get(h, STATION);
        station.setOwner(player.getUUID());
        var menu = (ConstructionMenu) station.createMenu(1, player.getInventory(), player);
        h.assertTrue(!menu.getSlot(0).mayPlace(card) && !station.inventory().insertItem(0, card, false).isEmpty()
                && menu.quickMoveStack(player, ConstructionStationBlockEntity.SLOTS + 27 + player.getInventory().getSelectedSlot()).isEmpty()
                && player.getMainHandItem() == card && station.inventory().getStackInSlot(0).isEmpty(),
                "Station accepted a blank through insertion or shift-click");
        // 旧セーブでステーションに残った白紙は、着工済みの場合だけ旧仕様の冷却塔として復元する。
        station.inventory().setStackInSlot(0, card.copy());
        var registry = h.getLevel().registryAccess();
        var saved = station.saveWithoutMetadata(registry);
        TestNbt.load(station, saved, registry);
        h.assertTrue(!menu.hasDesign() && !station.start() && !menu.edit(player, BlueprintEdit.ROTATE, "")
                && !menu.edit(player, BlueprintEdit.COPY, "") && menu.getSlot(0).mayPickup(player)
                && ConstructionBlueprintItem.isBlank(BlueprintEdit.duplicate(card)), "Legacy blank was used as a cooling tower");
        saved.putBoolean("running", true);
        saved.putBoolean("paused", true);
        TestNbt.load(station, saved, registry);
        h.assertTrue(menu.hasDesign() && station.paused() && ConstructionBlueprintItem.kind(menu.getSlot(0).getItem())
                == Blueprints.Kind.COOLING_TOWER, "Lost a paused cooling tower from an old save");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void markingTheBlueprintTableDoesNotWriteADesign(GameTestHelper h) {
        var level = h.getLevel();
        var player = TestScope.loggedInPlayer(h, new UUID(0xCE12, h.absolutePos(STATION).asLong()), "blank_corners");
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.snapTo(Vec3.atBottomCenterOf(h.absolutePos(STATION.north(2))), 0, 0);
        h.setBlock(STATION, SinguloBlocks.BLUEPRINT_TABLE.get());
        h.setBlock(STATION.east(), Blocks.STONE);
        var card = blank();
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.OFF_HAND, card);
        var start = h.absolutePos(STATION);
        var hit = new BlockHitResult(start.getCenter(), Direction.NORTH, start, false);
        h.assertTrue(!player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit).consumesAction()
                && player.gameMode.useItemOn(player, level, card, InteractionHand.OFF_HAND, hit).consumesAction()
                && player.containerMenu == player.inventoryMenu && card.has(SinguloComponents.CONSTRUCTION_CORNER.get()),
                "Table intercepted an offhand corner selection");
        ConstructionBlueprintItem.mark(level, player, card, start.east());
        var registry = level.registryAccess();
        var restored = NbtCompat.parse(registry, NbtCompat.save(card, registry)).orElseThrow();
        h.assertTrue(restored.has(SinguloComponents.CONSTRUCTION_END.get()) && ConstructionBlueprintItem.isBlank(restored)
                && restored.getHoverName().equals(blank().getHoverName()), "Selecting two corners wrote a design");
        card.getItem().use(level, player, InteractionHand.OFF_HAND);
        h.assertTrue(card.getComponentsPatch().isEmpty(), "Canceling the selection did not restore a clean blank");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void airUsePreservesMachineSizeAndCanRestoreASavedBuild(GameTestHelper h) {
        var player = TestScope.loggedInPlayer(h, new UUID(0xCE13, h.absolutePos(STATION).asLong()), "saved_plan");
        var level = h.getLevel();
        var hand = InteractionHand.MAIN_HAND;
        var card = blank();
        var kind = Blueprints.Kind.PARTICLE_ACCELERATOR;
        ConstructionBlueprintItem.design(card, kind, 13);
        player.setItemInHand(hand, card);
        player.setShiftKeyDown(true);
        card.getItem().use(level, player, hand);
        player.setShiftKeyDown(false);
        card.getItem().use(level, player, hand);
        h.assertTrue(!ConstructionBlueprintItem.isBlank(card) && !card.getHoverName().equals(blank().getHoverName())
                && ConstructionBlueprintItem.kind(card) == kind && ConstructionBlueprintItem.size(card, kind) == 13,
                "Air use replaced the registered machine or changed its size");
        var saved = recording();
        var build = ConstructionBlueprintItem.recording(saved);
        ConstructionBlueprintItem.design(saved, kind, 16);
        h.assertTrue(ConstructionBlueprintItem.turns(saved) == 0, "Machine size appeared as saved build rotation");
        player.setItemInHand(hand, saved);
        saved.getItem().use(level, player, hand);
        saved.getItem().use(level, player, hand);
        player.setShiftKeyDown(true);
        saved.getItem().use(level, player, hand);
        h.assertTrue(!ConstructionBlueprintItem.isBlank(saved) && ConstructionBlueprintItem.recording(saved) == build
                && ConstructionBlueprintItem.turns(saved) == 1, "Existing recording could not be restored and rotated");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void editAndCopyBlueprintOnlyUseAnUnwrittenCard(GameTestHelper h) {
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        h.setBlock(STATION.north().below(), Blocks.STONE);
        var owner = TestScope.loggedInPlayer(h, new UUID(0xCE10, h.absolutePos(STATION).asLong()), "plan_editor");
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        var inventory = owner.getInventory();
        inventory.clearContent();
        ConstructionStationBlockEntity station = TestBlocks.get(h, STATION);
        station.setOwner(owner.getUUID());
        var menu = (ConstructionMenu) station.createMenu(1, inventory, owner);
        h.assertFalse(menu.edit(owner, BlueprintEdit.RENAME, "A"), "Edited a missing card");
        var source = recording();
        station.inventory().setStackInSlot(0, source);
        h.assertTrue(station.shift(1) && station.clearanceEnabled() && !station.excavating()
                && station.toggleExcavation() && station.excavating(), "Could not prepare the site");
        h.assertTrue(!menu.edit(owner, BlueprintEdit.RENAME, "A\nB") && !menu.edit(owner, BlueprintEdit.RENAME, "A".repeat(33))
                && !menu.edit(owner, 222, "") && menu.edit(owner, BlueprintEdit.RENAME, "  工房  ")
                && source.getHoverName().getString().equals("工房") && station.excavating() && station.offset() == 1,
                "Rename accepted invalid input or reset the site");
        h.assertTrue(menu.edit(owner, BlueprintEdit.ROTATE, "") && station.clearanceEnabled() && !station.excavating()
                && station.toggleClearance() && !station.clearanceEnabled()
                && menu.edit(owner, BlueprintEdit.MIRROR, "") && station.clearanceEnabled() && !station.excavating(),
                "Changing orientation did not reset the site to ordinary clearance");
        var edited = station.inventory().getStackInSlot(0);
        var expected = new ConstructionPlan(station.getBlockPos(), Direction.SOUTH, edited, 1);
        h.assertTrue(station.offset() == expected.offset && BlueprintEdit.mirrored(edited)
                && BlueprintEdit.turns(edited) == 3, "Wrong mirror orientation or offset");
        var named = blank();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
        inventory.setItem(0, named);
        var marking = blank();
        ConstructionBlueprintItem.mark(h.getLevel(), owner, marking, h.absolutePos(STATION.south()));
        inventory.setItem(1, marking);
        inventory.setItem(2, recording());
        h.assertFalse(menu.edit(owner, BlueprintEdit.COPY, ""), "Overwrote a named, selected or recorded blueprint");
        inventory.setItem(3, blank());
        h.assertTrue(menu.edit(owner, BlueprintEdit.COPY, "") && !menu.edit(owner, BlueprintEdit.COPY, "")
                && ItemStack.isSameItemSameComponents(edited, inventory.getItem(3))
                && inventory.getItem(0) == named && inventory.getItem(1) == marking, "Copy lost data or reused the same blank");
        h.assertTrue(menu.edit(owner, BlueprintEdit.RENAME, " ") && !edited.has(DataComponents.CUSTOM_NAME)
                && inventory.getItem(3).getHoverName().getString().equals("工房"), "Renaming altered the copy");
        h.assertTrue(station.start() && !menu.edit(owner, BlueprintEdit.ROTATE, "")
                && !menu.edit(owner, BlueprintEdit.RENAME, "A"), "Edited during construction");
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void mirrorKeepsTheFootprintAndReflectsTheRotatedStairs(GameTestHelper h) {
        var card = BlueprintEdit.transform(recording(), false);
        var flipped = BlueprintEdit.transform(card, true);
        var registry = h.getLevel().registryAccess();
        var restored = NbtCompat.parse(registry, NbtCompat.save(flipped, registry)).orElseThrow();
        for (var back : Direction.Plane.HORIZONTAL) {
            var before = new ConstructionPlan(STATION, back, card);
            var after = new ConstructionPlan(STATION, back, restored);
            var right = back.getClockWise();
            h.assertTrue(after.low.equals(before.low) && after.high.equals(before.high) && after.shaft.equals(before.shaft)
                    && before.controller.relative(right).equals(after.controller), "Even width moved on reflection " + back);
            h.assertTrue(before.part(before.controller).getValue(StairBlock.FACING) == right.getOpposite()
                    && after.part(after.controller).getValue(StairBlock.FACING) == right, "Stair facing was not reflected " + back);
            h.assertTrue(before.drawing().equals(new ConstructionPlan(STATION, back,
                    BlueprintEdit.transform(restored, true)).drawing()), "Double reflection did not restore the original");
        }
        h.succeed();
    }

    @GameTest(template = "huge")
    public static void rotatedMachineUsesCorrectControllerAndPanelsAndKeepsItsSize(GameTestHelper h) {
        for (var kind : Blueprints.Kind.values()) {
            var card = blank();
            int size = kind == Blueprints.Kind.COOLING_TOWER ? 10 : kind.defaultSize();
            ConstructionBlueprintItem.design(card, kind, size);
            var rotated = BlueprintEdit.transform(card, false);
            var plan = new ConstructionPlan(h.absolutePos(STATION), Direction.SOUTH, rotated);
            h.assertTrue(plan.machineBack == Direction.WEST && plan.size == size && plan.back == Direction.SOUTH
                    && plan.drawing().equals(Blueprints.layout(kind, plan.controller, Direction.WEST, size)),
                    "Rotating changed the dimensions or controller of " + kind);
            var spec = Shapes.spec(kind, size);
            if (spec != null) h.assertTrue(plan.panels.equals(Set.copyOf(spec.panelSlots(plan.controller, Direction.WEST))),
                    "Panel coordinates did not turn with " + kind);
            h.assertTrue(BlueprintEdit.canMirror(rotated) == (kind == Blueprints.Kind.PARTICLE_ACCELERATOR),
                    "Invalid fixed structure mirror option " + kind);
            if (kind != Blueprints.Kind.PARTICLE_ACCELERATOR) continue;
            var ring = new ConstructionPlan(h.absolutePos(STATION), Direction.SOUTH, BlueprintEdit.transform(rotated, true));
            ring.drawing().forEach(h.getLevel()::setBlockAndUpdate);
            h.assertTrue(Structures.findRing(h.getLevel(), ring.controller) == size
                    && ring.part(ring.controller).getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.WEST,
                    "Mirrored accelerator did not form or faced the wrong side");
        }
        h.succeed();
    }
}
