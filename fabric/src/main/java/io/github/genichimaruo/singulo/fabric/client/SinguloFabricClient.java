package io.github.genichimaruo.singulo.fabric.client;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;

public final class SinguloFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlock(SinguloFabric.GENERATOR, RenderType.cutout());
    }
}
