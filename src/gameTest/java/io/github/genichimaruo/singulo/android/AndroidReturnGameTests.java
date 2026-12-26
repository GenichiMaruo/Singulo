package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.construction.ConstructionWorkerGameTests.guard;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 採掘から歩いて戻れないアンドロイドの帰り道（{@link AndroidReturn}）。地面は y=0〜8 の石で、x=5〜12 の下に洞窟がある。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class AndroidReturnGameTests {
    private static final BlockPos HOME = new BlockPos(1, 9, 3);

    private AndroidReturnGameTests() {}

    private static RuinAndroid android(GameTestHelper h, BlockPos at) {
        for (var p : BlockPos.betweenClosed(0, 0, 0, 14, 8, 6)) h.setBlock(p, Blocks.STONE);
        for (var p : BlockPos.betweenClosed(5, 1, 3, 12, 3, 3)) h.setBlock(p, Blocks.AIR);
        var a = guard(h, new UUID(0x0C4E, h.absolutePos(HOME).asLong()), HOME);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        return a;
    }

    /** 鉱石の下の洞窟で終わる道は選ばない。洞窟から手が届く所や、歩いて着ける所は、これまでどおり向かう。 */
    @GameTest(template = "huge", skyAccess = true)
    public static void minersDoNotFollowPathsThatEndInACaveBelow(GameTestHelper h) {
        var a = android(h, new BlockPos(1, 9, 2));
        // 階段で洞窟へ降りる。最後の段差は2マスで、降りられるが登れない。
        for (var p : BlockPos.betweenClosed(5, 1, 3, 12, 1, 3)) h.setBlock(p, Blocks.STONE);
        for (var p : BlockPos.betweenClosed(5, 2, 3, 6, 3, 3)) h.setBlock(p, Blocks.STONE);
        for (int i = 0; i < 5; i++) {
            for (int y = 8 - i; y <= 8; y++) h.setBlock(new BlockPos(2 + i, y, 3), Blocks.AIR);
        }
        for (int y = 2; y <= 8; y++) h.setBlock(new BlockPos(7, y, 3), Blocks.AIR);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(a.onGround(), "Still falling")).thenExecute(() -> {
            Vec3 from = a.position();
            var buried = h.absolutePos(new BlockPos(12, 8, 3));
            // 地表は手前で塞ぐ: 近づける所は、階段の先の洞窟だけになる。
            for (var p : BlockPos.betweenClosed(4, 9, 0, 14, 14, 6)) if (p.getZ() != 3 || p.getX() > 7) h.setBlock(p, Blocks.STONE);
            // 固体への道は真上の空いたマスへ向かう。鉱石の上に、どこからも入れない空洞を置く。
            for (int y = 9; y <= 10; y++) h.setBlock(new BlockPos(12, y, 3), Blocks.AIR);
            var lure = a.getNavigation().createPath(buried, 1);
            h.assertTrue(lure != null && !lure.canReach() && lure.getEndNode().y < from.y - 3, "Expected a path into the cave: " + lure);
            h.assertTrue(AndroidReturn.leadsBelow(from, lure, Vec3.atCenterOf(buried), 4), "Would walk into the cave");
            var roof = h.absolutePos(new BlockPos(12, 4, 3));
            var near = a.getNavigation().createPath(roof, 1);
            h.assertTrue(near != null && !AndroidReturn.leadsBelow(from, near, Vec3.atCenterOf(roof), 4), "Refused ore within reach of the cave");
            a.discard();
        }).thenSucceed();
    }

    /** 洞窟にいても、採掘に出ていない個体は動かさない。採掘に出た個体は、保存し直しても帰ってくる。 */
    @GameTest(template = "huge", timeoutTicks = 1200, skyAccess = true)
    public static void onlyMinersAreBroughtBackAndTheTripIsSaved(GameTestHelper h) {
        var cave = new BlockPos(9, 1, 3);
        var a = android(h, cave);
        h.startSequence().thenIdle(400).thenExecute(() -> {
            h.assertTrue(a.getY() < h.absolutePos(HOME).getY() - 4, "Moved an android that never went mining");
            a.homeward().depart();
            var tag = io.github.genichimaruo.singulo.test.harness.TestNbt.save(a);
            a.homeward().arrive();
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(a, tag);
            h.assertTrue(a.homeward().away(), "Forgot the trip after a reload");
        }).thenWaitUntil(() -> h.assertTrue(a.position().distanceTo(Vec3.atBottomCenterOf(h.absolutePos(HOME))) < 3.5 && a.onGround(),
                "Did not return: " + h.relativeVec(a.position()))).thenExecute(() -> {
            h.assertFalse(a.homeward().away(), "Still marked as away");
            a.discard();
        }).thenSucceed();
    }
}
