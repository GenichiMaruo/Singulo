package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.HOME;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.cargoDrone;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionFlightGameTests {
    private static ItemStack card() {
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 5; z++) {
            blocks.put(new BlockPos(x, 0, z), Blocks.COBBLESTONE.defaultBlockState());
            if (z % 2 == 0) {
                var part = (x + z / 2) % 2 == 0 ? Blocks.STONE : Blocks.GLASS;
                blocks.put(new BlockPos(x, 1, z), part.defaultBlockState());
            }
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(9, 2, 5, Direction.SOUTH, blocks));
        return card;
    }

    /** 下段と上段の石1個は既設。支払直後に一時停止・読込を挟み、残る石13個とガラス13個を2体で受け取る。 */
    @GameTest(template = "huge", batch = "construction_flight", timeoutTicks = 800)
    public static void oneMixedFlightSuppliesTwoBuildersAcrossPauseAndReload(GameTestHelper h) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = TestScope.loggedInPlayer(h, new UUID(0xA17F, h.absolutePos(STATION).asLong()), "mixed_flight");
        owner.setGameMode(GameType.SURVIVAL);
        owner.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 1))));
        var drone = cargoDrone(h, owner.getUUID());
        var crew = List.of(guard(h, owner.getUUID()), guard(h, owner.getUUID(), HOME.east()));
        crew.getLast().moveTo(Vec3.atBottomCenterOf(h.absolutePos(HOME.east().south())));
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = h.getBlockEntity(STATION);
        be.setOwner(owner.getUUID());
        var card = card();
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var pos : plan.parts(0)) level.setBlock(pos, plan.part(pos), Block.UPDATE_ALL);
        var built = plan.controller.offset(0, 1, 4);
        level.setBlock(built, plan.part(built), Block.UPDATE_ALL);
        var outstanding = new HashSet<>(plan.parts(1));
        outstanding.remove(built);
        var inventory = be.inventory();
        inventory.setStackInSlot(0, card);
        inventory.setStackInSlot(1, new ItemStack(Blocks.STONE, 20));
        inventory.setStackInSlot(2, new ItemStack(Blocks.GLASS, 18));
        be.energy().receiveEnergy(20_000, false);
        h.assertTrue(be.start(), "Rejected recorded construction");

        class Progress implements Runnable {
            boolean landed, paused, resumed;
            final Set<UUID> received = new HashSet<>();

            void checkFreight() {
                var saved = be.saveWithoutMetadata(level.registryAccess());
                var entries = saved.getList("delivered", Tag.TAG_COMPOUND);
                var actual = new HashSet<BlockPos>();
                for (int i = 0; i < entries.size(); i++) actual.add(BlockPos.of(entries.getCompound(i).getLong("pos")));
                h.assertTrue(entries.size() == 26 && actual.equals(outstanding), "Incomplete or duplicated load " + actual);
                h.assertTrue(inventory.getStackInSlot(1).getCount() == 20 && inventory.getStackInSlot(2).getCount() == 18
                        && be.energy().getEnergyStored() == 19_000, "Consumed stock or charged twice before pickup");
            }

            @Override
            public void run() {
                if (be.layer() == 1 && drone.docked() && drone.crateTier() != 0
                        && drone.position().distanceToSqr(Vec3.atBottomCenterOf(be.landing())) < 0.01) landed = true;
                if (!paused && be.supplied()) {
                    h.assertTrue(landed, "Released parts before landing");
                    checkFreight();
                    h.assertTrue(be.pause(), "Could not pause a delivered load");
                    paused = true;
                    be.loadWithComponents(be.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
                }
                if (paused && !resumed && be.paused()) {
                    checkFreight();
                    h.assertTrue(be.resume(), "Could not resume a delivered load");
                    resumed = true;
                }
                for (var worker : crew) {
                    var step = be.instruction(worker);
                    if (step != null && step.action() == ConstructionStationBlockEntity.Action.PICKUP) {
                        h.assertTrue(landed && step.stand().equals(be.landing()), "Unexpected pickup " + step);
                    }
                    if (!worker.constructionCargo().isEmpty()) received.add(worker.getUUID());
                }
            }
        }
        var progress = new Progress();
        h.onEachTick(progress);
        h.succeedWhen(() -> {
            h.assertTrue(progress.resumed && be.status() == ConstructionStationBlockEntity.Status.FINISHED && drone.idle(),
                    "Mixed load stalled at " + be.status() + ", landed=" + progress.landed + ", resumed=" + progress.resumed
                            + ", deliveries=" + progress.received.size() + ", energy=" + be.energy().getEnergyStored());
            h.assertTrue(progress.received.size() == 2 && plan.parts(1).stream().allMatch(p -> plan.matches(level, p)),
                    "Both workers did not build from the delivery");
            h.assertTrue(inventory.getStackInSlot(1).getCount() == 7 && inventory.getStackInSlot(2).getCount() == 5
                    && be.energy().getEnergyStored() == 19_000 - 26 * ConstructionStationBlockEntity.COST
                    && level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Wrong stock or flight charge");
        });
    }

    @GameTest(template = "forge", batch = "construction_flight")
    public static void combinedFlightLimitSplitsOnlyAfterThe256thPart(GameTestHelper h) {
        var need = new ArrayList<BlockPos>();
        for (var p : BlockPos.betweenClosed(1, 1, 1, 32, 1, 8)) need.add(h.absolutePos(p.immutable()));
        Function<BlockPos, Block> part = p -> p.getX() % 2 == 0 ? Blocks.STONE : Blocks.GLASS;
        var first = ConstructionZones.flightLoad(need, Set.of(), part);
        h.assertTrue(first.size() == 256 && first.stream().filter(p -> part.apply(p) == Blocks.STONE).count() == 128,
                "Did not use all 256 spaces for the mixed load");
        var extra = h.absolutePos(new BlockPos(33, 1, 1));
        need.add(extra);
        h.assertTrue(ConstructionZones.flightLoad(need, Set.of(), part).equals(first), "Separate limits per item type");
        need.removeAll(first);
        h.assertTrue(ConstructionZones.flightLoad(need, Set.of(), part).equals(Set.of(extra)), "Lost the next flight");
        var match = first.stream().filter(p -> part.apply(p) == part.apply(extra)).findFirst().orElseThrow();
        var other = first.stream().filter(p -> part.apply(p) != part.apply(extra)).findFirst().orElseThrow();
        h.assertTrue(ConstructionZones.flightLoad(need, Set.of(match), part).equals(Set.of(extra))
                && ConstructionZones.flightLoad(need, Set.of(other), part).isEmpty(), "Retargeted the wrong material");
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_flight")
    public static void flightExcludesCarriedPartsAndDoesNotPromiseMissingStock(GameTestHelper h) {
        var plan = new ConstructionPlan(h.absolutePos(STATION), Direction.SOUTH, card());
        var a = new UUID(0, 1);
        var b = new UUID(0, 2);
        var zones = new ConstructionZones(plan, List.of(a, b));
        Map<UUID, Map<Block, Integer>> cargo = Map.of(a, Map.of(Blocks.STONE, 4), b, Map.of(Blocks.GLASS, 6));
        Map<Block, Integer> stock = new HashMap<>(Map.of(Blocks.STONE, 30, Blocks.GLASS, 3));
        var need = zones.uncovered(plan.parts(1), cargo, stock);
        var load = ConstructionZones.flightLoad(need, Set.of(), p -> plan.part(p).getBlock());
        h.assertTrue(load.size() == 13 && load.stream().filter(p -> plan.part(p).is(Blocks.STONE)).count() == 10,
                "Expected ten stones and only three available panes of glass");
        h.succeed();
    }
}
