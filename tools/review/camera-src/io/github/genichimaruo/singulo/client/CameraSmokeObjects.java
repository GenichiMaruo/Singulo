package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.opengl.GL13;

/** Exercise vanilla renderers which write the base material and the enchantment glint together. */
final class CameraSmokeObjects {
    static void check(ClientLevel level, BlockPos security, BlockPos sphere) {
        var pos = security.north(2).getCenter();
        var book = new ItemStack(Items.ENCHANTED_BOOK);
        book.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        var item = new ItemEntity(level, pos.x, pos.y, pos.z, book);
        var stand = new ArmorStand(level, pos.x + 1, pos.y - 1.5, pos.z);
        var helmet = new ItemStack(Items.DIAMOND_HELMET);
        helmet.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        stand.setItemSlot(EquipmentSlot.HEAD, helmet);
        item.setOldPosAndRot();
        stand.setOldPosAndRot();
        level.addEntity(item);
        level.addEntity(stand);
        try (var state = new WeaponTransparency.LensLayerState(3)) {
            if (level.getEntity(item.getId()) != item || level.getEntity(stand.getId()) != stand
                    || !item.getItem().hasFoil() || !stand.getItemBySlot(EquipmentSlot.HEAD).hasFoil()) {
                throw new AssertionError("missing glint test objects");
            }
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            capture(level, security);
            capture(level, sphere);
            Singulo.LOGGER.info("CAMERA_SMOKE enchanted book and helmet captured by both cameras");
        } finally {
            level.removeEntity(stand.getId(), Entity.RemovalReason.DISCARDED);
            level.removeEntity(item.getId(), Entity.RemovalReason.DISCARDED);
        }
    }

    private static void capture(ClientLevel level, BlockPos pos) {
        var camera = (CameraBlockEntity) level.getBlockEntity(pos);
        boolean sky = camera.panoramic();
        int size = CameraProjection.SIZE;
        try (var terrain = new CameraTerrain();
             var capture = new CameraCapture(sky, size);
             var output = new DynamicTexture(sky ? size * 2 : CameraFeeds.WIDTH, sky ? size : CameraFeeds.HEIGHT, false)) {
            terrain.update(level, pos, 1);
            var projection = sky ? new CameraProjection(camera.facing(), 0, 0, 0, false) : null;
            for (int frame = 0; frame < 2; frame++) capture.capture(camera, terrain, 0, 0, projection, output, 0);
        }
    }
}
