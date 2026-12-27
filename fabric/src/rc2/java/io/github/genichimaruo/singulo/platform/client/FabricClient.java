package io.github.genichimaruo.singulo.platform.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.client.SinguloClient;
import io.github.genichimaruo.singulo.platform.SinguloBlockEntity;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import io.github.genichimaruo.singulo.platform.network.Payloads;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourcePackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class FabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        var container = FabricLoader.getInstance().getModContainer(Singulo.MODID).orElseThrow();
        if (container.findPath("resourcepacks/singulo_hd/pack.mcmeta").isPresent()) {
            ResourceManagerHelper.registerBuiltinResourcePack(Singulo.id("singulo_hd"), container,
                    Component.translatable("pack.singulo.hd"), ResourcePackActivationType.NORMAL);
        }
        GameEvents.setTooltipLevel(() -> Minecraft.getInstance().level);
        Payloads.registerClient();
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((block, level) -> {
            if (block instanceof SinguloBlockEntity be) be.onLoad();
        });
        SinguloClient.register();
    }
}
