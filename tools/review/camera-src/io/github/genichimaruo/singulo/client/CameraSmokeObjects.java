package io.github.genichimaruo.singulo.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.camera.CameraBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Guardian;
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
            // Only the item changes between these two captures. Fabulous normally redirects it to the main scene.
            if (Boolean.getBoolean("singulo.camera.fabulous") && !Minecraft.useShaderTransparency()) {
                throw new AssertionError("Fabulous transparency unavailable");
            }
            item.setItem(new ItemStack(Items.BLUE_STAINED_GLASS));
            int[] withGlass = capture(level, security);
            item.setItem(ItemStack.EMPTY);
            int[] withoutGlass = capture(level, security);
            int changed = 0;
            for (int i = 0; i < withGlass.length; i++) if (withGlass[i] != withoutGlass[i]) changed++;
            if (changed < 10) throw new AssertionError("translucent item missing from camera feed: " + changed);
            Singulo.LOGGER.info("CAMERA_SMOKE glass pixels={} fabulous={}", changed, Minecraft.useShaderTransparency());
        } finally {
            level.removeEntity(stand.getId(), Entity.RemovalReason.DISCARDED);
            level.removeEntity(item.getId(), Entity.RemovalReason.DISCARDED);
        }
        checkBeam(level, security);
    }

    /** Only the beam crosses the center of the frame, the guardian itself is off screen. */
    private static void checkBeam(ClientLevel level, BlockPos security) {
        var center = security.north(3).getCenter();
        var target = new ArmorStand(level, center.x + 1.75, center.y - 0.96, center.z);
        var guardian = new Guardian(EntityType.GUARDIAN, level) {
            boolean firing;
            @Override public boolean hasActiveAttackTarget() { return firing; }
            @Override public LivingEntity getActiveAttackTarget() { return firing ? target : null; }
        };
        guardian.setPos(center.x - 8, center.y - guardian.getEyeHeight(), center.z);
        guardian.setOldPosAndRot();
        target.setOldPosAndRot();
        level.addEntity(guardian);
        level.addEntity(target);
        try (var state = new WeaponTransparency.LensLayerState(3)) {
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            int[] before = capture(level, security);
            guardian.firing = true;
            int[] after = capture(level, security);
            int changed = 0;
            for (int i = 0; i < before.length; i++) if (before[i] != after[i]) changed++;
            if (changed < 10) throw new AssertionError("missing beam from off-screen guardian: " + changed);
            Singulo.LOGGER.info("CAMERA_SMOKE off-screen guardian beam pixels={}", changed);
        } finally {
            level.removeEntity(target.getId(), Entity.RemovalReason.DISCARDED);
            level.removeEntity(guardian.getId(), Entity.RemovalReason.DISCARDED);
        }
    }

    private static int[] capture(ClientLevel level, BlockPos pos) {
        var camera = (CameraBlockEntity) level.getBlockEntity(pos);
        boolean sky = camera.panoramic();
        int size = CameraProjection.SIZE;
        try (var terrain = new CameraTerrain(level, pos);
             var capture = new CameraCapture(sky, size);
             var output = new DynamicTexture(sky ? size * 2 : CameraFeeds.WIDTH, sky ? size : CameraFeeds.HEIGHT, false)) {
            terrain.update(1, Long.MAX_VALUE);
            var projection = sky ? new CameraProjection(camera.facing(), 0, 0, 0, false) : null;
            var renderer = Minecraft.getInstance().gameRenderer;
            boolean before = renderer.isPanoramicMode();
            for (int frame = 0; frame < 2; frame++) capture.capture(camera, terrain, 0, 0, projection, output, 0);
            if (renderer.isPanoramicMode() != before) throw new AssertionError("panoramic flag leaked from capture");
            if (sky) return new int[0];
            output.bind();
            var pixels = output.getPixels();
            pixels.downloadTexture(0, false);
            int[] center = new int[64 * 96];
            for (int i = 0; i < center.length; i++) {
                center[i] = pixels.getPixelRGBA(128 + i % 64, 24 + i / 64);
            }
            return center;
        }
    }
}
