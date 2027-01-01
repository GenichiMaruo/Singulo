package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.energy.EnergyText;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.item.UsesData;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.EntityRenderersEvent;

import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;


public final class SinguloClient {
    private static final ResourceLocation STILL = new ResourceLocation("block/water_still");
    private static final ResourceLocation FLOWING = new ResourceLocation("block/water_flow");

    public static void init() { new SinguloClient(net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext.get().getModEventBus()); }

    public SinguloClient(IEventBus modBus) {
        LegacyClientConfig.register(modBus);
        modBus.addListener((net.minecraftforge.client.event.RegisterClientTooltipComponentFactoriesEvent event) ->
                event.register(MachineScreen.AssemblyPreview.class, preview -> preview));
        modBus.addListener(SinguloClient::registerDecorations);
        modBus.addListener(SinguloClient::registerItemColors);
        modBus.addListener(SinguloClient::registerBlockColors);
        modBus.addListener(SinguloClient::registerRenderers);
        modBus.addListener(SinguloClient::registerLayers);
        modBus.addListener(SinguloClient::addWingLayers);
        modBus.addListener(GravitationalLensing::registerShaders);
        modBus.addListener(CameraAtlas::registerShaders);
        modBus.addListener(CameraFeeds::modelsChanged);
        modBus.addListener(JetForgeRenderTypes::registerShaders);
        modBus.addListener(GlowDepth::registerShaders);
        modBus.addListener(FxBatch::registerShaders);
        modBus.addListener(GalaxyMesh::registerShaders);
        modBus.addListener(HangingDrop::registerShaders);
        modBus.addListener(PlasmaVolume::registerShaders);
        modBus.addListener(WeaponTransparency::registerShaders);
        modBus.addListener(NineTailsLight::registerShader);
        modBus.addListener(JetForgeRenderer::registerModels);
        modBus.addListener(FluidCapsuleRenderer::registerModels);
        modBus.addListener(LureBeaconRenderer::registerModels);
        modBus.addListener(DefenseDeviceRenderer::registerModels);
        modBus.addListener(GravityWellTrapRenderer::registerModels);
        modBus.addListener(BlackHoleChargeRenderer::registerModels);
        modBus.addListener(BlackHoleChargeRenderer::bakeModels);
        modBus.addListener(CameraHeadRenderer::registerModels);
        modBus.addListener(GlassWallModel::registerModels);
        modBus.addListener(StaffTipTracker::wrapModel);
        modBus.addListener(CoverModel::wrap);
        modBus.addListener(GlassJoinModel::wrap);     // ガラスの階段に接するガラスの面
        modBus.addListener(GlassWallModel::wrap);     // ガラスの塀の腕（ほかの種類の塀へつながる端だけ枠）
        modBus.addListener(PanelJoinModel::wrap);     // ハーフブロック・階段に一部覆われたパネルの面
        modBus.addListener(MixedPanelGlassModel::wrap);   // ガラスとパネルの重ねハーフブロックの、半分だけ隠れる面
        modBus.addListener(ConnectedGlassModel::wrap);     // つながって見えるアンドロイド透過ガラスとその階段
        modBus.addListener(CoverModel::registerColors);
        modBus.addListener(SinguloClient::addPacks);
        modBus.addListener(SinguloClient::clientSetup);
        modBus.addListener(SinguloKeys::register);
        MinecraftForge.EVENT_BUS.addListener(SinguloClient::onTooltip);
        MinecraftForge.EVENT_BUS.addListener(SinguloClient::sizeTooltip);
        MinecraftForge.EVENT_BUS.addListener(CameraFeeds::beforeFrame);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.ChunkEvent.Load event) -> CameraFeeds.chunkChanged(event));
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.ChunkEvent.Unload event) -> CameraFeeds.chunkChanged(event));
        MinecraftForge.EVENT_BUS.addListener(GravitationalLensing::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGH, GlowDepth::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOW, GravitationalLensing::beforeTranslucent);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOW, GravitationalLensing::afterTranslucentTerrain);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGHEST, AndroidWeaponLight::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGHEST, EntityBatches::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(WeaponTerrainHook::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(NineTailsLight::join);
        MinecraftForge.EVENT_BUS.addListener(NineTailsLight::leave);
        MinecraftForge.EVENT_BUS.addListener(NineTailsLight::renderWorld);
        MinecraftForge.EVENT_BUS.addListener(HologramRenderer::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(HologramRenderer::chunkLoaded);
        MinecraftForge.EVENT_BUS.addListener(SurveyRenderer::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(PipeSurveyRenderer::render);
        MinecraftForge.EVENT_BUS.addListener(PipeSurveyRenderer::hud);
        MinecraftForge.EVENT_BUS.addListener(PipeSurveyRenderer::clear);
        MinecraftForge.EVENT_BUS.addListener(DiagnosticsRenderer::render);
        MinecraftForge.EVENT_BUS.addListener(DiagnosticsRenderer::hud);
        MinecraftForge.EVENT_BUS.addListener(RaidNoticeOverlay::beforeGui);
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, true,
                net.minecraftforge.client.event.CustomizeGuiOverlayEvent.BossEventProgress.class, RaidNoticeOverlay::bossBar);
        MinecraftForge.EVENT_BUS.addListener(RaidNoticeOverlay::hud);
        MinecraftForge.EVENT_BUS.addListener(SkyGalaxyRenderer::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(ClientGalaxies::onClientTick);
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut e) -> {
            ClientGalaxies.set(java.util.List.of(), java.util.List.of(), false);
            ClientRecords.set(java.util.List.of());
            ClientSecretRecipes.set(java.util.List.of());
            clearWorldState();
        });
        MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.level.LevelEvent.Unload e) -> {
            if (e.getLevel().isClientSide()) clearWorldState();
        });
        MinecraftForge.EVENT_BUS.addListener(NeutrinoOverlay::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(RayleighLighting::tick);
        MinecraftForge.EVENT_BUS.addListener(SinguloKeys::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(SinguloKeys::onScreenKey);
        MinecraftForge.EVENT_BUS.addListener(UiClick::onRender);
        MinecraftForge.EVENT_BUS.addListener(UiClick::onMouse);
        MinecraftForge.EVENT_BUS.addListener(BlackHolePull::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(BlackHoleAmbience::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(JetForgeEffects::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(JetForgeEffects::onCameraAngles);
        MinecraftForge.EVENT_BUS.addListener(JetForgeEffects::onRenderGui);
        MinecraftForge.EVENT_BUS.addListener(MachineSounds::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(BossSounds::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(GravityBootsClient::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(SinguloKeys::onInteraction);
        MinecraftForge.EVENT_BUS.addListener(BlackHoleBombFx::join);
        MinecraftForge.EVENT_BUS.addListener(BlackHoleBombFx::leave);
        MinecraftForge.EVENT_BUS.addListener(BlackHoleBombFx::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(BlackHoleBombFx::onRenderStage);
        MinecraftForge.EVENT_BUS.addListener(BlackHoleBombFx::onCameraAngles);
    }

    static void clearWorldState() {
        io.github.genichimaruo.singulo.forge.JetForgeClientIndex.clear();
        JetForgeEffects.clear();
        AndroidWeaponLight.clear();
        EntityBatches.clear();
        HangingDrop.clear();
        WormholeMouthRenderer.clear();
        GlowDepth.clear();
        PlasmaVolume.clear();
        BlackHoleBombFx.clear();
        GravitationalLensing.clear();
        NineTailsLight.clear();
        WeaponTransparency.clear();
        ShapeCache.clear();
        HologramRenderer.clear();
        NeutrinoOverlay.clear();
        BlackHoleAmbience.reset();
        MachineSounds.reset();
        BossSounds.reset();
        LureBeaconScreen.clearLog();
        ProgramWatch.clear();
        DiagnosticsRenderer.clear();
        PipeSurveyRenderer.reset();
        GalaxyDraw.clear();
        RaidNoticeOverlay.clear();
    }

    /** 型として使っている残響の欠片（バニラのアイテム）に使用回数を出す。Singulo のアイテムには説明と作り方・使い道を出す。 */
    private static void onTooltip(ItemTooltipEvent event) {
        describe(event);
        if (Boolean.TRUE.equals(SinguloComponents.get(event.getItemStack(), SinguloComponents.STABILIZED.get()))) {
            event.getToolTip().add(Component.translatable("tooltip.singulo.catalyst_stabilized").withStyle(ChatFormatting.GOLD));
        }
        var upgrades = SinguloComponents.get(event.getItemStack(), SinguloComponents.ANDROID_UPGRADES.get());
        if (upgrades != null && !upgrades.isNone()) {
            // 改良したメモリ: 段数と項目ごとの回数、印刷に使うキット
            event.getToolTip().add(1, Component.translatable("tooltip.singulo.android_upgrades", upgrades.tier(), upgrades.health(),
                    upgrades.attack(), upgrades.speed(), upgrades.weapon()).withStyle(upgrades.tier() > 3 ? ChatFormatting.GOLD : ChatFormatting.LIGHT_PURPLE));
            var kit = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Singulo.id(
                    io.github.genichimaruo.singulo.android.AndroidUpgrades.kitFor(upgrades.tier())));
            event.getToolTip().add(2, Component.translatable("tooltip.singulo.android_upgrades.kit", kit.getDescription())
                    .withStyle(ChatFormatting.GRAY));
        }
        Integer dark = SinguloComponents.get(event.getItemStack(), SinguloComponents.DARK_MATTER.get());
        if (dark != null) {
            event.getToolTip().add(Component.translatable("tooltip.singulo.dark_matter", dark).withStyle(ChatFormatting.GRAY));
        }
        // Mekanism の化学物質のためのアップグレードは、Mekanism がなければ使えないことを知らせる
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem());
        if (Singulo.MODID.equals(id.getNamespace()) && (id.getPath().equals("android_gas_tank_upgrade") || id.getPath().equals("android_dual_tank_upgrade"))
                && !io.github.genichimaruo.singulo.android.work.Chemicals.present()) {
            event.getToolTip().add(Component.translatable("tooltip.singulo.needs_mekanism").withStyle(ChatFormatting.RED));
        }
        UsesData data = SinguloComponents.get(event.getItemStack(), SinguloComponents.USES.get());
        if (data != null && event.getItemStack().is(Items.ECHO_SHARD)) {
            event.getToolTip().add(Component.translatable("tooltip.singulo.uses", data.remaining(), data.max())
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    /** 残光の翼を、プレイヤー（両方の体型）と防具立てに描く。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void addWingLayers(EntityRenderersEvent.AddLayers event) {
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof net.minecraft.client.renderer.entity.player.PlayerRenderer r) {
                r.addLayer(new AfterglowWingsLayer<>(r));
            }
        }
        if (event.getRenderer(net.minecraft.world.entity.EntityType.ARMOR_STAND)
                instanceof net.minecraft.client.renderer.entity.ArmorStandRenderer stand) {
            stand.addLayer(new AfterglowWingsLayer(stand));
        }
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.ANDROID_WORKBENCH.get(),
                WorkbenchRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.ACCELERATOR_CONTROLLER.get(),
                AcceleratorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.CABLE.get(),
                CableRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.FLUID_PIPE.get(),
                FluidPipeRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.RAYLEIGH_PANEL.get(),
                RayleighPanelRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.ARTIFICIAL_SKY_PANEL.get(),
                ArtificialSkyPanelRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SECURITY_CAMERA.get(),
                CameraHeadRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.CAMERA_MONITOR.get(),
                CameraMonitorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SPLIT_MONITOR.get(),
                SplitMonitorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.KERAUNOS_TOWER.get(),
                KeraunosTowerRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SEALED_CONTAINER.get(),
                SealedContainerRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SLIDING_DOOR.get(),
                SlidingDoorRenderer::new);
        event.registerEntityRenderer(SinguloEntities.SECURITY_DRONE.get(), SecurityDroneRenderer::new);
        event.registerEntityRenderer(SinguloEntities.CARGO_DRONE.get(), CargoDroneRenderer::new);
        event.registerEntityRenderer(SinguloEntities.PORTABLE_PRINTER.get(), PortablePrinterRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.DRONE_PORT.get(),
                DronePortRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.FLUID_DRONE_PORT.get(),
                DronePortRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.FOOD_PRINTER.get(),
                FoodPrinterRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.HORIZON_VAULT.get(),
                HorizonVaultRenderer::new);
        event.registerEntityRenderer(SinguloEntities.BLADE_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.BLADE));
        event.registerEntityRenderer(SinguloEntities.WHIP_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.WHIP));
        event.registerEntityRenderer(SinguloEntities.SABER_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.SABER));
        event.registerEntityRenderer(SinguloEntities.AXE_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.AXE));
        event.registerEntityRenderer(SinguloEntities.BIT_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.BIT));
        event.registerEntityRenderer(SinguloEntities.GUNNER_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.GUNNER));
        event.registerEntityRenderer(SinguloEntities.KATANA_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.KATANA));
        event.registerEntityRenderer(SinguloEntities.SPARK_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.SPARK));
        event.registerEntityRenderer(SinguloEntities.SHIFT_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.SHIFT));
        event.registerEntityRenderer(SinguloEntities.MEDIC_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.MEDIC));
        event.registerEntityRenderer(SinguloEntities.SCYTHE_ANDROID.get(), ctx -> new AndroidRenderer(ctx, AndroidRenderer.Variant.SCYTHE));
        event.registerEntityRenderer(SinguloEntities.ANDROID_CRESCENT.get(), AndroidCrescentRenderer::new);
        event.registerEntityRenderer(SinguloEntities.ANDROID_LASER.get(), AndroidLaserRenderer::new);
        event.registerEntityRenderer(SinguloEntities.HORIZON_WARDEN.get(), HorizonWardenRenderer::new);
        event.registerEntityRenderer(SinguloEntities.CONTAINMENT_HAULER.get(), ContainmentHaulerRenderer::new);
        event.registerEntityRenderer(SinguloEntities.HULL_REPAIRER.get(), HullRepairerRenderer::new);
        event.registerEntityRenderer(SinguloEntities.ECHO_SENTINEL.get(), EchoSentinelRenderer::new);
        event.registerEntityRenderer(SinguloEntities.GRAVITY_REMNANT.get(), GravityRemnantRenderer::new);
        event.registerEntityRenderer(SinguloEntities.GRAVITY_DEBRIS.get(), GravityDebrisRenderer::new);
        event.registerEntityRenderer(SinguloEntities.INFALLING_BLOCK.get(), InfallingBlockRenderer::new);
        event.registerEntityRenderer(SinguloEntities.ERGOSPHERE_LEVIATHAN.get(), ErgosphereLeviathanRenderer::new);
        event.registerEntityRenderer(SinguloEntities.LAST_ARCHIVIST.get(), LastArchivistRenderer::new);
        event.registerEntityRenderer(SinguloEntities.FOUNDRY_OVERSEER.get(), FoundryOverseerRenderer::new);
        event.registerEntityRenderer(SinguloEntities.NINE_TAILS.get(), NineTailsRenderer::new);
        event.registerEntityRenderer(SinguloEntities.NINE_TAILS_ORB.get(), NineTailsOrbRenderer::new);
        event.registerEntityRenderer(SinguloEntities.DROP_POD.get(), DropPodRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.LURE_BEACON.get(), LureBeaconRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.BEAM_TURRET.get(), DefenseDeviceRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.ANTI_AIR_LASER_TOWER.get(),
                DefenseDeviceRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.JAMMER_TOWER.get(),
                DefenseDeviceRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.GRAVITY_WELL_TRAP.get(),
                GravityWellTrapRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.BLACK_HOLE_CHARGE.get(),
                BlackHoleChargeRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.FACTORY_LINE.get(),
                FactoryLineRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.ECHO_PROJECTOR.get(),
                EchoProjectorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.PENROSE_REACTOR.get(),
                PenroseReactorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SEAL_CONSOLE.get(),
                ctx -> new net.minecraft.client.renderer.blockentity.BlockEntityRenderer<>() {
                    // 重力異常点: 封印コンソールの上の空間がゆがんで見える。ボスが現れると縮んで消え、倒されると戻る
                    @Override
                    public void render(io.github.genichimaruo.singulo.ruin.SealConsoleBlockEntity be, float pt,
                                       com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.MultiBufferSource buf,
                                       int light, int overlay) {
                        if (be.getLevel() == null) {
                            return;
                        }
                        float scale = be.anomalyScale(AnimationTime.at(be.getLevel().getGameTime(), pt));
                        if (scale > 0.01F) {
                            net.minecraft.world.phys.Vec3 c = net.minecraft.world.phys.Vec3.atCenterOf(be.getBlockPos()).add(0, 3.5, 0);
                            GravitationalLensing.add(c, 0.7F * scale, 0.5F * Math.min(1, scale));
                        }
                    }

                    @Override
                    public boolean shouldRenderOffScreen(io.github.genichimaruo.singulo.ruin.SealConsoleBlockEntity be) {
                        return true;
                    }


                });
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.SHIELD_TOWER.get(),
                ShieldTowerRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.WORMHOLE_MOUTH.get(),
                WormholeMouthRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.TIPLER_CYLINDER.get(),
                TiplerCylinderRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.GENESIS_CORE.get(),
                GenesisCoreRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.GALAXY_PROJECTOR.get(),
                GalaxyProjectorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.GRAVITY_LIFT.get(),
                GravityLiftRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.CONSTRUCTION_STATION.get(),
                ConstructionStationRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.OPEN_PIT_STATION.get(),
                OpenPitRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.CONSTRUCTION_SCANNER.get(),
                ConstructionScannerRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.CONSTRUCTION_SCAFFOLD.get(),
                ConstructionRailRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.STANDBY_DOCK.get(),
                StandbyDockRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.OBSERVATORY.get(),
                ObservatoryRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.HOLO_SIGN.get(),
                HoloSignRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.DEGENERATE_FURNACE.get(),
                DegenerateFurnaceRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.DEGENERATE_COMPACTOR_CONTROLLER.get(),
                DegenerateCompactorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.CASIMIR_CAVITY_CONTROLLER.get(),
                CasimirCavityRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.COOLING_TOWER_CONTROLLER.get(),
                CoolingTowerRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.JET_FORGE.get(), JetForgeRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.COSMIC_CHAMBER.get(), CosmicChamberRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.WORMHOLE_GENERATOR.get(),
                WormholeGeneratorRenderer::new);
        event.registerBlockEntityRenderer(io.github.genichimaruo.singulo.registry.SinguloBlockEntities.ROGUE_BLACK_HOLE.get(),
                RogueBlackHoleRenderer::new);
        event.registerEntityRenderer(SinguloEntities.HORIZON_BOLT.get(), HorizonBoltRenderer::new);
        event.registerEntityRenderer(SinguloEntities.WARDEN_SINGULARITY.get(), WardenSingularityRenderer::new);
        event.registerEntityRenderer(SinguloEntities.BLACK_HOLE_BOMB.get(), BlackHoleBombRenderer::new);
        event.registerEntityRenderer(SinguloEntities.MICRO_BLACK_HOLE.get(), MicroBlackHoleRenderer::new);
        event.registerEntityRenderer(SinguloEntities.CHARGE_BLACK_HOLE.get(), MicroBlackHoleRenderer::new);
    }

    private static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(SecurityDroneRenderer.LAYER, SecurityDroneRenderer::createLayer);
        event.registerLayerDefinition(NineTailsRenderer.LAYER, NineTailsRenderer::createLayer);
        event.registerLayerDefinition(ContainmentHaulerRenderer.LAYER, ContainmentHaulerRenderer::createLayer);
        event.registerLayerDefinition(CargoDroneRenderer.LAYER, CargoDroneRenderer::createLayer);
        event.registerLayerDefinition(PortablePrinterRenderer.LAYER, PortablePrinterRenderer::createLayer);
        event.registerLayerDefinition(CargoDroneRenderer.JET_LAYER, CargoDroneRenderer::createJetLayer);
        event.registerLayerDefinition(CargoDroneRenderer.GRAVITY_LAYER, CargoDroneRenderer::createGravityLayer);
        event.registerLayerDefinition(AndroidModel.BLADE_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.BLADE));
        event.registerLayerDefinition(AndroidModel.WHIP_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.WHIP));
        event.registerLayerDefinition(AndroidModel.SABER_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.SABER));
        event.registerLayerDefinition(AndroidModel.AXE_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.AXE));
        event.registerLayerDefinition(AndroidModel.BIT_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.BIT));
        event.registerLayerDefinition(AndroidModel.GUNNER_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.GUNNER));
        event.registerLayerDefinition(AndroidModel.KATANA_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.KATANA));
        event.registerLayerDefinition(AndroidModel.SPARK_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.SPARK));
        event.registerLayerDefinition(AndroidModel.SHIFT_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.SHIFT));
        event.registerLayerDefinition(AndroidModel.MEDIC_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.MEDIC));
        event.registerLayerDefinition(AndroidModel.SCYTHE_LAYER, () -> AndroidModel.createLayer(AndroidRenderer.Variant.SCYTHE));
        event.registerLayerDefinition(HorizonWardenRenderer.LAYER, HorizonWardenRenderer::createLayer);
    }

    private static void registerScreens() {
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.COSMIC.get(), CosmicScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.PORTABLE_PRINTER.get(), PortablePrinterScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.MACHINE.get(), MachineScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.THERMOELECTRIC_GENERATOR.get(), ThermoelectricGeneratorScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.GRAVITY_LIFT.get(), GravityLiftScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.GENERATOR_SLOTS.get(), GeneratorSlotsScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.CATALYST_DEVICE.get(), CatalystDeviceScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.PENROSE_REACTOR.get(), PenroseReactorScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.SMES.get(), SmesScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.WORMHOLE_STABILIZER.get(), WormholeStabilizerScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.DEVICE.get(), DeviceScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.GENESIS_CORE.get(), GenesisCoreScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_STATION.get(), AndroidStationScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID.get(), AndroidScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_WORK_CONSOLE.get(), WorkConsoleScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_RECIPE_RACK.get(), RecipeRackScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.FACTORY_CONTROLLER.get(), FactoryControllerScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.OBSERVATORY.get(), ObservatoryScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_DELIVERY_PORT.get(), DeliveryPortScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_TAILORING_TABLE.get(), TailoringTableScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.RGB_DYE_STATION.get(), RgbDyeStationScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_UPGRADE_BENCH.get(), AndroidUpgradeBenchScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.LURE_BEACON.get(), LureBeaconScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.FOOD_PRINTER.get(), FoodPrinterScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.ANDROID_SUPPLY_PORT.get(), SupplyPortScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.DRONE_STATION.get(), DroneStationScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.DRONE_PORT.get(), DronePortScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.CONSTRUCTION_STATION.get(), ConstructionScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.CONSTRUCTION_SCANNER.get(), ConstructionScannerScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.OPEN_PIT_STATION.get(), OpenPitScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.BLACK_HOLE_CHARGE.get(), BlackHoleChargeScreen::new);
        net.minecraft.client.gui.screens.MenuScreens.register(SinguloMenus.DISCARD_FILTER.get(), DiscardFilterScreen::new);
    }

    /** 作業位置カードとレシピカードは、シフトを押している間、中身の絵を重ねて見せる。 */
    /** 流体の見本は、流体の色に染める。 */
    private static void registerItemColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> {
            var f = io.github.genichimaruo.singulo.android.work.FluidSamples.fluid(stack);
            if (f.isEmpty()) {
                return 0xFFFFFFFF;
            }
            return 0xFF000000 | net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(f.getFluid()).getTintColor(f);
        }, io.github.genichimaruo.singulo.registry.SinguloItems.FLUID_SAMPLE.get());
        // 液体キャニスター: 窓の絵（layer1）だけを中身の色に。空なら窓を描かない
        event.register((stack, layer) -> {
            var f = io.github.genichimaruo.singulo.item.FluidCanisterItem.fluid(stack);
            if (layer != 1) {
                return 0xFFFFFFFF;
            }
            return f.isEmpty() ? 0 : 0xFF000000 | net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(f.getFluid()).getTintColor(f);
        }, io.github.genichimaruo.singulo.registry.SinguloItems.FLUID_CANISTER.get());
        // フードカートリッジ: 窓の絵（layer1）だけをペーストの色に。空なら窓を描かない
        event.register((stack, layer) -> {
            if (layer != 1) {
                return 0xFFFFFFFF;
            }
            int kind = io.github.genichimaruo.singulo.food.FoodPaste.kind(stack);
            return kind < 0 ? 0 : 0xFF000000 | io.github.genichimaruo.singulo.food.FoodPaste.COLORS[kind];
        }, io.github.genichimaruo.singulo.registry.SinguloItems.FOOD_CARTRIDGE.get());
        // 化学物質の見本は、化学物質の色に
        event.register((stack, layer) -> {
            String id = io.github.genichimaruo.singulo.android.work.ChemicalSamples.id(stack);
            return id.isEmpty() ? 0xFFFFFFFF : 0xFF000000 | io.github.genichimaruo.singulo.android.work.Chemicals.tint(id);
        }, io.github.genichimaruo.singulo.registry.SinguloItems.CHEMICAL_SAMPLE.get());
        // アンドロイドの装飾: 染める絵（layer0）だけを、染めた色に
        for (var acc : io.github.genichimaruo.singulo.registry.SinguloItems.ACCESSORIES) {
            event.register((stack, layer) -> layer == 0 && stack.getItem() instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem a
                    ? 0xFF000000 | a.color(stack) : 0xFFFFFFFF, acc.get());
        }
    }

    /** 置いたティーカップ: 色付けの番号0（カップと受け皿）を、ブロックエンティティの色に。 */
    private static void registerBlockColors(net.minecraftforge.client.event.RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (tint == 0 && level != null && pos != null
                    && level.getBlockEntity(pos) instanceof io.github.genichimaruo.singulo.android.TeacupBlockEntity cup) {
                return 0xFF000000 | cup.color();
            }
            return 0xFFFFFFFF;
        }, io.github.genichimaruo.singulo.registry.SinguloBlocks.TEACUP.get());
    }

    private static void registerDecorations(net.minecraftforge.client.event.RegisterItemDecorationsEvent event) {
        event.register(io.github.genichimaruo.singulo.registry.SinguloItems.WORK_LOCATION_CARD.get(), WorkCardDecorator.LOCATION);
        event.register(io.github.genichimaruo.singulo.registry.SinguloItems.RECIPE_CARD.get(), WorkCardDecorator.RECIPE);
        event.register(io.github.genichimaruo.singulo.registry.SinguloItems.PROCEDURE_CARD.get(), WorkCardDecorator.RECIPE);
        event.register(io.github.genichimaruo.singulo.registry.SinguloItems.FLUID_SAMPLE.get(), FluidSampleDecorator.INSTANCE);
        event.register(io.github.genichimaruo.singulo.registry.SinguloItems.CHEMICAL_SAMPLE.get(), FluidSampleDecorator.INSTANCE);
        // 改良した設計メモリの段数の印
        for (var kind : io.github.genichimaruo.singulo.android.AndroidKind.values()) {
            event.register(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(Singulo.id(kind.memoryId())), MemoryTierDecorator.INSTANCE);
        }
    }

    /** 組み込みのリソースパック「Singulo HD」（32×32 のテクスチャ）。リソースパックの画面で選ぶと使える。 */
    private static void addPacks(net.minecraftforge.event.AddPackFindersEvent event) {
        if (event.getPackType() != net.minecraft.server.packs.PackType.CLIENT_RESOURCES) return;
        var modFile = net.minecraftforge.fml.ModList.get().getModFileById(Singulo.MODID).getFile();
        if (!java.nio.file.Files.isRegularFile(modFile.findResource("resourcepacks/singulo_hd/pack.mcmeta"))) return;
        event.addRepositorySource(consumer -> {
            var file = net.minecraftforge.fml.ModList.get().getModFileById(Singulo.MODID).getFile();
            var resources = new net.minecraft.server.packs.PathPackResources("singulo_hd", file.findResource("resourcepacks/singulo_hd"), false);
            var pack = net.minecraft.server.packs.repository.Pack.readMetaAndCreate("singulo_hd", Component.translatable("pack.singulo.hd"), false,
                    id -> resources, net.minecraft.server.packs.PackType.CLIENT_RESOURCES,
                    net.minecraft.server.packs.repository.Pack.Position.TOP, net.minecraft.server.packs.repository.PackSource.BUILT_IN);
            if (pack != null) consumer.accept(pack);
        });
    }

    /** 探索コンパスの針の向き（バニラのコンパスと同じ「angle」）。 */
    private static void clientSetup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(SinguloClient::registerScreens);
        // 電力の数: Shift を押している間は正確な値
        EnergyText.detail = net.minecraft.client.gui.screens.Screen::hasShiftDown;
        // 作業位置カード: 記録済みなら絵を切り替える
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.registry.SinguloItems.WORK_LOCATION_CARD.get(), Singulo.id("recorded"),
                (stack, level, entity, seed) -> io.github.genichimaruo.singulo.android.work.WorkLocationCardItem.pos(stack) != null ? 1 : 0));
        // 範囲カード: 1つ目の角だけなら 0.5、範囲ができていれば 1
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.registry.SinguloItems.AREA_CARD.get(), Singulo.id("recorded"),
                (stack, level, entity, seed) -> io.github.genichimaruo.singulo.android.work.AreaCardItem.box(stack) != null ? 1
                        : io.github.genichimaruo.singulo.android.work.AreaCardItem.first(stack) != null ? 0.5F : 0));
        // 測量メガネ: 掛ける高さごとに、頭の模型を切り替える
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.registry.SinguloItems.SURVEY_GLASSES.get(), Singulo.id("height"),
                (stack, level, entity, seed) -> io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.heightPredicate(stack)));
        // 移設レンチ: ケーブル撤去モードは表示灯が橙の絵
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.registry.SinguloItems.RELOCATION_WRENCH.get(), Singulo.id("mode"),
                (stack, level, entity, seed) -> io.github.genichimaruo.singulo.item.RelocationWrenchItem.mode(stack)));
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.registry.SinguloItems.EXPLORER_COMPASS.get(), new ResourceLocation("angle"),
                new net.minecraft.client.renderer.item.CompassItemPropertyFunction((level, stack, entity) ->
                        io.github.genichimaruo.singulo.item.ExplorerCompassItem.pointing(stack))));
        event.enqueueWork(() -> net.minecraft.client.renderer.item.ItemProperties.register(
                io.github.genichimaruo.singulo.registry.SinguloItems.METEOR_COMPASS.get(), new ResourceLocation("minecraft", "angle"),
                new net.minecraft.client.renderer.item.CompassItemPropertyFunction((level, stack, entity) ->
                        io.github.genichimaruo.singulo.item.ExplorerCompassItem.pointing(stack))));
    }

    /**
     * 説明（折り返し）。長い説明には短い要約があり、ふだんは要約だけを出す。
     * Shift を押している間は、説明の全文と作り方・使い道を出す（詳しく見られるものには「Shift: 詳しく見る」を添える）。
     */
    private static void describe(ItemTooltipEvent event) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(event.getItemStack().getItem());
        if (!Singulo.MODID.equals(id.getNamespace())) {
            return;
        }
        if (io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity.remembersUniverse(event.getItemStack())) {
            event.getToolTip().add(1, Component.translatable("tooltip.singulo.genesis_core.memory")
                    .withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        }
        String key = "desc.singulo." + id.getPath();
        if (!net.minecraft.client.resources.language.I18n.exists(key)) {
            return;
        }
        String summary = "summary.singulo." + id.getPath();
        boolean hasSummary = net.minecraft.client.resources.language.I18n.exists(summary);
        boolean hasHowto = net.minecraft.client.resources.language.I18n.exists("howto.singulo." + id.getPath());
        boolean hasUses = net.minecraft.client.resources.language.I18n.exists("uses.singulo." + id.getPath());
        boolean detailed = net.minecraft.client.gui.screens.Screen.hasShiftDown();
        java.util.List<Component> tip = event.getToolTip();
        tip.add((hasSummary && !detailed ? Component.translatable(summary) : itemDescription(event.getItemStack().getItem(), key))
                .withStyle(ChatFormatting.GRAY));
        if (ServerConfig.SPEC.isLoaded()) {
            Component limits = switch (id.getPath()) {
                case "android_tank_upgrade", "android_gas_tank_upgrade", "android_dual_tank_upgrade" ->
                        Component.translatable("tooltip.singulo.tank_room", EnergyText.of((long) (id.getPath().equals("android_dual_tank_upgrade")
                                ? ServerConfig.ANDROID_DUAL_TANK_CAPACITY : ServerConfig.ANDROID_TANK_CAPACITY).get()));
                case "packing_crate", "battery_packing_crate", "large_battery_packing_crate" ->
                        Component.translatable("tooltip.singulo.cargo_slots", ServerConfig.CARGO_STACKS_PER_FLIGHT.get());
                case "assembly_stock_upgrade" -> Component.translatable("tooltip.singulo.stock_limits",
                        ServerConfig.STOCK_UPGRADE_LIMIT.get(),
                        EnergyText.of(ServerConfig.EXTRA_STACKS_PER_UPGRADE.get().longValue()));
                case "overclock_chip" -> Component.translatable("tooltip.singulo.overclock_rates",
                        EnergyText.of(ServerConfig.OVERCLOCK_SPEED_MULTIPLIER.get()),
                        EnergyText.of(ServerConfig.OVERCLOCK_POWER_MULTIPLIER.get()));
                case "collapsar_parallel_cassette" -> Component.translatable("tooltip.singulo.parallel_limit",
                        EnergyText.of(ServerConfig.PARALLEL_BATCH_LIMIT.get().longValue()));
                default -> null;
            };
            if (limits != null) tip.add(limits.copy().withStyle(ChatFormatting.AQUA));
        }
        if (detailed) {
            for (String k : new String[]{"howto", "uses"}) {
                String full = k + ".singulo." + id.getPath();
                if (net.minecraft.client.resources.language.I18n.exists(full)) {
                    tip.add(Component.translatable(full).withStyle(ChatFormatting.DARK_AQUA));
                }
            }
        } else if (hasSummary || hasHowto || hasUses) {
            tip.add(Component.translatable("tooltip.singulo.more").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static net.minecraft.network.chat.MutableComponent itemDescription(net.minecraft.world.item.Item item, String key) {
        var description = Component.translatable(key);
        boolean configurable = item instanceof io.github.genichimaruo.singulo.drone.DroneCrateItem
                || item instanceof net.minecraft.world.item.BlockItem block
                && (block.getBlock() instanceof io.github.genichimaruo.singulo.cable.CableBlock
                    || block.getBlock() instanceof io.github.genichimaruo.singulo.pipe.FluidPipeBlock)
                || switch (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath()) {
                    case "android_tank_upgrade", "android_gas_tank_upgrade", "android_dual_tank_upgrade" -> true;
                    default -> false;
                };
        return configurable ? Component.translatable("tooltip.singulo.default_description", description) : description;
    }

    /** 画面端で幅が狭くなる場合も、全文から一度だけ折り返す。 */
    private static void sizeTooltip(net.minecraftforge.client.event.RenderTooltipEvent.GatherComponents event) {
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem());
        if (Singulo.MODID.equals(id.getNamespace())) {
            int width = event.getMaxWidth();
            event.setMaxWidth(width > 0 ? Math.min(width, 220) : 220);
        }
    }

    public static IClientFluidTypeExtensions fluidExtensions(int color) {
        return new IClientFluidTypeExtensions() {
            public ResourceLocation getStillTexture() { return STILL; }
            public ResourceLocation getFlowingTexture() { return FLOWING; }
            public int getTintColor() { return color; }
        };
    }
}
