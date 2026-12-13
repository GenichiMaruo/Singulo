package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.multiblock.AcceleratorControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.AcceleratorPartBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** 最大のリングをアンドロイド3体で組み立てて形成判定まで確認する。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionAcceleratorGameTests {
    @GameTest(template = "huge", batch = "construction_accelerator", timeoutTicks = 400)
    public static void lastTubeDoesNotFinishAnAcceleratorWithTwoControllers(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var level = h.getLevel();
        var station = ConstructionWorkerGameTests.STATION;
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0xACC2, be.getBlockPos().asLong());
        be.setOwner(owner);
        guard(h, owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        ConstructionBlueprintItem.design(card, Blueprints.Kind.PARTICLE_ACCELERATOR, 8);
        be.inventory().setStackInSlot(0, card);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var tube = SinguloBlocks.ACCELERATOR_TUBE.get();
        var gap = plan.parts(0).stream().filter(p -> plan.part(p).is(tube)).findFirst().orElseThrow();
        for (var p : plan.parts(0)) if (!p.equals(gap)) level.setBlockAndUpdate(p, plan.part(p));
        var extra = plan.controller.relative(plan.machineBack, plan.size + 1);
        level.setBlockAndUpdate(extra, plan.part(plan.controller));
        be.inventory().setStackInSlot(1, new ItemStack(tube));
        be.energy().setEnergy(ConstructionStationBlockEntity.COST);
        h.assertTrue(!be.start() && be.status() == ConstructionStationBlockEntity.Status.BLOCKED
                && !be.active() && !be.inventory().getStackInSlot(1).isEmpty() && level.isEmptyBlock(gap),
                "Started an incomplete ring already touching a second controller");
        h.assertTrue(be.selectMode(ConstructionStationBlockEntity.Mode.REPAIR) && !be.start(),
                "Repair ignored a second controller");
        level.setBlockAndUpdate(extra, Blocks.AIR.defaultBlockState());
        h.assertTrue(be.selectMode(ConstructionStationBlockEntity.Mode.BUILD) && be.start(), "Blocked a valid partial ring");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(level.getBlockState(gap).is(tube) && be.active(),
                "Did not close the ring")).thenExecute(() -> {
            level.setBlockAndUpdate(extra, plan.part(plan.controller));
            h.assertTrue(Structures.findRing(level, plan.controller) == 0, "Second controller did not break the ring");
        }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.BLOCKED,
                "Reported completion despite a conflicting controller added during return"))
                .thenExecute(() -> level.setBlockAndUpdate(extra, Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED
                        && Structures.findRing(level, plan.controller) == 8 && be.energy().getEnergyStored() == 0,
                        "Did not finish the valid ring after removing the conflict")).thenSucceed();
    }

    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 2200)
    public static void crewCompletesMaximumRing(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        build(h, false);
    }

    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 1200)
    public static void crewResumesLastTwentyFivePartsAfterReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        build(h, true);
    }

    /** 旧版で完成済みのリング内に3体が残ったセーブ。最後の帰還には追加の電力を要しない。 */
    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 1000)
    public static void elevatedRingReturnsTrappedCrewOverCompletedTrackAfterReload(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        elevatedReturn(h, 3, false);
    }

    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 1000)
    public static void eightGuardsDescendTheSameNarrowStaircaseToSeparateExits(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        elevatedReturn(h, 8, false);
    }

    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 1000)
    public static void crewWaitsOnTheReturnDeckUntilTheMissingStairIsRestored(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        elevatedReturn(h, 4, true);
    }

    private static void elevatedReturn(GameTestHelper h, int count, boolean brokenStair) {
        var level = h.getLevel();
        var station = new BlockPos(20, 3, 37);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 39, 0, 41)) h.setBlock(p, Blocks.STONE);
        for (int i = 0; i < (brokenStair ? 2 : 3); i++) h.setBlock(station.east().south(i).below(2), Blocks.STONE);
        h.setBlock(station.east().below(), Blocks.STONE);
        h.setBlock(station.west(), Blocks.CHEST);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.SOUTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0xACCF, be.getBlockPos().asLong());
        be.setOwner(owner);
        while (be.crewLimit() < count) h.assertTrue(be.changeCrewLimit(1), "Could not raise crew limit");
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        ConstructionBlueprintItem.design(card, Blueprints.Kind.PARTICLE_ACCELERATOR, 32);
        be.inventory().setStackInSlot(0, card);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.NORTH, card);
        for (var p : plan.parts(0)) level.setBlockAndUpdate(p, plan.part(p));
        h.assertTrue(be.start() && be.energy().getEnergyStored() == 0, "Cannot prepare the unpowered return");
        for (var p : plan.floor(-1)) {
            h.assertTrue(be.layScaffold(level, p.immutable(), false), "Could not restore old foundation at " + p);
        }
        // 正面の足場は石に置き換えられたが、旧セーブでは座標だけが自前の床として残っている。
        var replaced = plan.approach.below();
        h.assertTrue(be.layScaffold(level, replaced, false), "Could not prepare the approach scaffold");
        level.setBlockAndUpdate(replaced, Blocks.STONE.defaultBlockState());
        var crew = new ArrayList<RuinAndroid>();
        var ids = new ListTag();
        for (int i = 0; i < count; i++) {
            var cell = station.offset(i % 2 == 0 ? -15 : 14, 0, -4 - (i / 2) * 4);
            var worker = guard(h, owner, new BlockPos(10 + i, 1, 40));
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(cell)), 0, 0);
            h.assertTrue(worker.assignConstruction(be.getBlockPos()), "Could not assign the returning crew");
            ids.add(NbtUtils.createUUID(worker.getUUID()));
            crew.add(worker);
        }
        var registries = level.registryAccess();
        var saved = be.saveWithoutMetadata();
        h.assertTrue(java.util.Arrays.stream(saved.getLongArray("floor")).anyMatch(p -> p == replaced.asLong()),
                "Old save is missing the replaced scaffold position");
        saved.put("crew", ids);
        if (count == 3) saved.remove("crewLimit"); // 旧版の保存形式
        saved.putBoolean("transitioning", true);
        be.load(saved);
        for (var worker : crew) worker.load(worker.saveWithoutId(new CompoundTag()));

        var returned = new BitSet();
        h.onEachTick(() -> {
            for (int i = 0; i < crew.size(); i++) {
                var worker = crew.get(i);
                if (worker.blockPosition().equals(plan.shaft) && worker.getY() <= plan.shaft.getY() + 0.1) returned.set(i);
            }
        });
        var scaffold = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        var sequence = h.startSequence();
        sequence.thenWaitUntil(() -> {
            h.assertTrue(crew.stream().allMatch(a -> a.getY() >= plan.controller.getY() + 1 - 0.001),
                    "Crew did not rise above the completed ring " + be.status());
            for (var p : plan.floor(0)) {
                if (!plan.drawing().containsKey(p)) h.assertTrue(be.ownsFloor(p) && level.getBlockState(p).is(scaffold),
                        "No return deck at " + p);
            }
        });
        if (brokenStair) {
            sequence.thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.BLOCKED,
                    "Did not warn about missing exit space")).thenIdle(20).thenExecute(() -> {
                h.assertTrue(be.active() && be.ownsFloor(plan.low) && returned.cardinality() == 1
                        && crew.stream().allMatch(a -> be.getBlockPos().equals(a.constructionStation())),
                        "Builders crowded the shaft or lost the return deck");
                h.setBlock(station.east().south(2).below(2), Blocks.STONE);
            });
        }
        // 最初の担当解除と同じtickに判定し、自由行動で散らばるまで待たない。
        sequence.thenWaitUntil(() -> h.assertTrue(crew.stream().anyMatch(a -> a.constructionStation() == null),
                "Return stalled " + be.status() + " " + crew.stream().map(a -> a.position() + " " + be.instruction(a)).toList()));
        sequence.thenExecute(() -> {
            var exits = crew.stream().map(RuinAndroid::blockPosition).distinct().toList();
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.FINISHED && returned.cardinality() == count
                    && crew.stream().allMatch(a -> a.constructionStation() == null && !a.floating())
                    && exits.size() == count && exits.stream().allMatch(p -> !plan.onFloor(p.atY(plan.controller.getY()), 0)
                            && level.getBlockState(p.below()).is(Blocks.STONE)),
                    "Crew did not reach separate safe cells " + returned + " " + crew.stream().map(RuinAndroid::position).toList());
            h.assertTrue(level.getBlockState(replaced).is(Blocks.STONE) && level.getBlockState(plan.approach.south().below(2)).is(Blocks.STONE)
                    && h.getBlockState(station.west()).is(Blocks.CHEST), "Return damaged the steps or the chest");
            h.assertTrue(be.energy().getEnergyStored() == 0 && Blueprints.formedSize(level, plan.controller, plan.kind) == 32,
                    "Return consumed power or broke the ring");
            for (var p : BlockPos.betweenClosed(plan.low.below(), plan.high)) {
                h.assertTrue(plan.drawing().containsKey(p) ? plan.matches(level, p) : level.isEmptyBlock(p),
                        "Changed part or leftover floor at " + p);
            }
        }).thenSucceed();
    }

    private static void build(GameTestHelper h, boolean resume) {
        var level = h.getLevel();
        var station = new BlockPos(20, 1, 37);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 39, 0, 41)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.SOUTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station);
        var owner = new UUID(0xACCE, be.getBlockPos().asLong());
        be.setOwner(owner);
        var crew = new ArrayList<RuinAndroid>();
        for (int i = -1; i <= 1; i++) {
            var worker = guard(h, owner, station.offset(i, 0, 2));
            io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(station.offset(i, 0, 1))), 0, 0);
            crew.add(worker);
        }

        // 保存済みの最大プリセットは一辺の実寸ではなく、8・16・32の選択番号を持つ。
        var kind = Blueprints.Kind.PARTICLE_ACCELERATOR;
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), kind.id());
        SinguloComponents.set(card, SinguloComponents.HOLO_SIZE.get(), 2);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.NORTH, card);
        h.assertTrue(plan.size == 32 && plan.total == 125 && plan.controller.equals(be.getBlockPos().north(2))
                && io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h).contains(plan.low.getCenter()) && io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h).contains(plan.high.getCenter()),
                "Maximum blueprint has the wrong dimensions or placement");
        var stock = be.inventory();
        h.assertTrue(stock.insertItem(0, card.copy(), false).isEmpty(), "Blueprint rejected");
        ChestBlockEntity chest;
        if (resume) {
            // 奥の辺は西端の2個と東端の5個が設置済み。残りは加速管19個と収束磁石6個。
            for (var p : plan.parts(0)) {
                int x = p.getX() - plan.controller.getX();
                if (p.getZ() == plan.controller.getZ() - 32 && x >= -14 && x <= 10) continue;
                level.setBlockAndUpdate(p, plan.part(p));
            }
            h.setBlock(station.west(), Blocks.CHEST);
            chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, station.west());
        } else {
            chest = null;
            h.assertTrue(stock.insertItem(1, new ItemStack(Blueprints.controllerBlock(kind)), false).isEmpty()
                    && stock.insertItem(2, new ItemStack(SinguloBlocks.FOCUSING_MAGNET.get(), 34), false).isEmpty()
                    && stock.insertItem(3, new ItemStack(SinguloBlocks.ACCELERATOR_TUBE.get(), 64), false).isEmpty()
                    && stock.insertItem(4, new ItemStack(SinguloBlocks.ACCELERATOR_TUBE.get(), 26), false).isEmpty(),
                    "Maximum ring materials did not fit");
        }
        be.energy().receiveEnergy(32_000, false);
        h.assertTrue(be.start(), "Failed to start construction");
        // 完成形だけでは、途中で1マスおきに置いて戻る動きは検出できない。
        var targets = new BlockPos[crew.size()];
        var previous = new BlockPos[crew.size()];
        var counts = new int[crew.size()];
        if (!resume) h.onEachTick(() -> {
            for (int i = 0; i < crew.size(); i++) {
                var target = targets[i];
                if (target != null && plan.matches(level, target)) {
                    h.assertTrue(previous[i] == null || previous[i].distManhattan(target) == 1,
                            "Skipped a track cell " + previous[i] + " -> " + target);
                    previous[i] = target;
                    counts[i]++;
                }
                var step = be.instruction(crew.get(i));
                targets[i] = step != null && step.action() == ConstructionStationBlockEntity.Action.PLACE
                        ? step.target() : null;
            }
        });
        var sequence = h.startSequence();
        if (chest != null) {
            sequence.thenWaitUntil(() -> h.assertTrue(be.value(4) == 3 && be.value(5) == 100,
                    "Crew did not recognize the 100 existing parts")).thenExecute(() -> {
                var worker = crew.get(0);
                var tubes = new ItemStack(SinguloBlocks.ACCELERATOR_TUBE.get(), 7);
                h.assertTrue(worker.loadConstruction(List.of(tubes.copy())), "Could not preload the seven tubes");
                chest.setItem(0, tubes.copyWithCount(12));
                chest.setItem(1, new ItemStack(SinguloBlocks.FOCUSING_MAGNET.get(), 6));
                var registries = level.registryAccess();
                be.load(be.saveWithoutMetadata());
                for (var a : crew) a.load(a.saveWithoutId(new CompoundTag()));
                var cargo = worker.constructionCargo();
                h.assertTrue(cargo.size() == 1 && ItemStack.matches(cargo.get(0), tubes), "The seven tubes did not survive reload");
            });
        }
        sequence.thenWaitUntil(() -> {
            var far = crew.stream().filter(a -> a.constructionStation() != null
                    && a.blockPosition().getZ() < be.getBlockPos().getZ() - 24).findFirst();
            h.assertTrue(far.isPresent() && be.candidates().contains(far.get()), "No assigned worker beyond 24 blocks in roster");
        }).thenWaitUntil(() -> {
            if (be.status() != ConstructionStationBlockEntity.Status.FINISHED) {
                h.fail("Maximum ring stalled at " + be.value(5) + "/125 " + be.status() + " "
                        + crew.stream().map(a -> a.blockPosition() + " " + be.instruction(a) + " " + a.constructionCargo()).toList());
            }
            h.assertTrue(plan.parts(0).stream().allMatch(p -> plan.matches(level, p))
                    && Blueprints.formedSize(level, plan.controller, kind) == 32, "Ring did not form");
            h.assertTrue(level.getBlockEntity(plan.controller) instanceof AcceleratorControllerBlockEntity machine
                    && machine.structureSize() == 32, "Controller did not recognize the maximum ring");
            for (var p : plan.parts(0)) {
                if (p.equals(plan.controller)) continue;
                h.assertTrue(level.getBlockState(p).getValue(AcceleratorPartBlock.SEGMENT) != AcceleratorPartBlock.Segment.NONE,
                        "Disconnected accelerator track at " + p);
            }
            if (chest != null) h.assertTrue(chest.isEmpty(), "Chest still has parts");
            if (!resume) {
                java.util.Arrays.sort(counts);
                h.assertTrue(java.util.Arrays.equals(counts, new int[]{41, 42, 42}),
                        "Uneven ring work " + java.util.Arrays.toString(counts));
            }
            h.assertTrue(be.energy().getEnergyStored() == 32_000 - (resume ? 25 : 125) * ConstructionStationBlockEntity.COST
                    && ItemStack.matches(stock.getStackInSlot(0), card), "Unexpected power use or blueprint changed");
            for (int i = 1; i < stock.getSlots(); i++) h.assertTrue(stock.getStackInSlot(i).isEmpty(), "Extra parts");
            h.assertTrue(crew.stream().allMatch(a -> a.constructionStation() == null && a.carryEmpty())
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Crew or cargo left behind");
        }).thenSucceed();
    }
}
