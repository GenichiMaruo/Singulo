package io.github.genichimaruo.singulo.fabric;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.resource.IdentifiableResourceReloadListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Same datapack layout as the NeoForge thermoelectric generator. */
final class ThermalData extends SimpleJsonResourceReloadListener implements IdentifiableResourceReloadListener {
    static final ThermalData INSTANCE = new ThermalData();

    record Hot(int temperature, boolean requiresLit) {}
    record Cold(int temperature, int tolerance, Block becomes) {}
    private record Tables(Map<Block, Hot> hot, Map<Block, Cold> cold) {}
    private volatile Tables tables = new Tables(Map.of(), Map.of());

    private ThermalData() { super(new Gson(), "thermal"); }

    @Override public ResourceLocation getFabricId() { return SinguloFabric.id("thermal"); }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<Block, Hot> hot = new HashMap<>();
        Map<Block, Cold> cold = new HashMap<>();
        files.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(file -> {
            try {
                // A broken custom file must not leave a partial table behind.
                Map<Block, Hot> hotFile = new HashMap<>();
                Map<Block, Cold> coldFile = new HashMap<>();
                var root = file.getValue().getAsJsonObject();
                if (root.has("hot")) {
                    for (var entry : root.getAsJsonArray("hot")) {
                        var obj = entry.getAsJsonObject();
                        BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(obj.get("block").getAsString()))
                                .ifPresent(block -> hotFile.put(block, new Hot(obj.get("temperature").getAsInt(),
                                        obj.has("requires_lit") && obj.get("requires_lit").getAsBoolean())));
                    }
                }
                if (root.has("cold")) {
                    for (var entry : root.getAsJsonArray("cold")) {
                        var obj = entry.getAsJsonObject();
                        var becomes = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(obj.get("becomes").getAsString()));
                        BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(obj.get("block").getAsString()))
                                .ifPresent(block -> becomes.ifPresent(next -> coldFile.put(block,
                                        new Cold(obj.get("temperature").getAsInt(), obj.get("tolerance").getAsInt(), next))));
                    }
                }
                hot.putAll(hotFile);
                cold.putAll(coldFile);
            } catch (RuntimeException ex) {
                SinguloFabric.LOGGER.warn("Ignoring invalid Singulo thermal table {}", file.getKey(), ex);
            }
        });
        tables = new Tables(Map.copyOf(hot), Map.copyOf(cold));
    }

    Hot hot(BlockState state) {
        Hot hot = tables.hot().get(state.getBlock());
        if (hot == null || !sourceOrSolid(state)) return null;
        if (hot.requiresLit() && state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT)) return null;
        return hot;
    }

    Cold cold(BlockState state) {
        Cold cold = tables.cold().get(state.getBlock());
        return cold != null && sourceOrSolid(state) ? cold : null;
    }

    private static boolean sourceOrSolid(BlockState state) {
        return state.getFluidState().isEmpty() || state.getFluidState().isSource();
    }
}
