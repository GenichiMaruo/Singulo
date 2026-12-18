package io.github.genichimaruo.singulo.camera;

import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Test adapter for package-private camera settings. */
public final class CameraSmokeLink {
    public static void roster(ServerLevel level, BlockPos pos, UUID viewer, boolean include) {
        var owner = FakePlayerFactory.getMinecraft(level);
        var device = (CameraBlockEntity) level.getBlockEntity(pos);
        device.setAccess(owner, "test", 64, CameraSettingsBlockEntity.Access.PERMIT,
                CameraSettingsBlockEntity.Access.PRIVATE, include ? Set.of(viewer) : Set.of());
    }

    public static void set(CameraControllerBlockEntity controller, BlockPos camera, int yaw) {
        controller.configure(camera, yaw, 0, 0, 0);
    }

    public static void quality(CameraControllerBlockEntity controller, int quality) {
        controller.configure(controller.cameraPos(), 0, 0, 0, quality);
    }

    public static void aim(CameraBlockEntity camera, int yaw) {
        aim(camera, yaw, 0);
    }

    public static void aim(CameraBlockEntity camera, int yaw, int pitch) {
        camera.aim(yaw, pitch);
    }
}
