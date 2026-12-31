package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** 仲間どうしの挨拶: 会ったときに1回だけ。並んでいる間は繰り返さない。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidGreetingGameTests {
    private static final BlockPos LEFT = new BlockPos(3, 1, 7), RIGHT = new BlockPos(5, 1, 7), FAR = new BlockPos(12, 1, 7);

    private AndroidGreetingGameTests() {}

    @GameTest(template = "huge", timeoutTicks = 1400)
    public static void neighborsGreetOnlyOnce(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var a = android(h, owner, LEFT);
        var b = android(h, owner, RIGHT);
        int[] hellos = count(h, a, b);
        h.runAfterDelay(RuinAndroid.PEER_AWAY_TICKS + 120, () -> {
            h.assertTrue(hellos[0] == 1 && hellos[1] == 1, "並んでいる仲間への挨拶の回数: " + hellos[0] + "・" + hellos[1]);
            h.succeed();
        });
    }

    @GameTest(template = "huge", timeoutTicks = 1500)
    public static void returningPeerIsGreetedAgain(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        var a = android(h, owner, LEFT);
        var b = android(h, owner, RIGHT);
        int[] hellos = count(h, a, b);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(hellos[0] == 1 && hellos[1] == 1, "会ったときの挨拶を待つ"))
                .thenExecute(() -> b.snapTo(Vec3.atBottomCenterOf(h.absolutePos(FAR))))
                .thenIdle(RuinAndroid.PEER_AWAY_TICKS + 40)
                .thenExecute(() -> h.assertTrue(hellos[0] == 1, "離れている間に挨拶した"))
                .thenExecute(() -> b.snapTo(Vec3.atBottomCenterOf(h.absolutePos(RIGHT))))
                .thenWaitUntil(() -> h.assertTrue(hellos[0] == 2 && hellos[1] == 2, "戻った仲間への挨拶を待つ"))
                .thenSucceed();
    }

    private static RuinAndroid android(GameTestHelper h, UUID owner, BlockPos at) {
        h.setBlock(at.below(), Blocks.STONE);
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.LOAD);
        a.setNoAi(true);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        a.makeGuard(owner, h.absolutePos(at.below()), RuinAndroid.MODE_GUARD, 0);
        a.setCharge(a.maxCharge());
        h.getLevel().addFreshEntity(a);
        return a;
    }

    /** それぞれが挨拶を始めた回数。 */
    private static int[] count(GameTestHelper h, RuinAndroid... androids) {
        int[] hellos = new int[androids.length];
        boolean[] was = new boolean[androids.length];
        h.onEachTick(() -> {
            for (int i = 0; i < androids.length; i++) {
                boolean now = androids[i].gesture() == RuinAndroid.GESTURE_HELLO;
                if (now && !was[i]) hellos[i]++;
                was[i] = now;
            }
        });
        return hellos;
    }
}
