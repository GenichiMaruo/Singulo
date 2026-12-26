package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ChunkPos;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class BossSearchGameTests {
    @GameTest(template = "forge")
    public static void leviathanKeepsBothPillarRadiusLimits(GameTestHelper h) throws ReflectiveOperationException {
        var home = new BlockPos(2, 1, 3);
        for (int radius = 10; radius <= 16; radius++) {
            h.setBlock(home.east(radius).above(6), Blocks.STONE);
            if (radius != 13) h.setBlock(home.east(radius).above(4), Blocks.STONE);
        }
        var boss = SinguloEntities.ERGOSPHERE_LEVIATHAN.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boss.awaken(h.absolutePos(home));
        var search = ErgosphereLeviathan.class.getDeclaredMethod("findPillars", ServerLevel.class);
        search.setAccessible(true);
        search.invoke(boss, h.getLevel());
        var marks = ErgosphereLeviathan.class.getDeclaredField("pillarMarks");
        marks.setAccessible(true);
        var found = (java.util.List<?>) marks.get(boss);
        for (int radius = 10; radius <= 16; radius++) {
            var expected = radius >= 11 && radius <= 15 && radius != 13;
            var marker = Vec3.atCenterOf(h.absolutePos(home.east(radius).above(6)));
            h.assertTrue(found.contains(marker) == expected, "半径または下の支えの判定が違う " + radius);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void leviathanOnlyLooksForPillarsInLoadedChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var far = h.absolutePos(new BlockPos(3, 2, 3)).offset(84_000, 0, 58_000);
        var home = ChunkPos.containing(far).getBlockAt(15, far.getY(), 8);
        level.getChunkAt(home);
        h.assertFalse(level.isLoaded(home.east(12)), "柱の探索前に隣が読み込まれている");
        var boss = SinguloEntities.ERGOSPHERE_LEVIATHAN.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boss.awaken(home);
        var search = ErgosphereLeviathan.class.getDeclaredMethod("findPillars", ServerLevel.class);
        search.setAccessible(true);
        search.invoke(boss, level);
        h.assertFalse(level.isLoaded(home.east(12)), "柱を探すために隣のチャンクを読み込んだ");
        h.succeed();
    }
}
