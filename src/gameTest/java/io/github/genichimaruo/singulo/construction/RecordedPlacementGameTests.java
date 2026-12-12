package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class RecordedPlacementGameTests {
    @GameTest(template = "huge", batch = "construction_recording")
    public static void offhandBlueprintMarksScannerAndStationCorners(GameTestHelper h) {
        var level = h.getLevel();
        var player = TestScope.loggedInPlayer(h, new UUID(0xC0AE, h.absolutePos(STATION).asLong()), "scan_endpoints");
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        player.moveTo(Vec3.atBottomCenterOf(h.absolutePos(STATION.north(2))), 0, 0);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        h.setBlock(STATION.east(), SinguloBlocks.CONSTRUCTION_SCANNER.get());
        var start = h.absolutePos(STATION);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var hit = new BlockHitResult(start.getCenter(), Direction.NORTH, start, false);
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, card);
        h.assertTrue(player.gameMode.useItemOn(player, level, card, InteractionHand.MAIN_HAND, hit).consumesAction()
                && !card.has(SinguloComponents.CONSTRUCTION_CORNER.get()), "Main-hand station preview selected a corner");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, card);
        for (var pos : List.of(start, start.east())) {
            hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
            h.assertTrue(!player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit).consumesAction()
                    && player.gameMode.useItemOn(player, level, card, InteractionHand.OFF_HAND, hit).consumesAction(),
                    "Device intercepted offhand corner selection");
        }
        h.assertTrue(player.containerMenu == player.inventoryMenu
                && GlobalPos.of(level.dimension(), start).equals(card.get(SinguloComponents.CONSTRUCTION_CORNER.get()))
                && GlobalPos.of(level.dimension(), start.east()).equals(card.get(SinguloComponents.CONSTRUCTION_END.get())),
                "Offhand click did not select both devices");
        h.succeed();
    }

    private static BlockState door() {
        return Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HINGE, DoorHingeSide.RIGHT)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
    }

    private static BlockState bed() {
        return Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST)
                .setValue(BedBlock.PART, BedPart.FOOT).setValue(BedBlock.OCCUPIED, true);
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void pairedPlacementRejectsFragmentsObstaclesAndCanceledEvents(GameTestHelper h) {
        var level = h.getLevel();
        var p = h.absolutePos(STATION);
        var actor = TestScope.player(h);
        actor.setPos(Vec3.atBottomCenterOf(p.north(2)));
        h.setBlock(STATION.below(), Blocks.STONE);
        h.setBlock(STATION.east().below(), Blocks.STONE);
        var lower = door();
        var foot = bed();
        var door = Map.of(p, lower, p.above(), lower.cycle(DoorBlock.HALF));
        var bed = Map.of(p, foot, p.east(), foot.cycle(BedBlock.PART));
        var wrongHead = Map.of(p, foot, p.east(), foot.cycle(BedBlock.PART).setValue(BedBlock.FACING, Direction.WEST));
        h.assertTrue(RecordedPlacement.manual(Map.of(p, lower), p) && RecordedPlacement.manual(wrongHead, p)
                && RecordedPlacement.manual(wrongHead, p.east()) && !RecordedPlacement.placePair(level, wrongHead, p, actor)
                && !RecordedPlacement.placePair(level, door, p.above(), actor), "Built outside the blueprint or from a secondary cell");
        h.setBlock(STATION.east(), Blocks.CHEST);
        h.assertTrue(!RecordedPlacement.placePair(level, bed, p, actor) && level.isEmptyBlock(p)
                && level.getBlockState(p.east()).is(Blocks.CHEST), "Overwrote the blocked bed head");
        h.setBlock(STATION.east(), Blocks.AIR);
        var denied = new java.util.HashSet<BlockPos>();
        Consumer<BlockEvent.EntityMultiPlaceEvent> deny = event -> {
            if (event.getLevel() != level || !p.equals(event.getPos())) return;
            for (var snapshot : event.getReplacedBlockSnapshots()) denied.add(snapshot.getPos());
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        try {
            for (var pair : List.of(door, bed)) {
                denied.clear();
                h.assertTrue(!RecordedPlacement.placePair(level, pair, p, actor) && denied.equals(pair.keySet())
                        && pair.keySet().stream().allMatch(level::isEmptyBlock) && level.getBlockEntity(p) == null
                        && level.getBlockEntity(p.east()) == null, "Incomplete event or rollback for " + pair);
            }
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
        }
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Canceled pair dropped an item");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void specialMaterialsRespectQuantitiesBucketsAndPermanentSupport(GameTestHelper h) {
        var p = h.absolutePos(STATION);
        h.setBlock(STATION.below(), SinguloBlocks.CONSTRUCTION_SCAFFOLD.get());
        for (var block : List.of(Blocks.TORCH, Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WIRE, Blocks.OAK_DOOR)) {
            h.assertFalse(RecordedPlacement.supported(h.getLevel(), p, block.defaultBlockState()), "Attached to temporary floor");
        }
        for (var fluid : List.of(Blocks.WATER, Blocks.LAVA)) {
            var state = fluid.defaultBlockState();
            var stack = RecordedPlacement.stack(fluid);
            h.assertTrue(!RecordedPlacement.manual(state) && RecordedPlacement.manual(state.setValue(LiquidBlock.LEVEL, 1))
                    && stack.is(fluid == Blocks.WATER ? Items.WATER_BUCKET : Items.LAVA_BUCKET)
                    && RecordedPlacement.block(stack) == fluid, "Confused source and flowing " + fluid);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
            h.assertTrue(RecordedPlacement.block(stack) == null, "Took a customized bucket");
        }
        var slab = Blocks.STONE_SLAB.defaultBlockState();
        h.assertTrue(RecordedPlacement.cost(slab) == 1 && RecordedPlacement.cost(slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE)) == 2
                && RecordedPlacement.cost(door().cycle(DoorBlock.HALF)) == 0 && RecordedPlacement.cost(bed().cycle(BedBlock.PART)) == 0
                && RecordedPlacement.block(new ItemStack(Items.BUCKET)) == null, "Wrong quantity or accepted an empty bucket");
        h.succeed();
    }

    private static ConstructionStationBlockEntity site(GameTestHelper h, RecordedStructure record) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC057, h.absolutePos(STATION).asLong());
        guard(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = h.getBlockEntity(STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), record);
        var registries = h.getLevel().registryAccess();
        be.inventory().setStackInSlot(0, ItemStack.parse(registries, card.save(registries)).orElseThrow());
        be.energy().setEnergy(10_000);
        return be;
    }

    @GameTest(template = "empty")
    public static void fluidPreviewAndPlanRequireAnEnclosedSource(GameTestHelper h) {
        var p = new BlockPos(1, 1, 1);
        var cells = new HashMap<BlockPos, BlockState>();
        var stone = Blocks.STONE.defaultBlockState();
        var source = Blocks.WATER.defaultBlockState();
        cells.put(p, source);
        for (var side : Direction.Plane.HORIZONTAL) cells.put(p.relative(side), stone);
        h.assertFalse(RecordedPlacement.manual(cells, p), "Refused a basin that can use natural ground");
        cells.put(p.west().below(), stone);
        h.assertTrue(RecordedPlacement.manual(cells, p), "Used a temporary floor under a suspended basin");
        cells.put(p.below(), stone);
        h.assertFalse(RecordedPlacement.manual(cells, p), "Refused a basin with a solid bottom");
        cells.remove(p.north());
        h.assertTrue(RecordedPlacement.manual(cells, p), "Allowed an open river edge");
        cells.put(p.north(), stone);
        cells.put(p.east(), source);
        for (var side : Direction.Plane.HORIZONTAL) cells.putIfAbsent(p.east().relative(side), stone);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(4, 2, 3, Direction.SOUTH, cells));
        var plan = new ConstructionPlan(STATION, Direction.SOUTH, card);
        for (var cell : List.of(p, p.east())) {
            var target = plan.controller.offset(cell);
            h.assertTrue(RecordedPlacement.manual(cell, source, 0, cells::get) && plan.manual(target)
                    && !plan.parts(1).contains(target), "A pool would wait forever for its first source");
        }
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 400)
    public static void guardReturnsExactlyOneEmptyBucketAfterFillingBasin(GameTestHelper h) {
        var cells = new HashMap<BlockPos, BlockState>();
        var center = new BlockPos(1, 0, 1);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 2, 0, 2)) {
            cells.put(p.immutable(), (p.equals(center) ? Blocks.WATER : Blocks.STONE).defaultBlockState());
        }
        var be = site(h, new RecordedStructure(3, 1, 3, Direction.SOUTH, cells));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0));
        var level = h.getLevel();
        var source = plan.controller.offset(center);
        plan.drawing().forEach((p, state) -> {
            if (state.is(Blocks.STONE)) level.setBlockAndUpdate(p, state);
        });
        h.assertTrue(!plan.manual(source) && be.inventory().insertItem(1, new ItemStack(Items.WATER_BUCKET), false).isEmpty()
                && be.start(), "The water bucket was not accepted");
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Could not fill a closed basin at " + be.status() + " / " + be.value(5));
            var bucket = be.inventory().getStackInSlot(1);
            h.assertTrue(level.getBlockState(source).is(Blocks.WATER) && level.getFluidState(source).isSource()
                    && bucket.is(Items.BUCKET) && bucket.getCount() == 1
                    && be.energy().getEnergyStored() == 10_000 - ConstructionStationBlockEntity.COST,
                    "Missing water, lost bucket or duplicate charge");
            for (int i = 2; i < be.inventory().getSlots(); i++) {
                h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Unexpected output from bucket");
            }
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Dropped a bucket");
        });
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 600)
    public static void guardBuildsDoorBedSlabTorchesAndWiringFromActualItems(GameTestHelper h) {
        var p = BlockPos.ZERO;
        var record = new RecordedStructure(7, 2, 1, Direction.SOUTH, Map.of(
                p, door(), p.above(), door().cycle(DoorBlock.HALF),
                p.east(), bed(), p.east(2), bed().cycle(BedBlock.PART),
                p.east(3), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                p.east(4), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.EAST),
                p.east(5), Blocks.TORCH.defaultBlockState(),
                p.east(6), Blocks.REDSTONE_WIRE.defaultBlockState().setValue(RedStoneWireBlock.POWER, 15)));
        var be = site(h, record);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0));
        h.assertTrue(plan.total == 6 && !plan.hasManual(), "Work was counted per half or skipped");
        int slot = 1;
        for (var stack : List.of(new ItemStack(Items.OAK_DOOR), new ItemStack(Items.RED_BED),
                new ItemStack(Items.STONE_SLAB, 2), new ItemStack(Items.TORCH, 2), new ItemStack(Items.REDSTONE))) {
            h.assertTrue(be.inventory().insertItem(slot++, stack, false).isEmpty(), "Rejected material " + stack);
        }
        h.assertTrue(be.start(), "Could not start a special build");
        h.succeedWhen(() -> {
            var level = h.getLevel();
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Special build stalled on layer " + be.layer() + " at " + be.status() + " / " + be.value(5));
            for (var pos : plan.drawing().keySet()) h.assertTrue(plan.matches(level, pos), "Wrong special part at " + pos);
            h.assertTrue(!level.getBlockState(plan.controller.east()).getValue(BedBlock.OCCUPIED)
                    && level.getBlockState(plan.controller.east(6)).getValue(RedStoneWireBlock.POWER) == 0,
                    "Copied occupancy or a transient redstone signal");
            for (int i = 1; i < be.inventory().getSlots(); i++) {
                h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Returned an already used material");
            }
            h.assertTrue(be.energy().getEnergyStored() == 10_000 - 6 * ConstructionStationBlockEntity.COST
                    && level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Duplicate charge or material drop");
        });
    }
}
