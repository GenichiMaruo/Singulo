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
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionCrewGameTests {
    /** 1機あたり幅3×奥行き8の2段。上段の資材を持ったまま現場と全員を読み直す。 */
    @GameTest(template = "accelerator", batch = "construction_crew", timeoutTicks = 1800)
    public static void eightBuildersShareBothLayersAndReturnAfterReload(GameTestHelper h) {
        var level = h.getLevel();
        var station = new BlockPos(20, 1, 7);
        for (var p : BlockPos.betweenClosed(4, 0, 0, 36, 0, 19)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = h.getBlockEntity(station);
        var owner = new UUID(0xC8E8, be.getBlockPos().asLong());
        be.setOwner(owner);
        for (int i = 0; i < 4; i++) be.changeCrewLimit(1);
        var crew = new ArrayList<RuinAndroid>();
        for (int i = 0; i < 8; i++) {
            var dock = station.north(5).west(7).east(2 * i);
            var worker = guard(h, owner, dock);
            worker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(dock.south())), 0, 0);
            crew.add(worker);
        }
        var blocks = new LinkedHashMap<BlockPos, BlockState>();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 23, 0, 7)) {
            blocks.put(p.immutable(), Blocks.STONE_BRICKS.defaultBlockState());
            blocks.put(p.above(), Blocks.GLASS.defaultBlockState());
        }
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(24, 2, 8, Direction.SOUTH, blocks));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        h.setBlock(station.east(), Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(station.east());
        for (int i = 0; i < 3; i++) {
            chest.setItem(i, new ItemStack(Blocks.STONE_BRICKS, 64));
            chest.setItem(i + 3, new ItemStack(Blocks.GLASS, 64));
        }
        be.inventory().setStackInSlot(0, card);
        be.energy().setEnergy(100_000);
        h.assertTrue(be.crewLimit() == 8 && be.start(), "Could not start with eight builders");

        var pending = new BlockPos[8];
        var placed = new int[8][2];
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
                    h.assertTrue(chest.isEmpty() && crew.stream().allMatch(a -> a.inventory().countItem(Blocks.GLASS.asItem()) == 24),
                            "Builders did not each carry their own upper layer");
                    var registries = level.registryAccess();
                    be.loadWithComponents(be.saveWithoutMetadata(registries), registries);
                    for (var worker : crew) worker.load(worker.saveWithoutId(new CompoundTag()));
                    h.assertTrue(be.crewLimit() == 8 && be.value(4) == 8, "Lost builders on reload");
                }).thenWaitUntil(() -> h.assertTrue(be.status() == Status.FINISHED,
                        "Upper layer or return stalled at " + be.status() + " " + be.placements()))
                .thenExecute(() -> {
                    for (var counts : placed) h.assertTrue(counts[0] == 24 && counts[1] == 24,
                            "Uneven work across layers " + counts[0] + "/" + counts[1]);
                    h.assertTrue(crew.stream().map(RuinAndroid::blockPosition).distinct().count() == 8
                            && crew.stream().allMatch(a -> a.constructionStation() == null && a.carryEmpty() && !a.floating()
                            && !plan.onFloor(a.blockPosition().atY(plan.low.getY()), 0)), "Builders did not exit separately "
                            + crew.stream().map(a -> a.position() + " cargo=" + a.constructionCargo().size()
                                    + " floating=" + a.floating() + " job=" + a.constructionStation()).toList());
                    h.assertTrue(plan.drawing().keySet().stream().allMatch(p -> plan.matches(level, p)) && chest.isEmpty()
                            && be.energy().getEnergyStored() == 100_000 - 384 * ConstructionStationBlockEntity.COST
                            && level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Incorrect materials or energy");
                    for (int i = 1; i < be.inventory().getSlots(); i++) {
                        h.assertTrue(be.inventory().getStackInSlot(i).isEmpty(), "Duplicate materials in station");
                    }
                }).thenSucceed();
    }
}
