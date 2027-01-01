package io.github.genichimaruo.singulo.reactor;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class PlacedChargeGameTestRegistration implements ModInitializer {
    static PlacedChargeFixtureBlock BLOCK;
    static Item ITEM;
    static BlockEntityType<PlacedChargeFixtureEntity> TYPE;

    static EntityType<PlacedChargeTerrainDriver> DRIVER;

    @Override
    public void onInitialize() {
        var id = ResourceLocation.fromNamespaceAndPath("singulo", "black_hole_charge");
        BLOCK = Registry.register(BuiltInRegistries.BLOCK, id, new PlacedChargeFixtureBlock(Block.Properties.of().noOcclusion()));
        ITEM = Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(BLOCK, new Item.Properties()));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(PlacedChargeFixtureEntity::new, BLOCK).build());
        DRIVER = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath("singulo_fabric_gametest", "placed_charge_terrain_driver"),
                EntityType.Builder.<PlacedChargeTerrainDriver>of(PlacedChargeTerrainDriver::new, MobCategory.MISC)
                        .sized(0.1F, 0.1F).noSave().noSummon().build(null));
        ItemStorage.SIDED.registerForBlockEntity((charge, side) -> side == null ? null : charge.pellets(), TYPE);
    }
}
