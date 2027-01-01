package io.github.genichimaruo.singulo.fabric;

import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Original meteor crater, materials and compass registrations. */
public final class MeteorMaterials {
    static final Block METEORITE_CRUST = register("meteorite_crust", new MeteoriteCrustBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(5.0F, 9.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.BASALT).randomTicks()));
    static final Block METEORIC_IRON_CHUNK = register("meteoric_iron_chunk", new Block(
            BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(6.0F, 9.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.ANCIENT_DEBRIS)));
    public static final Block STARDUST_CLUSTER = register("stardust_cluster", new AmethystClusterBlock(
            7.0F, 3.0F, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .strength(1.5F).sound(SoundType.AMETHYST_CLUSTER).noOcclusion()
                    .lightLevel(state -> 6).forceSolidOn().pushReaction(PushReaction.DESTROY)));

    static final Block METEORITE_CORE = register("meteorite_core", new MeteoriteCoreBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(8.0F, 12.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.ANCIENT_DEBRIS).lightLevel(state -> 7)));
    static final StructureType<MeteorCraterStructure> METEOR_CRATER = Registry.register(
            BuiltInRegistries.STRUCTURE_TYPE, SinguloFabric.id("meteor_crater"), () -> MeteorCraterStructure.CODEC);
    static final StructurePieceType METEOR_CRATER_PIECE = Registry.register(
            BuiltInRegistries.STRUCTURE_PIECE, SinguloFabric.id("meteor_crater"), MeteorCraterPiece::new);
    public static final Item METEOR_COMPASS = Registry.register(BuiltInRegistries.ITEM,
            SinguloFabric.id("meteor_compass"), new MeteorCompassItem(new Item.Properties()));

    private MeteorMaterials() {}

    private static Block register(String name, Block block) {
        return Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id(name), block);
    }

    static void registerItems(List<Item> items) {
        items.add(METEOR_COMPASS);
        for (Block block : List.of(METEORITE_CRUST, METEORIC_IRON_CHUNK, STARDUST_CLUSTER, METEORITE_CORE)) {
            items.add(Registry.register(BuiltInRegistries.ITEM, BuiltInRegistries.BLOCK.getKey(block),
                    new BlockItem(block, new Item.Properties())));
        }
        for (String id : List.of("raw_meteoric_iron", "meteoric_iron_ingot", "stardust")) {
            items.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id), new Item(new Item.Properties())));
        }
    }
}
