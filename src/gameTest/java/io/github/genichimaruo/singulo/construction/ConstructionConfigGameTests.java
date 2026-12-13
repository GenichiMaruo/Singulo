package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.cargoDrone;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionConfigGameTests {
    private static <T> void set(GameTestHelper h, ForgeConfigSpec.ConfigValue<T> option, T value) {
        var before = option.get();
        TestScope.of(h).defer(() -> option.set(before));
        option.set(value);
    }

    private static ItemStack glass(boolean twoLayers) {
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        var glass = Blocks.GLASS.defaultBlockState();
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(1, twoLayers ? 2 : 1, 1, Direction.SOUTH,
                twoLayers ? Map.of(BlockPos.ZERO, glass, BlockPos.ZERO.above(), glass) : Map.of(BlockPos.ZERO, glass)));
        return card;
    }

    @GameTest(template = "huge", batch = "construction_config_defaults")
    public static void serverLimitsPreserveSavedChoicesAndClearanceConsent(GameTestHelper h) {
        set(h, ServerConfig.CONSTRUCTION_MAX_CREW, 8);
        set(h, ServerConfig.CONSTRUCTION_DEFAULT_CREW, 8);
        set(h, ServerConfig.CONSTRUCTION_CLEAR_BY_DEFAULT, false);
        set(h, ServerConfig.CONSTRUCTION_PLACE_TICKS, 1);
        set(h, ServerConfig.CONSTRUCTION_REPEAT_TICKS, 200);
        var owner = new UUID(0xC0F1, h.absolutePos(STATION).asLong());
        var first = guard(h, owner);
        var second = guard(h, owner, HOME.east());
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        h.assertTrue(be.crewLimit() == 8 && be.setAutomatic(false) && be.toggleWorker(first.getUUID())
                && be.toggleWorker(second.getUUID()), "New station did not take configured crew");
        var selected = be.selected();
        var card = glass(false);
        var target = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card).controller;
        h.getLevel().setBlockAndUpdate(target, Blocks.DIRT.defaultBlockState());
        be.inventory().setStackInSlot(0, card);
        h.assertTrue(be.preview() && !be.clearanceEnabled() && !be.start(), "Cleared an obstacle without consent");
        ServerConfig.CONSTRUCTION_MAX_CREW.set(1);
        ServerConfig.CONSTRUCTION_CLEAR_BY_DEFAULT.set(true);
        var registry = h.getLevel().registryAccess();
        be.load(be.saveWithoutMetadata());
        h.assertTrue(be.crewLimit() == 1 && ConstructionSettings.defaultCrew() == 1 && !be.changeCrewLimit(1)
                && be.value(ConstructionMenu.CREW_MAX) == 1 && be.selected().equals(selected)
                && ConstructionSettings.placeTicks(true) == 1, "Inconsistent limits or lost saved roster");
        h.assertTrue(be.preview() && !be.clearanceEnabled() && be.toggleClearance()
                && be.clearingTargets().contains(target), "Default change overrode an existing choice");
        ServerConfig.CONSTRUCTION_MAX_CREW.set(8);
        ServerConfig.CONSTRUCTION_CLEAR_BY_DEFAULT.set(false);
        be.load(be.saveWithoutMetadata());
        h.assertTrue(be.crewLimit() == 8 && be.selected().equals(selected) && be.preview()
                && be.clearingTargets().contains(target), "Roster or explicit clearance lost on reload");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_config_recall", timeoutTicks = 700)
    public static void lowerServerCapKeepsLoadedWorkersUntilRecall(GameTestHelper h) {
        set(h, ServerConfig.CONSTRUCTION_MAX_CREW, 8);
        set(h, ServerConfig.CONSTRUCTION_PLACE_TICKS, 200);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC0F5, h.absolutePos(STATION).asLong());
        var crew = List.of(guard(h, owner), guard(h, owner, HOME.east()));
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(io.github.genichimaruo.singulo.compat.Legacy.last(crew), Vec3.atBottomCenterOf(h.absolutePos(STATION.east().north())), 0, 0);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 5, 0, 2)) blocks.put(p.immutable(), Blocks.GLASS.defaultBlockState());
        var card = glass(false);
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(6, 1, 3, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS, blocks.size()));
        be.energy().setEnergy(10_000);
        h.assertTrue(be.start(), "Could not begin joint build");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(crew.stream().allMatch(a -> !a.constructionCargo().isEmpty()),
                "Workers did not share the supply")).thenExecute(() -> {
            ServerConfig.CONSTRUCTION_MAX_CREW.set(1);
            var registry = h.getLevel().registryAccess();
            be.load(be.saveWithoutMetadata());
            h.assertTrue(be.crewLimit() == 1 && be.value(4) == 2 && be.pause(), "Dropped a loaded worker on reload");
        }).thenWaitUntil(() -> h.assertTrue(be.paused(), "Recall failed after reducing cap")).thenExecute(() -> {
            h.assertTrue(crew.stream().allMatch(a -> a.carryEmpty() && a.constructionStation() == null)
                    && be.inventory().getStackInSlot(1).getCount() == blocks.size(), "Cargo missing after recall");
            ServerConfig.CONSTRUCTION_PLACE_TICKS.set(1);
            h.assertTrue(be.resume(), "Could not resume with reduced cap");
            h.onEachTick(() -> h.assertTrue(be.value(4) <= 1, "New assignment exceeded reduced cap"));
        }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED, "Reduced crew stalled " + be.status()))
                .thenExecute(() -> h.assertTrue(plan.parts(0).stream().allMatch(p -> plan.matches(h.getLevel(), p))
                        && be.inventory().getStackInSlot(1).isEmpty() && crew.stream().allMatch(a -> a.carryEmpty())
                        && be.energy().getEnergyStored() == 10_000 - blocks.size() * ConstructionStationBlockEntity.COST,
                        "Lost or duplicated cargo or energy")).thenSucceed();
    }

    @GameTest(template = "accelerator", batch = "construction_config_range", timeoutTicks = 800)
    public static void distantBuilderCrossesSingleScaffoldPerTickFoundation(GameTestHelper h) {
        set(h, ServerConfig.CONSTRUCTION_RECRUIT_RANGE, 12);
        set(h, ServerConfig.CONSTRUCTION_SCAFFOLDS_PER_TICK, 1);
        set(h, ServerConfig.CONSTRUCTION_PLACE_FE, 0);
        set(h, ServerConfig.CONSTRUCTION_MAX_CREW, 1);
        set(h, ServerConfig.CONSTRUCTION_DEFAULT_CREW, 8);
        var pos = new BlockPos(20, 1, 33);
        for (var p : BlockPos.betweenClosed(16, 0, 0, 23, 0, 33)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC0F2, h.absolutePos(pos).asLong());
        var worker = guard(h, owner, new BlockPos(18, 1, 1));
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(19, 1, 2))), 0, 0);
        h.setBlock(pos, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, pos);
        be.setOwner(owner);
        var card = glass(false);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        h.assertTrue(be.candidates().isEmpty() && be.crewLimit() == 1, "Recruited beyond range or cap");
        ServerConfig.CONSTRUCTION_RECRUIT_RANGE.set(32);
        h.assertTrue(be.candidates().contains(worker) && be.value(ConstructionMenu.RECRUIT_RANGE) == 32 && be.start(),
                "Cannot use the extended range");
        var built = new HashSet<BlockPos>();
        h.onEachTick(() -> {
            int before = built.size();
            for (var p : plan.floor(-1)) if (be.ownsFloor(p)) built.add(p.immutable());
            h.assertTrue(built.size() - before <= 1, "Exceeded scaffold budget");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                "Distant worker stalled at " + be.status() + " " + be.instruction(worker) + " " + worker.blockPosition()))
                .thenExecute(() -> h.assertTrue(built.size() == 9 && plan.matches(h.getLevel(), plan.controller)
                        && worker.constructionStation() == null && worker.carryEmpty() && be.energy().getEnergyStored() == 0,
                        "Incomplete bridge, build or return")).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_config_entrance", timeoutTicks = 500)
    public static void unreachableGuardDoesNotOccupyOnlyExcavationSlot(GameTestHelper h) {
        set(h, ServerConfig.CONSTRUCTION_MAX_CREW, 1);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC0F4, h.absolutePos(STATION).asLong());
        var trapped = guard(h, owner, new BlockPos(1, 1, 1));
        var cell = new BlockPos(2, 1, 2);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(trapped, Vec3.atBottomCenterOf(h.absolutePos(cell)), 0, 0);
        for (var side : Direction.Plane.HORIZONTAL) {
            for (int i = 0; i < 3; i++) h.setBlock(cell.relative(side).above(i), Blocks.STONE);
        }
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = glass(false);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        h.getLevel().setBlockAndUpdate(be.shaft(), Blocks.DIRT.defaultBlockState());
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        be.energy().setEnergy(10_000);
        h.assertTrue(be.candidates().contains(trapped) && be.toggleExcavation() && be.start()
                && be.clearingTargets().contains(be.shaft()), "Could not start with blocked lift");
        h.onEachTick(() -> h.assertTrue(trapped.constructionStation() == null, "Trapped guard occupied only slot"));
        h.startSequence().thenIdle(25).thenExecute(() -> {
            h.assertTrue(be.status() == Status.WAITING, "Expected to wait for an accessible worker");
            guard(h, owner);
        }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                "Accessible worker did not open the lift " + be.status()))
                .thenExecute(() -> h.assertTrue(plan.matches(h.getLevel(), plan.controller)
                        && h.getLevel().isEmptyBlock(be.shaft()), "Lift or site unfinished")).thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_config_ground", timeoutTicks = 500)
    public static void unaffordableFlightUsesGroundPickupAndAllEnergyForPlacement(GameTestHelper h) {
        int full = ConstructionStationBlockEntity.CAPACITY;
        set(h, ServerConfig.CONSTRUCTION_FLIGHT_FE, full);
        set(h, ServerConfig.CONSTRUCTION_PLACE_FE, full);
        set(h, ServerConfig.CONSTRUCTION_SCAFFOLDS_PER_TICK, 256);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC0F3, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var drone = cargoDrone(h, owner);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get());
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = glass(true);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        h.getLevel().setBlockAndUpdate(plan.controller, Blocks.GLASS.defaultBlockState());
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.GLASS));
        be.energy().setEnergy(full);
        h.assertTrue(be.value(ConstructionMenu.PLACE_FE) == full && be.value(ConstructionMenu.FLIGHT_FE) == full
                && be.start(), "Incorrect costs or could not start upper layer");
        h.onEachTick(() -> h.assertTrue(drone.crateTier() == 0 && !be.supplied(), "Dispatched unaffordable flight"));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                "Ground pickup stalled at " + be.status() + " " + be.instruction(worker)))
                .thenExecute(() -> h.assertTrue(be.energy().getEnergyStored() == 0 && worker.carryEmpty()
                        && be.inventory().getStackInSlot(1).isEmpty() && plan.matches(h.getLevel(), plan.controller.above()),
                        "Wrong placement, cargo or fees")).thenSucceed();
    }
}
