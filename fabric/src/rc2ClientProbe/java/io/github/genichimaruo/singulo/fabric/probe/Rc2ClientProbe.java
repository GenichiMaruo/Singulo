package io.github.genichimaruo.singulo.fabric.probe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.SurveyGlassesItem;
import io.github.genichimaruo.singulo.client.AndroidModel;
import io.github.genichimaruo.singulo.client.FluidDraw;
import io.github.genichimaruo.singulo.client.HandbookScreen;
import io.github.genichimaruo.singulo.client.MachineScreen;
import io.github.genichimaruo.singulo.client.PortablePrinterScreen;
import io.github.genichimaruo.singulo.client.Rc2ClientState;
import io.github.genichimaruo.singulo.compat.jei.Rc2JeiAttire;
import io.github.genichimaruo.singulo.compat.jei.Rc2JeiChecks;
import io.github.genichimaruo.singulo.compat.jei.Rc2JeiReloadCheck;
import io.github.genichimaruo.singulo.generated.GeneratedSoundEvents;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.platform.client.model.BakedModelWrapper;
import io.github.genichimaruo.singulo.platform.client.model.BlockVertex;
import io.github.genichimaruo.singulo.platform.client.model.ItemViews;
import io.github.genichimaruo.singulo.platform.client.model.data.ModelData;
import io.github.genichimaruo.singulo.platform.fluids.SimpleFluidContent;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloFluids;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Bounded standalone run. Does not capture screenshots or depend on a human closing the window. */
public final class Rc2ClientProbe implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger(Rc2ClientProbe.class);
    private static final boolean JEI = FabricLoader.getInstance().isModLoaded("jei");
    private static final boolean JADE = FabricLoader.getInstance().isModLoaded("jade");
    private static final boolean WTHIT = FabricLoader.getInstance().isModLoaded("wthit");
    private static final String WORLD = "singulo-rc2-client-probe";
    private enum Step { TITLE, JOIN, BLOCKS, GLASSES, RELOAD, HIDE_SECRET, RESTORE_SECRET,
        LOOKUP, RESTORE, PREPARE, PLACED, MENU, RENDER, LOGOUT, FINISHED }
    private List<Rc2MenuCase> menus;
    private CompletableFuture<Rc2MenuCase.Interaction> prepared;
    private int menuIndex;
    private boolean awaitingJeiTransfer;
    private Step step = Step.TITLE;
    private int age, worldFrames, menuFrames, handbookFrames;
    private CompletableFuture<BlockPos> placed;
    private MachineScreen machine;
    private final Rc2PrinterCheck printer = new Rc2PrinterCheck();
    private final Rc2RenderSweep sweep = new Rc2RenderSweep();

    // Only link each optional API when that mod participates in this launch.
    private static final class JadeCheck {
        static void verify() {
            var config = snownee.jade.api.config.IWailaConfig.get().getPlugin();
            var uid = Singulo.id("machine");
            if (!config.getKeys().contains(uid) || !config.get(uid)) {
                throw new IllegalStateException("Jade machine provider missing or disabled");
            }
            LOG.info("SINGULO_RC2_JADE_OK {}", uid);
        }

        static CompoundTag received(BlockPos pos) {
            if (!(snownee.jade.impl.ObjectDataCenter.get() instanceof snownee.jade.api.BlockAccessor block)
                    || !pos.equals(block.getPosition())) return null;
            return snownee.jade.impl.ObjectDataCenter.getServerData();
        }
    }

    private static final class WthitCheck {
        static void verify() {
            var uid = Singulo.id("machine");
            var plugin = mcp.mobius.waila.api.IPluginInfo.get(uid);
            if (plugin == null || !plugin.isEnabled()) {
                throw new IllegalStateException("WTHIT machine plugin missing or disabled");
            }
            LOG.info("SINGULO_RC2_WTHIT_OK {}", uid);
        }

        static CompoundTag received(BlockPos pos) {
            var data = mcp.mobius.waila.access.DataReader.CLIENT.raw();
            if (data == null || data.getInt("x") != pos.getX() || data.getInt("y") != pos.getY()
                    || data.getInt("z") != pos.getZ()) return null;
            return data;
        }
    }

    // Read each addon's actual response to the crosshair target, without generating
    // a local report or supplying our own accessor in place of its networking layer.
    private static boolean reportReceived(Minecraft client, CompoundTag data, String mod) {
        if (data == null || !data.contains("singulo_report")) return false;
        var report = MachineReport.load(data.getCompound("singulo_report"), client.level.registryAccess());
        require(report != null && report.capacity() > 0 && !report.lines(false).isEmpty(), mod + " compressor report: " + data);
        LOG.info("SINGULO_RC2_REPORT_OK {} state={} capacity={} lines={}", mod,
                report.state(), report.capacity(), report.lines(false).size());
        return true;
    }

    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean("singulo.rc2.probeCamera")) {
            new io.github.genichimaruo.singulo.client.CameraProbe().onInitializeClient();
            return;
        }
        WorldRenderEvents.END.register(context -> worldFrames++);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof AbstractContainerScreen<?> || screen instanceof HandbookScreen) {
                ScreenEvents.afterRender(screen).register((current, graphics, x, y, partial) -> {
                    if (current instanceof HandbookScreen) handbookFrames++;
                    else menuFrames++;
                    checkGl(current.getClass().getSimpleName());
                });
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void require(boolean result, String message) {
        if (!result) throw new IllegalStateException("Singulo RC2 client probe: " + message);
    }

    private static void checkGl(String pass) {
        int error = GL11.glGetError();
        require(error == GL11.GL_NO_ERROR, pass + " OpenGL error 0x" + Integer.toHexString(error));
    }

    private static void verifyHdPack(Minecraft client) {
        var loader = FabricLoader.getInstance();
        var container = loader.getModContainer(Singulo.MODID).orElseThrow();
        boolean bundled = container.findPath("resourcepacks/singulo_hd/pack.mcmeta").isPresent();
        var packs = client.getResourcePackRepository();
        String id = Singulo.id("singulo_hd").toString();
        // Loom exposes the optional source pack. Release builds ship its ZIP separately.
        require(bundled == loader.isDevelopmentEnvironment(), "Unexpected embedded HD pack, bundled=" + bundled);
        require(packs.getAvailableIds().contains(id) == bundled, "HD selection mismatch: " + packs.getAvailableIds());
        require(!packs.getSelectedIds().contains(id), "HD must be opt-in in a fresh game directory");
        var zip = System.getProperty("singulo.rc2.probeHdZip");
        int size = zip == null ? 16 : 32;
        if (zip != null) {
            var packId = "file/" + zip;
            require(packs.getSelectedIds().contains(packId), "External HD pack not selected: " + packs.getSelectedIds());
            var texture = client.getResourceManager().getResource(Singulo.id("textures/item/steel_ingot.png")).orElseThrow();
            require(texture.sourcePackId().equals(packId), "HD texture came from " + texture.sourcePackId());
        }
        var sprite = client.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                .apply(Singulo.id("item/steel_ingot")).contents();
        require(sprite.width() == size && sprite.height() == size, "Unexpected steel texture size " + sprite.width());
        LOG.info("SINGULO_RC2_HD_OK bundled={} selectable={} external={} pixels={}", bundled,
                packs.getAvailableIds().contains(id), zip != null, size);
    }

    private static void verifyResources(Minecraft client) {
        verifyHdPack(client);
        String language = client.getLanguageManager().getSelected();
        if ("ja_jp".equals(language)) {
            require("Singuloハンドブック".equals(Component.translatable("item.singulo.handbook").getString()),
                    "Japanese handbook translation unavailable");
        }
        var missing = client.getModelManager().getMissingModel();
        var invalid = new ArrayList<String>();
        int blocks = 0, states = 0, items = 0;
        for (var id : BuiltInRegistries.BLOCK.keySet()) {
            if (!id.getNamespace().equals(Singulo.MODID)) continue;
            blocks++;
            for (var state : BuiltInRegistries.BLOCK.get(id).getStateDefinition().getPossibleStates()) {
                if (state.getRenderShape() != RenderShape.MODEL) continue;
                states++;
                var model = client.getBlockRenderer().getBlockModel(state);
                if (model == null || model == missing) {
                    invalid.add(state.toString());
                    break;
                }
            }
        }
        for (var id : BuiltInRegistries.ITEM.keySet()) {
            if (!id.getNamespace().equals(Singulo.MODID)) continue;
            items++;
            var model = client.getItemRenderer().getItemModelShaper().getItemModel(BuiltInRegistries.ITEM.get(id));
            if (model == null || model == missing) invalid.add("item/" + id);
        }
        for (String extra : List.of("block/security_camera_head", "block/black_hole_charge_ring",
                "block/gravity_well_trap_vanes", "item/fluid_capsule_shell_1")) {
            var model = client.getModelManager().getModel(Singulo.id(extra));
            if (model == null || model == missing) invalid.add(extra);
        }
        var umbrella = new ItemStack(SinguloItems.ANDROID_UMBRELLA.get());
        var open = client.getItemRenderer().getItemModelShaper().getItemModel(umbrella.getItem());
        var flat = ItemViews.select(open, umbrella, ItemDisplayContext.GUI);
        require(flat != null && flat != missing && flat != open && ItemViews.select(open, umbrella,
                ItemDisplayContext.THIRD_PERSON_LEFT_HAND) == open, "Incorrect umbrella perspective");
        var glasses = new ItemStack(SinguloItems.SURVEY_GLASSES.get());
        var heights = new java.util.HashSet<>();
        for (int h = SurveyGlassesItem.MIN_HEIGHT; h <= SurveyGlassesItem.MAX_HEIGHT; h++) {
            SurveyGlassesItem.setHeight(glasses, h);
            var model = ItemViews.select(missing, glasses, ItemDisplayContext.HEAD);
            require(model != null && model != missing && heights.add(model), "Incorrect glasses model at height " + h);
        }
        var shaders = client.getResourceManager().listResources("shaders/core", id -> id.getNamespace().equals(Singulo.MODID)
                && id.getPath().endsWith(".json")).keySet().stream()
                .map(id -> id.getPath().substring("shaders/core/".length(), id.getPath().length() - ".json".length())).sorted().toList();
        require(shaders.size() >= 15, "Missing shader definitions " + shaders);
        for (String name : shaders) {
            require(client.gameRenderer.getShader(Singulo.id(name).toString()) != null, "Missing shader " + name);
        }
        for (var layer : List.of(AndroidModel.BLADE_LAYER, AndroidModel.SABER_LAYER, AndroidModel.WHIP_LAYER,
                AndroidModel.AXE_LAYER, AndroidModel.BIT_LAYER, AndroidModel.GUNNER_LAYER, AndroidModel.KATANA_LAYER,
                AndroidModel.SPARK_LAYER, AndroidModel.SHIFT_LAYER, AndroidModel.MEDIC_LAYER, AndroidModel.SCYTHE_LAYER)) {
            var root = client.getEntityModels().bakeLayer(layer);
            require(root.getAllParts().count() > 1, "Missing Android mesh " + layer);
        }
        var canister = new ItemStack(SinguloItems.FLUID_CANISTER.get());
        var tint = ColorProviderRegistry.ITEM.get(canister.getItem());
        require(tint != null && tint.getColor(canister, 1) == 0, "Empty canister window is not transparent");
        for (var entry : SinguloFluids.ALL.values()) {
            var fluid = entry.source().get();
            var sprite = FluidDraw.sprite(fluid);
            require(!MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name()), "Missing fluid " + entry.def().id());
            require(FluidDraw.tint(fluid) == entry.def().color(), "Wrong fluid tint " + entry.def().id());
            for (int droplets : new int[]{1, 80, 81}) {
                canister.set(SinguloComponents.CANISTER_FLUID.get(), new SimpleFluidContent(FluidVariant.of(fluid), droplets));
                require(tint.getColor(canister, 1) == (0xFF000000 | entry.def().color()),
                        "Incorrect " + entry.def().id() + " canister tint with " + droplets + " droplets");
            }
        }
        for (String name : GeneratedSoundEvents.IDS) {
            var id = Singulo.id(name);
            var sound = client.getSoundManager().getSoundEvent(id);
            require(BuiltInRegistries.SOUND_EVENT.containsKey(id) && sound != null && sound.getWeight() > 0,
                    "Missing sound event or sample " + id);
        }
        long menus = BuiltInRegistries.MENU.keySet().stream().filter(id -> id.getNamespace().equals(Singulo.MODID)).count();
        require(menus == 32 && !MenuScreens.selfTest(), "Missing screen registration, menus=" + menus);
        require(blocks > 0 && states > 0 && items > 0 && !SinguloFluids.ALL.isEmpty(), "Empty registries");
        require(invalid.isEmpty(), "Missing baked models " + invalid);
        LOG.info("SINGULO_RC2_RESOURCES_OK blocks={} states={} items={} fluids={} menus={} shaders={} sounds={} lang={}",
                blocks, states, items, SinguloFluids.ALL.size(), menus, shaders.size(), GeneratedSoundEvents.IDS.size(), language);
    }

    private static void verifyLayers(Minecraft client, BlockPos pos) {
        var state = client.level.getBlockState(pos).setValue(AbstractMachineBlock.BOOSTED, true);
        var model = (BakedModelWrapper) client.getBlockRenderer().getBlockModel(state);
        var random = RandomSource.create(123);
        var data = model.getModelData(client.level, pos, state, ModelData.EMPTY);
        var solid = model.getQuads(state, null, random, data, RenderType.solid());
        var overlay = model.getQuads(state, null, random, data, RenderType.translucent());
        require(!solid.isEmpty() && !overlay.isEmpty(), "Compressor base or boost overlay missing");
        require(overlay.stream().allMatch(q -> Singulo.id("block/boost_overlay").equals(q.getSprite().contents().name())),
                "A solid machine face leaked into the translucent layer");
        require(overlay.stream().allMatch(BlockVertex::emissive), "Boost overlay lost its emitted light");
        var pipe = client.level.getBlockEntity(pos.west());
        require(pipe != null && client.getBlockEntityRenderDispatcher().getRenderer(pipe) != null,
                "Fluid pipe block entity renderer unavailable");
    }

    private void next(Step target) {
        step = target;
        age = 0;
        LOG.info("SINGULO_RC2_CLIENT_STEP {}", step);
    }

    private void finish(Minecraft client) {
        next(Step.FINISHED);
        LOG.info("SINGULO_RC2_CLIENT_OK worldFrames={} menuFrames={} handbookFrames={}", worldFrames, menuFrames, handbookFrames);
        client.stop();
    }

    private void tick(Minecraft client) {
        // Start the title-screen check after the initial resource load (especially on software GL).
        if (step == Step.TITLE && client.getOverlay() instanceof LoadingOverlay) return;
        require(++age < 2400, "Timed out at " + step + " with " + client.screen);
        if (client.getOverlay() != null) return;
        if (step == Step.TITLE) {
            if (client.screen instanceof AccessibilityOnboardingScreen onboarding) {
                onboarding.onClose();
                return;
            }
            if (!(client.screen instanceof TitleScreen title) || age < 20) return;
            verifyResources(client);
            menus = Rc2MenuCase.select();
            if (Boolean.getBoolean("singulo.rc2.probeTitleOnly")) {
                finish(client);
                return;
            }
            require(!client.getLevelSource().levelExists(WORLD), "Expected a fresh disposable world directory");
            if (JEI) Rc2JeiReloadCheck.prepare(WORLD);
            next(Step.JOIN);
            client.createWorldOpenFlows().createFreshLevel(WORLD,
                    new LevelSettings(WORLD, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(123L, false, false),
                    registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), title);
            return;
        }
        if (step == Step.LOGOUT) {
            var remaining = Rc2ClientState.remaining();
            require(age < 400, "Disconnect left screen=" + client.screen + " level=" + client.level + " state=" + remaining);
            if (client.screen instanceof TitleScreen && client.level == null && remaining.isEmpty()) {
                LOG.info("SINGULO_RC2_LOGOUT_OK");
                finish(client);
            }
            return;
        }
        var server = client.getSingleplayerServer();
        if (server == null || client.level == null || client.player == null || client.gameMode == null) return;
        var compressor = SinguloBlocks.MACHINES.get(MachineType.COMPRESSOR).get();
        switch (step) {
            case JOIN -> {
                if (client.screen != null || worldFrames < 3) return;
                if (JEI) {
                    if (!Rc2JeiChecks.ready()) return;
                    LOG.info("SINGULO_RC2_JEI_HIDDEN_OK recipes={}", Rc2JeiChecks.verifyRecipes(false));
                }
                if (JADE) JadeCheck.verify();
                if (WTHIT) WthitCheck.verify();
                placed = server.submit(() -> {
                    var world = server.overworld();
                    var player = world.players().getFirst();
                    Rc2ClientState.unlock(player);
                    if (JEI) player.awardRecipesByKey(List.of(Rc2JeiReloadCheck.CRAFTING_TABLE));
                    var pos = player.blockPosition().offset(0, 1, 3);
                    world.setBlockAndUpdate(pos, compressor.defaultBlockState());
                    world.setBlockAndUpdate(pos.east(), SinguloBlocks.ANDROID_GATE_GLASS.get().defaultBlockState());
                    world.setBlockAndUpdate(pos.west(), SinguloBlocks.FLUID_PIPE.get().defaultBlockState());
                    world.setBlockAndUpdate(pos.east(2), SinguloBlocks.MIXED_PANEL_GLASS_SLAB.get().defaultBlockState());
                    Rc2CoverChecks.place(world, pos);
                    Rc2SkyCheck.place(world, pos.east(4));
                    return pos;
                });
                next(Step.BLOCKS);
            }
            case BLOCKS -> {
                if (!placed.isDone() || age < 15) return;
                var pos = placed.join();
                if (!client.level.getBlockState(pos).is(compressor)) return;
                var missing = Rc2ClientState.pending(client.player);
                require(age < 400, "Client sync timeout for " + missing);
                if (!missing.isEmpty()) return;
                if (!Rc2CoverChecks.ready(client.level, pos)) {
                    require(age < 350, "Covered wire material not synced to the client");
                    return;
                }
                if (!Rc2SkyCheck.ready(client.level, pos.east(4))) {
                    require(age < 350, "No artificial night sky in the enclosed test cell");
                    return;
                }
                if (JADE || WTHIT) {
                    client.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
                    if (JADE && !reportReceived(client, JadeCheck.received(pos), "jade")
                            || WTHIT && !reportReceived(client, WthitCheck.received(pos), "wthit")) {
                        require(age < 350, "No machine report at " + pos + ", hit=" + client.hitResult
                                + ", Jade=" + (JADE ? JadeCheck.received(pos) : "absent")
                                + ", WTHIT=" + (WTHIT ? WthitCheck.received(pos) : "absent"));
                        return;
                    }
                }
                Rc2SkyCheck.verify(client.level, pos.east(4));
                LOG.info("SINGULO_RC2_SKY_OK natural=0 artificial=6");
                Rc2GauntletCheck.verify(client);
                LOG.info("SINGULO_RC2_GAUNTLET_OK charge_update slot_change");
                Rc2CoverChecks.verify(client, pos);
                LOG.info("SINGULO_RC2_COVERS_OK world camera tint light sound_surface");
                if (JEI) LOG.info("SINGULO_RC2_JEI_UNLOCK_OK recipes={}", Rc2JeiChecks.verifyRecipes(true));
                Rc2ClientState.verifyUmbrellaPose(client);
                verifyLayers(client, pos);
                checkGl("World");
                Rc2ClientState.changeGlassesMode();
                next(Step.GLASSES);
            }
            case GLASSES -> {
                require(age < 400, "No authoritative glasses mode update");
                if (!Rc2ClientState.changed(client.player)) return;
                LOG.info("SINGULO_RC2_SYNC_OK records secret_recipes galaxies glasses_mode");
                next(JEI ? Step.RELOAD : Step.PREPARE);
            }
            case RELOAD -> {
                if (!Rc2JeiReloadCheck.tick(server, age)) return;
                LOG.info("SINGULO_RC2_JEI_RELOAD_OK compressor=20/40/20 upgrade_buffer_energy cable_only_unchanged secret_visible vanilla_book");
                next(Step.HIDE_SECRET);
            }
            case HIDE_SECRET -> {
                if (!Rc2JeiReloadCheck.tickSecret(server, age, true)) return;
                next(Step.RESTORE_SECRET);
            }
            case RESTORE_SECRET -> {
                if (!Rc2JeiReloadCheck.tickSecret(server, age, false)) return;
                LOG.info("SINGULO_RC2_JEI_SECRET_RELOAD_OK visible/hidden/visible preserved=archivist_halo vanilla_book");
                next(Step.PREPARE);
            }
            case PREPARE -> {
                if (client.screen != null || age < 3) return;
                if (menuIndex == menus.size()) {
                    LOG.info("SINGULO_RC2_MENUS_OK opened={}", menuIndex);
                    next(Step.RENDER);
                    return;
                }
                var fixture = menus.get(menuIndex);
                var pos = placed.join();
                LOG.info("SINGULO_RC2_PLACING singulo:{}", fixture.name());
                menuFrames = 0;
                prepared = server.submit(() -> {
                    var player = server.overworld().players().getFirst();
                    if (JEI && fixture.type().get() == SinguloMenus.MACHINE.get()) {
                        player.addItem(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
                        player.inventoryMenu.broadcastChanges();
                    }
                    if (JEI && fixture.type().get() == SinguloMenus.ANDROID_TAILORING_TABLE.get()) {
                        Rc2JeiAttire.materials(player.level()).forEach(player::addItem);
                        player.inventoryMenu.broadcastChanges();
                    }
                    return fixture.fixture().prepare(player, pos);
                });
                next(Step.PLACED);
            }
            case RENDER -> {
                checkGl("Render sweep");
                if (!sweep.tick(client, worldFrames)) return;
                LOG.info("SINGULO_RC2_RENDER_OK {}", sweep.summary());
                next(Step.LOGOUT);
                client.level.disconnect();
                client.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
                client.setScreen(new TitleScreen());
            }
            case PLACED -> {
                require(age < 400, "Server fixture unavailable on the client for " + menus.get(menuIndex).name());
                if (!prepared.isDone() || !prepared.join().open(client)) return;
                next(Step.MENU);
            }
            case MENU -> {
                var type = menus.get(menuIndex).type().get();
                require(age < 400, "Menu timeout " + BuiltInRegistries.MENU.getKey(type) + " with " + client.screen);
                if (!(client.screen instanceof AbstractContainerScreen<?> panel) || menuFrames < 2) return;
                require(panel.getMenu().getType() == type && client.player.containerMenu == panel.getMenu(),
                        "Wrong menu for " + BuiltInRegistries.MENU.getKey(type));
                if (type == SinguloMenus.PORTABLE_PRINTER.get()) {
                    require(panel instanceof PortablePrinterScreen, "Wrong portable printer screen");
                    var menu = ((PortablePrinterScreen) panel).getMenu();
                    if (!printer.ready(server, menu, age)) return;
                    if (!printer.renderedUpdate()) {
                        // Require two real draws of the updated gauge and the populated slot.
                        menuFrames = 0;
                        return;
                    }
                    LOG.info("SINGULO_RC2_PRINTER_OK initial={} updated={} capacity={} repair=1",
                            Rc2PrinterCheck.INITIAL, menu.energy(), menu.capacity());
                }
                if (JEI && (type == SinguloMenus.MACHINE.get() || type == SinguloMenus.ANDROID_WORK_CONSOLE.get()
                        || type == SinguloMenus.ANDROID_TAILORING_TABLE.get())) {
                    if (!awaitingJeiTransfer) {
                        Rc2JeiChecks.transfer(panel.getMenu());
                        awaitingJeiTransfer = true;
                        menuFrames = 0;
                        return;
                    }
                    if (!Rc2JeiChecks.transferred(panel.getMenu())) {
                        require(age < 300, "JEI transfer not reflected in " + BuiltInRegistries.MENU.getKey(type));
                        return;
                    }
                    awaitingJeiTransfer = false;
                    LOG.info("SINGULO_RC2_JEI_TRANSFER_OK {}", BuiltInRegistries.MENU.getKey(type));
                }
                LOG.info("SINGULO_RC2_MENU_OK {}", BuiltInRegistries.MENU.getKey(type));
                menuIndex++;
                if (type == SinguloMenus.MACHINE.get()) {
                    machine = (MachineScreen) panel;
                    LOG.info("SINGULO_RC2_TOOLTIP_OK wrapped={}", Rc2TooltipCheck.verify(client));
                    require(HandbookScreen.lookup(new ItemStack(compressor)), "Compressor handbook lookup rejected");
                    next(Step.LOOKUP);
                } else {
                    panel.onClose();
                    next(Step.PREPARE);
                }
            }
            case LOOKUP -> {
                if (!(client.screen instanceof HandbookScreen book) || handbookFrames < 2) return;
                require(book.children().stream().anyMatch(EditBox.class::isInstance), "Missing handbook search field");
                require(client.player.containerMenu == machine.getMenu(), "Lookup discarded the open menu");
                menuFrames = 0;
                book.onClose();
                next(Step.RESTORE);
            }
            case RESTORE -> {
                if (menuFrames < 2) return;
                require(client.screen == machine && client.player.containerMenu == machine.getMenu(), "Menu did not resume");
                machine.onClose();
                next(Step.PREPARE);
            }
            default -> { }
        }
    }
}
