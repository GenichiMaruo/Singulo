package io.github.genichimaruo.singulo.camera;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Fixture graph devices only. No item, recipe, assets, or registration in the production mod. */
public final class CameraTransportGameTestRegistration implements ModInitializer {
    static Block VIDEO_CABLE, CAMERA_REPEATER, CAMERA_CONTROLLER, CAMERA_MONITOR, SKY_PANEL_CONTROLLER, PANORAMIC_CAMERA;
    static BlockEntityType<CameraBlockEntity> PANORAMIC_CAMERA_ENTITY;
    static BlockEntityType<CameraRepeaterBlockEntity> CAMERA_REPEATER_ENTITY;
    static BlockEntityType<CameraControllerBlockEntity> CAMERA_CONTROLLER_ENTITY;
    static BlockEntityType<CameraMonitorBlockEntity> CAMERA_MONITOR_ENTITY;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", path);
    }

    @Override public void onInitialize() {
        VIDEO_CABLE = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_video_cable"),
                new VideoCableBlock(Block.Properties.of()));
        CAMERA_REPEATER = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_repeater"),
                new CameraRepeaterBlock(Block.Properties.of()));
        CAMERA_CONTROLLER = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_controller"),
                new CameraControllerBlock(Block.Properties.of(), false));
        SKY_PANEL_CONTROLLER = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_sky_controller"),
                new CameraControllerBlock(Block.Properties.of(), true));
        PANORAMIC_CAMERA = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_panorama"),
                new CameraBlock(Block.Properties.of().noOcclusion(), true) {
                    @Override public CameraBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
                        return new CameraBlockEntity(PANORAMIC_CAMERA_ENTITY, pos, state);
                    }
                });
        PANORAMIC_CAMERA_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_test_panorama"),
                FabricBlockEntityTypeBuilder.create((pos, state) -> new CameraBlockEntity(PANORAMIC_CAMERA_ENTITY, pos, state),
                        PANORAMIC_CAMERA).build());
        CAMERA_MONITOR = Registry.register(BuiltInRegistries.BLOCK, id("camera_test_monitor"),
                new CameraMonitorBlock(Block.Properties.of()));
        CAMERA_REPEATER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_test_repeater"),
                FabricBlockEntityTypeBuilder.create(CameraRepeaterBlockEntity::new, CAMERA_REPEATER).build());
        CAMERA_CONTROLLER_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_test_controller"),
                FabricBlockEntityTypeBuilder.create(CameraControllerBlockEntity::new, CAMERA_CONTROLLER, SKY_PANEL_CONTROLLER).build());
        CAMERA_MONITOR_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("camera_test_monitor"),
                FabricBlockEntityTypeBuilder.create(CameraMonitorBlockEntity::new, CAMERA_MONITOR).build());
    }
}

/** A real registered fixture block to prove connectivity; no claims of cable rendering or physical properties. */
final class VideoCableBlock extends Block {
    VideoCableBlock(Properties properties) {
        super(properties);
    }
}
