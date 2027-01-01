package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.drone.DroneKind;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.ruin.GuardDockBlock;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import java.util.List;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class DockMaterials {
    public static final GuardDockBlock DOCK = Registry.register(BuiltInRegistries.BLOCK,
            SinguloFabric.id("ruin_guard_dock"),
            new GuardDockBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F)
                    .noLootTable().sound(SoundType.STONE)));
    public static final BlockEntityType<GuardDockBlockEntity> TYPE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("ruin_guard_dock"),
            FabricBlockEntityTypeBuilder.create(GuardDockBlockEntity::new, DOCK).build());

    private DockMaterials() {}

    static void register(List<Item> tab) {
        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("ruin_guard_dock"),
                new BlockItem(DOCK, new Item.Properties())));
        tab.add(material("android_repair_kit", 2));
        for (DroneKind kind : DroneKind.values()) {
            tab.add(material(kind.memoryId, 2 + kind.ordinal()));
        }
    }

    private static Item material(String id, int stage) {
        Item.Properties properties = new Item.Properties();
        if (stage == 4) properties.rarity(Rarity.RARE);
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new SinguloItem(properties, stage, false));
    }
}
