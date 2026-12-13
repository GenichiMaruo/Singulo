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
import net.minecraft.core.FrontAndTop;
import net.minecraft.core.GlobalPos;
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
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RedStoneWireBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class RecordedPlacementGameTests {
    @GameTest(template = "huge", batch = "construction_recording")
    public static void offhandBlueprintMarksScannerAndStationCorners(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var player = TestScope.loggedInPlayer(h, new UUID(0xC0AE, h.absolutePos(STATION).asLong()), "scan_endpoints");
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(player, Vec3.atBottomCenterOf(h.absolutePos(STATION.north(2))), 0, 0);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        h.setBlock(STATION.east(), SinguloBlocks.CONSTRUCTION_SCANNER.get());
        var start = h.absolutePos(STATION);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var hit = new BlockHitResult(start.getCenter(), Direction.NORTH, start, false);
        player.setShiftKeyDown(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, card);
        h.assertTrue(player.gameMode.useItemOn(player, level, card, InteractionHand.MAIN_HAND, hit).consumesAction()
                && !(SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_CORNER.get()) != null), "Main-hand station preview selected a corner");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, card);
        for (var pos : List.of(start, start.east())) {
            hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
            h.assertTrue(!player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit).consumesAction()
                    && player.gameMode.useItemOn(player, level, card, InteractionHand.OFF_HAND, hit).consumesAction(),
                    "Device intercepted offhand corner selection");
        }
        h.assertTrue(player.containerMenu == player.inventoryMenu
                && GlobalPos.of(level.dimension(), start).equals(SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_CORNER.get()))
                && GlobalPos.of(level.dimension(), start.east()).equals(SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_END.get())),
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
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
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
        MinecraftForge.EVENT_BUS.addListener(deny);
        try {
            for (var pair : List.of(door, bed)) {
                denied.clear();
                h.assertTrue(!RecordedPlacement.placePair(level, pair, p, actor) && denied.equals(pair.keySet())
                        && pair.keySet().stream().allMatch(level::isEmptyBlock) && level.getBlockEntity(p) == null
                        && level.getBlockEntity(p.east()) == null, "Incomplete event or rollback for " + pair);
            }
        } finally {
            MinecraftForge.EVENT_BUS.unregister(deny);
        }
        h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Canceled pair dropped an item");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void specialMaterialsRespectQuantitiesBucketsAndPermanentSupport(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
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
            stack.setHoverName(Component.literal("Keep"));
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
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), record);
        var registries = h.getLevel().registryAccess();
        be.inventory().setStackInSlot(0, ItemStack.of(card.save(new net.minecraft.nbt.CompoundTag())));
        be.energy().setEnergy(10_000);
        return be;
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 500)
    public static void repairSkipsObstructedDoorAndBedAndFinishesTheNextLayer(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var door = door();
        var bed = bed();
        var be = site(h, new RecordedStructure(5, 2, 1, Direction.SOUTH, Map.of(
                BlockPos.ZERO, door, BlockPos.ZERO.above(), door.cycle(DoorBlock.HALF),
                BlockPos.ZERO.east(), bed, BlockPos.ZERO.east(2), bed.cycle(BedBlock.PART),
                BlockPos.ZERO.east(4).above(), Blocks.GLASS.defaultBlockState())));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0));
        var level = h.getLevel();
        var p = plan.controller;
        level.setBlockAndUpdate(p.above(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(p.east(2), Blocks.BRICKS.defaultBlockState());
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        h.assertTrue(!plan.available(level, p) && !plan.available(level, p.east())
                && be.selectMode(ConstructionStationBlockEntity.Mode.REPAIR)
                && be.materialReport().stream().allMatch(row -> row.missing() == 0) && be.start(),
                "Repair requested half of a door or bed");
        h.succeedWhen(() -> h.assertTrue(!be.active() && level.getBlockState(p.east(4).above()).is(Blocks.GLASS)
                && level.isEmptyBlock(p) && level.isEmptyBlock(p.east())
                && level.getBlockState(p.above()).is(Blocks.STONE) && level.getBlockState(p.east(2)).is(Blocks.BRICKS),
                "Obstructed pair stopped upper repair or displaced an obstacle"));
    }

    @GameTest(template = "empty")
    public static void fluidPreviewAndPlanRequireAnEnclosedSource(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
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
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(4, 2, 3, Direction.SOUTH, cells));
        var plan = new ConstructionPlan(STATION, Direction.SOUTH, card);
        for (var cell : List.of(p, p.east())) {
            var target = plan.controller.offset(cell);
            h.assertTrue(RecordedPlacement.manual(cell, source, 0, cells::get) && plan.manual(target)
                    && !plan.parts(1).contains(target), "The adjacent cell had no permanent floor");
        }
        cells.put(p.east().below(), stone);
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(4, 2, 3, Direction.SOUTH, cells));
        var closed = new ConstructionPlan(STATION, Direction.SOUTH, card);
        var water = new HashMap<BlockPos, Boolean>();
        for (var cell : List.of(p, p.east())) {
            var target = closed.controller.offset(cell);
            h.assertTrue(!RecordedPlacement.manual(cell, source, 0, cells::get, water) && !closed.manual(target)
                    && closed.parts(1).contains(target), "Scanner and construction disagreed on a sealed pool");
        }
        cells.put(p.east(), Blocks.OAK_STAIRS.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true));
        h.assertFalse(RecordedPlacement.manual(cells, p), "Refused an enclosed waterlogged stair");
        cells.remove(p.east(2));
        h.assertTrue(RecordedPlacement.manual(cells, p) && RecordedPlacement.manual(cells, p.east()),
                "A wet building block concealed an opening at the far edge of the pool");
        cells.put(p.east(2), stone);
        cells.put(p, Blocks.LAVA.defaultBlockState());
        cells.put(p.east(), Blocks.LAVA.defaultBlockState());
        h.assertTrue(RecordedPlacement.manual(cells, p), "Allowed side-by-side lava");
        h.succeed();
    }

    private static RecordedStructure basin(int width, int depth, BlockState first) {
        var cells = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < width; x++) for (int z = 0; z < depth; z++) {
            boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
            cells.put(new BlockPos(x, 0, z), (edge ? Blocks.STONE : Blocks.WATER).defaultBlockState());
        }
        cells.put(new BlockPos(1, 0, 1), first);
        return new RecordedStructure(width, 1, depth, Direction.SOUTH, cells);
    }

    private static ConstructionPlan buildRim(GameTestHelper h, ConstructionStationBlockEntity be) {
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0));
        plan.drawing().forEach((p, state) -> {
            if (state.is(Blocks.STONE)) h.getLevel().setBlockAndUpdate(p, state);
        });
        return plan;
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 600)
    public static void guardFillsFlowingPoolFromShoreWithoutChargingForNaturalSources(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var stair = Blocks.OAK_STAIRS.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true);
        var be = site(h, basin(5, 5, stair));
        var plan = buildRim(h, be);
        var corner = plan.controller.offset(1, 0, 1);
        level.setBlockAndUpdate(corner, Blocks.WATER.defaultBlockState());
        level.setBlockAndUpdate(corner.south(), Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1));
        for (int i = 1; i <= 9; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.WATER_BUCKET));
        be.inventory().setStackInSlot(10, new ItemStack(Items.OAK_STAIRS));
        h.assertTrue(!plan.hasManual() && be.start(), "Could not start a connected pool");
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Pool stalled at " + be.status() + " / " + be.value(5));
            for (var p : plan.drawing().keySet()) h.assertTrue(plan.matches(level, p), "Missing pool cell at " + p);
            int empty = 0, full = 0;
            for (int i = 1; i < be.inventory().getSlots(); i++) {
                var stack = be.inventory().getStackInSlot(i);
                if (stack.is(Items.BUCKET)) empty += stack.getCount();
                if (stack.is(Items.WATER_BUCKET)) full += stack.getCount();
            }
            h.assertTrue(empty > 0 && empty <= 8 && empty + full == 9 && be.inventory().getStackInSlot(10).isEmpty()
                    && be.energy().getEnergyStored() == 10_000 - (empty + 1) * ConstructionStationBlockEntity.COST,
                    "Inconsistent pool charges or refunds: " + empty + " empty, " + full + " full");
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped a pool bucket");
        });
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 600)
    public static void guardBuildsBasinWallsBeforeWaterAndReachesOverDeepWater(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var stone = Blocks.STONE.defaultBlockState();
        var fence = Blocks.OAK_FENCE.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true);
        var cells = new HashMap<BlockPos, BlockState>();
        var water = Blocks.WATER.defaultBlockState();
        var base = basin(5, 5, water);
        base.blocks().forEach((p, state) -> {
            cells.put(p, stone);
            cells.put(p.above(), state);
            cells.put(p.above(2), state);
        });
        cells.put(new BlockPos(2, 2, 2), fence);
        var be = site(h, new RecordedStructure(5, 3, 5, Direction.SOUTH, cells));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0));
        // 下層は完成済み。上層は外周も中央のフェンスもない状態から施工する。
        plan.drawing().forEach((p, state) -> {
            if (p.getY() < plan.low.getY() + 2) level.setBlockAndUpdate(p, state);
        });
        var center = plan.controller.offset(2, 2, 2);
        h.assertTrue(plan.inReach(level, center.south(2), center) && !plan.hasManual(), "Cannot work over a deep pool");
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE, 16));
        be.inventory().setStackInSlot(2, new ItemStack(Blocks.OAK_FENCE));
        for (int i = 3; i <= 11; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.WATER_BUCKET));
        h.assertTrue(be.start(), "Cannot start upper basin");
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Deep pool stalled at " + be.status() + " / " + be.value(5)
                            + " with jobs " + be.placements() + " from " + be.crewOnFloor());
            for (var p : plan.drawing().keySet()) h.assertTrue(plan.matches(level, p), "Missing basin cell " + p);
            for (var p : plan.shore(center)) h.assertTrue(level.getFluidState(p).isEmpty(), "Water leaked through rim");
        });
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 600)
    public static void waterloggedSlabResumesFromDryMaterialWithoutRebuildingIt(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var slab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
        var be = site(h, basin(4, 3, slab.setValue(SlabBlock.WATERLOGGED, true)));
        var plan = buildRim(h, be);
        var pos = plan.controller.offset(1, 0, 1);
        be.inventory().setStackInSlot(1, new ItemStack(Items.OAK_SLAB));
        h.assertTrue(!plan.hasManual() && be.start(), "Wet slab was left to the player");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getBlockState(pos) == slab,
                "Never installed the dry slab: " + be.status())).thenExecute(() -> {
            h.assertTrue(level.isEmptyBlock(pos.east()) && be.pause(), "Filled before the dry pass ended");
        }).thenWaitUntil(() -> h.assertTrue(be.paused(), "Could not pause between passes")).thenExecute(() -> {
            be.load(be.saveWithoutMetadata());
            h.assertTrue(plan.partial(level, pos) && plan.material(level, pos) == Blocks.WATER,
                    "A reload requested another slab instead of a bucket");
            var clearance = new ConstructionClearance();
            clearance.select(level, plan, false);
            h.assertTrue(clearance.size() == 0, "Clearance would mine the installed slab");
            for (int i = 1; i <= 2; i++) be.inventory().setStackInSlot(i, new ItemStack(Items.WATER_BUCKET));
            h.assertTrue(be.resume(), "Could not resume waterlogging");
        }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                "Could not finish mixed pool: " + be.status())).thenExecute(() -> {
            h.assertTrue(plan.matches(level, pos) && plan.matches(level, pos.east())
                    && be.inventory().getStackInSlot(1).is(Items.BUCKET) && be.inventory().getStackInSlot(2).is(Items.BUCKET)
                    && be.energy().getEnergyStored() == 10_000 - 3 * ConstructionStationBlockEntity.COST,
                    "Reload lost the slab, a bucket or the orientation");
        }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void poolRechecksEveryWallAndRollsBackDeniedWaterlogging(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var dry = Blocks.OAK_SLAB.defaultBlockState();
        var be = site(h, basin(4, 3, dry.setValue(SlabBlock.WATERLOGGED, true)));
        var plan = buildRim(h, be);
        var pos = plan.controller.offset(1, 0, 1);
        var pool = plan.pool(pos);
        var actor = TestScope.player(h);
        h.assertTrue(pool != null && !pool.ready(level, plan), "Would flood a missing slab");
        level.setBlockAndUpdate(pos, dry);
        h.assertTrue(pool.ready(level, plan), "A correct dry slab blocked filling");
        level.setBlockAndUpdate(pos.east(2), Blocks.AIR.defaultBlockState());
        h.assertFalse(pool.fill(level, plan, pos, actor), "Did not notice a missing wall");
        level.setBlockAndUpdate(pos.east(2), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.east().below(), SinguloBlocks.CONSTRUCTION_SCAFFOLD.get().defaultBlockState());
        h.assertFalse(pool.fill(level, plan, pos, actor), "Relied on temporary support under the far cell");
        level.setBlockAndUpdate(pos.east().below(), Blocks.STONE.defaultBlockState());
        var denied = new java.util.HashSet<BlockPos>();
        Consumer<BlockEvent.EntityPlaceEvent> reject = event -> {
            if (event.getLevel() != level || !pos.equals(event.getPos())) return;
            denied.add(event.getPos());
            event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(reject);
        try {
            h.assertTrue(!pool.fill(level, plan, pos, actor) && denied.contains(pos)
                    && level.getBlockState(pos) == dry && level.isEmptyBlock(pos.east()), "Canceled water leaked");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(reject);
        }
        h.assertTrue(pool.fill(level, plan, pos, actor) && plan.matches(level, pos)
                && !pool.fill(level, plan, pos, actor), "Applied the same water bucket more than once");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 400)
    public static void guardReturnsExactlyOneEmptyBucketAfterFillingBasin(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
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
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped a bucket");
        });
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 600)
    public static void guardBuildsDoorBedSlabTorchesAndWiringFromActualItems(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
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
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Duplicate charge or material drop");
        });
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 600)
    public static void guardKeepsHopperOutletsThroughRotation(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        // Crafters do not exist in Minecraft 1.20.1. Exercise two horizontal outlets
        // and one vertical outlet through the same saved blueprint and live placement.
        var p = BlockPos.ZERO;
        var down = Blocks.HOPPER.defaultBlockState();
        var east = down.setValue(HopperBlock.FACING, Direction.EAST);
        var north = down.setValue(HopperBlock.FACING, Direction.NORTH);
        for (var state : List.of(east, north, down)) {
            h.assertTrue(RecordedPlacement.placement(state) == state, "Dropped the outlet of " + state);
        }
        h.assertTrue(!RecordedPlacement.matches(east, down) && !RecordedPlacement.matches(east, north),
                "Accepted a hopper facing the wrong way");
        h.assertTrue(RecordedPlacement.matches(east, east.setValue(HopperBlock.ENABLED, false)),
                "Rejected a correctly turned hopper for its redstone state");
        var be = site(h, new RecordedStructure(3, 1, 1, Direction.SOUTH, Map.of(p, east, p.east(), north, p.east(2), down)));
        var card = be.inventory().getStackInSlot(0).copy();
        h.assertFalse(be.transformBlueprint(new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get())),
                "Swapped in a blank blueprint while editing");
        h.assertTrue(ItemStack.isSameItemSameTags(card, be.inventory().getStackInSlot(0)), "Lost the loaded blueprint");
        h.assertTrue(be.transformBlueprint(BlueprintEdit.transform(card, false)), "Could not turn the recorded blueprint");
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0), be.offset());
        h.assertTrue(plan.total == 3 && !plan.hasManual(), "Hopper needs manual placement");
        h.assertTrue(be.inventory().insertItem(1, new ItemStack(Items.HOPPER, 3), false).isEmpty(), "Rejected the materials");
        h.assertTrue(be.start(), "Could not start the turned build");
        h.succeedWhen(() -> {
            var level = h.getLevel();
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Turned build stalled at " + be.status() + " / " + be.value(5));
            var outlets = java.util.EnumSet.noneOf(Direction.class);
            for (var pos : plan.drawing().keySet()) {
                var have = level.getBlockState(pos);
                h.assertTrue(plan.matches(level, pos) && have.is(Blocks.HOPPER), "Wrong part at " + pos + ": " + have);
                outlets.add(have.getValue(HopperBlock.FACING));
            }
            h.assertTrue(outlets.equals(java.util.EnumSet.of(Direction.SOUTH, Direction.EAST, Direction.DOWN)),
                    "Hopper outlets did not turn with the blueprint: " + outlets);
            h.assertTrue(be.energy().getEnergyStored() == 10_000 - 3 * ConstructionStationBlockEntity.COST
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Duplicate charge or material drop");
        });
    }

    @GameTest(template = "empty")
    public static void scannerTurnsAndMirrorsWithItsStructure(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var scanner = SinguloBlocks.CONSTRUCTION_SCANNER.get().defaultBlockState()
                .setValue(ConstructionScannerBlock.FACING, Direction.NORTH);
        h.assertTrue(scanner.rotate(Rotation.CLOCKWISE_90).getValue(ConstructionScannerBlock.FACING) == Direction.EAST
                && scanner.rotate(Rotation.CLOCKWISE_180).getValue(ConstructionScannerBlock.FACING) == Direction.SOUTH
                && scanner.mirror(Mirror.FRONT_BACK).getValue(ConstructionScannerBlock.FACING) == Direction.NORTH
                && scanner.mirror(Mirror.LEFT_RIGHT).getValue(ConstructionScannerBlock.FACING) == Direction.SOUTH,
                "Scanner kept its facing when its structure turned");
        h.succeed();
    }
}
