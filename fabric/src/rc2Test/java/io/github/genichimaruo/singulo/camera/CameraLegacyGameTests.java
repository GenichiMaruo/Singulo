package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.camera.CameraSettingsBlockEntity.Access;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class CameraLegacyGameTests implements FabricGameTest {
    /** Build the prototype's palette and block entity tags independently of the RC2 serializer. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void oldCameraNetworkRoundTrip(GameTestHelper h) {
        var viewer = h.makeMockPlayer(GameType.SURVIVAL);
        var owner = UUID.fromString("812ab27e-1f0b-4b7e-b658-793084285139");
        var pos = h.absolutePos(new BlockPos(1, 1, 1));
        var target = h.absolutePos(new BlockPos(2, 1, 1));
        for (var name : List.of("security_camera", "panoramic_camera", "motion_camera", "camera_controller",
                "camera_monitor", "camera_repeater")) {
            boolean controller = name.equals("camera_controller");
            boolean camera = name.endsWith("_camera");
            var props = new CompoundTag();
            props.putString("facing", camera || name.equals("camera_monitor") ? "up" : "west");
            var state = palette(h, name, props);
            var tag = new CompoundTag();
            tag.putString("id", "singulo:" + (camera ? "security_camera" : name));
            tag.putInt("x", pos.getX());
            tag.putInt("y", pos.getY());
            tag.putInt("z", pos.getZ());
            if (camera || controller) {
                tag.putInt("Yaw", name.equals("panoramic_camera") || controller ? 0 : -81);
                tag.putInt("Pitch", name.equals("panoramic_camera") || controller ? 0 : 12);
                tag.putUUID("CameraOwner", owner);
                tag.putString("CameraOwnerName", "Owner");
                tag.putString("CameraName", "旧監視網");
                tag.putInt("CameraRange", 128);
                tag.putString("CameraView", "PERMIT");
                tag.putString("CameraOperate", "PRIVATE");
                var permit = new ListTag();
                permit.add(NbtUtils.createUUID(viewer.getUUID()));
                tag.put("CameraMembers", permit);
            }
            if (name.equals("motion_camera")) tag.putLong("MotionUntil", h.getLevel().getGameTime() + 5);
            if (controller) {
                tag.putLong("Camera", target.asLong());
                tag.putInt("Roll", 0);
            }
            var registries = h.getLevel().registryAccess();
            var device = BlockEntity.loadStatic(pos, state, tag.copy(), registries);
            h.assertTrue(device != null && device.getType().isValid(state), "Legacy camera type mismatch " + name);
            var saved = device.saveWithFullMetadata(registries);
            for (String key : tag.getAllKeys()) {
                h.assertTrue(tag.get(key).equals(saved.get(key)), name + " lost " + key);
            }
            if (camera || controller) {
                var settings = (CameraSettingsBlockEntity) device;
                h.assertTrue(settings.viewing() == Access.PERMIT && settings.canView(viewer) && !settings.canOperate(viewer),
                        name + " changed permit rights");
                var update = device.getUpdateTag(registries);
                h.assertTrue(update.getInt("CameraMemberCount") == 1 && !update.contains("CameraMembers"),
                        name + " sent its private permit list");
            }
            if (controller) {
                h.assertTrue(target.equals(((CameraControllerBlockEntity) device).cameraPos()), "Unloaded camera link lost");
            }
            if (name.equals("motion_camera")) {
                h.assertTrue(device instanceof MotionCameraBlockEntity motion && motion.active(), "Motion timer lost");
            }
        }

        // Video cable had no block entity. All prototype state lives in the section palette.
        var properties = new CompoundTag();
        for (var key : List.of("east", "west", "waterlogged")) properties.putString(key, "true");
        properties.putString("straight", "x");
        properties.putString("cover", "frame");
        palette(h, "video_cable", properties);
        h.succeed();
    }

    private static BlockState palette(GameTestHelper h, String name, CompoundTag properties) {
        var encoded = new CompoundTag();
        encoded.putString("Name", "singulo:" + name);
        encoded.put("Properties", properties);
        var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), encoded);
        var saved = NbtUtils.writeBlockState(state);
        h.assertTrue(encoded.getString("Name").equals(saved.getString("Name")), "Missing old camera block " + name);
        for (var key : properties.getAllKeys()) {
            h.assertTrue(properties.getString(key).equals(saved.getCompound("Properties").getString(key)), name + " lost " + key);
        }
        return state;
    }
}
