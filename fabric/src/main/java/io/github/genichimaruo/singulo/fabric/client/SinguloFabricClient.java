package io.github.genichimaruo.singulo.fabric.client;

import io.github.genichimaruo.singulo.client.NeutrinoOverlay;
import io.github.genichimaruo.singulo.network.ScanPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientWorldEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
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
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import io.github.genichimaruo.singulo.client.HorizonBoltRenderer;
import io.github.genichimaruo.singulo.client.BladeModel;
import io.github.genichimaruo.singulo.android.RuinAndroidKind;
import io.github.genichimaruo.singulo.client.AndroidLaserRenderer;
import io.github.genichimaruo.singulo.client.AndroidCrescentRenderer;
import io.github.genichimaruo.singulo.client.SecurityDroneRenderer;
import io.github.genichimaruo.singulo.fabric.FacilityEntities;
import io.github.genichimaruo.singulo.fabric.FluidCanister;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;

public final class SinguloFabricClient implements ClientModInitializer {
    private static void registerRuinAndroidRenderers(io.github.genichimaruo.singulo.android.RuinAndroidRegistration variants) {
        EntityRendererRegistry.register(variants.blade(), io.github.genichimaruo.singulo.client.BladeRenderer::new);
        EntityRendererRegistry.register(variants.whip(), io.github.genichimaruo.singulo.client.RuinVariantRenderer::whip);
        EntityRendererRegistry.register(variants.saber(), io.github.genichimaruo.singulo.client.RuinVariantRenderer::saber);
    }

    public static void registerOwnedStationScreen(net.minecraft.world.inventory.MenuType<io.github.genichimaruo.singulo.android.OwnedAndroidStationMenu> type) {
        MenuScreens.register(type, io.github.genichimaruo.singulo.client.OwnedAndroidStationScreen::new);
    }

    @Override
    public void onInitializeClient() {
        for (var kind : io.github.genichimaruo.singulo.android.FieldMenu.Kind.values())
            MenuScreens.register(io.github.genichimaruo.singulo.android.FieldMenu.type(kind), io.github.genichimaruo.singulo.client.FieldScreen::new);
        net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.android.FieldWorkshop.LOCATION,
                io.github.genichimaruo.singulo.fabric.SinguloFabric.id("recorded"),
                (stack, level, entity, seed) -> stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                        net.minecraft.world.item.component.CustomData.EMPTY).copyTag().contains("work_location") ? 1F : 0F);
        ClientPlayNetworking.registerGlobalReceiver(ScanPayload.TYPE,
                (scan, context) -> NeutrinoOverlay.show(scan.ores(), scan.ruins()));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(NeutrinoOverlay::onRenderStage);
        ClientWorldEvents.AFTER_CLIENT_WORLD_CHANGE.register((client, level) -> NeutrinoOverlay.clear());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> NeutrinoOverlay.clear());
        CompressorTooltip.register();
        net.fabricmc.fabric.api.event.client.player.ClientPickBlockGatherCallback.EVENT.register((player, hit) -> {
            if (hit instanceof net.minecraft.world.phys.BlockHitResult blockHit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                var state = player.level().getBlockState(blockHit.getBlockPos());
                if (state.getBlock() instanceof io.github.genichimaruo.singulo.fabric.MixedPanelSlab) {
                    return io.github.genichimaruo.singulo.fabric.MixedPanelSlab.pick(state, blockHit);
                }
            }
            return net.minecraft.world.item.ItemStack.EMPTY;
        });
        io.github.genichimaruo.singulo.client.HandbookIcon.registerModels();
        HandbookKeys.register();
        CameraTransportClient.register();
        // The original controller model declares a cutout layer in NeoForge model metadata.
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(),
                io.github.genichimaruo.singulo.camera.CameraControllerRegistration.CONTROLLER);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(
                io.github.genichimaruo.singulo.client.GravityBootsClient::onClientTick);
        EntityModelLayerRegistry.registerModelLayer(BladeModel.LAYER, BladeModel::createLayer);
        EntityModelLayerRegistry.registerModelLayer(BladeModel.SABER_LAYER, () -> BladeModel.createLayer(RuinAndroidKind.SABER));
        EntityModelLayerRegistry.registerModelLayer(BladeModel.WHIP_LAYER, () -> BladeModel.createLayer(RuinAndroidKind.WHIP));
        registerRuinAndroidRenderers(io.github.genichimaruo.singulo.android.RuinAndroidRegistration.registered());
        EntityModelLayerRegistry.registerModelLayer(SecurityDroneRenderer.LAYER, SecurityDroneRenderer::createLayer);
        EntityRendererRegistry.register(FacilityEntities.SECURITY_DRONE, SecurityDroneRenderer::new);
        EntityRendererRegistry.register(FacilityEntities.HORIZON_BOLT, HorizonBoltRenderer::new);
        EntityRendererRegistry.register(FacilityEntities.ANDROID_LASER, AndroidLaserRenderer::new);
        EntityRendererRegistry.register(FacilityEntities.ANDROID_CRESCENT, AndroidCrescentRenderer::new);
        EnergyText.detail = Screen::hasShiftDown;
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                io.github.genichimaruo.singulo.fabric.SealedContainers.TYPE,
                io.github.genichimaruo.singulo.client.SealedContainerRenderer::new);
        ColorProviderRegistry.ITEM.register(FluidCanister::tint, SinguloFabric.FLUID_CANISTER);
        ColorProviderRegistry.ITEM.register(io.github.genichimaruo.singulo.food.FoodItems::tint,
                io.github.genichimaruo.singulo.food.FoodItems.CARTRIDGE);
        MenuScreens.register(io.github.genichimaruo.singulo.gravity.GravityLiftMenu.TYPE, io.github.genichimaruo.singulo.client.GravityLiftScreen::new);
        MenuScreens.register(SinguloFabric.THERMOELECTRIC_MENU, ThermoelectricGeneratorScreen::new);
        MenuScreens.register(SinguloFabric.SMES_MENU, SmesScreen::new);
        MenuScreens.register(io.github.genichimaruo.singulo.food.FoodPrinterBlock.menu(),
                io.github.genichimaruo.singulo.client.FoodPrinterScreen::new);
        net.minecraft.client.renderer.blockentity.BlockEntityRenderers.register(
                SinguloFabric.FOOD_PRINTER.entityType(), io.github.genichimaruo.singulo.client.FoodPrinterRenderer::new);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), SinguloFabric.FOOD_PRINTER);
        registerOwnedStationScreen(io.github.genichimaruo.singulo.android.OwnedAndroidStationMenus.menu());
        MenuScreens.register(SinguloFabric.FLUID_PUMP_MENU, FluidPumpScreen::new);
        MenuScreens.register(io.github.genichimaruo.singulo.fabric.CosmicMuonCollector.MENU, io.github.genichimaruo.singulo.client.CosmicMuonScreen::new);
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
        // The original rack powered model declares minecraft:cutout (NeoForge model metadata).
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.cutout(), net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .get(SinguloFabric.id("server_rack")));
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), RuinBuilding.translucentBlocks());
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), io.github.genichimaruo.singulo.ruin.PressurePalette.glass());
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), io.github.genichimaruo.singulo.fabric.CoolingTower.GLASS, io.github.genichimaruo.singulo.fabric.CoolingTower.GRATE);
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderType.translucent(), SinguloFabric.FLUID_PIPE,
                SinguloFabric.VACUUM_JACKETED_PIPE, SinguloFabric.SUPERFLUID_CONDUIT, SinguloFabric.HORIZON_DUCT);
    }
}
