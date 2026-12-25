package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class WorkerSiteGameTests {
    private static RuinAndroid worker(GameTestHelper h) {
        var android = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        android.snapTo(h.absolutePos(new BlockPos(3, 2, 3)).getCenter());
        android.setNoAi(true);
        return android;
    }

    private static boolean pending(GameTestHelper h, BlockPos pos) {
        return h.getLevel().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null;
    }

    @GameTest(template = "empty")
    public static void pendingDockKeepsItsGuardAssignment(GameTestHelper h) throws ReflectiveOperationException {
        var android = worker(h);
        PendingChunks.check(h, 208_000, pos -> {
            android.setStandbyDock(pos);
            h.assertTrue(android.standbyDock(h.getLevel()) == null && pos.equals(android.standbyDock()) && pending(h, pos),
                    "待機ドックの準備中に割り当てを取り消した");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pendingConstructionStationKeepsItsBuilder(GameTestHelper h) throws ReflectiveOperationException {
        var goal = new AndroidConstructionGoal(worker(h));
        PendingChunks.check(h, 210_000, pos -> {
            goal.assign(pos);
            h.assertTrue(goal.validStation() && pending(h, pos), "建設ステーションの準備中に担当を取り消した");
            goal.tick();
            h.assertTrue(pos.equals(goal.station()) && pending(h, pos), "建設ステーションを同期読み込みした");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pendingPitKeepsItsMinerWaiting(GameTestHelper h) throws ReflectiveOperationException {
        var goal = new AndroidMiningGoal(worker(h));
        PendingChunks.check(h, 212_000, pos -> {
            goal.assign(pos, pos.north());
            goal.tick();
            h.assertTrue(pos.equals(goal.station()) && pending(h, pos), "準備中の採掘場を同期読み込みした");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void guardWaitsBeforeDecidingHomeWasRemoved(GameTestHelper h) throws ReflectiveOperationException {
        var guard = worker(h);
        PendingChunks.check(h, 214_000, pos -> {
            guard.makeGuard(new UUID(3, 14), pos, RuinAndroid.MODE_GUARD, 25);
            guard.tickCount = 20;
            guard.tick();
            h.assertTrue(pos.equals(guard.home()) && !guard.orphan() && pending(h, pos), "準備中の拠点を撤去済みと判定した");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void legacyGuardRetainsPendingHomeAcrossSave(GameTestHelper h) throws ReflectiveOperationException {
        var guard = worker(h);
        PendingChunks.check(h, 216_000, pos -> {
            guard.makeGuard(new UUID(3, 15), pos, RuinAndroid.MODE_GUARD, 25);
            var tag = io.github.genichimaruo.singulo.test.harness.TestNbt.save(guard);
            tag.remove("home_dimension");
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(guard, tag);
            guard.tick();
            var saved = io.github.genichimaruo.singulo.test.harness.TestNbt.save(guard);
            h.assertTrue(!guard.orphan() && guard.home() == null && !saved.contains("home_dimension")
                    && io.github.genichimaruo.singulo.compat.NbtCompat.readBlockPos(saved, "home").orElseThrow().equals(pos) && pending(h, pos),
                    "旧ワールドの未確認の拠点を失ったか、読み込みを待った");
        });
        h.succeed();
    }
}
