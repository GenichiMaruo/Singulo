package io.github.genichimaruo.singulo.reactor;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class PlacedChargeGameTestRegistration implements ModInitializer {
    static PlacedChargeFixtureBlock BLOCK;
    static BlockEntityType<PlacedChargeFixtureEntity> TYPE;

    @Override
    public void onInitialize() {
        var id = ResourceLocation.fromNamespaceAndPath("singulo", "black_hole_charge");
        BLOCK = Registry.register(BuiltInRegistries.BLOCK, id, new PlacedChargeFixtureBlock(Block.Properties.of().noOcclusion()));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(PlacedChargeFixtureEntity::new, BLOCK).build());
        ItemStorage.SIDED.registerForBlockEntity((charge, side) -> side == null ? null : charge.pellets(), TYPE);
    }
}
