package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.ConstructionRemoval.Result;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.machine.SideConfig;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.CoolingTowerControllerBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionPartRemovalGameTests {
    private static final BlockPos STATION = new BlockPos(7, 1, 3), CONTROL = new BlockPos(7, 2, 5);

    private record Site(UUID owner, ConstructionStationBlockEntity station) {
        Result remove(GameTestHelper h, BlockPos pos, BlockState approved) {
            var storage = new ConstructionStorage(h.getLevel(), station.getBlockPos(), owner);
            return ConstructionRemoval.remove(storage, pos, approved, station.inventory(), () -> true);
        }

        void checkOutput(GameTestHelper h, Map<Block, Integer> expected) {
            var actual = new HashMap<Block, Integer>();
            new ConstructionMaterials(station.inventory()).addLocal(actual);
            h.assertTrue(expected.equals(actual), "Wrong recovered components " + actual);
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Dropped loose items");
        }
    }

    private static Site site(GameTestHelper h) {
        var owner = new UUID(0xCA51, h.absolutePos(STATION).asLong());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity station = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        station.setOwner(owner);
        return new Site(owner, station);
    }

    private static Map<BlockPos, BlockState> buildTower(GameTestHelper h) {
        var layout = Blueprints.layout(Blueprints.Kind.COOLING_TOWER, h.absolutePos(CONTROL), Direction.SOUTH, 7);
        layout.forEach((pos, state) -> {
            if (!state.isAir()) h.getLevel().setBlock(pos, state, Block.UPDATE_ALL);
        });
        return layout;
    }

    @GameTest(template = "huge", batch = "construction_parts")
    public static void emptyTowerReturnsEveryApprovedPartAndControllerOnce(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var layout = buildTower(h);
        CoolingTowerControllerBlockEntity tower = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROL);
        var level = h.getLevel();
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(5, 7, 5, Direction.SOUTH, Map.of(
                BlockPos.ZERO, Blocks.STONE.defaultBlockState(), new BlockPos(4, 6, 4), Blocks.STONE.defaultBlockState())));
        var plan = new ConstructionPlan(site.station.getBlockPos(), Direction.SOUTH, card);
        var expected = new HashMap<Block, Integer>();
        for (var state : layout.values()) if (!state.isAir()) expected.merge(state.getBlock(), 1, Integer::sum);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(tower.structureSize() == 7, "Tower did not form"))
                .thenExecute(() -> {
                    var saved = tower.saveWithoutMetadata();
                    h.assertTrue("singulo:cryogenic_cooling_tower/liquid_nitrogen".equals(saved.getString("recipe")),
                            "Missing automatic recipe " + saved);
                    tower.load(saved);
                    var selection = new ConstructionClearance();
                    selection.select(level, plan, false);
                    h.assertTrue(selection.excluded() == 0 && selection.size() == expected.values().stream().mapToInt(i -> i).sum(),
                            "Empty tower parts were excluded " + selection.excluded() + ", " + saved);
                    for (var pos : List.copyOf(selection.positions())) {
                        var state = selection.expected(pos);
                        h.assertTrue(site.remove(h, pos, state) == Result.REMOVED && level.isEmptyBlock(pos),
                                "Could not reclaim " + state + " at " + pos);
                        h.assertTrue(site.remove(h, pos, state) == Result.BLOCKED, "Paid twice for " + pos);
                        selection.remove(pos);
                    }
                    h.assertTrue(selection.size() == 0 && level.isEmptyBlock(h.absolutePos(CONTROL)), "Left the controller behind");
                    site.checkOutput(h, expected);
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_parts")
    public static void runningTowerProtectsItsShellAndController(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var layout = buildTower(h);
        CoolingTowerControllerBlockEntity tower = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROL);
        tower.energy().setEnergy(20_000);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(tower.status() == MachineBlockEntity.Status.RUNNING,
                "Tower did not start " + tower.status())).thenExecute(() -> {
            var casing = layout.entrySet().stream().filter(e -> e.getValue().is(SinguloBlocks.COOLING_TOWER_CASING.get()))
                    .findFirst().orElseThrow().getKey();
            for (var pos : List.of(casing, tower.getBlockPos())) {
                var state = h.getLevel().getBlockState(pos);
                h.assertTrue(site.remove(h, pos, state) == Result.BLOCKED && h.getLevel().getBlockState(pos) == state,
                        "Touched a running tower at " + pos);
            }
            site.checkOutput(h, Map.of());
        }).thenSucceed();
    }

    /** 手前の空の塔と奥の蓄電済みの塔が、角の縦1列を共有する。 */
    @GameTest(template = "huge", batch = "construction_parts")
    public static void sharedTowerRimCannotBeRemovedThroughTheNearerEmptyTower(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var level = h.getLevel();
        buildTower(h);
        var other = CONTROL.east(4).north(4);
        Blueprints.layout(Blueprints.Kind.COOLING_TOWER, h.absolutePos(other), Direction.SOUTH, 7).forEach((p, state) -> {
            if (!state.isAir()) level.setBlockAndUpdate(p, state);
        });
        CoolingTowerControllerBlockEntity near = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROL), far = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, other);
        var rim = h.absolutePos(CONTROL.east(2).above(5));
        var separate = h.absolutePos(CONTROL.west(2).above(5));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(near.structureSize() == 7 && far.structureSize() == 7,
                "Both towers must be formed")).thenExecute(() -> {
            far.energy().setEnergy(500);
            var state = level.getBlockState(rim);
            h.assertTrue(state.is(SinguloBlocks.COOLING_TOWER_RIM.get())
                    && near.getBlockPos().equals(Blueprints.controllerOf(level, rim)), "Wrong shared tower fixture");
            h.assertTrue(!ConstructionRemoval.eligible(level, rim, state)
                    && site.remove(h, rim, state) == Result.BLOCKED && level.getBlockState(rim) == state
                    && far.energy().getEnergyStored() == 500, "Dismantled a shared part of the charged tower");
            h.assertTrue(ConstructionRemoval.eligible(level, separate, level.getBlockState(separate)),
                    "An unrelated rim on the empty tower was blocked");
            site.checkOutput(h, Map.of());
        }).thenSucceed();
    }

    /**
     * どの機械の部品も、コントローラーがありうる範囲を読み込み確認に使う（冷却塔は従来どおり4マス）。
     * 形成済みの圧縮機の枠は保護し、コントローラーがなくなれば持ち主のない部品として回収できる。
     */
    @GameTest(template = "huge", batch = "construction_parts")
    public static void machinePartsNeedTheirWholeControllerRangeLoaded(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        int widest = 0;
        for (var kind : Blueprints.Kind.values()) {
            if (kind == Blueprints.Kind.GENESIS_ENGINE) continue;
            for (int size : kind.sizes()) {
                for (var e : Blueprints.layout(kind, BlockPos.ZERO, Direction.NORTH, size).entrySet()) {
                    var block = e.getValue().getBlock();
                    if (e.getValue().isAir() || Blueprints.kindOf(block) != null) continue;
                    int distance = Math.max(Math.abs(e.getKey().getX()), Math.abs(e.getKey().getZ()));
                    // 持ち主は33マス以内しか探さない。それより遠い部品は読み込まれていても見落とす。
                    h.assertTrue(distance <= 33 && Blueprints.partReach(block) >= distance,
                            kind + " " + block + " needs " + distance + " but checks " + Blueprints.partReach(block));
                    widest = Math.max(widest, distance);
                }
            }
        }
        h.assertTrue(Blueprints.partReach(SinguloBlocks.COOLING_TOWER_CASING.get()) == 4 && widest > 16,
                "Unexpected part reach, widest " + widest);
        var level = h.getLevel();
        var controller = h.absolutePos(CONTROL);
        var layout = Blueprints.layout(Blueprints.Kind.DEGENERATE_COMPACTOR, controller, Direction.SOUTH, 5);
        layout.forEach((pos, state) -> {
            if (!state.isAir()) level.setBlock(pos, state, Block.UPDATE_ALL);
        });
        var frame = layout.entrySet().stream().filter(e -> e.getValue().is(SinguloBlocks.DEGENERATE_COMPACTOR_FRAME.get()))
                .findFirst().orElseThrow().getKey();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(
                Blueprints.formedSize(level, controller, Blueprints.Kind.DEGENERATE_COMPACTOR) > 0, "Compactor did not form"))
                .thenExecute(() -> {
                    var state = level.getBlockState(frame);
                    h.assertTrue(Blueprints.controllersLoaded(level, frame, state.getBlock())
                            && List.of(controller).equals(Blueprints.controllersOf(level, frame))
                            && !ConstructionRemoval.eligible(level, frame, state), "A formed compactor frame was not protected");
                    level.removeBlock(controller, false);
                    h.assertTrue(ConstructionRemoval.eligible(level, frame, state), "A loose compactor frame was not recoverable");
                }).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_parts")
    public static void configuredOrOccupiedTowerControllersAreNeverPacked(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var level = h.getLevel();
        for (int i = 0; i < 8; i++) {
            var at = new BlockPos(3 + i, 2, 7);
            h.setBlock(at, Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER));
            CoolingTowerControllerBlockEntity tower = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, at);
            switch (i) {
                case 0 -> tower.energy().setEnergy(1);
                case 1 -> tower.items().setStackInSlot(0, new ItemStack(Blocks.GLASS));
                case 2 -> tower.forceOutputTankForTest(new FluidStack(SinguloFluids.get("liquid_nitrogen"), 1));
                case 3 -> tower.togglePower();
                case 4 -> tower.toggleMakeFree();
                case 5 -> tower.setSide(0, SideConfig.Face.BOTTOM, SideConfig.NONE, false);
                case 6 -> tower.getPersistentData().putString("extra", "kept");
                case 7 -> {
                    var saved = tower.saveWithoutMetadata();
                    saved.putString("recipe", "singulo:cryogenic_cooling_tower/liquid_nitrogen");
                    saved.putInt("progress", 1);
                    tower.load(saved);
                }
            }
            var before = tower.saveWithoutMetadata();
            h.assertTrue(site.remove(h, tower.getBlockPos(), tower.getBlockState()) == Result.BLOCKED
                            && level.getBlockEntity(tower.getBlockPos()) == tower && before.equals(tower.saveWithoutMetadata()),
                    "Changed non-default controller " + i + ", " + before);
            if (i == 1) tower.items().setStackInSlot(0, ItemStack.EMPTY);
        }
        site.checkOutput(h, Map.of());
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_parts")
    public static void towerIsRecheckedAfterPermissionAndOtherMachinesStayProtected(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        var site = site(h);
        var level = h.getLevel();
        var target = h.absolutePos(CONTROL);
        for (var block : List.of(SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get(),
                SinguloBlocks.MULTIBLOCK_PORT.get(), SinguloBlocks.REACTOR_SHELL.get(),
                Blueprints.controllerBlock(Blueprints.Kind.DEGENERATE_COMPACTOR))) {
            h.setBlock(CONTROL, block);
            h.assertTrue(site.remove(h, target, level.getBlockState(target)) == Result.BLOCKED
                    && level.getBlockState(target).is(block), "Unexpectedly allowed " + block);
        }
        h.setBlock(CONTROL, Blueprints.controllerBlock(Blueprints.Kind.COOLING_TOWER));
        CoolingTowerControllerBlockEntity tower = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROL);
        Consumer<BlockEvent.BreakEvent> fill = event -> {
            if (event.getLevel() == level && event.getPos().equals(target)) tower.items().setStackInSlot(0, new ItemStack(Blocks.STONE));
        };
        MinecraftForge.EVENT_BUS.addListener(fill);
        try {
            h.assertTrue(site.remove(h, target, tower.getBlockState()) == Result.BLOCKED && level.getBlockEntity(target) == tower
                            && tower.items().getStackInSlot(0).is(Blocks.STONE.asItem()), "Missed inventory change during break event");
        } finally {
            MinecraftForge.EVENT_BUS.unregister(fill);
            tower.items().setStackInSlot(0, ItemStack.EMPTY);
        }
        site.checkOutput(h, Map.of());
        h.succeed();
    }
}
