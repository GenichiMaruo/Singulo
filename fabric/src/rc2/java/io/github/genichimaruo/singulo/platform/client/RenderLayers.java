package io.github.genichimaruo.singulo.platform.client;

import com.google.gson.Gson;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** RC2 stores layers on the individual models. The staging step resolves inherited layers too. */
public final class RenderLayers {
    private record Layers(Map<String, List<String>> blocks, Map<String, String> parts,
                          Map<String, Map<String, String>> composites) {}

    private static final Map<ResourceLocation, List<RenderType>> MIXED = new HashMap<>();
    private static final Map<ResourceLocation, RenderType> PARTS = new HashMap<>();
    private static final Map<ResourceLocation, Map<ResourceLocation, RenderType>> COMPOSITES = new HashMap<>();

    private RenderLayers() {}

    private static RenderType type(String name) {
        return switch (name) {
            case "solid" -> RenderType.solid();
            case "cutout" -> RenderType.cutout();
            case "translucent" -> RenderType.translucent();
            default -> throw new IllegalArgumentException("Unknown Singulo model layer " + name);
        };
    }

    public static void register() {
        try (var reader = new InputStreamReader(Objects.requireNonNull(
                RenderLayers.class.getResourceAsStream("/singulo-render-layers.json")), StandardCharsets.UTF_8)) {
            var layers = new Gson().fromJson(reader, Layers.class);
            layers.blocks.forEach((block, names) -> {
                var id = Singulo.id(block);
                var types = names.stream().map(RenderLayers::type).toList();
                if (types.size() > 1) MIXED.put(id, types);
                // The item's fallback renderer also uses the block's layer.
                var fallback = types.contains(RenderType.translucent()) ? RenderType.translucent() : RenderType.cutout();
                BuiltInRegistries.BLOCK.getOptional(id).ifPresent(b -> BlockRenderLayerMap.INSTANCE.putBlock(b, fallback));
            });
            layers.parts.forEach((id, name) -> PARTS.put(ResourceLocation.parse(id), type(name)));
            layers.composites.forEach((id, sprites) -> {
                Map<ResourceLocation, RenderType> types = new HashMap<>();
                sprites.forEach((sprite, name) -> types.put(ResourceLocation.parse(sprite), type(name)));
                COMPOSITES.put(ResourceLocation.parse(id), types);
            });
        } catch (IOException error) {
            throw new IllegalStateException("Cannot read Singulo model layers", error);
        }
        for (var entry : SinguloFluids.ALL.values()) {
            BlockRenderLayerMap.INSTANCE.putFluids(RenderType.translucent(), entry.source().get(), entry.flowing().get());
        }
    }

    public static List<RenderType> mixed(ResourceLocation block) {
        return MIXED.get(block);
    }

    public static RenderType part(ResourceLocation model) {
        return PARTS.get(model);
    }

    public static Map<ResourceLocation, RenderType> composite(ResourceLocation model) {
        return COMPOSITES.get(model);
    }
}
