package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloItem;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

/** Original room blocks. Registration alone does not enable any structure generation. */
public final class FrameDragPalette {
    static FrameDragFloorBlock FLOOR;
    static DragBrakeBlock BRAKE;
    private static final ResourceKey<Structure> SUNKEN = ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id("sunken_reactor"));

    private FrameDragPalette() {}

    public static void register(List<Item> creativeItems) {
        FLOOR = register("frame_drag_floor", new FrameDragFloorBlock(properties()
                .lightLevel(s -> s.getValue(FrameDragFloorBlock.ACTIVE) ? 4 : 0)));
        BRAKE = register("drag_brake", new DragBrakeBlock(properties()
                .lightLevel(s -> s.getValue(DragBrakeBlock.ENGAGED) ? 10 : 3)));
        creativeItems.addAll(List.of(FLOOR.asItem(), BRAKE.asItem()));
    }

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F)
                .noLootTable().sound(SoundType.STONE);
    }

    private static <T extends Block> T register(String name, T block) {
        var id = SinguloFabric.id(name);
        Registry.register(BuiltInRegistries.BLOCK, id, block);
        Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()) {
            @Override public void appendHoverText(net.minecraft.world.item.ItemStack stack, TooltipContext context,
                    java.util.List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
                super.appendHoverText(stack, context, tooltip, flag);
                SinguloItem.addStageLine(tooltip, 1);
            }
        });
        return block;
    }

    interface Route { boolean contains(ServerLevel level, BlockPos pos); }

    /** No chunk loading: an unavailable authored start cannot authorize a write. */
    @Nullable static Route route(ServerLevel level, BlockPos brake) {
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(SUNKEN);
        if (structure == null) {
            // Preserve the original local reach for manual layouts before reactor worldgen is present.
            return (world, pos) -> world.hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
        }
        var start = loadedStart(level, structure, brake);
        return start == null ? null : (world, pos) -> loadedStart(world, structure, pos) == start;
    }

    @Nullable private static StructureStart loadedStart(ServerLevel level, Structure structure, BlockPos pos) {
        var chunks = level.getChunkSource();
        var here = chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (here == null) return null;
        for (long key : here.getReferencesForStructure(structure)) {
            var anchor = new ChunkPos(key);
            var chunk = chunks.getChunkNow(anchor.x, anchor.z);
            if (chunk == null) continue;
            var start = chunk.getStartForStructure(structure);
            if (start != null && start.isValid() && start.getPieces().stream().anyMatch(piece -> piece.getBoundingBox().isInside(pos))) {
                return start;
            }
        }
        return null;
    }
}
