package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.block.Soundproofing;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class SoundproofPanelGameTests {
    private SoundproofPanelGameTests() {}

    @GameTest(template = "empty")
    public static void panelMustBeBetweenListenerAndSource(GameTestHelper helper) {
        var level = helper.getLevel();
        var panel = SinguloBlocks.SOUNDPROOF_PANEL.get();
        BlockPos wall = new BlockPos(3, 2, 2);
        Vec3 ear = helper.absolutePos(new BlockPos(1, 2, 2)).getCenter();
        Vec3 source = helper.absolutePos(new BlockPos(5, 2, 2)).getCenter();
        helper.setBlock(wall.west(), Blocks.STONE);
        helper.setBlock(wall.above(), panel);
        assertLegacyEqual(helper, Soundproofing.volume(level, ear, source, 0.8F), 0.8F, "普通の壁や経路外のパネルが音を弱めた");
        helper.setBlock(wall, panel);
        assertLegacyEqual(helper, Soundproofing.volume(level, ear, source, 0.8F), 0.2F, "普通の壁の奥の防音パネルが効かない");
        Vec3 near = helper.absolutePos(wall.east()).getCenter();
        assertLegacyEqual(helper, Soundproofing.volume(level, near, source, 0.8F), 0.8F, "同じ側へ移動しても音量が戻らない");
        helper.setBlock(wall.east(), panel);
        assertLegacyEqual(helper, Soundproofing.volume(level, source, ear, 0.8F), 0.2F, "逆向きや二重の壁で減音率が違う");
        helper.setBlock(wall, Blocks.AIR);
        helper.setBlock(wall.east(), Blocks.AIR);
        assertLegacyEqual(helper, Soundproofing.volume(level, ear, source, 0.8F), 0.8F, "撤去しても音量が戻らない");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void panelBlocksSlantedAndVerticalSound(GameTestHelper helper) {
        var level = helper.getLevel();
        var panel = SinguloBlocks.SOUNDPROOF_PANEL.get();
        BlockPos center = new BlockPos(3, 3, 3);
        Vec3 ear = helper.absolutePos(new BlockPos(1, 1, 1)).getCenter();
        Vec3 source = helper.absolutePos(new BlockPos(5, 5, 5)).getCenter();
        helper.setBlock(center.below(), panel);
        assertLegacyEqual(helper, Soundproofing.volume(level, ear, source, 1F), 1F, "角に触れただけで音が弱まった");
        helper.setBlock(center.below(), Blocks.AIR);
        helper.setBlock(center, panel);
        assertLegacyEqual(helper, Soundproofing.volume(level, ear, source, 1F), 0.25F, "斜めに通る音が弱まらない");
        Vec3 top = helper.absolutePos(center.above(2)).getCenter();
        Vec3 bottom = helper.absolutePos(center.below(2)).getCenter();
        assertLegacyEqual(helper, Soundproofing.volume(level, top, bottom, 1F), 0.25F, "床を通る音が弱まらない");
        assertLegacyEqual(helper, Soundproofing.volume(level, top, top, 1F), 1F, "同じ位置の音が弱まった");
        helper.succeed();
    }
    private static void assertLegacyEqual(net.minecraft.gametest.framework.GameTestHelper helper, Object actual, Object expected, String detail) {
        helper.assertTrue(java.util.Objects.equals(actual, expected), detail + ": expected " + expected + ", got " + actual);
    }
}
