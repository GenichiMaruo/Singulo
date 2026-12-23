package io.github.genichimaruo.singulo.camera;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** The sky controller remains isolated until the artificial-sky projection path is ready. */
public final class CameraTransportGameTestRegistration implements ModInitializer {
    static Block SKY_PANEL_CONTROLLER;
    static BlockEntityType<CameraControllerBlockEntity> SKY_PANEL_CONTROLLER_ENTITY;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", path);
    }

    @Override public void onInitialize() {
        var id = id("camera_test_sky_controller");
        SKY_PANEL_CONTROLLER = Registry.register(BuiltInRegistries.BLOCK, id,
                new CameraControllerBlock(Block.Properties.of(), true, () -> SKY_PANEL_CONTROLLER_ENTITY));
        SKY_PANEL_CONTROLLER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create((pos, state) ->
                        new CameraControllerBlockEntity(SKY_PANEL_CONTROLLER_ENTITY, pos, state), SKY_PANEL_CONTROLLER).build());
    }
}
