package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.block.GlassJoin;
import io.github.genichimaruo.singulo.block.MixedGlassSlab;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;

/**
 * 同じガラスの階段に接するガラス（ホワイトガラスパネル・黒色強化ガラス）の面は、階段に隠れずに見える所だけを、その形に沿った枠の絵で描く
 * （0.20.0。{@link GlassJoin}）。面を 1/4 ずつに分け、階段の面がない 1/4 だけ描く。絵は tools/building_variants.py の
 * glass_join_textures（見える 1/4 の組ごとの <ガラス>_join_<bits>）。
 * 0.21.0: 階段・ハーフブロックの面も同じ。同じガラスの階段・ハーフブロックが一部を覆う面は、自分の形があって覆われていない 1/4 だけを描く
 * （階段の側面にハーフブロックが当たるときなど）。
 * 0.23.0: 不透明なハーフブロック・階段（パネルなど）に一部だけ覆われる面も、同じく見える所だけを描く（{@link PanelJoinModel#coverage}）。
 */
final class GlassJoinModel extends QuarterJoinModel {
    private record Layer(Block glass, BlockState shape, String texture) implements QuarterJoinModel.Layer {
        Layer(Block glass, BlockState shape) { this(glass, shape, BuiltInRegistries.BLOCK.getKey(glass).getPath()); }

        @Override
        public int own(Direction face) { return shape.is(glass) ? 15 : quarters(shape, face, true); }

        @Override
        public int clipped(BlockState neighbour, Direction face) {
            BlockState part = GlassJoin.matchingPart(neighbour, glass);
            int own = own(face);
            int covered;
            if (part != null) {
                covered = part.is(glass) ? 15 : quarters(part, face, false);
            } else {
                // 0.23.0: 不透明なハーフブロック・階段（パネルなど）に一部だけ覆われる面も、見える所だけを枠の絵で描く
                covered = PanelJoinModel.coverage(neighbour, face);
                if (covered == 0 || covered == 15) return -1;
            }
            return (own & covered) == 0 ? -1 : own & ~covered;
        }
    }

    private GlassJoinModel(BakedModel original, Layer first, @Nullable Layer second) {
        super(original, first, second);
    }

    static void wrap(ModelEvent.ModifyBakingResult event) {
        for (Block glass : new Block[] {SinguloBlocks.WHITE_GLASS_PANEL.get(), SinguloBlocks.BLACK_REINFORCED_GLASS.get(),
                SinguloBlocks.COLLAPSAR_REINFORCED_GLASS.get(),
                // 0.23.0: 四芒星のガラスも、ほかのガラスの階段・ハーフブロックに一部覆われる面は、見える所だけを枠の絵で描く
                SinguloBlocks.WHITE_STAR_GLASS_PANEL.get(), SinguloBlocks.BLACK_STAR_GLASS.get(), SinguloBlocks.COLLAPSAR_STAR_GLASS.get(),
                SinguloBlocks.ANDROID_GATE_GLASS_PATTERNED.get(), SinguloBlocks.ANDROID_BARRIER_GLASS_PATTERNED.get()}) {
            // 元のガラスと、その階段・ハーフブロック（0.21.0。形どうしが接する面も、隠れていない所だけ描く）
            List<Block> blocks = new ArrayList<>(List.of(glass));
            for (var variant : SinguloBlocks.VARIANTS.values()) {
                // 塀は面が 1/8 の箱にそろわないので、ここでは扱わない（client/GlassWallModel）
                if (GlassJoin.shapedOf(variant.get().defaultBlockState(), glass) && !(variant.get() instanceof GlassJoin.Wall)) {
                    blocks.add(variant.get());
                }
            }
            for (Block block : blocks) {
                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (k, model) -> new GlassJoinModel(model, new Layer(glass, state), null));
                }
            }
        }
        var mixed = new ArrayList<>(SinguloBlocks.MIXED_GLASS_SLAB.get().getStateDefinition().getPossibleStates());
        mixed.addAll(SinguloBlocks.MIXED_COLLAPSAR_GLASS_SLAB.get().getStateDefinition().getPossibleStates());   // 0.23.0
        for (BlockState state : mixed) {
            BlockState lower = MixedGlassSlab.half(state, false), upper = MixedGlassSlab.half(state, true);
            Layer bottom = new Layer(((GlassJoin.Shaped) lower.getBlock()).base(), lower);
            Layer top = new Layer(((GlassJoin.Shaped) upper.getBlock()).base(), upper);
            event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (k, model) -> new GlassJoinModel(model, bottom, top));
        }
    }
}
