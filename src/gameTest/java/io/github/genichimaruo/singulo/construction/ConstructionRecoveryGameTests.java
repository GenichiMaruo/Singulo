package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.STATION;
import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

/** 実際に受け取って昇降した護衛を押し出す。落下・着地・再上昇・設置・帰還は通常のAIに任せる。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionRecoveryGameTests {
    private enum Incident { GROUND, LEDGE, EDGE }

    @GameTest(template = "huge", batch = "construction_recovery", timeoutTicks = 400)
    public static void fallenBuilderReentersLiftFromGround(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        recover(h, Incident.GROUND);
    }

    @GameTest(template = "huge", batch = "construction_recovery", timeoutTicks = 400)
    public static void fallenBuilderReentersLiftFromLowerLedge(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        recover(h, Incident.LEDGE);
    }

    @GameTest(template = "huge", batch = "construction_recovery", timeoutTicks = 400)
    public static void builderBrakesAtOpenLiftThreshold(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        recover(h, Incident.EDGE);
    }

    private static void recover(GameTestHelper h, Incident incident) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xFA11, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
        var drop = STATION.west(2).north();
        if (incident == Incident.LEDGE) h.setBlock(drop, Blocks.STONE);
        var ground = h.absolutePos(drop);
        int expectedY = ground.getY() + (incident == Incident.LEDGE ? 1 : 0);
        h.setBlock(STATION, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, Direction.NORTH));
        ConstructionStationBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, STATION);
        be.setOwner(owner);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, card);
        var target = plan.controller.offset(-2, 3, -2);
        plan.layout.forEach((p, state) -> {
            if (!p.equals(target)) level.setBlock(p, state, Block.UPDATE_ALL);
        });
        var part = plan.layout.get(target).getBlock().asItem();
        be.inventory().setStackInSlot(0, card);
        be.inventory().setStackInSlot(1, new ItemStack(part));
        be.energy().receiveEnergy(2 * ConstructionStationBlockEntity.COST, false);
        h.assertTrue(be.start(), "Station rejected start");

        class Progress implements Runnable {
            boolean pushed, fell, landed, ascended, resumed;

            @Override
            public void run() {
                if (!level.isEmptyBlock(target)) {
                    h.assertTrue(resumed, "Placed the last pylon before returning to the work floor");
                    return;
                }
                var step = be.instruction(worker);
                if (!pushed) {
                    if (step == null || step.action() != Action.PLACE || !step.target().equals(target)
                            || worker.getBlockY() != target.getY() || worker.floating() || !worker.onGround()) return;
                    h.assertTrue(worker.inventory().countItem(part) == 1, "Worker reached the top without its part");
                    worker.getNavigation().stop();
                    worker.setDeltaMovement(Vec3.ZERO);
                    pushed = true;
                    if (incident == Incident.EDGE) {
                        // 手すりのない昇降口で、中心が床の外へ出るだけの慣性を与える。
                        worker.moveTo(Vec3.atBottomCenterOf(be.landing()).add(0, 0, -0.38));
                        worker.setOnGround(true);
                        worker.move(MoverType.SELF, new Vec3(0, -0.08, -0.5));
                        h.assertTrue(worker.blockPosition().equals(be.landing()), "Stepped through the lift opening");
                    } else {
                        // 外力で手すりを越えた直後を再現する。高さは変えず、落下そのものはゲーム内の重力で行う。
                        worker.moveTo(Vec3.atBottomCenterOf(ground.atY(target.getY())));
                        worker.setOnGround(false);
                    }
                    return;
                }
                h.assertTrue(be.getBlockPos().equals(worker.constructionStation()) && worker.inventory().countItem(part) == 1
                        && be.inventory().getStackInSlot(1).isEmpty(), "Recovery lost the worker or moved its cargo");
                if (incident == Incident.EDGE) {
                    h.assertTrue(worker.getY() >= target.getY() - 0.1, "Worker fell instead of braking");
                } else {
                    if (worker.getY() < target.getY() - 0.4) fell = true;
                    if (fell && !landed && worker.onGround()) {
                        h.assertTrue(Math.abs(worker.getY() - expectedY) < 0.01, "Landed at the wrong height");
                        landed = true;
                    }
                    if (landed && worker.floating() && worker.getY() > expectedY + 0.1
                            && worker.blockPosition().atY(be.shaft().getY()).equals(be.shaft())) ascended = true;
                    if (!ascended) return;
                }
                if (worker.getBlockY() == target.getY() && worker.onGround() && !worker.floating()
                        && step != null && step.action() == Action.PLACE && step.target().equals(target)) resumed = true;
            }
        }
        var progress = new Progress();
        h.onEachTick(progress);
        h.succeedWhen(() -> {
            h.assertTrue(progress.resumed && be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    incident + " at " + worker.position() + ", " + be.status() + ", " + be.instruction(worker)
                            + ", pushed=" + progress.pushed + ", fell=" + progress.fell + ", landed=" + progress.landed
                            + ", ascended=" + progress.ascended);
            h.assertTrue(plan.matches(level, target) && be.energy().getEnergyStored() == ConstructionStationBlockEntity.COST,
                    "Recovery skipped or double-charged placement");
            h.assertTrue(worker.isAlive() && worker.constructionStation() == null && !worker.floating()
                    && worker.getY() < ground.getY() + 0.5 && worker.inventory().countItem(part) == 0
                    && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(), "Unsafe return or lost cargo");
        });
    }
}
