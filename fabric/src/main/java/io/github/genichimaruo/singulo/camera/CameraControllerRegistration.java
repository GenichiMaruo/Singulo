package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** Original directional controller and monitor, without enabling the artificial-sky/display pipeline. */
public final class CameraControllerRegistration {
    public static final CameraControllerBlock CONTROLLER = Registry.register(BuiltInRegistries.BLOCK,
            SinguloFabric.id("camera_controller"), new CameraControllerBlock(properties(), false, CameraControllerRegistration::controllerType));
    public static final CameraMonitorBlock MONITOR = Registry.register(BuiltInRegistries.BLOCK,
            SinguloFabric.id("camera_monitor"), new CameraMonitorBlock(properties(), CameraControllerRegistration::monitorType));

    private static final BlockEntityType<CameraControllerBlockEntity> CONTROLLER_TYPE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("camera_controller"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new CameraControllerBlockEntity(controllerType(), pos, state), CONTROLLER).build());
    private static final BlockEntityType<CameraMonitorBlockEntity> MONITOR_TYPE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("camera_monitor"),
            FabricBlockEntityTypeBuilder.create((pos, state) -> new CameraMonitorBlockEntity(monitorType(), pos, state), MONITOR).build());

    static BlockEntityType<CameraControllerBlockEntity> controllerType() { return CONTROLLER_TYPE; }
    static BlockEntityType<CameraMonitorBlockEntity> monitorType() { return MONITOR_TYPE; }

    public static void registerItems(List<Item> items) {
        for (var block : List.of(CONTROLLER, MONITOR)) {
            var id = BuiltInRegistries.BLOCK.getKey(block);
            items.add(Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties())));
        }
    }

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(3.0F, 6.0F)
                .requiresCorrectToolForDrops().sound(SoundType.METAL);
    }

    private CameraControllerRegistration() {}
}
