package io.github.genichimaruo.singulo.forge;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.reactor.RogueBlackHoleBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class JetForgeRemnantGameTests {
    private static final BlockPos CONTROLLER = new BlockPos(6, 2, 3);
    private static final BlockPos CENTER = BlockPos.containing(JetForgeLayout.core(CONTROLLER, Direction.SOUTH));

    private static void absorb(JetForgeBlockEntity forge, ServerLevel level) throws ReflectiveOperationException {
        var back = JetForgeBlockEntity.class.getDeclaredField("back");
        back.setAccessible(true);
        back.set(forge, Direction.SOUTH);
        var absorb = JetForgeBlockEntity.class.getDeclaredMethod("absorbRemnant", ServerLevel.class);
        absorb.setAccessible(true);
        absorb.invoke(forge, level);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void forgeWaitsForCenterChunk(GameTestHelper h) throws ReflectiveOperationException {
        var clear = JetForgeBlockEntity.class.getDeclaredMethod("centerClear", Level.class, Direction.class);
        clear.setAccessible(true);
        var level = h.getLevel();
        PendingChunks.check(h, 228_000, pos -> {
            var forge = new JetForgeBlockEntity(pos, SinguloBlocks.JET_FORGE_CORE.get().defaultBlockState());
            try {
                h.assertFalse((boolean) clear.invoke(forge, level, Direction.SOUTH), "未確認の炉心を空気と判定した");
                absorb(forge, level);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null, "炉心を探して地形を読み込んだ");
        });
        h.succeed();
    }

    private static JetForgeBlockEntity build(GameTestHelper h) {
        h.setBlock(CONTROLLER, SinguloBlocks.JET_FORGE_CORE.get());
        h.setBlock(CENTER, SinguloBlocks.ROGUE_BLACK_HOLE.get());
        RogueBlackHoleBlockEntity hole = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CENTER);
        hole.setCore(1234.0, 0);
        hole.setStable(true);
        return io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROLLER);
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void detachedForgeCannotTakeTheNewCoresRemnant(GameTestHelper h) throws ReflectiveOperationException {
        var old = build(h);
        h.setBlock(CONTROLLER, Blocks.AIR);
        h.setBlock(CONTROLLER, SinguloBlocks.JET_FORGE_CORE.get());
        JetForgeBlockEntity current = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, CONTROLLER);
        absorb(old, h.getLevel());
        h.assertTrue(old.blackHole() == JetForgeBlockEntity.BH_NONE && h.getBlockState(CENTER).is(SinguloBlocks.ROGUE_BLACK_HOLE.get()),
                "取り外した制御核が野良ブラックホールを奪った");
        absorb(current, h.getLevel());
        absorb(current, h.getLevel());
        h.assertTrue(current.blackHole() == JetForgeBlockEntity.BH_ACTIVE && current.blackHoleMass() == 1234.0
                && h.getBlockState(CENTER).isAir(), "新しい制御核への取り込みは一度だけ");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge")
    public static void removingForgeDuringRecaptureLeavesOneRemnant(GameTestHelper h) throws ReflectiveOperationException {
        var forge = build(h);
        var at = h.absolutePos(CENTER);
        Consumer<BlockEvent.NeighborNotifyEvent> breakCore = event -> {
            if (event.getLevel() == h.getLevel() && event.getPos().equals(at) && event.getState().isAir()) {
                h.setBlock(CONTROLLER, Blocks.AIR);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(breakCore);
        try {
            absorb(forge, h.getLevel());
        } finally {
            MinecraftForge.EVENT_BUS.unregister(breakCore);
        }
        h.assertTrue(h.getBlockState(CONTROLLER).isAir(), "取り込み中の制御核を外せなかった");
        h.assertTrue(forge.blackHole() == JetForgeBlockEntity.BH_NONE && h.getLevel().getBlockEntity(at) instanceof RogueBlackHoleBlockEntity hole
                && hole.mass() == 1234.0 && hole.stable(), "取り込み中の撤去で野良ブラックホールが消えた");
        h.succeed();
    }
}
