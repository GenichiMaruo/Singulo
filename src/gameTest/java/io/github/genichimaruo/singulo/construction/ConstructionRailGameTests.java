package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionRailGameTests {
    @GameTest(template = "empty")
    public static void railsFollowThePlannedBoundaryAndLeaveTheLiftOpen(GameTestHelper h) {
        var level = h.getLevel();
        var floor = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        var middle = h.absolutePos(new BlockPos(2, 1, 2));
        var low = middle.north().west();
        var high = middle.south().east().above(2);
        for (var opening : Direction.Plane.HORIZONTAL) {
            var shaft = middle.relative(opening, 2).below();
            for (var pos : BlockPos.betweenClosed(low, high.atY(low.getY()))) {
                // まだ隣の床が一枚もない状態でも、内側に手すりは立てない。
                var state = floor.connected(level, pos, low, high, shaft);
                int mask = ConstructionScaffoldBlock.rails(state, level, pos);
                for (var side : Direction.Plane.HORIZONTAL) {
                    boolean door = pos.equals(middle.relative(opening)) && side == opening;
                    boolean boundary = side.getAxis() == Direction.Axis.X
                            ? pos.getX() - middle.getX() == side.getStepX()
                            : pos.getZ() - middle.getZ() == side.getStepZ();
                    h.assertTrue(ConstructionScaffoldBlock.hasRail(mask, side) == (boundary && !door),
                            "Wrong edge at " + pos + " facing " + side + " with lift " + opening);
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void guardWalksAlongTheRailWithoutSteppingOverIt(GameTestHelper h) {
        var level = h.getLevel();
        var floor = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        var opening = h.absolutePos(new BlockPos(2, 1, 1));
        var low = opening.west();
        var high = opening.east().south(2).above(2);
        var shaft = opening.north().below();
        var edge = opening.east();
        level.setBlock(edge, floor.connected(level, edge, low, high, shaft), Block.UPDATE_ALL);
        level.setBlock(opening, floor.connected(level, opening, low, high, shaft), Block.UPDATE_ALL);
        var worker = h.spawn(SinguloEntities.BLADE_ANDROID.get(), Vec3.atBottomCenterOf(new BlockPos(3, 2, 1)));
        TestScope.of(h).defer(worker::discard);
        worker.setOnGround(true);
        var start = worker.position();
        var context = CollisionContext.of(worker);
        var motion = new Vec3(0, -0.08, -0.9);
        var shape = level.getBlockState(edge).getCollisionShape(level, edge, context);
        var collisions = new java.util.ArrayList<AABB>();
        for (var candidate : level.getBlockCollisions(worker, worker.getBoundingBox().expandTowards(motion)))
            collisions.addAll(candidate.toAabbs());
        worker.move(MoverType.SELF, motion);
        // 遠い座標では int + float で0.5マス以上丸まるため、実際に接触した面をローカル座標で確かめる。
        double contact = worker.getBoundingBox().minZ - edge.getZ();
        h.assertTrue(Math.abs(contact - ConstructionScaffoldBlock.RAIL_WIDTH) < 0.001 && worker.horizontalCollision
                && Math.abs(worker.getY() - start.y) < 0.001, "Android crossed or stepped onto the safety rail: "
                + start + " -> " + worker.position() + ", edge=" + edge + ", contact=" + contact + ", shape=" + shape.toAabbs()
                + ", step=" + worker.maxUpStep() + ", grounded=" + worker.onGround() + ", collisions=" + collisions);
        worker.snapTo(start);
        worker.setOnGround(true);
        worker.move(MoverType.SELF, new Vec3(-1, -0.08, 0));
        h.assertTrue(worker.position().distanceToSqr(Vec3.atBottomCenterOf(opening.above())) < 0.001,
                "Rail blocked the center of the outer walkway");
        worker.move(MoverType.SELF, new Vec3(0, 0, -1));
        h.assertTrue(worker.blockPosition().equals(shaft.atY(opening.getY() + 1)), "Lift opening was blocked");

        var upper = edge.above();
        level.setBlock(upper, floor.connected(level, upper, low, high, shaft), Block.UPDATE_ALL);
        h.assertTrue(level.getBlockState(edge).getCollisionShape(level, edge, context).max(Direction.Axis.Y) == 1
                && level.getBlockState(upper).getCollisionShape(level, upper, context).max(Direction.Axis.Y) > 2,
                "The old rail protrudes through the new deck, or the new rail is missing");
        h.succeed();
    }
}
