package io.github.genichimaruo.singulo.fabric;

import com.mojang.serialization.Codec;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.item.SinguloItem;
import io.github.genichimaruo.singulo.monitor.StatusLampBlock;
import io.github.genichimaruo.singulo.recipe.ProgramCardCopyRecipe;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodPiece;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodStructure;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.material.MapColor;

/** One registered structure and loot table serve both the pod and satellite. */
public final class OrbitalRuins {
    public static final StructureType<OrbitalDropPodStructure> TYPE = Registry.register(
            BuiltInRegistries.STRUCTURE_TYPE, SinguloFabric.id(OrbitalDropPodPiece.RUIN_ID), () -> OrbitalDropPodStructure.CODEC);
    public static final StructurePieceType PIECE = Registry.register(
            BuiltInRegistries.STRUCTURE_PIECE, SinguloFabric.id(OrbitalDropPodPiece.RUIN_ID), OrbitalDropPodPiece::new);
    public static final DataComponentType<String> PROGRAM = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, SinguloFabric.id("program"),
            DataComponentType.<String>builder().persistent(Codec.string(0, Program.MAX_SOURCE))
                    .networkSynchronized(ByteBufCodecs.stringUtf8(Program.MAX_SOURCE)).build());

    public static final ProgramCardCopyRecipe.Serializer CARD_COPY = Registry.register(
            BuiltInRegistries.RECIPE_SERIALIZER, SinguloFabric.id("program_card_copy"), new ProgramCardCopyRecipe.Serializer());

    private OrbitalRuins() {}

    /** Resolve the existing ruin palette, failing on a missing block instead of placing air. */
    public static Block block(String path) {
        return BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id(path)).orElseThrow();
    }

    static void register(List<Item> tab) {
        tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("program_card"),
                new ProgramCardItem(new Item.Properties().stacksTo(1))));
        for (String id : List.of("particle_focus_lens", "gravity_well_core", "regenerative_plating",
                "jamming_signal_core", "tactical_composite")) {
            tab.add(Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(id),
                    new SinguloItem(new Item.Properties(), 1, false)));
        }
        var lampId = SinguloFabric.id("status_lamp");
        var lamp = Registry.register(BuiltInRegistries.BLOCK, lampId, new StatusLampBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(1, 3).sound(SoundType.METAL)
                        .noOcclusion().lightLevel(s -> s.getValue(StatusLampBlock.STATUS).light())));
        tab.add(Registry.register(BuiltInRegistries.ITEM, lampId, new BlockItem(lamp, new Item.Properties()) {
            @Override
            public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
                super.appendHoverText(stack, context, lines, flag);
                SinguloItem.addStageLine(lines, 1);
            }
        }));
    }
}
