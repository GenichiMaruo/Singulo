package io.github.genichimaruo.singulo.construction;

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
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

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
    public static void editAndCopyBlueprintOnlyUseAnUnwrittenCard(GameTestHelper h) {
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        h.setBlock(STATION.north().below(), Blocks.STONE);
        var owner = TestScope.loggedInPlayer(h, new UUID(0xCE10, h.absolutePos(STATION).asLong()), "plan_editor");
        owner.setPos(Vec3.atBottomCenterOf(h.absolutePos(STATION.north())));
        var inventory = owner.getInventory();
        inventory.clearContent();
        ConstructionStationBlockEntity station = h.getBlockEntity(STATION);
        station.setOwner(owner.getUUID());
        var menu = (ConstructionMenu) station.createMenu(1, inventory, owner);
        h.assertFalse(menu.edit(owner, BlueprintEdit.RENAME, "A"), "Edited a missing card");
        var source = recording();
        station.inventory().setStackInSlot(0, source);
        h.assertTrue(station.shift(1) && station.toggleClearance(), "Could not prepare the site");
        h.assertTrue(!menu.edit(owner, BlueprintEdit.RENAME, "A\nB") && !menu.edit(owner, BlueprintEdit.RENAME, "A".repeat(33))
                && !menu.edit(owner, 222, "") && menu.edit(owner, BlueprintEdit.RENAME, "  工房  ")
                && source.getHoverName().getString().equals("工房") && station.clearanceEnabled() && station.offset() == 1,
                "Rename accepted invalid input or reset the site");
        h.assertTrue(menu.edit(owner, BlueprintEdit.ROTATE, "") && !station.clearanceEnabled()
                && menu.edit(owner, BlueprintEdit.MIRROR, ""), "Changing orientation did not revoke clearance");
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
        var restored = ItemStack.parse(registry, flipped.save(registry)).orElseThrow();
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
