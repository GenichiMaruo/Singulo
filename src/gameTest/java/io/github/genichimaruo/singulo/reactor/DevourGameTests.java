package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class DevourGameTests {
    private static final BlockPos CORE = new BlockPos(7, 7, 7);

    @GameTest(setupTicks = 20, template = "empty")
    public static void horizonWaitsForRemnantSite(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 182_000, p -> h.assertTrue(!EventHorizonTargets.mayLeaveRemnant(level, p)
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                "準備中のチャンクに残骸を置けると判定した"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "micro_order")
    public static void smallHoleTakesTheFourNearestBlocksWithStableTies(GameTestHelper h) {
        var level = h.getLevel();
        var positions = new ArrayList<BlockPos>();
        for (var p : BlockPos.betweenClosed(CORE.offset(-2, -2, -2), CORE.offset(2, 2, 2))) {
            positions.add(p.immutable());
            h.setBlock(p, Blocks.STONE);
        }
        var hole = new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), level);
        var center = h.absolutePos(CORE).getCenter();
        hole.setPos(center);
        hole.work(level, 5);
        positions.sort(Comparator.comparingDouble(p -> h.absolutePos(p).distToCenterSqr(center)));
        for (int i = 0; i < positions.size(); i++) {
            h.assertTrue(h.getBlockState(positions.get(i)).isAir() == (i < 4), "同距離の処理順または1 tick の個数が違う " + i);
        }
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "reactor_replacement")
    public static void reactorDoesNotEatAReplacementChest(GameTestHelper h) throws ReflectiveOperationException {
        replace(h, false, CORE.east(), false);
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "micro_replacement")
    public static void smallHoleDoesNotEatAReplacementChest(GameTestHelper h) throws ReflectiveOperationException {
        replace(h, true, CORE.east(), false);
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "micro_drain")
    public static void smallHoleRechecksTheBlockAfterDrainingIt(GameTestHelper h) throws ReflectiveOperationException {
        replace(h, true, CORE, true);
    }

    @GameTest(setupTicks = 20, template = "huge", batch = "micro_fluid")
    public static void smallHoleLeavesANewWaterloggedChestIntact(GameTestHelper h) throws ReflectiveOperationException {
        replace(h, true, CORE, false);
    }

    private static void replace(GameTestHelper h, boolean small, BlockPos target, boolean drain) throws ReflectiveOperationException {
        var level = h.getLevel();
        var at = h.absolutePos(CORE);
        h.setBlock(CORE, drain ? Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true)
                : Blocks.STONE.defaultBlockState());
        if (!target.equals(CORE)) h.setBlock(target, Blocks.STONE);
        boolean[] changed = {false};
        Consumer<BlockEvent.NeighborNotifyEvent> update = event -> {
            if (changed[0] || event.getLevel() != level || !event.getPos().equals(at)) return;
            var state = event.getState();
            if (drain ? !state.is(Blocks.OAK_STAIRS) || state.getValue(BlockStateProperties.WATERLOGGED) : !state.isAir()) return;
            changed[0] = true;
            h.setBlock(target, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, !drain && target.equals(CORE)));
            ChestBlockEntity chest = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, target);
            chest.setItem(0, new ItemStack(Items.DIAMOND, 7));
        };
        MinecraftForge.EVENT_BUS.addListener(update);
        try {
            if (small) {
                var hole = new MicroBlackHole(SinguloEntities.MICRO_BLACK_HOLE.get(), level);
                hole.setPos(at.getCenter());
                hole.work(level, 5);
            } else {
                var controller = new PenroseReactorBlockEntity(at.below(5), SinguloBlocks.CORE_CONTROLLER.get().defaultBlockState());
                var eat = PenroseReactorBlockEntity.class.getDeclaredMethod("devourBlocks", ServerLevel.class, Vec3.class, double.class);
                eat.setAccessible(true);
                eat.invoke(controller, level, at.getCenter(), 1.0);
            }
        } finally {
            MinecraftForge.EVENT_BUS.unregister(update);
        }
        h.assertTrue(changed[0], "隣接更新でチェストを差し込めなかった");
        h.assertTrue(h.getBlockState(target).is(Blocks.CHEST) && level.getBlockEntity(h.absolutePos(target)) instanceof ChestBlockEntity chest
                && chest.getItem(0).is(Items.DIAMOND) && chest.getItem(0).getCount() == 7, "更新で入れ替わったチェストを飲み込んだ");
        h.succeed();
    }
}
