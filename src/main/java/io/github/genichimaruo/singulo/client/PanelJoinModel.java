package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.block.MixedPanelSlab;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

/**
 * 白いパネル・黒色強化パネル・コラプサー強化パネル（と、その階段・ハーフブロック・重ねハーフブロック）の面のうち、となりの
 * 不透明なハーフブロック・階段に一部だけ覆われた面は、隠れずに見える所だけを、その形に沿った縁の絵で描く（0.23.0）。
 * 覆われた所は隣に隠れて見えないので描かない。ガラスの {@link GlassJoinModel} と同じく面を 1/4 ずつに分け、
 * 絵は tools/building_variants.py の panel_join_textures（見える 1/4 の組ごとの <パネル>_join_<bits>）。
 * 透けるもの（ガラスの階段など）が隣のときは、覆われた所も透けて見えるので、そのまま描く。
 */
final class PanelJoinModel extends QuarterJoinModel {
    /** 層: そのパネルの絵の名前と、その層の形（元のブロックなら full）。 */
    private record Layer(String texture, BlockState shape, boolean full) implements QuarterJoinModel.Layer {
        @Override
        public int own(Direction face) {
            return full ? 15 : quarters(shape, face, true);
        }

        /** 隣 neighbour で一部だけ覆われるなら、覆われずに見える 1/4 の組。変わらないなら -1。 */
        @Override
        public int clipped(BlockState neighbour, Direction face) {
            int covered = coverage(neighbour, face);
            if (covered == 0 || covered == 15) return -1;     // 覆われない・全部覆われる（全部ならバニラが面を消す）
            int own = own(face);
            if ((own & covered) == 0) return -1;
            return own & ~covered;
        }
    }

    /** 向き face の隣 neighbour が、こちらの面のどの 1/4 を覆うか（不透明なハーフブロック・階段だけ）。 */
    static int coverage(BlockState neighbour, Direction face) {
        Block b = neighbour.getBlock();
        if (!neighbour.canOcclude() || !(b instanceof SlabBlock || b instanceof StairBlock)) return 0;
        return quarters(neighbour, face, false);
    }

    private PanelJoinModel(BakedModel original, Layer first, @Nullable Layer second) {
        super(original, first, second);
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        for (Block panel : new Block[] {SinguloBlocks.WHITE_PANEL.get(), SinguloBlocks.BLACK_REINFORCED_PANEL.get(),
                SinguloBlocks.COLLAPSAR_REINFORCED_PANEL.get()}) {
            String name = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(panel).getPath();
            List<Block> blocks = new ArrayList<>(List.of(panel));
            for (String shape : new String[] {"_stairs", "_slab"}) {
                var variant = SinguloBlocks.VARIANTS.get(name + shape);
                if (variant != null) blocks.add(variant.get());
            }
            for (Block block : blocks) {
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    boolean full = block == panel || state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == net.minecraft.world.level.block.state.properties.SlabType.DOUBLE;
                    event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                            (k, model) -> new PanelJoinModel(model, new Layer(name, state, full), null));
                }
            }
        }
        for (BlockState state : SinguloBlocks.MIXED_PANEL_SLAB.get().getStateDefinition().getPossibleStates()) {
            if (state.getValue(MixedPanelSlab.LOWER) == state.getValue(MixedPanelSlab.UPPER)) continue;
            BlockState lower = MixedPanelSlab.half(state, false), upper = MixedPanelSlab.half(state, true);
            Layer bottom = new Layer(state.getValue(MixedPanelSlab.LOWER).base, lower, false);
            Layer top = new Layer(state.getValue(MixedPanelSlab.UPPER).base, upper, false);
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (k, model) -> new PanelJoinModel(model, bottom, top));
        }
    }
}
