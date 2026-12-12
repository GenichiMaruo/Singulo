package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.multiblock.AcceleratorControllerBlockEntity;
import io.github.genichimaruo.singulo.multiblock.AcceleratorPartBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.ArrayList;
import java.util.List;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 最大のリングをアンドロイド3体で組み立てて形成判定まで確認する。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionAcceleratorGameTests {
    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 2200)
    public static void crewCompletesMaximumRing(GameTestHelper h) {
        build(h, false);
    }

    @GameTest(template = "accelerator", batch = "construction_accelerator", timeoutTicks = 1200)
    public static void crewResumesLastTwentyFivePartsAfterReload(GameTestHelper h) {
        build(h, true);
    }

    private static void build(GameTestHelper h, boolean resume) {
        var level = h.getLevel();
        var station = new BlockPos(20, 1, 37);
        for (var p : BlockPos.betweenClosed(0, 0, 0, 39, 0, 41)) h.setBlock(p, Blocks.STONE);
        h.setBlock(station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.SOUTH));
        ConstructionStationBlockEntity be = h.getBlockEntity(station);
        var owner = new UUID(0xACCE, be.getBlockPos().asLong());
        be.setOwner(owner);
        var crew = new ArrayList<RuinAndroid>();
        for (int i = -1; i <= 1; i++) {
            var worker = guard(h, owner, station.offset(i, 0, 2));
            worker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(station.offset(i, 0, 1))), 0, 0);
            crew.add(worker);
        }

        // 保存済みの最大プリセットは一辺の実寸ではなく、8・16・32の選択番号を持つ。
        var kind = Blueprints.Kind.PARTICLE_ACCELERATOR;
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), kind.id());
        card.set(SinguloComponents.HOLO_SIZE.get(), 2);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.NORTH, card);
        h.assertTrue(plan.size == 32 && plan.total == 125 && plan.controller.equals(be.getBlockPos().north(2))
                && h.getBounds().contains(plan.low.getCenter()) && h.getBounds().contains(plan.high.getCenter()),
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
            chest = h.getBlockEntity(station.west());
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
        var sequence = h.startSequence();
        if (chest != null) {
            sequence.thenWaitUntil(() -> h.assertTrue(be.value(4) == 3 && be.value(5) == 100,
                    "Crew did not recognize the 100 existing parts")).thenExecute(() -> {
                var worker = crew.getFirst();
                var tubes = new ItemStack(SinguloBlocks.ACCELERATOR_TUBE.get(), 7);
                h.assertTrue(worker.loadConstruction(List.of(tubes.copy())), "Could not preload the seven tubes");
                chest.setItem(0, tubes.copyWithCount(12));
                chest.setItem(1, new ItemStack(SinguloBlocks.FOCUSING_MAGNET.get(), 6));
                var registries = level.registryAccess();
                be.loadWithComponents(be.saveWithoutMetadata(registries), registries);
                for (var a : crew) a.load(a.saveWithoutId(new CompoundTag()));
                var cargo = worker.constructionCargo();
                h.assertTrue(cargo.size() == 1 && ItemStack.matches(cargo.getFirst(), tubes), "The seven tubes did not survive reload");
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
            h.assertTrue(be.energy().getEnergyStored() == 32_000 - (resume ? 25 : 125) * ConstructionStationBlockEntity.COST
                    && ItemStack.matches(stock.getStackInSlot(0), card), "Unexpected power use or blueprint changed");
            for (int i = 1; i < stock.getSlots(); i++) h.assertTrue(stock.getStackInSlot(i).isEmpty(), "Extra parts");
            h.assertTrue(crew.stream().allMatch(a -> a.constructionStation() == null && a.carryEmpty())
                    && level.getEntitiesOfClass(ItemEntity.class, h.getBounds()).isEmpty(), "Crew or cargo left behind");
        }).thenSucceed();
    }
}
