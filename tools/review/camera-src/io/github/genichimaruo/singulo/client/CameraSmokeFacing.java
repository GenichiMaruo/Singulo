package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.ScytheAndroid;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** 監視カメラの映像の光が、撮影する向きに正対すること（見ているプレイヤーが向きを変えても、映像は変わらない）。 */
final class CameraSmokeFacing {
    private CameraSmokeFacing() {}

    /** capture はカメラの映像の画素。 */
    static void check(ClientLevel level, BlockPos camera, Supplier<int[]> capture) {
        Vec3 at = camera.north(5).getCenter().add(0, -1.2, 0);
        List<String> wrong = new ArrayList<>();
        for (int state : new int[]{ScytheAndroid.STATE_TOTALITY, ScytheAndroid.STATE_TOTALITY_CUT, ScytheAndroid.STATE_GRAND, ScytheAndroid.STATE_GRAND_CUT}) {
            var scythe = SinguloEntities.SCYTHE_ANDROID.get().create(level, EntitySpawnReason.COMMAND);
            scythe.setPos(at);
            enter(scythe, state, at.add(0, 1.4, 1));
            compare(level, scythe, "scythe " + state, capture, wrong, state == ScytheAndroid.STATE_GRAND_CUT);
        }
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            if (!BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals(Singulo.MODID)) continue;
            Entity entity = type.create(level, EntitySpawnReason.COMMAND);
            if (!(entity instanceof LivingEntity)) continue;
            entity.setPos(at);
            entity.tickCount = 60;
            compare(level, entity, BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath(), capture, wrong, false);
        }
        if (!wrong.isEmpty()) throw new AssertionError("camera pictures follow the player's view: " + wrong);
        Singulo.LOGGER.info("CAMERA_SMOKE pictures do not follow the player's view");
    }

    private static void enter(ScytheAndroid scythe, int state, Vec3 core) {
        try {
            var set = RuinAndroid.class.getDeclaredMethod("setState", int.class);
            set.setAccessible(true);
            set.invoke(scythe, state);
            var place = ScytheAndroid.class.getDeclaredMethod("placeFx", Vec3.class);
            place.setAccessible(true);
            place.invoke(scythe, core);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        scythe.tickCount += state == ScytheAndroid.STATE_TOTALITY || state == ScytheAndroid.STATE_GRAND ? 30 : 4;
    }

    private static void compare(ClientLevel level, Entity entity, String name, Supplier<int[]> capture, List<String> wrong, boolean flash) {
        Quaternionf view = Minecraft.getInstance().gameRenderer.getMainCamera().rotation(), was = new Quaternionf(view);
        int[] empty = capture.get();
        entity.setOldPosAndRot();
        level.addEntity(entity);
        try {
            int[] first;
            try {
                first = capture.get();
            } catch (RuntimeException e) {
                Singulo.LOGGER.info("CAMERA_SMOKE cannot draw {}: {}", name, e.getCause() == null ? e : e.getCause());
                wrong.add(name + " is not drawn");
                return;
            }
            if (!Arrays.equals(first, capture.get())) {
                Singulo.LOGGER.info("CAMERA_SMOKE {} moves by itself, not compared", name);
                return;
            }
            if (flash && bright(first) - bright(empty) < 300) throw new AssertionError("no light in the picture of " + name);
            view.rotateY(1.4F).rotateX(0.6F);
            int pixels = changed(first, capture.get());
            if (pixels > 0) wrong.add(name + "=" + pixels);
        } finally {
            view.set(was);
            level.removeEntity(entity.getId(), Entity.RemovalReason.DISCARDED);
        }
    }

    private static int bright(int[] pixels) {
        return (int) Arrays.stream(pixels).filter(p -> (p & 255) > 235 && (p >> 8 & 255) > 235 && (p >> 16 & 255) > 235).count();
    }

    private static int changed(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) n++;
        return n;
    }
}
