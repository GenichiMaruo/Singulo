package io.github.genichimaruo.singulo.fabric.client;

import io.github.genichimaruo.singulo.client.ThermoelectricGeneratorScreen;
import io.github.genichimaruo.singulo.client.ProcessingMachineScreen;
import io.github.genichimaruo.singulo.client.SmesScreen;
import io.github.genichimaruo.singulo.client.FluidPumpScreen;
import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.fabric.RuinBuilding;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import io.github.genichimaruo.singulo.fabric.FluidCanister;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;

public final class SinguloFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EnergyText.detail = Screen::hasShiftDown;
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                io.github.genichimaruo.singulo.fabric.SealedContainers.TYPE,
                io.github.genichimaruo.singulo.client.SealedContainerRenderer::new);
        ColorProviderRegistry.ITEM.register(FluidCanister::tint, SinguloFabric.FLUID_CANISTER);
        MenuScreens.register(SinguloFabric.THERMOELECTRIC_MENU, ThermoelectricGeneratorScreen::new);
        MenuScreens.register(SinguloFabric.SMES_MENU, SmesScreen::new);
        MenuScreens.register(SinguloFabric.FLUID_PUMP_MENU, FluidPumpScreen::new);
        MenuScreens.register(SinguloFabric.MACHINE_MENU, ProcessingMachineScreen::new);
        net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.fabric.MeteorMaterials.METEOR_COMPASS,
                net.minecraft.resources.ResourceLocation.withDefaultNamespace("angle"),
                new net.minecraft.client.renderer.item.CompassItemPropertyFunction((level, stack, entity) ->
                        io.github.genichimaruo.singulo.fabric.MeteorCompassItem.pointing(stack)));
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), io.github.genichimaruo.singulo.fabric.MeteorMaterials.STARDUST_CLUSTER, SinguloFabric.GENERATOR,
                SinguloFabric.SMES_CELL, SinguloFabric.SMES_MODULE, SinguloFabric.COPPER_WIRE,
                SinguloFabric.SUPERCONDUCTING_CABLE, SinguloFabric.TOPOLOGICAL_WIRE, SinguloFabric.HORIZON_BUS,
                SinguloFabric.COVER_FRAME, SinguloFabric.KILN, SinguloFabric.COMPRESSOR, SinguloFabric.FLUID_PUMP);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), RuinBuilding.translucentBlocks());
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), io.github.genichimaruo.singulo.fabric.CoolingTower.GLASS, io.github.genichimaruo.singulo.fabric.CoolingTower.GRATE);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), SinguloFabric.FLUID_PIPE,
                SinguloFabric.VACUUM_JACKETED_PIPE, SinguloFabric.SUPERFLUID_CONDUIT, SinguloFabric.HORIZON_DUCT);
    }
}
