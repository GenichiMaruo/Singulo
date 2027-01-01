package io.github.genichimaruo.singulo.platform.client.model;

import io.github.genichimaruo.singulo.platform.client.RenderLayers;
import io.github.genichimaruo.singulo.platform.client.model.data.ModelData;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** Created afresh for each resource reload, including the layer assignments for multipart quads. */
public final class ModelWrappers implements ModelModifier.AfterBake {
    private final Map<ModelResourceLocation, BiFunction<ModelBaker, BakedModel, BakedModel>> wrappers = new HashMap<>();
    private final Map<BakedQuad, RenderType> layers = new IdentityHashMap<>();

    public ModelWrappers(ModelLoadingPlugin.Context context) {
        context.modifyModelAfterBake().register(ModelModifier.WRAP_PHASE, this);
    }

    public void wrap(ModelResourceLocation id, BiFunction<ModelBaker, BakedModel, BakedModel> wrapper) {
        wrappers.merge(id, wrapper, (first, second) -> (baker, model) -> second.apply(baker, first.apply(baker, model)));
    }

    @Override
    public BakedModel modifyModelAfterBake(BakedModel model, Context context) {
        if (model == null) return null;
        var id = context.topLevelId();
        if (id == null) {
            rememberParts(context.resourceId(), model);
            return model;
        }
        var types = RenderLayers.mixed(id.id());
        if (types != null && !"inventory".equals(id.variant())) model = new Multipart(model, types, layers);
        var wrapper = wrappers.get(id);
        return wrapper == null ? model : wrapper.apply(context.baker(), model);
    }

    private void rememberParts(ResourceLocation id, BakedModel model) {
        var layer = RenderLayers.part(id);
        var composite = RenderLayers.composite(id);
        if (layer == null && composite == null) return;
        var random = RandomSource.create(0);
        // Vanilla multipart models return the child quads themselves. Track identity so a sprite
        // shared by a solid base and a cutout overlay keeps its own layer in each part.
        for (var face : BakedModelWrapper.FACES) {
            for (var quad : model.getQuads(null, face, random)) {
                layers.put(quad, composite == null ? layer
                        : composite.getOrDefault(quad.getSprite().contents().name(), RenderType.solid()));
            }
        }
    }

    private static final class Multipart extends BakedModelWrapper {
        private final List<RenderType> types;
        private final Map<BakedQuad, RenderType> layers;

        Multipart(BakedModel model, List<RenderType> types, Map<BakedQuad, RenderType> layers) {
            super(model);
            this.types = types;
            this.layers = layers;
        }

        @Override
        public List<RenderType> getRenderTypes(BlockState state, RandomSource random, ModelData data) {
            return types;
        }

        @Override
        public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer) {
            var quads = wrapped.getQuads(state, side, random);
            if (layer == null || quads.isEmpty()) return quads;
            return quads.stream().filter(q -> layers.getOrDefault(q, RenderType.solid()) == layer).toList();
        }
    }
}
