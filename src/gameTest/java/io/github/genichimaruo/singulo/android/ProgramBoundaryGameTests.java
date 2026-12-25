package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.Values;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.monitor.FactoryMonitor;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.List;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ProgramBoundaryGameTests {
    private static FactoryControllerBlockEntity controller(GameTestHelper h, BlockPos pos) {
        var controller = new FactoryControllerBlockEntity(pos, SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState());
        controller.setLevel(h.getLevel());
        return controller;
    }

    private static AndroidProgram android(GameTestHelper h, BlockPos home) {
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setHome(home);
        return new AndroidProgram(worker);
    }

    private static void pending(GameTestHelper h, int offset, boolean mobile, String name) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, offset, p -> {
            var args = List.<Object>of(Values.Pos.of(p));
            var result = mobile ? android(h, p).call(name, args) : controller(h, p).call(name, args);
            h.assertTrue((name.equals("block") ? result == null : Long.valueOf(0).equals(result))
                    && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "関数 " + name + " でチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void controllerReadsOnlyLoadedBlocks(GameTestHelper h) throws ReflectiveOperationException {
        pending(h, 110_000, false, "block");
    }

    @GameTest(template = "empty")
    public static void controllerDoesNotPowerUpAPendingChunk(GameTestHelper h) throws ReflectiveOperationException {
        pending(h, 112_000, false, "redstone");
    }

    @GameTest(template = "empty")
    public static void androidReadsOnlyLoadedBlocks(GameTestHelper h) throws ReflectiveOperationException {
        pending(h, 114_000, true, "block");
    }

    @GameTest(template = "empty")
    public static void androidDoesNotPowerUpAPendingChunk(GameTestHelper h) throws ReflectiveOperationException {
        pending(h, 116_000, true, "redstone");
    }

    @GameTest(template = "empty")
    public static void sensorsStillReadBlocksAndConductedSignals(GameTestHelper h) {
        var at = new BlockPos(3, 2, 3);
        h.setBlock(at, Blocks.COBBLESTONE);
        h.setBlock(at.north(), Blocks.STONE);
        h.setBlock(at.north(2), Blocks.REDSTONE_BLOCK);
        h.setBlock(at.west(), Blocks.REDSTONE_BLOCK);
        var pos = h.absolutePos(at);
        var args = List.<Object>of(Values.Pos.of(pos));
        var controller = controller(h, pos.east());
        var program = android(h, pos.east());
        for (int i = 0; i < 2; i++) {
            long signal = h.getLevel().getBestNeighborSignal(pos);
            h.assertTrue((i != 0 || signal == 15) && "minecraft:cobblestone".equals(controller.call("block", args))
                    && "minecraft:cobblestone".equals(program.call("block", args))
                    && Long.valueOf(signal).equals(controller.call("redstone", args))
                    && Long.valueOf(signal).equals(program.call("redstone", args)), "プログラムの読み取りが実際のブロック・信号と違う");
            h.setBlock(at.west(), Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void monitorSkipsRacksInPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 118_000, p -> h.assertTrue(FactoryMonitor.racks(level, p) == 0
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                "モニターがラック数の確認でチャンクを読み込んだ"));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void controllerSkipsRacksInPendingChunks(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 120_000, p -> {
            var be = controller(h, p);
            be.recountRacksForTest(level);
            h.assertTrue(be.racks() == 0 && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "コントローラがラック数の確認でチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void followWaitsForReadableGround(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        PendingChunks.check(h, 122_000, p -> h.assertTrue(!worker.safeFollowLanding(Vec3.atBottomCenterOf(p))
                && level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                "追従先の足場を確かめるためにチャンクを読み込んだ"));
        h.succeed();
    }
}
