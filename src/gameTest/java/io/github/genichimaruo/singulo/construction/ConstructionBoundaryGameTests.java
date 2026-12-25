package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity.Action;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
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

/** 作業中の護衛だけを外周で止める。完工後は自力で同じ昇降口を通って降りる。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionBoundaryGameTests {
    @GameTest(setupTicks = 20, template = "empty")
    public static void constructionWaitsForReadableChunks(GameTestHelper h) throws ReflectiveOperationException {
        PendingChunks.check(h, 78_000, p -> {
            var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
            SinguloComponents.set(card, SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
            var plan = new ConstructionPlan(p, Direction.SOUTH, card);
            h.assertFalse(plan.loaded(h.getLevel()), "準備中の現場を着工可能と判定した");
        });
        h.succeed();
    }

    @GameTest(template = "huge", batch = "construction_boundary", timeoutTicks = 400)
    public static void airborneGuardStaysInsideAllEdgesAndCorners(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        exercise(h, MoverType.SELF);
    }

    @GameTest(template = "huge", batch = "construction_boundary", timeoutTicks = 400)
    public static void guardResistsRepeatedPistonPushesAtOpenLiftThenReturns(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.snapshotBounds(h);
        exercise(h, MoverType.PISTON);
    }

    private static void exercise(GameTestHelper h, MoverType mover) {
        var level = h.getLevel();
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 0, 14)) h.setBlock(p, Blocks.STONE);
        var owner = new UUID(0xED6E, h.absolutePos(STATION).asLong());
        var worker = guard(h, owner);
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
            int pushes;
            boolean descended;

            private void checkInside(String event) {
                var box = worker.getBoundingBox();
                h.assertTrue(box.minX >= plan.low.getX() - 1e-6 && box.maxX <= plan.high.getX() + 1.0 + 1e-6
                                && box.minZ >= plan.low.getZ() - 1e-6 && box.maxZ <= plan.high.getZ() + 1.0 + 1e-6
                                && box.minY >= target.getY() - 0.01,
                        mover + " " + event + " put " + box + " outside " + plan.low + ".." + plan.high);
            }

            private void airborne(BlockPos feet) {
                h.assertTrue(be.ownsFloor(feet.below()), "Missing scaffold at " + feet.below());
                worker.getNavigation().stop();
                worker.moveTo(Vec3.atBottomCenterOf(feet).add(0, 1.55, 0));
                worker.setDeltaMovement(Vec3.ZERO);
                worker.setOnGround(false);
                checkInside("before push");
            }

            private void push(Vec3 motion) {
                if (mover == MoverType.SELF) worker.setDeltaMovement(motion);
                worker.move(mover, motion);
                checkInside("push " + (++pushes) + " by " + motion);
                if (mover == MoverType.SELF) h.assertTrue(worker.getDeltaMovement().horizontalDistanceSqr() < 1e-8,
                        "Outward momentum carried into next tick at " + worker.position());
            }

            private void testPerimeter() {
                for (int dx = 1; dx >= -1; dx--) {
                    for (int dz = 1; dz >= -1; dz--) {
                        if (dx == 0 && dz == 0) continue;
                        int x = dx < 0 ? plan.low.getX() : dx > 0 ? plan.high.getX() : plan.controller.getX();
                        int z = dz < 0 ? plan.low.getZ() : dz > 0 ? plan.high.getZ() : plan.controller.getZ();
                        airborne(new BlockPos(x, target.getY(), z));
                        // まず中心は内側で体だけがはみ出す距離、次に手すりを飛び越える距離。
                        push(new Vec3(dx * 0.35, 0, dz * 0.35));
                        push(new Vec3(dx * 1.35, 0, dz * 1.35));
                        h.assertTrue(worker.getY() >= target.getY() + 1.4, "Horizontal push lowered the guard");
                    }
                }
                // 斜めの力を受けたときも、縁に沿った成分と落下速度はそのまま残す。
                airborne(be.landing());
                var start = worker.position();
                var diagonal = new Vec3(0.25, -0.1, -0.8);
                worker.setDeltaMovement(diagonal);
                worker.move(MoverType.SELF, diagonal);
                checkInside("sliding along the open edge");
                h.assertTrue(Math.abs(worker.getX() - start.x - 0.25) < 1e-6
                                && Math.abs(worker.getY() - start.y + 0.1) < 1e-6
                                && worker.getDeltaMovement().distanceToSqr(new Vec3(0.25, -0.1, 0)) < 1e-8,
                        "Lost sideways or vertical motion at the edge: " + worker.getDeltaMovement());
            }

            @Override
            public void run() {
                var step = be.instruction(worker);
                if (!level.isEmptyBlock(target)) {
                    h.assertTrue(pushes == (mover == MoverType.SELF ? 16 : 6), "Placed before the last push");
                    if (step != null && step.action() == Action.RETURN && worker.floating()
                            && worker.blockPosition().atY(be.shaft().getY()).equals(be.shaft())
                            && worker.getY() > be.shaft().getY() + 0.5 && worker.getY() < target.getY() - 0.5) {
                        descended = true;
                    }
                    return;
                }
                if (pushes == 0) {
                    if (step == null || step.action() != Action.PLACE || !target.equals(step.target())
                            || worker.getBlockY() != target.getY() || worker.floating() || !worker.onGround()) return;
                    if (mover == MoverType.SELF) testPerimeter();
                    else airborne(be.landing());
                }
                h.assertTrue(be.getBlockPos().equals(worker.constructionStation()) && worker.inventory().countItem(part) == 1
                        && be.inventory().getStackInSlot(1).isEmpty(), "Worker lost the assignment or its last part");
                checkInside("before placement");
                // ピストンの押し出し上限は毎tickリセットされる。途中で位置や慣性を戻さない。
                if (mover == MoverType.PISTON && pushes < 6) push(new Vec3(0, 0, -0.8));
            }
        }
        var progress = new Progress();
        h.onEachTick(progress);
        h.succeedWhen(() -> {
            h.assertTrue(progress.descended && be.status() == ConstructionStationBlockEntity.Status.FINISHED,
                    mover + " at " + worker.position() + ", pushes=" + progress.pushes + ", descended=" + progress.descended
                            + ", " + be.status() + ", " + be.instruction(worker));
            h.assertTrue(plan.matches(level, target) && be.energy().getEnergyStored() == ConstructionStationBlockEntity.COST,
                    "Skipped or double-charged placement");
            h.assertTrue(worker.isAlive() && worker.constructionStation() == null && !worker.floating()
                    && worker.getY() < be.shaft().getY() + 0.5 && worker.inventory().countItem(part) == 0
                    && be.inventory().getStackInSlot(1).isEmpty() && level.getEntitiesOfClass(ItemEntity.class, io.github.genichimaruo.singulo.test.harness.TestFixtures.bounds(h)).isEmpty(),
                    "Unsafe return or lost cargo");
        });
    }
}
