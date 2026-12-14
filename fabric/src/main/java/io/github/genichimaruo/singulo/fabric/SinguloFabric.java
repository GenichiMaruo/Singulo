package io.github.genichimaruo.singulo.fabric;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.reborn.energy.api.EnergyStorage;

public final class SinguloFabric implements ModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("singulo");
    private static final String GENERATOR_ID = "thermoelectric_generator";
    public static final ThermoelectricBlock GENERATOR = Registry.register(BuiltInRegistries.BLOCK, id(GENERATOR_ID),
            new ThermoelectricBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
                    .strength(3.5F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.METAL)
                    .lightLevel(state -> state.getValue(ThermoelectricBlock.LIT) ? 7 : 0)));
    public static final BlockEntityType<ThermoelectricGenerator> GENERATOR_ENTITY = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE, id(GENERATOR_ID),
            FabricBlockEntityTypeBuilder.create(ThermoelectricGenerator::new, GENERATOR).build());

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("singulo", path);
    }

    @Override
    public void onInitialize() {
        var generatorItem = Registry.register(BuiltInRegistries.ITEM, id(GENERATOR_ID), new BlockItem(GENERATOR, new Item.Properties()));
        List<Item> items = new ArrayList<>();
        for (String item : List.of("thermocouple_module", "basic_circuit", "basic_frame", "white_ceramic_composite",
                "unfired_ceramic", "steel_ingot", "steel_blend")) {
            items.add(Registry.register(BuiltInRegistries.ITEM, id(item), new Item(new Item.Properties())));
        }
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("singulo"), FabricItemGroup.builder()
                .title(Component.translatable("itemGroup.singulo")).icon(() -> new ItemStack(generatorItem))
                .displayItems((parameters, output) -> {
                    output.accept(generatorItem);
                    items.forEach(item -> output.accept(item));
                }).build());
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(ThermalData.INSTANCE);
        EnergyStorage.SIDED.registerForBlockEntity((generator, side) -> generator.energy(), GENERATOR_ENTITY);
        LOGGER.info("Singulo Fabric experiment: thermoelectric content only. Use a fresh test world.");
    }
}
