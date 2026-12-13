package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 倉庫からの出庫・返却は実際に歩く作業員に任せ、倉庫・手持ち・設置済みの合計を追う。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionBatchGameTests {
    private static final int ENERGY = 10_000;

    private record Site(ConstructionStationBlockEntity be, ConstructionPlan plan, BarrelBlockEntity barrel,
                        List<RuinAndroid> crew) {
        int placed() {
            return (ENERGY - be.energy().getEnergyStored()) / ConstructionStationBlockEntity.COST;
        }

        void checkStock(GameTestHelper h, Block block, int initial) {
            int built = (int) plan.layers.get(0).stream().filter(pos -> h.getLevel().getBlockState(pos).is(block)).count();
            int stored = barrel.countItem(block.asItem());
            int held = crew.stream().mapToInt(a -> a.inventory().countItem(block.asItem())).sum();
            h.assertTrue(stored + held + built == initial,
                    "Changed stock of " + block + " in storage, hands and world " + stored + "/" + held + "/" + built);
        }

        void checkReturned(GameTestHelper h, int built) {
            h.assertTrue(be.paused() && placed() == built, "Construction continued during pause");
            h.assertTrue(crew.stream().allMatch(a -> a.constructionStation() == null && !a.isWorking()),
                    "Pause did not release the crew");
            h.assertTrue(barrel.countItem(SinguloBlocks.SIMPLE.get("genesis_frame").get().asItem())
                    + barrel.countItem(SinguloBlocks.GENESIS_CORE.get().asItem()) == 9 - built,
                    "Unused materials did not return to the original barrel");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped building parts");
        }
    }

    private static RuinAndroid waitingGuard(GameTestHelper h, UUID owner, BlockPos dock) {
        var worker = guard(h, owner, dock);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(dock.south())), 0, 0);
        return worker;
    }

    private static Site site(GameTestHelper h) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xBA7C, h.absolutePos(STATION).asLong());
        var crew = List.of(waitingGuard(h, owner, HOME), waitingGuard(h, owner, HOME.east()),
                waitingGuard(h, owner, HOME.east(5)));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        h.setBlock(STATION.east(), Blocks.BARREL);
        BarrelBlockEntity barrel = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION.east());
        var frame = SinguloBlocks.SIMPLE.get("genesis_frame").get();
        var core = SinguloBlocks.GENESIS_CORE.get();
        barrel.setItem(0, new ItemStack(frame, 8));
        barrel.setItem(1, new ItemStack(core));
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.energy().receiveEnergy(ENERGY, false);
        h.assertTrue(be.inventory().insertItem(0, card, false).isEmpty(), "Rejected the blueprint");
        var site = new Site(be, plan, barrel, crew);
        h.onEachTick(() -> {
            site.checkStock(h, frame, 8);
            site.checkStock(h, core, 1);
            long built = plan.layers.get(0).stream().filter(p -> plan.matches(h.getLevel(), p)).count();
            h.assertTrue(ENERGY - be.energy().getEnergyStored() == built * ConstructionStationBlockEntity.COST,
                    "Charged for a pickup, return or unplaced part");
        });
        return site;
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 160)
    public static void manualCrewRequiresStartAndRejectsOtherOwners(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        var foreign = waitingGuard(h, new UUID(0xBAD, be.getBlockPos().asLong()), HOME.east(7));
        var unselected = io.github.genichimaruo.singulo.compat.Legacy.last(site.crew);
        var selected = site.crew.subList(0, 2);
        h.onEachTick(() -> h.assertTrue(foreign.constructionStation() == null && unselected.constructionStation() == null,
                "An unselected or foreign guard joined the job"));
        h.startSequence().thenIdle(25).thenExecute(() -> {
            h.assertTrue(!be.active() && site.placed() == 0 && site.crew.stream().noneMatch(RuinAndroid::isWorking)
                    && site.barrel.getItem(0).getCount() == 8 && site.barrel.getItem(1).getCount() == 1,
                    "Inserting the card started construction or removed stock");
            h.assertTrue(be.setAutomatic(false) && !be.start(), "Manual mode started without a selection");
            h.assertTrue(!be.candidates().contains(foreign) && !be.toggleWorker(foreign.getUUID()),
                    "Accepted another owner's guard");
            for (var a : selected) h.assertTrue(be.toggleWorker(a.getUUID()), "Could not select an idle guard");
            h.assertTrue(be.start() && !be.toggleWorker(unselected.getUUID()) && !be.setAutomatic(true),
                    "Failed to start with a fixed manual crew");
        }).thenWaitUntil(() -> h.assertTrue(selected.stream().allMatch(a -> be.getBlockPos().equals(a.constructionStation()))
                && selected.stream().anyMatch(a -> !a.constructionCargo().isEmpty()), "Selected guards did not collect parts"))
                .thenExecute(() -> h.assertTrue(be.pause(), "Could not pause the selected crew"))
                .thenWaitUntil(() -> h.assertTrue(be.paused(), "Manual crew did not finish returning"))
                .thenExecute(() -> site.checkReturned(h, 0)).thenSucceed();
    }

    private static int carried(RuinAndroid worker) {
        return worker.constructionCargo().stream().mapToInt(ItemStack::getCount).sum();
    }

    private static Map<UUID, Map<Block, Integer>> batches(ConstructionZones zones, List<RuinAndroid> crew,
                                                         List<BlockPos> positions, Map<Block, Integer> stock) {
        var loads = new LinkedHashMap<UUID, Map<Block, Integer>>();
        for (var worker : crew) {
            var items = new HashMap<Block, Integer>();
            for (var stack : worker.constructionCargo()) ConstructionMaterials.count(items, stack);
            loads.put(worker.getUUID(), items);
        }
        return zones.divide(zones.uncovered(positions, loads, new HashMap<>(stock)), crew);
    }

    @GameTest(template = "accelerator", batch = "construction_batches")
    public static void ringLoadsMatchConnectedSectionsForEverySizeAndDirection(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var owner = new UUID(0xBA7E, h.absolutePos(STATION).asLong());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var crew = List.of(waitingGuard(h, owner, HOME), waitingGuard(h, owner, HOME.east()),
                waitingGuard(h, owner, HOME.east(5)));
        for (var worker : crew) h.assertTrue(worker.assignConstruction(be.getBlockPos()), "Could not assign crew");
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var center = h.absolutePos(new BlockPos(20, 1, 20));
        for (int side = Structures.RING_MIN_SIDE; side <= Structures.RING_MAX_SIDE; side++) {
            ConstructionBlueprintItem.design(card, Blueprints.Kind.PARTICLE_ACCELERATOR, side);
            for (var back : Direction.Plane.HORIZONTAL) {
                var plan = new ConstructionPlan(center.relative(back.getOpposite(), 18), back, card);
                var stock = new HashMap<Block, Integer>();
                for (var p : plan.parts(0)) stock.merge(plan.part(p).getBlock(), 1, Integer::sum);
                for (int n = 1; n <= crew.size(); n++) {
                    var builders = crew.subList(0, n);
                    var ids = builders.stream().map(RuinAndroid::getUUID).toList();
                    var zones = new ConstructionZones(plan, ids);
                    var loads = batches(zones, builders, plan.parts(0), stock);
                    for (var id : ids) {
                        var section = new HashSet<BlockPos>();
                        var expected = new HashMap<Block, Integer>();
                        for (var p : plan.parts(0)) {
                            if (!zones.owns(id, p)) continue;
                            section.add(p);
                            expected.merge(plan.part(p).getBlock(), 1, Integer::sum);
                        }
                        h.assertTrue(Math.abs(section.size() - plan.total / (double) n) < 1 && expected.equals(loads.get(id)),
                                "Wrong section load for " + side + " " + back + " crew=" + n);
                        var queue = new java.util.ArrayDeque<BlockPos>();
                        queue.add(section.iterator().next());
                        while (!queue.isEmpty()) {
                            var p = queue.removeFirst();
                            if (!section.remove(p)) continue;
                            for (var d : Direction.Plane.HORIZONTAL) queue.addLast(p.relative(d));
                        }
                        h.assertTrue(section.isEmpty(), "Split section for " + side + " " + back + " crew=" + n);
                    }
                }
            }
        }
        crew.forEach(RuinAndroid::clearConstruction);
        h.succeed();
    }

    /** 受取順が変わっても、先に空荷になった機体が他機の色まで持ち出さない。 */
    @GameTest(template = "huge", batch = "construction_batches")
    public static void eachGuardLoadsOnlyItsOwnUnfinishedColors(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var crew = site.crew;
        for (var a : crew) h.assertTrue(a.assignConstruction(site.be.getBlockPos()), "Cannot prepare crew");
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        var colors = List.of(Blocks.BLACK_CONCRETE, Blocks.WHITE_CONCRETE, Blocks.ORANGE_CONCRETE);
        for (int x = 0; x < 9; x++) for (int z = 0; z < 6; z++) {
            blocks.put(new BlockPos(x, 0, z), (z == 0 ? Blocks.CYAN_CONCRETE : colors.get(x / 3)).defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(9, 1, 6, Direction.SOUTH, blocks));
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        var plan = new ConstructionPlan(site.be.getBlockPos(), Direction.SOUTH, card);
        var zones = new ConstructionZones(plan, crew.stream().map(RuinAndroid::getUUID).toList());
        var stock = new HashMap<Block, Integer>();
        for (var p : plan.parts(0)) stock.merge(plan.part(p).getBlock(), 1, Integer::sum);
        var need = zones.uncovered(plan.parts(0), Map.of(), stock);
        var all = zones.divide(need, crew);
        for (var a : crew) {
            var id = a.getUUID();
            var expected = new HashMap<Block, Integer>();
            for (var p : plan.parts(0)) if (zones.owns(id, p)) expected.merge(plan.part(p).getBlock(), 1, Integer::sum);
            h.assertTrue(expected.size() == 2 && expected.equals(all.get(id))
                    && zones.divide(need, List.of(a)).equals(Map.of(id, expected)),
                    "Wrong colors when only one guard could collect " + expected + " / " + all);
        }
        // 先頭機が別の部材を持てなくても、残りの機体の荷は削らない。
        var limited = crew.get(0);
        var slots = limited.carrySlots();
        for (int i = 1; i < slots.length; i++) limited.inventory().setItem(slots[i], new ItemStack(Blocks.DIRT));
        var partial = zones.divide(need, crew);
        h.assertTrue(partial.get(limited.getUUID()).size() == 1 && crew.subList(1, 3).stream()
                .allMatch(a -> all.get(a.getUUID()).equals(partial.get(a.getUUID()))), "One full guard stopped the others");
        for (int i = 1; i < slots.length; i++) limited.inventory().setItem(slots[i], ItemStack.EMPTY);
        crew.forEach(RuinAndroid::clearConstruction);
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_batches")
    public static void lastSlotTakesSupportBeforeTorchAndCompletesPartialDoubleSlab(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var worker = site.crew.get(0);
        var slots = worker.carrySlots();
        for (int i = 1; i < slots.length; i++) worker.inventory().setItem(slots[i], new ItemStack(Blocks.DIRT));
        h.assertTrue(worker.assignConstruction(site.be.getBlockPos()), "Cannot prepare a single free slot");
        var id = worker.getUUID();
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        var support = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        var torch = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, Direction.SOUTH);
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 2, Direction.SOUTH,
                Map.of(BlockPos.ZERO, support, BlockPos.ZERO.south(), torch)));
        var plan = new ConstructionPlan(site.be.getBlockPos(), Direction.SOUTH, card);
        var zones = new ConstructionZones(plan, List.of(id));
        var need = batches(zones, List.of(worker), plan.parts(0), Map.of(Blocks.STONE_SLAB, 2, Blocks.TORCH, 1));
        h.assertTrue(need.equals(Map.of(id, Map.of(Blocks.STONE_SLAB, 2))), "Picked a torch without its wall " + need);
        var slab = new ItemStack(Blocks.STONE_SLAB);
        h.assertTrue(worker.loadConstruction(List.of(slab)), "Cannot simulate partial extraction");
        need = batches(zones, List.of(worker), plan.parts(0), Map.of(Blocks.STONE_SLAB, 1, Blocks.TORCH, 1));
        h.assertTrue(need.equals(Map.of(id, Map.of(Blocks.STONE_SLAB, 1))) && carried(worker) == 1, "Lost partial slab " + need);
        h.assertTrue(worker.takeConstruction(slab), "Cannot clear the test slab");
        worker.clearConstruction();
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 400)
    public static void lastSlotBuildsTheMissingWallBeforeFetchingLava(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0x1A7A, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var slots = worker.carrySlots();
        for (int i = 1; i < slots.length; i++) worker.inventory().setItem(slots[i], new ItemStack(Blocks.DIRT));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var center = new BlockPos(1, 0, 1);
        var layout = new HashMap<BlockPos, BlockState>();
        layout.put(center, Blocks.LAVA.defaultBlockState());
        for (var d : Direction.Plane.HORIZONTAL) layout.put(center.relative(d), Blocks.STONE.defaultBlockState());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(3, 1, 3, Direction.SOUTH, layout));
        var pool = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card).controller.offset(center);
        var level = h.getLevel();
        for (var d : Direction.Plane.HORIZONTAL) {
            if (d != Direction.NORTH) level.setBlockAndUpdate(pool.relative(d), Blocks.STONE.defaultBlockState());
        }
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE));
        be.inventory().setStackInSlot(2, new ItemStack(Items.LAVA_BUCKET));
        be.energy().setEnergy(ENERGY);
        h.assertTrue(be.start(), "Could not start basin");
        h.onEachTick(() -> h.assertTrue(level.getBlockState(pool.north()).is(Blocks.STONE)
                || be.inventory().getStackInSlot(2).is(Items.LAVA_BUCKET), "Fetched lava before wall"));
        h.succeedWhen(() -> h.assertTrue(!be.active() && level.getBlockState(pool).is(Blocks.LAVA)
                && be.energy().getEnergyStored() == ENERGY - 2 * ConstructionSettings.placeFe(), "Basin stalled " + be.status()));
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 360)
    public static void twoPartialSlabLoadsCanFinishOneDoubleSlab(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0x5AB, h.absolutePos(STATION).asLong());
        var crew = List.of(waitingGuard(h, owner, HOME), waitingGuard(h, owner, HOME.east(5)));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, slab)));
        be.inventory().setStackInSlot(0, card);
        be.energy().setEnergy(ENERGY);
        h.assertTrue(be.start(), "Cannot start the slab site");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.value(4) == 2, "Missing crew"))
                .thenExecute(() -> {
                    for (var a : crew) h.assertTrue(a.loadConstruction(List.of(new ItemStack(Blocks.STONE_SLAB))),
                            "Failed to load a single slab");
                }).thenWaitUntil(() -> h.assertTrue(!be.active(), "Slabs still split between workers " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().getBlockState(be.getBlockPos().south(2)) == slab
                            && be.energy().getEnergyStored() == ENERGY - ConstructionStationBlockEntity.COST
                            && crew.stream().allMatch(a -> a.carryEmpty() && a.constructionStation() == null),
                            "Slab transfer lost the placement or its cost");
                    for (int i = 1; i < be.inventory().getSlots(); i++) {
                        h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Duplicated a slab");
                    }
                }).thenSucceed();
    }

    /** 2体は上段のガラスを携行済み。下段の石が届いたら3体が並行して作業できるようにする。 */
    @GameTest(template = "huge", batch = "construction_batches")
    public static void upperCargoDoesNotLeaveOneGuardBuildingTheEntireFirstLayer(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var owner = new UUID(0xBA7D, h.absolutePos(STATION).asLong());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var crew = List.of(waitingGuard(h, owner, HOME), waitingGuard(h, owner, HOME.east()),
                waitingGuard(h, owner, HOME.east(5)));
        for (var worker : crew) h.assertTrue(worker.assignConstruction(be.getBlockPos()), "Could not assign crew");
        for (var worker : crew.subList(0, 2)) {
            h.assertTrue(worker.loadConstruction(List.of(new ItemStack(Blocks.GLASS, 6))), "Could not preload upper layer");
        }
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < 6; x++) {
            blocks.put(new BlockPos(x, 0, 0), Blocks.STONE.defaultBlockState());
            for (int z = 0; z < 3; z++) blocks.put(new BlockPos(x, 1, z), Blocks.GLASS.defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(6, 2, 3, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var zones = new ConstructionZones(plan, crew.stream().map(RuinAndroid::getUUID).toList());
        var positions = new ArrayList<>(plan.parts(0));
        positions.addAll(plan.parts(1));
        var a = crew.get(0).getUUID();
        var b = crew.get(1).getUUID();
        var c = io.github.genichimaruo.singulo.compat.Legacy.last(crew).getUUID();
        var two = Map.of(Blocks.STONE, 2);
        var first = batches(zones, crew, positions, Map.of(Blocks.STONE, 6, Blocks.GLASS, 6));
        h.assertTrue(first.equals(Map.of(a, two, b, two, c, Map.of(Blocks.STONE, 2, Blocks.GLASS, 6))),
                "Expected two stone and six glass blocks per worker including carried parts " + first);
        h.assertTrue(carried(crew.get(0)) == 6 && carried(crew.get(1)) == 6 && carried(io.github.genichimaruo.singulo.compat.Legacy.last(crew)) == 0,
                "Planning modified inventory");

        // 1体だけ受け取った直後に再見積もり。手持ちの石は今の段、ガラスは上段にだけ数える。
        h.assertTrue(crew.get(0).loadConstruction(List.of(new ItemStack(Blocks.STONE, 2))), "Cannot load stones");
        var next = batches(zones, crew, positions, Map.of(Blocks.STONE, 4, Blocks.GLASS, 6));
        h.assertTrue(next.equals(Map.of(b, two, c, Map.of(Blocks.STONE, 2, Blocks.GLASS, 6))),
                "Did not account for the first pickup when recomputing " + next);
        crew.forEach(RuinAndroid::clearConstruction);
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 650)
    public static void singleFreeSlotDoesNotBlockTheMiddleComponent(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        var worker = site.crew.get(0);
        var slots = worker.carrySlots();
        for (int i = 1; i < slots.length; i++) worker.inventory().setItem(slots[i], new ItemStack(Blocks.DIRT));
        h.assertTrue(worker.freeCarry() == 1 && be.setAutomatic(false) && be.toggleWorker(worker.getUUID()) && be.start(),
                "Could not assign a guard with one free slot");
        h.succeedWhen(() -> {
            h.assertTrue(be.layer() == 1 && site.placed() == 9, "Did not switch between frames and core " + be.status()
                    + " " + be.instruction(worker) + " " + worker.constructionCargo());
            h.assertTrue(worker.inventory().countItem(Blocks.DIRT.asItem()) == slots.length - 1, "Used personal slots");
        });
    }

    /** 待機場所は正面の1マスとその下の階段だけ。荷を受け取らない機体が昇降口を塞いだ状態を復元する。 */
    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 400)
    public static void idleGuardVacatesNarrowPortForTheOnlyMaterialsOwner(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var station = new BlockPos(7, 3, 6);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station.west().below(), Blocks.STONE);
        h.setBlock(station.west().north().below(), Blocks.STONE);
        h.setBlock(station.west().north(2).below(2), Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0xAB34, be.getBlockPos().asLong());
        be.setOwner(owner);
        var first = guard(h, owner, HOME);
        var second = guard(h, owner, HOME.east());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, 1, 1, Direction.SOUTH,
                Map.of(BlockPos.ZERO, Blocks.GLASS.defaultBlockState())));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        be.energy().setEnergy(ConstructionStationBlockEntity.COST);
        h.assertTrue(be.start(), "Cannot start");
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(first, Vec3.atBottomCenterOf(plan.approach), 0, 0);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(second, Vec3.atBottomCenterOf(plan.shaft), 0, 0);
        var ids = new ListTag();
        for (var worker : List.of(first, second)) {
            h.assertTrue(worker.assignConstruction(be.getBlockPos()), "Cannot assign worker");
            ids.add(NbtUtils.createUUID(worker.getUUID()));
        }
        var registries = h.getLevel().registryAccess();
        var saved = be.saveWithoutMetadata();
        saved.put("crew", ids);
        be.load(saved);
        h.onEachTick(() -> h.assertFalse(be.status() == ConstructionStationBlockEntity.Status.MISSING,
                "Reported a shortage with the only block in stock"));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                "Port blocked " + be.status() + " " + be.instruction(first) + " " + be.instruction(second)))
                .thenExecute(() -> h.assertTrue(plan.matches(h.getLevel(), plan.controller) && first.carryEmpty()
                        && second.carryEmpty() && !first.blockPosition().equals(second.blockPosition())
                        && be.inventory().getStackInSlot(1).isEmpty(), "Wrong block, cargo or exits")).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 320)
    public static void eligibleGuardAtThePortPicksUpBeforeDistantCrew(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        var ready = io.github.genichimaruo.singulo.compat.Legacy.last(site.crew);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(ready, Vec3.atBottomCenterOf(be.shaft()), 0, 0);
        h.assertTrue(be.start(), "Cannot start the queue");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.crew.stream().anyMatch(a -> carried(a) > 0),
                "No worker received a batch"))
                .thenExecute(() -> {
                    h.assertTrue(carried(ready) > 0 && site.crew.stream().filter(a -> carried(a) > 0).count() == 1,
                            "Moved an eligible worker away from the port to call a distant worker");
                    be.cancel();
                }).thenWaitUntil(() -> h.assertTrue(!be.active() && site.crew.stream().allMatch(a -> a.carryEmpty()),
                        "The first batch was not returned")).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_batches", timeoutTicks = 320)
    public static void queuedWorkersReturnBatchesAndResumeFromTheBarrel(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var be = site.be;
        var crew = site.crew;
        h.assertTrue(be.start(), "Could not start automatic construction");
        class QueueCheck implements Runnable {
            final int[][] together = new int[crew.size()][crew.size()];
            boolean sawQueue;
            int beforePause;

            @Override
            public void run() {
                int picking = 0;
                var waiting = new HashSet<BlockPos>();
                for (int i = 0; i < crew.size(); i++) {
                    var worker = crew.get(i);
                    for (int j = 0; j < i; j++) {
                        var other = crew.get(j);
                        if (worker.isWorking() && other.isWorking() && worker.blockPosition().equals(other.blockPosition())) {
                            h.assertTrue(++together[i][j] < 20, "Builders overlapped for a second at " + worker.blockPosition());
                        } else together[i][j] = 0;
                    }
                    var step = be.instruction(worker);
                    if (step == null) continue;
                    if (step.action() == Action.PICKUP) picking++;
                    if (step.action() == Action.WAIT) h.assertTrue(!step.stand().equals(be.shaft()) && waiting.add(step.stand()),
                            "The queue shared a stand or blocked the handover");
                }
                h.assertTrue(picking <= 1, "Multiple workers were called to collect parts together");
                sawQueue |= picking == 1 && waiting.size() == 2;
            }
        }
        var queue = new QueueCheck();
        h.onEachTick(queue);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(crew.stream().filter(a -> carried(a) > 1).count() >= 2,
                "Two workers never carried separate batches from the barrel")).thenExecute(() -> {
            h.assertTrue(queue.sawQueue, "Did not observe one handover and two distinct waiting spots");
            queue.beforePause = site.placed();
            h.assertTrue(be.pause() && !be.paused() && !be.resume(), "Paused or resumed before workers returned");
        }).thenWaitUntil(() -> h.assertTrue(be.paused(), "The loaded crew did not return"))
                .thenExecute(() -> site.checkReturned(h, queue.beforePause))
                .thenIdle(20).thenExecute(() -> {
                    site.checkReturned(h, queue.beforePause);
                    h.assertTrue(be.resume(), "Could not resume the paused job");
                }).thenWaitUntil(() -> h.assertTrue(site.placed() > queue.beforePause, "No new part was built after resuming"))
                .thenExecute(() -> {
                    queue.beforePause = site.placed();
                    h.assertTrue(be.pause(), "Could not pause after placing a part");
                }).thenWaitUntil(() -> h.assertTrue(be.paused(), "Resumed crew did not return " + be.status() + " "
                        + crew.stream().map(a -> a.position() + " cargo=" + carried(a) + " step=" + be.instruction(a)).toList()))
                .thenExecute(() -> site.checkReturned(h, queue.beforePause)).thenSucceed();
    }
}
