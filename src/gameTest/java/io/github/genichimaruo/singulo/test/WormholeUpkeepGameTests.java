package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.wormhole.WormholeData;
import io.github.genichimaruo.singulo.wormhole.WormholeMouthBlockEntity;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.entity.BlockEntity;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** チャンクの途中保存で燃料や拡大・縮小までの時間が巻き戻らないこと。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class WormholeUpkeepGameTests {
    private static WormholeMouthBlockEntity mouth(GameTestHelper h, int grace, double burn) {
        BlockPos at = new BlockPos(3, 2, 3);
        h.setBlock(at, SinguloBlocks.WORMHOLE_MOUTH.get());
        WormholeMouthBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        be.setData(new WormholeData(h.getLevel().getRandom().nextLong(), 0));
        var registries = h.getLevel().registryAccess();
        var tag = be.saveWithoutMetadata(registries);
        tag.putInt("grace", grace);
        tag.putDouble("burn", burn);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, tag, registries);
        return be;
    }

    private static void tick(GameTestHelper h, WormholeMouthBlockEntity be) {
        WormholeMouthBlockEntity.serverTick(h.getLevel(), be.getBlockPos(), be.getBlockState(), be);
    }

    @GameTest(template = "empty")
    public static void wormholeUpkeepMarksChangedChunks(GameTestHelper h) {
        var be = mouth(h, 2, 2);
        var chunk = h.getLevel().getChunkAt(be.getBlockPos());
        for (String step : new String[]{"猶予の消費", "猶予の終了", "燃料の消費", "燃料の終了", "縮小待ち"}) {
            chunk.tryMarkSaved();
            tick(h, be);
            h.assertTrue(chunk.isUnsaved(), step + "が保存されない");
        }
        var tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertTrue(tag.getIntOr("grace", 0) == 0 && tag.getDoubleOr("burn", 0.0D) == 0 && tag.getIntOr("starve", 0) == 2,
                "猶予・燃料・縮小待ちが正しい順番で進まない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void wormholeGrowthSurvivesReload(GameTestHelper h) {
        var be = mouth(h, 0, 200);
        be.setTargetSize(2);
        int split = 35;
        for (int i = 0; i < split; i++) tick(h, be);
        var level = h.getLevel();
        var registries = level.registryAccess();
        var restored = (WormholeMouthBlockEntity) BlockEntity.loadStatic(be.getBlockPos(), be.getBlockState(),
                be.saveWithFullMetadata(registries), registries);
        level.setBlockEntity(restored);
        for (int i = split; i < WormholeMouthBlockEntity.GROW_TICKS - 1; i++) tick(h, restored);
        h.assertTrue(restored.size() == 1, "再読み込みで予定より早く拡大した");
        tick(h, restored);
        h.assertTrue(restored.size() == 2, "再読み込み前に燃料を使った35 tick分が失われた");
        h.succeed();
    }
}
