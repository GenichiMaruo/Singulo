package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Status;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionCrewGameTests {
    private record Site(ConstructionStationBlockEntity station, ConstructionPlan plan, List<RuinAndroid> crew,
                        ChestBlockEntity chest) {}

    private static void setLimit(GameTestHelper h, ConstructionStationBlockEntity be, int limit) {
        int delta = limit - be.crewLimit();
        for (int i = 0; i < Math.abs(delta); i++) {
            h.assertTrue(be.changeCrewLimit(Integer.signum(delta)), "Cannot set crew limit to " + limit);
        }
        h.assertTrue(be.crewLimit() == limit, "Wrong crew limit " + be.crewLimit());
    }

    private static final BlockPos STATION = new BlockPos(20, 1, 7);

    /** 一時停止中に増員できるよう最低8体を用意する。 */
    private static List<RuinAndroid> prepareCrew(GameTestHelper h, int limit) {
        var station = STATION;
        for (var p : BlockPos.betweenClosed(4, 0, 0, 36, 0, 19)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = h.getBlockEntity(station);
        var owner = new UUID(0xC8E8, be.getBlockPos().asLong());
        be.setOwner(owner);
        setLimit(h, be, limit);
        var crew = new ArrayList<RuinAndroid>();
        int available = Math.max(8, limit);
        for (int i = 0; i < available; i++) {
            var dock = station.north(5).east(available == 8 ? 2 * i - 7 : i - available / 2);
            var worker = guard(h, owner, dock);
            worker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(dock.south())), 0, 0);
            crew.add(worker);
        }
        return crew;
    }

    private static Site start(GameTestHelper h, int limit, int width, int depth) {
        var station = STATION;
        var crew = prepareCrew(h, limit);
        ConstructionStationBlockEntity be = h.getBlockEntity(station);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.betweenClosed(0, 0, 0, width - 1, 0, depth - 1)) {
            blocks.put(p.immutable(), Blocks.STONE_BRICKS.defaultBlockState());
            blocks.put(p.above(), Blocks.GLASS.defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(width, 2, depth, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        h.setBlock(station.east(), Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(station.east());
        int area = width * depth;
        int stacks = Math.ceilDiv(area, 64);
        for (int i = 0; i < stacks; i++) {
            int count = Math.min(64, area - 64 * i);
            chest.setItem(i, new ItemStack(Blocks.STONE_BRICKS, count));
            chest.setItem(i + stacks, new ItemStack(Blocks.GLASS, count));
        }
        be.inventory().setStackInSlot(0, card);
        be.energy().setEnergy(100_000);
        h.assertTrue(be.start(), "Could not start with limit " + limit);
        h.onEachTick(() -> h.assertTrue(be.value(4) <= be.crewLimit(),
                "Assigned " + be.value(4) + " builders above limit " + be.crewLimit()));
        return new Site(be, plan, crew, chest);
    }

    private static void checkFinished(GameTestHelper h, Site site) {
        var be = site.station();
        var level = h.getLevel();
        h.assertTrue(be.value(4) == 0 && site.crew().stream().allMatch(a -> a.constructionStation() == null
                && a.carryEmpty() && !a.floating()), "Builders still assigned, floating or carrying cargo");
        h.assertTrue(site.plan().drawing().keySet().stream().allMatch(p -> site.plan().matches(level, p)) && site.chest().isEmpty()
                && be.energy().getEnergyStored() == 100_000 - site.plan().total * ConstructionStationBlockEntity.COST
                && level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Incorrect materials or energy");
        for (int i = 1; i < be.inventory().getSlots(); i++) {
            h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Duplicate materials in station");
        }
    }

    @GameTest(template = "accelerator", batch = "construction_tight_crew", timeoutTicks = 2000)
    public static void fullCrewReturnsWhenOnlyTheRimCanLift(GameTestHelper h) {
        wireDeck(h, false);
    }

    @GameTest(template = "accelerator", batch = "construction_tight_crew", timeoutTicks = 2000)
    public static void fullCrewKeepsPickupClearWithFutureSupplies(GameTestHelper h) {
        wireDeck(h, true);
    }

    /** 既設基礎の上に2×6の床と配線。最終段の昇降先は外周20マスだけ。 */
    private static void wireDeck(GameTestHelper h, boolean preload) {
        var crew = prepareCrew(h, 24);
        ConstructionStationBlockEntity be = h.getBlockEntity(STATION);
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 1, 0, 5)) {
            blocks.put(p.immutable(), Blocks.STONE.defaultBlockState());
            blocks.put(p.above(), Blocks.STONE_BRICKS.defaultBlockState());
            blocks.put(p.above(2), Blocks.REDSTONE_WIRE.defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(2, 3, 6, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        for (var p : plan.parts(0)) h.getLevel().setBlockAndUpdate(p, plan.part(p));
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.STONE_BRICKS, 12));
        var wire = new ItemStack(Items.REDSTONE, 12);
        if (preload) be.inventory().setStackInSlot(2, wire);
        be.energy().setEnergy(100_000);
        h.assertTrue(be.start(), "Could not start wiring site");
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.value(4) == 24 && be.layer() == 2,
                        "Stalled on lower floor at " + be.value(5) + " parts: " + be.status()))
                .thenExecute(() -> {
                    if (!preload) be.inventory().setStackInSlot(2, wire);
                }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED, "Return stuck: " + be.status()))
                .thenExecute(() -> h.assertTrue(crew.stream().allMatch(a -> a.constructionStation() == null
                        && a.inventory().countItem(Items.STONE_BRICKS) == 0 && a.inventory().countItem(Items.REDSTONE) == 0)
                        && be.inventory().getStackInSlot(1).isEmpty()
                        && be.inventory().getStackInSlot(2).isEmpty()
                        && plan.parts(2).stream().allMatch(p -> plan.matches(h.getLevel(), p)),
                        "Failed to complete wiring or release the crew")).thenSucceed();
    }

    @GameTest(template = "accelerator", batch = "construction_crew", timeoutTicks = 1000)
    public static void eightBuildersFinishOneBlockPerLayerWithoutCrowdingPickup(GameTestHelper h) {
        oneBlockPerLayer(h, 8);
    }

    static void oneBlockPerLayer(GameTestHelper h, int limit) {
        var site = start(h, limit, 1, 1);
        var be = site.station();
        h.assertTrue(be.value(ConstructionMenu.RECRUIT_LIMIT) == 8 && be.value(ConstructionMenu.CREW_LIMIT) == limit,
                "Site-specific recruitment or configured limit missing from menu");
        h.onEachTick(() -> {
            h.assertTrue(be.value(4) <= 8 && be.crewLimit() == limit, "No free landing on the 3x3 floor or lost crew setting");
            h.assertTrue(site.crew().stream().map(be::instruction)
                    .filter(step -> step != null && step.action() == Action.PICKUP).count() <= 1,
                    "Multiple builders called to the pickup port for a single block");
        });
        var level = h.getLevel();
        var registries = level.registryAccess();
        var saved = new CompoundTag[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                        "Two blocks stalled at " + be.status() + " with crew " + be.value(4)))
                .thenExecute(() -> {
                    checkFinished(h, site);
                    h.assertTrue(be.value(5) == 2 && be.value(6) == 2, "Expected 2/2 before saving");
                    saved[0] = be.saveWithoutMetadata(registries);
                    be.loadWithComponents(saved[0].copy(), registries);
                })
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED && !be.active()
                                && be.value(5) == 2 && be.value(6) == 2,
                        "Finished build did not restore 2/2: " + be.value(5) + "/" + be.value(6)))
                .thenExecute(() -> {
                    checkFinished(h, site);
                    // A completed flag is not proof that every planned block is still there.
                    h.assertTrue(level.setBlockAndUpdate(site.plan().parts(1).get(0), Blocks.AIR.defaultBlockState()),
                            "Could not remove one part before the second reload");
                    be.loadWithComponents(saved[0].copy(), registries);
                })
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED && !be.active()
                                && be.value(5) == 1 && be.value(6) == 2,
                        "Reload did not count actual remaining parts: " + be.value(5) + "/" + be.value(6)))
                .thenExecute(() -> h.assertTrue(site.chest().isEmpty()
                                && be.energy().getEnergyStored() == 100_000 - 2 * ConstructionStationBlockEntity.COST
                                && level.isEmptyBlock(site.plan().parts(1).get(0)),
                        "Restoring the completion display altered the job or world"))
                .thenSucceed();
    }

    @GameTest(template = "accelerator", batch = "construction_crew", timeoutTicks = 1800)
    public static void pausedBuildExpandsFromOneBuilderToEightAcrossReload(GameTestHelper h) {
        resizePausedCrew(h, 1, 8);
    }

    @GameTest(template = "accelerator", batch = "construction_crew", timeoutTicks = 1800)
    public static void pausedBuildShrinksFromEightBuildersToOneAcrossReload(GameTestHelper h) {
        resizePausedCrew(h, 8, 1);
    }

    static void resizePausedCrew(GameTestHelper h, int before, int after) {
        var site = start(h, before, 8, 4);
        var be = site.station();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.layer() == 1, "First layer stalled at " + be.status()))
                .thenExecute(() -> h.assertTrue(be.value(4) == before && be.pause(), "Wrong crew before pause"))
                .thenWaitUntil(() -> h.assertTrue(be.paused(), "Return stalled at " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(be.value(4) == 0 && site.crew().stream().allMatch(a -> a.constructionStation() == null
                            && a.constructionCargo().isEmpty()) && site.chest().countItem(Blocks.GLASS.asItem()) == 32,
                            "Pause did not release builders or return upper-layer materials");
                    setLimit(h, be, after);
                    var registries = h.getLevel().registryAccess();
                    be.loadWithComponents(be.saveWithoutMetadata(registries), registries);
                    h.assertTrue(be.paused() && be.crewLimit() == after && be.resume(), "Lost paused setting on reload");
                })
                .thenWaitUntil(() -> h.assertTrue(be.value(4) == after, "Wrong crew after resume " + be.value(4)))
                .thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED, "Resume stalled at " + be.status()))
                .thenExecute(() -> checkFinished(h, site)).thenSucceed();
    }

    /** 1機あたり幅3×奥行き8の2段。上段の資材を持ったまま現場と全員を読み直す。 */
    @GameTest(template = "accelerator", batch = "construction_crew", timeoutTicks = 1800)
    public static void eightBuildersShareBothLayersAndReturnAfterReload(GameTestHelper h) {
        shareBothLayers(h, 8);
    }

    static void shareBothLayers(GameTestHelper h, int limit) {
        var level = h.getLevel();
        var site = start(h, limit, 24, 8);
        var be = site.station();
        var plan = site.plan();
        var crew = site.crew();
        var chest = site.chest();

        int perWorker = plan.parts(0).size() / limit;
        var pending = new BlockPos[limit];
        var placed = new int[limit][2];
        h.onEachTick(() -> {
            int pickups = 0;
            var waiting = new HashSet<BlockPos>();
            var reserved = new HashSet<BlockPos>();
            for (int i = 0; i < crew.size(); i++) {
                var p = pending[i];
                if (p != null && plan.matches(level, p)) placed[i][p.getY() - plan.low.getY()]++;
                var step = be.instruction(crew.get(i));
                pending[i] = step != null && step.action() == Action.PLACE ? step.target() : null;
                if (step == null) continue;
                if (step.action() == Action.PICKUP) pickups++;
                if (step.action() == Action.WAIT) h.assertTrue(waiting.add(step.stand()), "Shared waiting spot " + step.stand());
                if (step.action() == Action.PLACE || step.action() == Action.RISE) {
                    h.assertTrue(reserved.add(step.target()) && reserved.add(step.stand()), "Overlapping work at " + step);
                }
            }
            h.assertTrue(pickups <= 1, "Multiple builders called to the pickup port");
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.layer() == 1, "First layer stalled at " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(chest.isEmpty() && crew.stream().allMatch(a -> a.inventory().countItem(Blocks.GLASS.asItem()) == perWorker),
                            "Builders did not each carry their own upper layer");
                    var registries = level.registryAccess();
                    be.loadWithComponents(be.saveWithoutMetadata(registries), registries);
                    for (var worker : crew) worker.load(worker.saveWithoutId(new CompoundTag()));
                    h.assertTrue(be.crewLimit() == limit && be.value(4) == limit, "Lost builders on reload");
                }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                        "Upper layer or return stalled at " + be.status() + " " + be.placements()))
                .thenExecute(() -> {
                    for (var counts : placed) h.assertTrue(counts[0] == perWorker && counts[1] == perWorker,
                            "Uneven work across layers " + counts[0] + "/" + counts[1]);
                    h.assertTrue(crew.stream().map(RuinAndroid::blockPosition).distinct().count() == limit
                            && crew.stream().noneMatch(a -> plan.onFloor(a.blockPosition().atY(plan.low.getY()), 0)),
                            "Builders did not exit separately "
                            + crew.stream().map(a -> a.position() + " cargo=" + a.constructionCargo().size()
                                    + " floating=" + a.floating() + " job=" + a.constructionStation()).toList());
                    checkFinished(h, site);
                }).thenSucceed();
    }
}
