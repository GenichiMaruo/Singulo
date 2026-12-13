package io.github.genichimaruo.singulo.construction;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionClearanceAccessGameTests {
    private static final BlockPos DOCK = STATION.west(5).south(3);

    private record Site(ConstructionStationBlockEntity be, RuinAndroid worker, ConstructionPlan plan) {
        boolean atShaft() {
            return worker.blockPosition().atY(be.shaft().getY()).equals(be.shaft());
        }

        String details() {
            return worker.position() + " " + be.status() + " " + be.instruction(worker);
        }
    }

    private static Site start(GameTestHelper h) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xC1EA, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner, DOCK);
        io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, Vec3.atBottomCenterOf(h.absolutePos(DOCK.above())), 0, 0);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        be.energy().setEnergy(10_000);
        var plank = Blocks.OAK_PLANKS.defaultBlockState();
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(5, 5, 5, Direction.SOUTH,
                Map.of(BlockPos.ZERO, plank, new BlockPos(4, 4, 4), plank)));
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(Blocks.OAK_PLANKS, 2));
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        level.setBlock(plan.controller.above(3), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(plan.controller.east(4).south(4).above(3), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(be.preview() && be.clearanceEnabled() && be.clearingTargets().size() == 2 && be.start(),
                "Cannot start clearance");
        return new Site(be, worker, plan);
    }

    private static final class Access {
        boolean walked, rose;

        void observe(GameTestHelper h, Site site) {
            var worker = site.worker;
            var base = site.be.shaft();
            boolean onSite = site.plan.onFloor(worker.blockPosition().atY(base.getY()), 0);
            if (!site.atShaft() && !onSite) {
                h.assertTrue(!worker.floating() && !worker.isNoGravity(), "Floating outside work area " + site.details());
            }
            if (worker.onGround() && worker.getY() < base.getY() + 0.1) walked = true;
            if (worker.floating() && site.atShaft() && worker.getY() > base.getY() + 1.5) rose = true;
        }
    }

    @GameTest(template = "huge", batch = "construction_access", timeoutTicks = 400)
    public static void clearanceWalksFromDockAndUsesTheShaftBeforeMining(GameTestHelper h) {
        var site = start(h);
        var access = new Access();
        h.onEachTick(() -> access.observe(h, site));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.be.clearingTargets().size() == 1,
                        "Did not reach elevated work " + site.details()))
                .thenExecute(() -> h.assertTrue(access.walked && access.rose && site.be.pause(),
                        "Skipped the ground or shaft before removal " + site.details()))
                .thenWaitUntil(() -> h.assertTrue(site.be.paused(), "Did not leave the working floor " + site.details()))
                .thenExecute(() -> h.assertTrue(site.worker.constructionStation() == null && !site.worker.isNoGravity()
                        && site.worker.getY() < site.be.shaft().getY() + 0.5, "Still airborne after pause " + site.details()))
                .thenSucceed();
    }

    @GameTest(template = "huge", batch = "construction_access", timeoutTicks = 400)
    public static void reloadedClearanceFlightAboveTheDockLandsAndReentersOnFoot(GameTestHelper h) {
        var site = start(h);
        var worker = site.worker;
        var access = new Access();
        var old = Vec3.atBottomCenterOf(h.absolutePos(DOCK)).add(0, 4.3, 0);
        float health = worker.getHealth();
        h.startSequence().thenWaitUntil(() -> h.assertTrue(site.be.instruction(worker) != null, "No assignment"))
                .thenExecute(() -> {
                    // 旧版では作業範囲外の待機台の真上で無重力のまま保存されることがあった。
                    io.github.genichimaruo.singulo.test.harness.TestFixtures.moveTo(worker, old, 0, 0);
                    worker.setOnGround(false);
                    worker.setDeltaMovement(Vec3.ZERO);
                    var saved = worker.saveWithoutId(new CompoundTag());
                    saved.putBoolean("NoGravity", true);
                    saved.putBoolean("construction_flight", true);
                    worker.load(saved);
                    h.assertTrue(worker.isNoGravity() && site.be.getBlockPos().equals(worker.constructionStation()),
                            "Failed to restore suspended worker");
                }).thenIdle(3).thenExecute(() -> {
                    h.assertTrue(!worker.isNoGravity() && worker.getY() < old.y, "Did not descend " + site.details());
                    h.onEachTick(() -> access.observe(h, site));
                }).thenWaitUntil(() -> h.assertTrue(site.be.clearingTargets().size() == 1,
                        "Did not resume clearance " + site.details()))
                .thenExecute(() -> {
                    h.assertTrue(access.walked && access.rose && worker.getHealth() == health,
                            "Unsafe recovery from old flight " + site.details());
                    site.be.cancel();
                }).thenWaitUntil(() -> h.assertTrue(!site.be.active() && worker.constructionStation() == null
                        && !worker.isNoGravity(), "Still airborne after cancellation " + site.details()))
                .thenSucceed();
    }
}
