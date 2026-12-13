package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.Unpooled;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionRecordingGameTests {
    private static final BlockPos SOURCE = new BlockPos(1, 1, 8);
    private static final int ENERGY = 10_000;

    private static ServerPlayer owner(GameTestHelper h, String name) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = TestScope.loggedInPlayer(h, new UUID(0xCE11, h.absolutePos(SOURCE).asLong()), name);
        owner.setGameMode(GameType.SURVIVAL);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(owner, Vec3.atBottomCenterOf(h.absolutePos(SOURCE.south(4))), Direction.NORTH.toYRot(), 0);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
        return owner;
    }

    private static void sneakUse(ServerPlayer owner) {
        owner.setShiftKeyDown(true);
        owner.getMainHandItem().getItem().use(owner.level(), owner, InteractionHand.MAIN_HAND);
        owner.setShiftKeyDown(false);
    }

    private static ConstructionScannerBlockEntity scanner(GameTestHelper h) {
        var at = SOURCE.north();
        h.setBlock(at, SinguloBlocks.CONSTRUCTION_SCANNER.get());
        ConstructionScannerBlockEntity scanner = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, at);
        scanner.energy().setEnergy(ConstructionScannerBlockEntity.CAPACITY);
        return scanner;
    }

    private static void scan(GameTestHelper h, ServerPlayer owner) {
        var machine = scanner(h);
        machine.inventory().setStackInSlot(0, owner.getMainHandItem());
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.assertTrue(machine.start(owner), "Scanner did not accept two corners");
        for (int i = 0; i < RecordedStructure.MAX_SIDE * ConstructionScannerBlockEntity.TICKS_PER_LAYER
                && machine.scanBounds() != null; i++) machine.tick(h.getLevel());
        h.assertTrue(machine.scanBounds() == null, "Scan did not terminate");
        owner.setItemInHand(InteractionHand.MAIN_HAND, machine.inventory().extractItem(0, 1, false));
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void scannerReadsEachLayerAtItsOwnTimeAndResumesFromInstalledCard(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var owner = owner(h, "scan_layers");
        var level = h.getLevel();
        var first = h.absolutePos(SOURCE);
        var card = owner.getMainHandItem();
        var machine = scanner(h);
        h.setBlock(SOURCE, Blocks.STONE);
        h.setBlock(SOURCE.above(), Blocks.OAK_LOG);
        h.setBlock(SOURCE.above(2), Blocks.GLASS);
        ConstructionBlueprintItem.mark(level, owner, card, first);
        ConstructionBlueprintItem.mark(level, owner, card, first.above(2));
        var selected = card.copy();
        h.assertTrue(ConstructionBlueprintItem.recording(card) == null && (SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_END.get()) != null),
                "Corner selection captured a build without a scanner");
        h.assertFalse(machine.start(owner), "Held blueprint bypassed the scanner slot");
        machine.inventory().setStackInSlot(0, card);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.assertTrue(machine.start(owner) && !machine.start(owner), "Busy scanner replaced a job");
        var visible = machine.getUpdateTag();
        h.assertTrue(visible.getBoolean("scanning") && visible.size() == 4 && machine.scanBounds().getYsize() == 3,
                "Wrong bounds or private card data in scanner sync");
        h.startSequence().thenIdle(12).thenExecute(() -> {
            h.assertTrue(machine.scanProgress(0) > 0.3 && machine.scanProgress(0) < 0.5
                    && ItemStack.isSameItemSameTags(card, selected), "Committed a partial scan");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Blocks.STONE));
        }).thenIdle(2).thenExecute(() -> {
            h.assertTrue(machine.busy() && machine.cancel(owner) && machine.scanBounds() == null
                    && ItemStack.matches(card, selected), "Changing hands stopped the job or cancel modified the card");
            machine.load(machine.saveWithFullMetadata());
            h.assertTrue(ItemStack.matches(machine.inventory().getStackInSlot(0), selected) && machine.start(owner),
                    "Scanner did not resume from a saved selection");
        }).thenIdle(12).thenExecute(() -> {
            h.setBlock(SOURCE, Blocks.BRICKS);
            h.setBlock(SOURCE.above(), Blocks.SPRUCE_LOG);
        }).thenWaitUntil(() -> h.assertTrue(machine.scanBounds() == null, "Did not finish all three layers"))
                .thenExecute(() -> {
                    var result = ConstructionBlueprintItem.recording(machine.inventory().getStackInSlot(0));
                    h.assertTrue(result != null && result.blocks().get(BlockPos.ZERO).is(Blocks.STONE)
                            && result.blocks().get(BlockPos.ZERO.above()).is(Blocks.SPRUCE_LOG)
                            && result.blocks().get(BlockPos.ZERO.above(2)).is(Blocks.GLASS)
                            && !machine.getUpdateTag().getBoolean("scanning"),
                            "Scanner used one instantaneous snapshot instead of reading bottom to top");
                }).thenSucceed();
    }

    /** 幅3、高さ4、奥行き2。板の床、窓と柱、横向きの梁、階段と上付きハーフの屋根。 */
    private static void buildOriginal(GameTestHelper h) {
        for (int x = 0; x < 3; x++) {
            var p = SOURCE.east(x);
            h.setBlock(p, Blocks.OAK_PLANKS);
            h.setBlock(p.south(), Blocks.OAK_PLANKS);
            h.setBlock(p.south().above(), x == 1 ? Blocks.GLASS : Blocks.OAK_LOG);
            h.setBlock(p.south().above(2), Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            h.setBlock(p.above(3), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH));
            h.setBlock(p.south().above(3), Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        }
    }

    /** 展示の東屋と同じ5段。3体が同じ盛り土を片付け、隣接チェストの部材だけで床と屋根を埋める。 */
    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 2400)
    public static void crewClearsAndBuildsPavilionFromAdjacentChest(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        buildPavilion(h, false);
    }

    /** 通常整地後の東の現場。上2段の既設部材は未承認なので、その下で屋根も施工する。 */
    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 2400)
    public static void crewBuildsPavilionBelowRemainingTowerRoof(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        buildPavilion(h, true);
    }

    private static void buildPavilion(GameTestHelper h, boolean lowRoof) {
        var level = h.getLevel();
        var owner = owner(h, lowRoof ? "low_pavilion" : "pavilion");
        var workers = List.of(guard(h, owner.getUUID(), new BlockPos(2, 1, 2)),
                guard(h, owner.getUUID(), new BlockPos(2, 1, 5)), guard(h, owner.getUUID(), new BlockPos(2, 1, 8)));
        for (int i = 0; i < workers.size(); i++) {
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(workers.get(i), Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 2 + 3 * i))), 0, 0);
        }
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var p = new BlockPos(x, 0, z);
            boolean end = x == 0 || x == 4;
            blocks.put(p, Blocks.OAK_PLANKS.defaultBlockState());
            if (z == 1 || z == 3 || end && z == 2) {
                if (end || z == 1) {
                    var wall = (end && z != 2 ? Blocks.SPRUCE_LOG : Blocks.LIGHT_BLUE_STAINED_GLASS).defaultBlockState();
                    blocks.put(p.above(), wall);
                    blocks.put(p.above(2), wall);
                }
                blocks.put(p.above(3), Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS,
                        z == 2 ? Direction.Axis.Z : Direction.Axis.X));
            }
            if (end || z == 0 || z == 4) {
                var rise = z == 0 ? Direction.SOUTH : z == 4 ? Direction.NORTH : x == 0 ? Direction.EAST : Direction.WEST;
                blocks.put(p.above(4), Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, rise));
            } else blocks.put(p.above(4), (x == 2 && z == 2 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.DEEPSLATE_TILES).defaultBlockState());
        }
        var card = owner.getMainHandItem().copy();
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(5, 5, 5, Direction.NORTH, blocks));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner.getUUID());
        be.energy().setEnergy(30_000);
        h.setBlock(STATION.east(), Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
        chest.setItem(0, new ItemStack(Blocks.OAK_PLANKS, 25));
        chest.setItem(1, new ItemStack(Blocks.SPRUCE_LOG, 20));
        chest.setItem(2, new ItemStack(Blocks.LIGHT_BLUE_STAINED_GLASS, 11));
        chest.setItem(3, new ItemStack(Blocks.DEEPSLATE_TILE_STAIRS, 16));
        chest.setItem(4, new ItemStack(Blocks.DEEPSLATE_TILES, 8));
        var mound = STATION.south(4);
        h.setBlock(mound, Blocks.STONE);
        h.setBlock(mound.above(), Blocks.DIRT);
        h.setBlock(mound.west(), Blocks.DIRT);
        h.setBlock(mound.north(), Blocks.STONE);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var ceiling = new HashMap<BlockPos, BlockState>();
        if (lowRoof) {
            var controller = be.getBlockPos().south(2).above();
            Blueprints.layout(Blueprints.Kind.COOLING_TOWER, controller, Direction.SOUTH, 7).forEach((p, state) -> {
                if (p.getY() > plan.high.getY() && !state.isAir()) {
                    level.setBlockAndUpdate(p, state);
                    ceiling.put(p, state);
                }
            });
            h.assertTrue(ceiling.size() == 42, "Missing tower roof");
        }
        be.inventory().setStackInSlot(0, card);
        h.assertTrue(plan.total == 80 && be.preview() && be.clearingTargets().size() == 4 && be.start(),
                "Could not start the pavilion with four obstructions");
        h.onEachTick(() -> {
            if (!be.clearingTargets().isEmpty()) {
                h.assertTrue(chest.getItem(0).getCount() == 25, "Floor materials left storage before clearance");
            }
            if (lowRoof && be.layer() == 4) {
                // 予約中の屋根材も実際に設置するまでは外周から1方向以上届くこと。
                for (var target : plan.parts(4)) {
                    if (!level.isEmptyBlock(target)) continue;
                    boolean reachable = false;
                    for (var side : Direction.Plane.HORIZONTAL) {
                        for (int d = 1; d <= ConstructionPlan.ROOF_REACH; d++) {
                            var stand = target.relative(side, d);
                            if (plan.onFloor(stand, 4) && Double.isFinite(ConstructionPlan.standHeight(level, stand))
                                    && plan.inReach(level, stand, target)) reachable = true;
                        }
                    }
                    h.assertTrue(reachable, "Closed the last approach to roof tile " + target);
                }
            }
        });
        h.succeedWhen(() -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    "Pavilion stopped on layer " + be.layer() + " " + be.status() + " " + be.value(5) + " " +
                            workers.stream().map(a -> a.position() + " " + be.instruction(a)).toList());
            ceiling.forEach((p, state) -> h.assertTrue(level.getBlockState(p) == state, "Changed existing roof at " + p));
            h.assertTrue(plan.drawing().keySet().stream().allMatch(p -> plan.matches(level, p))
                    && level.isEmptyBlock(h.absolutePos(mound.above())), "Incomplete pavilion or debris left inside");
            h.assertTrue(be.energy().getEnergyStored() == 30_000 - 84 * 200, "Unexpected energy consumption");
            for (int i = 1; i < be.inventory().getSlots(); i++) {
                h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Deposited cleared blocks in the station");
            }
            var recovered = new HashMap<Block, Integer>();
            for (int i = 0; i < chest.getContainerSize(); i++) {
                ItemStack stack = chest.getItem(i);
                if (!stack.isEmpty()) recovered.merge(Block.byItem(stack.getItem()), stack.getCount(), Integer::sum);
            }
            h.assertTrue(recovered.equals(java.util.Map.of(Blocks.DIRT, 2, Blocks.STONE, 2))
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Incorrect recovered materials");
        });
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 800)
    public static void guardsRebuildRecordedShelterWithRotatedRoofAndBeam(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var owner = owner(h, "record_copy");
        buildOriginal(h);
        var card = owner.getMainHandItem();
        var first = h.absolutePos(SOURCE);
        ConstructionBlueprintItem.mark(level, owner, card, first);
        owner.setYRot(Direction.EAST.toYRot());
        ConstructionBlueprintItem.mark(level, owner, card, first.offset(2, 3, 1));
        scan(h, owner);
        var saved = ConstructionBlueprintItem.recording(card);
        h.assertTrue(saved != null && saved.back() == Direction.NORTH && saved.width() == 3 && saved.height() == 4
                && saved.depth() == 2 && saved.blocks().size() == 18 && !(SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_CORNER.get()) != null),
                "The capture lost the first facing, included air or left an incomplete selection");
        sneakUse(owner);
        h.assertTrue(ConstructionBlueprintItem.turns(card) == 1, "Sneak-use did not rotate the build");
        var copy = ItemStack.of(card.save(new net.minecraft.nbt.CompoundTag()));
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.assertTrue(saved.equals(ConstructionBlueprintItem.recording(copy)), "Blueprint changed during save and reload");

        var worker = guard(h, owner.getUUID());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner.getUUID());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, copy);
        // 北から南への180度と手動の90度で、原本の東は北、南は東を向く。
        var origin = be.getBlockPos().south(4);
        var existing = origin.north();
        var spare = origin.above();
        var stair = origin.north(2).above(3);
        var beam = origin.east().above(2);
        var slab = origin.east().above(3);
        h.assertTrue(plan.recorded() && plan.drawing().size() == 18 && !plan.drawing().containsKey(spare)
                && Blocks.OAK_PLANKS.defaultBlockState().equals(plan.part(existing))
                && Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST).equals(plan.part(stair))
                && Blocks.OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z).equals(plan.part(beam))
                && Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP).equals(plan.part(slab)),
                "Rotated preview lost block positions, stair facing, log axis or slab half");
        level.setBlock(existing, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(spare, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        var inventory = be.inventory();
        inventory.setStackInSlot(0, copy);
        inventory.setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS, 5));
        inventory.setStackInSlot(2, new ItemStack(Blocks.OAK_LOG, 5));
        inventory.setStackInSlot(3, new ItemStack(Blocks.GLASS));
        inventory.setStackInSlot(4, new ItemStack(Blocks.OAK_STAIRS, 3));
        inventory.setStackInSlot(5, new ItemStack(Blocks.OAK_SLAB, 3));
        be.energy().receiveEnergy(ENERGY, false);
        h.assertTrue(be.toggleClearance() && !be.clearanceEnabled() && be.start(), "Could not start without clearing");
        var observed = new Object() { boolean carrying; };
        h.onEachTick(() -> {
            observed.carrying |= be.getBlockPos().equals(worker.constructionStation()) && !worker.constructionCargo().isEmpty();
            h.assertTrue(level.getBlockState(existing).is(Blocks.OAK_PLANKS) && level.getBlockState(spare).is(Blocks.GOLD_BLOCK),
                    "Damaged an existing part or a block outside the drawing with clearing off");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                "Stopped at layer " + be.layer() + " " + be.status() + ", done " + be.value(5) + ", guard " + worker.position()
                        + ", job " + be.instruction(worker))).thenExecute(() -> {
            h.assertTrue(observed.carrying && worker.constructionStation() == null, "No material handover or guard release");
            for (var pos : plan.drawing().keySet()) h.assertTrue(plan.matches(level, pos), "Wrong rebuilt state at " + pos);
            for (var e : saved.blocks().entrySet()) {
                h.assertTrue(RecordedStructure.matches(e.getValue(), level.getBlockState(first.offset(e.getKey()))),
                        "Changed the original at " + e.getKey());
            }
            for (int i = 1; i < inventory.getSlots(); i++) h.assertTrue(inventory.getStackInSlot(i).isEmpty(), "Unused materials");
            h.assertTrue(be.energy().getEnergyStored() == ENERGY - 17 * ConstructionStationBlockEntity.COST,
                    "Charged for the existing plank or missing placement");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped building parts");
            h.assertTrue(saved.equals(ConstructionBlueprintItem.recording(inventory.getStackInSlot(0))), "Consumed the blueprint");
            h.assertTrue(be.value(5) == plan.total && be.value(6) == plan.total, "Wrong progress before reload");
            be.load(be.saveWithoutMetadata());
        }).thenWaitUntil(() -> h.assertTrue(!be.active() && be.status() == ConstructionStationBlockEntity.Status.FINISHED
                && be.value(5) == plan.total && be.value(6) == plan.total, "Completed progress was lost on reload"))
                .thenExecute(() -> {
                    h.assertTrue(plan.drawing().keySet().stream().allMatch(pos -> plan.matches(level, pos))
                            && be.energy().getEnergyStored() == ENERGY - 17 * ConstructionStationBlockEntity.COST,
                            "Loading finished progress changed the world or energy");
                    for (int i = 1; i < inventory.getSlots(); i++) {
                        h.assertTrue(inventory.getStackInSlot(i).isEmpty(), "Reload duplicated materials");
                    }
                    level.setBlockAndUpdate(stair, Blocks.AIR.defaultBlockState());
                    be.load(be.saveWithoutMetadata());
                }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED
                        && be.value(5) == plan.total - 1 && be.value(6) == plan.total && level.isEmptyBlock(stair),
                        "Reload counted the removed stair as present")).thenExecute(() ->
                        level.setBlockAndUpdate(stair, plan.part(stair))).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void scannerCapturesMixedMaterialsWithoutExposingStorage(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var owner = owner(h, "scan_all");
        var level = h.getLevel();
        var card = owner.getMainHandItem();
        var first = h.absolutePos(SOURCE);
        h.setBlock(SOURCE, Blocks.CHEST);
        ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, SOURCE);
        chest.setItem(0, new ItemStack(Blocks.EMERALD_BLOCK, 17));
        h.setBlock(SOURCE.east(), SinguloBlocks.STRANGE_MATTER_COLLECTOR.get());
        h.setBlock(SOURCE.east(2), Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE));
        h.setBlock(SOURCE.east(3), Blocks.BEDROCK);
        h.setBlock(SOURCE.east(4), Blocks.WATER);
        ConstructionBlueprintItem.mark(level, owner, card, first.east(4));
        ConstructionBlueprintItem.mark(level, owner, card, first);
        scan(h, owner);
        var saved = ConstructionBlueprintItem.recording(card);
        h.assertTrue(saved != null && saved.blocks().size() == 5 && !(SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_END.get()) != null),
                "A special block stopped the scan or vanished from the blueprint");
        for (int x = 0; x < 5; x++) {
            h.assertTrue(saved.blocks().get(BlockPos.ZERO.east(x)) == level.getBlockState(first.east(x)),
                    "Did not preserve the state at " + x);
        }
        var registries = level.registryAccess();
        var restored = ItemStack.of(card.save(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(saved.equals(ConstructionBlueprintItem.recording(restored)) && chest.getItem(0).getCount() == 17,
                "Saving changed the scan or original container");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_recording", timeoutTicks = 400)
    public static void guardsRebuildEmptyStorageAndLeaveManualCellsForFinishing(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var owner = owner(h, "scan_storage");
        var card = owner.getMainHandItem();
        var slab = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.WATERLOGGED, true);
        var furnace = Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.FurnaceBlock.LIT, true);
        ConstructionBlueprintItem.complete(owner, card, new RecordedStructure(3, 1, 1, Direction.SOUTH,
                java.util.Map.of(BlockPos.ZERO, Blocks.CHEST.defaultBlockState(), BlockPos.ZERO.east(), furnace,
                        BlockPos.ZERO.east(2), slab)));
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        guard(h, owner.getUUID());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner.getUUID());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var manual = plan.controller.east(2);
        h.assertTrue(plan.drawing().size() == 3 && plan.total == 2 && plan.manual(manual), "Wrong work order");
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.CHEST));
        be.inventory().setStackInSlot(2, new ItemStack(Blocks.FURNACE));
        be.inventory().setStackInSlot(3, new ItemStack(Blocks.OAK_SLAB));
        be.energy().receiveEnergy(ENERGY, false);
        h.assertTrue(be.start(), "A manual part blocked the automatic work");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.MANUAL,
                "Did not return after completing the automatic work: " + be.status())).thenExecute(() -> {
            h.assertTrue(level.getBlockEntity(plan.controller) instanceof ChestBlockEntity chest && chest.isEmpty()
                    && level.getBlockState(plan.controller.east()) == Blocks.FURNACE.defaultBlockState(),
                    "Did not place a fresh chest and unlit furnace");
            h.assertTrue(level.isEmptyBlock(manual) && be.inventory().getStackInSlot(3).getCount() == 1
                    && be.energy().getEnergyStored() == ENERGY - 2 * ConstructionStationBlockEntity.COST,
                    "Charged for or duplicated a waterlogged slab");
            level.setBlockAndUpdate(manual, slab);
        }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                "Finishing the remaining cell did not complete the plan")).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void recordedFluidNeverRequestsAirOrClearsItsCell(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var owner = owner(h, "manual_fluid");
        var card = owner.getMainHandItem();
        ConstructionBlueprintItem.complete(owner, card, new RecordedStructure(1, 1, 1, Direction.SOUTH,
                java.util.Map.of(BlockPos.ZERO, Blocks.WATER.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 1))));
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner.getUUID());
        be.inventory().setStackInSlot(0, card);
        var at = STATION.south(2);
        h.setBlock(at, Blocks.DIRT);
        be.tick(h.getLevel());
        h.assertTrue(be.preview() && be.clearanceEnabled() && be.clearingTargets().isEmpty() && !be.start()
                && be.status() == ConstructionStationBlockEntity.Status.MANUAL && be.value(6) == 0 && be.value(14) == 0
                && be.value(ConstructionMenu.MANUAL_BLOCK) == net.minecraft.core.registries.BuiltInRegistries.BLOCK.getId(Blocks.WATER)
                && h.getBlockState(at).is(Blocks.DIRT), "A fluid started work, requested an item or allowed clearing its cell");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_recording")
    public static void rejectedSelectionKeepsRecordedBuildAndRotation(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var owner = owner(h, "record_keep");
        var card = owner.getMainHandItem();
        var first = h.absolutePos(SOURCE);
        h.setBlock(SOURCE, Blocks.STONE);
        h.setBlock(SOURCE.east(), Blocks.OAK_PLANKS);
        ConstructionBlueprintItem.mark(level, owner, card, first.east());
        ConstructionBlueprintItem.mark(level, owner, card, first);
        scan(h, owner);
        sneakUse(owner);
        var original = card.copy();
        var saved = ConstructionBlueprintItem.recording(card);
        h.assertTrue(saved != null && saved.blocks().size() == 2 && ConstructionBlueprintItem.turns(card) == 1,
                "Failed to record in reverse corner order");
        var buf = new net.minecraft.network.FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeItem(card);
            h.assertTrue(saved.equals(ConstructionBlueprintItem.recording(buf.readItem())), "Sync lost the recorded palette");
        } finally {
            buf.release();
        }
        ConstructionBlueprintItem.mark(level, owner, card, first.above());
        ConstructionBlueprintItem.mark(level, owner, card, first.above().east(2));
        scan(h, owner);
        h.assertTrue((SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_CORNER.get()) != null) && saved.equals(ConstructionBlueprintItem.recording(card))
                && ConstructionBlueprintItem.turns(card) == 1, "An empty capture replaced the original");
        sneakUse(owner);
        h.assertTrue(ItemStack.isSameItemSameTags(original, card), "Cancel lost the recorded design or rotation");
        owner.getMainHandItem().getItem().use(level, owner, InteractionHand.MAIN_HAND);
        h.assertTrue(ItemStack.matches(original, card), "Air use changed a recording into a machine");
        var kind = io.github.genichimaruo.singulo.multiblock.Blueprints.Kind.COOLING_TOWER;
        ConstructionBlueprintItem.design(card, kind, kind.defaultSize());
        card.getItem().use(level, owner, InteractionHand.MAIN_HAND);
        h.assertTrue(saved.equals(ConstructionBlueprintItem.recording(card)), "Could not restore the saved build");
        h.succeed();
    }
}
