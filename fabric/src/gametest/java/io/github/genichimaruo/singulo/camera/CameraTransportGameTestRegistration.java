package io.github.genichimaruo.singulo.camera;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Fixture graph devices only. No item, recipe, assets, or registration in the production mod. */
public final class CameraTransportGameTestRegistration implements ModInitializer {
    static Block CAMERA_CONTROLLER, CAMERA_MONITOR, SKY_PANEL_CONTROLLER;
    static BlockEntityType<CameraControllerBlockEntity> CAMERA_CONTROLLER_ENTITY;
    static BlockEntityType<CameraMonitorBlockEntity> CAMERA_MONITOR_ENTITY;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", path);
    }

    @Override public void onInitialize() {
        CAMERA_CONTROLLER = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_controller"),
                new CameraControllerBlock(Block.Properties.of(), false, () -> CAMERA_CONTROLLER_ENTITY));
        SKY_PANEL_CONTROLLER = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_sky_controller"),
                new CameraControllerBlock(Block.Properties.of(), true, () -> CAMERA_CONTROLLER_ENTITY));
        CAMERA_MONITOR = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_monitor"),
                new CameraMonitorBlock(Block.Properties.of(), () -> CAMERA_MONITOR_ENTITY));
        CAMERA_CONTROLLER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_test_controller"),
                FabricBlockEntityTypeBuilder.create((pos, state) -> new CameraControllerBlockEntity(CAMERA_CONTROLLER_ENTITY, pos, state), CAMERA_CONTROLLER, SKY_PANEL_CONTROLLER).build());
        CAMERA_MONITOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_test_monitor"),
                FabricBlockEntityTypeBuilder.create((pos, state) -> new CameraMonitorBlockEntity(CAMERA_MONITOR_ENTITY, pos, state), CAMERA_MONITOR).build());
    }
}
