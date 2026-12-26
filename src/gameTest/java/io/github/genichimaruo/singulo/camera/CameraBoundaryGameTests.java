package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class CameraBoundaryGameTests {
    private static boolean pending(GameTestHelper h, BlockPos p) {
        return h.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cameraDiscoverySkipsUnreadyReceivers(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        PendingChunks.check(h, 154_000, p -> h.assertTrue(CameraNetwork.discover(level, p).isEmpty() && pending(h, p),
                "接続先の一覧を作るために受信側のチャンクを読み込んだ"));
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void cameraRangeAndSettingsWaitForTheCamera(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var player = TestScope.player(h);
        PendingChunks.check(h, 156_000, p -> {
            var camera = new CameraBlockEntity(p, SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState());
            camera.setLevel(level);
            h.assertTrue(!CameraAccess.allowed(level, p, player) && pending(h, p), "準備中のカメラの操作を許可した");
            h.assertTrue(!CameraNetwork.inRange(level, h.absolutePos(new BlockPos(2, 2, 2)), camera) && pending(h, p),
                    "到達性を調べるためにカメラのチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void motionLensDoesNotSeeThroughAPendingChunk(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var method = MotionCameraBlockEntity.class.getDeclaredMethod("visible", Level.class, Vec3.class, Vec3.class);
        method.setAccessible(true);
        PendingChunks.check(h, 158_000, p -> {
            var camera = new MotionCameraBlockEntity(p.west(3), SinguloBlocks.MOTION_CAMERA.get().defaultBlockState());
            try {
                boolean visible = (boolean) method.invoke(camera, level, Vec3.atCenterOf(p.west(3)), Vec3.atCenterOf(p.east(2)));
                h.assertTrue(!visible && pending(h, p), "動体検知が視線の先を読み込んだ");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        h.succeed();
    }
}
