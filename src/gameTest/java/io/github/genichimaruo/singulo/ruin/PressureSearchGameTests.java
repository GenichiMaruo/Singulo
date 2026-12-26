package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PressureSearchGameTests {
    private static BlockPos edge(GameTestHelper h, int distance) {
        var far = h.absolutePos(new BlockPos(3, 5, 3)).offset(distance, 0, 52_000);
        var p = new BlockPos((far.getX() & ~15) + 15, far.getY(), (far.getZ() & ~15) + 8);
        h.getLevel().getChunkAt(p);
        h.assertFalse(h.getLevel().isLoaded(p.east()), "探索前から隣が読み込まれている");
        return p;
    }

    @GameTest(template = "empty")
    public static void bulkheadSearchSkipsUnloadedChunks(GameTestHelper h) {
        var p = edge(h, 59_000);
        var room = PressureRoomSeal.Room.SPHERE;
        var gate = PressureRoomSeal.gate(h.getLevel(), p, room);
        h.assertTrue(gate == null && !h.getLevel().isLoaded(p.east(room.reach)), "隔壁を探すために別のチャンクを読み込んだ");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void alarmWaitsForEntireLampArea(GameTestHelper h) {
        var p = edge(h, 60_000);
        IntrusionAlarm.setLights(h.getLevel(), p, true);
        h.assertFalse(h.getLevel().isLoaded(p.east()), "警告灯を探すために別のチャンクを読み込んだ");
        h.succeed();
    }
}
