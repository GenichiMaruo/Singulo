package io.github.genichimaruo.singulo.platform.client.model;

import io.github.genichimaruo.singulo.platform.client.model.data.ModelData;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Adapt RC2's neighbor-aware quad generation to Fabric's mesh emitter. */
public abstract class BakedModelWrapper extends ForwardingBakedModel {
    static final Direction[] FACES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    protected BakedModelWrapper(BakedModel model) {
        super(model);
    }

    @Override
    public final boolean isVanillaAdapter() {
        return false;
    }

    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return wrapped instanceof BakedModelWrapper inner ? inner.getModelData(level, pos, state, data) : data;
    }

    public List<RenderType> getRenderTypes(BlockState state, RandomSource random, ModelData data) {
        return wrapped instanceof BakedModelWrapper inner ? inner.getRenderTypes(state, random, data)
                : List.of(ItemBlockRenderTypes.getChunkRenderType(state));
    }

    public boolean useAmbientOcclusion(BlockState state, ModelData data, RenderType layer) {
        return wrapped instanceof BakedModelWrapper inner ? inner.useAmbientOcclusion(state, data, layer)
                : wrapped.useAmbientOcclusion();
    }

    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                                    ModelData data, @Nullable RenderType layer) {
        return wrapped instanceof BakedModelWrapper inner ? inner.getQuads(state, side, random, data, layer)
                : wrapped.getQuads(state, side, random);
    }

    /** Offscreen cameras submit one render pass to a vanilla vertex consumer at a time. */
    public BakedModel forLayer(BlockState state, ModelData data, RenderType layer) {
        return new ForwardingBakedModel(wrapped) {
            @Override public boolean isVanillaAdapter() { return true; }
            @Override public boolean useAmbientOcclusion() {
                return BakedModelWrapper.this.useAmbientOcclusion(state, data, layer);
            }
            @Override public List<BakedQuad> getQuads(BlockState actual, Direction side, RandomSource random) {
                return BakedModelWrapper.this.getQuads(actual, side, random, data, layer);
            }
        };
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter level, BlockState state, BlockPos pos, Supplier<RandomSource> random,
                               RenderContext context) {
        var data = getModelData(level, pos, state, ModelData.EMPTY);
        var finder = RendererAccess.INSTANCE.getRenderer().materialFinder();
        var emitter = context.getEmitter();
        for (var layer : getRenderTypes(state, random.get(), data)) {
            var ao = useAmbientOcclusion(state, data, layer) ? TriState.DEFAULT : TriState.FALSE;
            var material = finder.blendMode(BlendMode.fromRenderLayer(layer)).ambientOcclusion(ao).emissive(false).find();
            // RC2's full-bright faces override packed light only. Keep the layer's ambient shading.
            var glowing = finder.blendMode(BlendMode.fromRenderLayer(layer)).ambientOcclusion(ao).emissive(true).find();
            for (var face : FACES) {
                if (face != null && context.isFaceCulled(face)) continue;
                for (var quad : getQuads(state, face, random.get(), data, layer)) {
                    emitter.fromVanilla(quad, BlockVertex.emissive(quad) ? glowing : material, face).emit();
                }
            }
        }
    }
}
