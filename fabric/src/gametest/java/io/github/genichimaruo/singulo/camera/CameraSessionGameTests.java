package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class CameraSessionGameTests implements FabricGameTest {
    @GameTest(template = "singulo:cold_chain")
    public void panoramicPresetIsLocalAndRequiresAuthorizedSource(GameTestHelper h) {
        var level = h.getLevel();
        var glass = new ItemStack(Blocks.GLASS);
        var empty = ItemStack.EMPTY;
        var grid = CraftingInput.of(3, 3, List.of(empty, glass, empty,
                glass, new ItemStack(Items.AMETHYST_SHARD), glass,
                empty, new ItemStack(SinguloFabric.SECURITY_CAMERA), empty));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var output = recipe.value().assemble(grid, level.registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/panoramic_camera"))
                && output.is(SinguloFabric.PANORAMIC_CAMERA.asItem()) && output.getCount() == 1,
                "The original crafting grid did not produce the normal panoramic camera");
        var controllerPos = new BlockPos(1, 15, 4);
        var sourcePos = new BlockPos(5, 15, 4);
        var directionalPos = sourcePos.south();
        var fixtures = CameraTransportGameTestRegistration.SKY_PANEL_CONTROLLER;
        h.setBlock(controllerPos, fixtures);
        h.setBlock(sourcePos.below(), Blocks.STONE);
        h.setBlock(directionalPos.below(), Blocks.STONE);
        h.setBlock(sourcePos, SinguloFabric.PANORAMIC_CAMERA.defaultBlockState()
                .setValue(CameraBlock.FACING, Direction.UP));
        h.setBlock(directionalPos, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        guest.setGameMode(GameType.SURVIVAL);
        owner.setPos(h.absoluteVec(sourcePos.above().getCenter()));
        guest.setPos(h.absoluteVec(controllerPos.above().getCenter()));
        CameraBlockEntity source = h.getBlockEntity(sourcePos);
        CameraControllerBlockEntity control = h.getBlockEntity(controllerPos);
        var open = CameraBlockEntity.Access.PUBLIC;
        var locked = CameraBlockEntity.Access.PRIVATE;
        var absolute = h.absolutePos(sourcePos);
        h.assertTrue(source.getType() == SinguloFabric.CAMERA_ENTITY && source.panoramic()
                && source.configure(owner, "Panorama", 64, open, locked, Set.of())
                && !source.steerLocally(owner, 20, 10), "Production panoramic camera lost its type or fixed-lens behavior");
        owner.setPos(h.absoluteVec(controllerPos.above().getCenter()));
        h.assertTrue(control.configure(owner, "Sky", 64, open, locked, Set.of()), "Could not configure sky controller");
        h.assertTrue(!control.select(guest, absolute, 179, -41, 140, 2)
                && !control.select(owner, h.absolutePos(directionalPos), 0, 0, 0, 0)
                && !control.select(owner, absolute, 0, 0, 0, 3)
                && !control.select(owner, absolute, 181, 0, 0, 0)
                && !control.hasSelection(), "An unauthorized or invalid setting was applied");
        h.assertTrue(control.select(owner, absolute, 179, -41, 140, 2)
                && source.yaw() == 0 && source.pitch() == 0
                && control.visibleSource(guest) == null, "A projection moved the shared camera or drove the directional monitor");
        var expected = new CameraControllerBlockEntity.Projection(absolute, 179, -41, 140, 2);
        h.assertTrue(expected.equals(control.projectionFor(guest)), "Authorized projection was not available");
        var tag = control.saveWithoutMetadata(level.registryAccess());
        var update = control.getUpdateTag(level.registryAccess());
        h.assertTrue(tag.getInt("Yaw") == 179 && tag.getInt("Roll") == 140 && tag.getInt("Quality") == 2
                && !update.contains("Camera") && !update.contains("Quality"), "Incorrect saves or unfiltered tracker data");
        h.setBlock(controllerPos, Blocks.AIR);
        h.setBlock(controllerPos, fixtures);
        CameraControllerBlockEntity restored = h.getBlockEntity(controllerPos);
        restored.loadWithComponents(tag, level.registryAccess());
        h.assertTrue(expected.equals(restored.projectionFor(guest)), "Projection did not survive block-entity reload");
        owner.setPos(h.absoluteVec(sourcePos.above().getCenter()));
        h.assertTrue(source.configure(owner, "Panorama", 64, locked, locked, Set.of())
                && restored.projectionFor(guest) == null && expected.equals(restored.projectionFor(owner)),
                "Source view revocation did not invalidate projection access");
        owner.setPos(h.absoluteVec(controllerPos.above().getCenter()));
        h.assertTrue(restored.select(owner, null, 0, 0, 0, 0) && restored.projectionFor(owner) == null
                && restored.saveWithoutMetadata(level.registryAccess()).getInt("Roll") == 0,
                "Disconnect did not clear the preset");
        owner.discard();
        guest.discard();
        h.succeed();
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 90)
    public void monitorSessionAuthorizesRevokesAndExpires(GameTestHelper h) {
        var level = h.getLevel();
        var controlPos = new BlockPos(1, 15, 4);
        var sourcePos = new BlockPos(10, 15, 4);
        var monitorPos = controlPos.south();
        var farTile = monitorPos.east();
        var wire = new BlockPos(6, 15, 4);
        h.setBlock(sourcePos.below(), Blocks.STONE);
        h.setBlock(sourcePos, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        h.setBlock(controlPos, CameraControllerRegistration.CONTROLLER);
        var tile = CameraControllerRegistration.MONITOR.defaultBlockState().setValue(CameraMonitorBlock.FACING, Direction.SOUTH);
        h.setBlock(monitorPos, tile);
        h.setBlock(farTile, tile);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        guest.setGameMode(GameType.SURVIVAL);
        owner.setPos(h.absoluteVec(sourcePos.above().getCenter()));
        guest.setPos(h.absoluteVec(farTile.above().getCenter()));
        CameraBlockEntity camera = h.getBlockEntity(sourcePos);
        CameraControllerBlockEntity control = h.getBlockEntity(controlPos);
        CameraMonitorBlockEntity display = h.getBlockEntity(farTile);
        var open = CameraBlockEntity.Access.PUBLIC;
        var locked = CameraBlockEntity.Access.PRIVATE;
        h.assertTrue(camera.configure(owner, "Lens", 8, open, locked, Set.of()), "Could not establish source policy");
        owner.setPos(h.absoluteVec(monitorPos.above().getCenter()));
        h.assertTrue(control.configure(owner, "Deck", 64, open, locked, Set.of()), "Could not establish controller policy");
        var sourceAbs = h.absolutePos(sourcePos);
        h.assertTrue(!control.select(owner, sourceAbs, 20, -8), "A disconnected camera was selected");
        for (int x = 2; x < 10; x++) h.setBlock(new BlockPos(x, 15, 4), SinguloFabric.VIDEO_CABLE);
        h.assertTrue(!control.select(guest, sourceAbs, 20, -8) && control.select(owner, sourceAbs, 20, -8),
                "Controller did not separate view from steering");
        var saved = control.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(saved.getLong("Camera") == sourceAbs.asLong() && !control.getUpdateTag(level.registryAccess()).contains("Camera"),
                "Controller failed to save or leaked the source position to tracking clients");
        h.setBlock(controlPos, Blocks.AIR);
        h.setBlock(controlPos, CameraControllerRegistration.CONTROLLER);
        CameraControllerBlockEntity reopened = h.getBlockEntity(controlPos);
        reopened.loadWithComponents(saved, level.registryAccess());
        var watch = CameraViewSession.open(guest, display);
        h.assertTrue(watch != null && watch.refresh(guest) == null, "Viewer could not subscribe or bypassed refresh cap");
        h.runAtTickTime(6, () -> {
            h.assertTrue(watch.refresh(owner) == null && watch.refresh(guest).equals(new CameraViewSession.Frame(sourceAbs, 20, -8)),
                    "Wrong session accepted a frame or rebooted preset failed");
            h.setBlock(wire, Blocks.AIR);
        });
        h.runAtTickTime(12, () -> {
            h.assertTrue(watch.refresh(guest) == null && watch.closed() && CameraViewSession.open(guest, display) == null,
                    "Broken transport left subscriber live");
            h.setBlock(wire, SinguloFabric.VIDEO_CABLE);
            var next = CameraViewSession.open(guest, display);
            h.assertTrue(next != null, "Stored selection could not reconnect");
            h.assertTrue(reopened.configure(owner, "Deck", 64, locked, locked, Set.of()) && next.refresh(guest) == null
                    && next.closed(), "Private controller revocation did not take effect before cooldown");
            h.assertTrue(reopened.configure(owner, "Deck", 64, open, locked, Set.of()), "Could not restore controller view");
            var idle = CameraViewSession.open(guest, display);
            h.assertTrue(idle != null, "Couldn't reopen restored route");
            h.runAtTickTime(74, () -> {
                h.assertTrue(idle.refresh(guest) == null && idle.closed(), "Stale subscription did not expire");
                h.assertTrue(reopened.select(owner, null, 0, 0) && CameraViewSession.open(guest, display) == null,
                        "Explicit disconnect did not remove preset");
                owner.discard(); guest.discard();
                h.succeed();
            });
        });
    }
    @GameTest(template = "singulo:cold_chain", timeoutTicks = 80)
    public void controllerInteractionFiltersAppliesAndCloses(GameTestHelper h) {
        var world = h.getLevel();
        var controlPos = new BlockPos(1, 15, 4);
        var sourcePos = new BlockPos(10, 15, 4);
        var sourceAbsolute = h.absolutePos(sourcePos);
        h.setBlock(controlPos, CameraControllerRegistration.CONTROLLER);
        h.setBlock(sourcePos.below(), Blocks.STONE);
        h.setBlock(sourcePos, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        for (int x = 2; x < 10; x++) h.setBlock(new BlockPos(x, 15, 4), SinguloFabric.VIDEO_CABLE);
        CameraControllerBlockEntity control = h.getBlockEntity(controlPos);
        CameraBlockEntity source = h.getBlockEntity(sourcePos);
        var owner = h.makeMockServerPlayerInLevel();
        var viewer = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        viewer.setGameMode(GameType.SURVIVAL);
        owner.setPos(h.absoluteVec(sourcePos.above().getCenter()));
        viewer.setPos(h.absoluteVec(controlPos.above().getCenter()));
        var open = CameraBlockEntity.Access.PUBLIC;
        var privateAccess = CameraBlockEntity.Access.PRIVATE;
        h.assertTrue(source.configure(owner, "Wired camera", 8, open, CameraBlockEntity.Access.PERMIT, Set.of(viewer.getUUID())),
                "Could not establish the camera permit policy");
        var interaction = CameraControlSession.open(viewer, control);
        h.assertTrue(interaction != null && interaction.query(owner) == null,
                "Controller request was not bound to the active viewer");
        var first = interaction.query(viewer);
        h.assertTrue(first != null && !first.linked() && first.selection() == null
                && first.sources().contains(new CameraControlSession.Source(sourceAbsolute, "Wired camera", 0, 0, 8))
                && interaction.query(viewer) == null, "Initial snapshot missed the wired camera or bypassed throttling");

        var unloaded = sourceAbsolute.offset(50_000, 0, 50_000);
        h.assertTrue(!world.isLoaded(unloaded) && !interaction.apply(viewer, unloaded, 0, 0, 0, 0)
                && !world.isLoaded(unloaded) && !interaction.apply(viewer, sourceAbsolute, 91, 0, 0, 0)
                && !interaction.apply(owner, sourceAbsolute, 20, -8, 0, 0) && !control.hasSelection(),
                "A wrong actor, unloaded endpoint or invalid angle changed the controller");
        h.assertTrue(interaction.apply(viewer, sourceAbsolute, 20, -8, 0, 0) && interaction.closed()
                && source.yaw() == 20 && source.pitch() == -8
                && !interaction.apply(viewer, null, 0, 0, 0, 0), "Apply did not steer or close the interaction");

        var observe = CameraControlSession.open(viewer, control);
        var afterApply = observe == null ? null : observe.query(viewer);
        h.assertTrue(afterApply != null && afterApply.linked()
                && new CameraControlSession.Selection(sourceAbsolute, 20, -8, 0, 0).equals(afterApply.selection()),
                "Reopening the controller did not reflect the saved selection");
        var idle = CameraControlSession.open(viewer, control);
        h.assertTrue(idle != null && source.configure(owner, "Private source", 8, privateAccess, privateAccess, Set.of()),
                "Could not open the idle interaction or revoke the source permit");
        h.runAfterDelay(22, () -> {
            var revoked = observe.query(viewer);
            h.assertTrue(revoked != null && revoked.linked() && revoked.selection() == null
                    && revoked.sources().stream().noneMatch(entry -> sourceAbsolute.equals(entry.position())),
                    "After revocation the saved source position or name was still disclosed");
            h.assertTrue(!observe.apply(viewer, sourceAbsolute, 0, 0, 0, 0), "Revoked steering was accepted");
        });
        h.runAfterDelay(64, () -> {
            h.assertTrue(idle.query(viewer) == null && idle.closed(), "Inactive controller session did not expire");
            h.setBlock(controlPos, Blocks.AIR);
            h.assertTrue(observe.query(viewer) == null && observe.closed(), "Removed controller retained an active session");
            owner.discard();
            viewer.discard();
            h.succeed();
        });
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 95)
    public void fabricCameraPacketsRespectOwnerCodecAndLifecycle(GameTestHelper h) {
        var world = h.getLevel();
        var controlPos = new BlockPos(1, 15, 4);
        var monitorPos = controlPos.south();
        var sourcePos = new BlockPos(5, 15, 4);
        h.setBlock(controlPos, CameraControllerRegistration.CONTROLLER);
        h.setBlock(monitorPos, CameraControllerRegistration.MONITOR.defaultBlockState()
                .setValue(CameraMonitorBlock.FACING, Direction.SOUTH));
        h.setBlock(sourcePos.below(), Blocks.STONE);
        h.setBlock(sourcePos, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        CameraControllerBlockEntity controller = h.getBlockEntity(controlPos);
        CameraMonitorBlockEntity monitor = h.getBlockEntity(monitorPos);
        CameraBlockEntity camera = h.getBlockEntity(sourcePos);
        var actor = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        actor.setGameMode(GameType.SURVIVAL);
        guest.setGameMode(GameType.SURVIVAL);
        actor.setPos(h.absoluteVec(monitorPos.above().getCenter()));
        guest.setPos(h.absoluteVec(monitorPos.above().getCenter()));
        var transport = new CameraTransportServer();
        var opened = transport.openControl(actor, controller);
        h.assertTrue(opened != null, "Authorized control interaction did not open");
        var decoded = roundTrip(h, CameraTransportWire.ControlReply.CODEC, opened);
        h.assertTrue(opened.equals(decoded) && decoded.status() == CameraTransportWire.ControlStatus.OPEN
                && decoded.device().equals(h.absolutePos(controlPos)) && transport.openControl(actor, controller) == null,
                "The real controller snapshot did not round-trip or opening bypassed its cooldown");
        long token = decoded.token();
        var source = h.absolutePos(sourcePos);
        var pick = new CameraControlSession.Selection(source, 20, -8, 0, 0);
        var apply = new CameraTransportWire.ControlRequest(token, CameraTransportWire.ControlAction.APPLY, pick);
        var decodedApply = roundTrip(h, CameraTransportWire.ControlRequest.CODEC, apply);
        h.assertTrue(apply.equals(decodedApply) && transport.control(guest, decodedApply) == null
                && !controller.hasSelection(), "One player's packet may not address another player's session");
        var invalidSetting = new CameraTransportWire.ControlRequest(token, CameraTransportWire.ControlAction.APPLY,
                new CameraControlSession.Selection(source, 0, 91, 0, 0));
        boolean rejected = false;
        try {
            roundTrip(h, CameraTransportWire.ControlRequest.CODEC, invalidSetting);
        } catch (io.netty.handler.codec.DecoderException expected) {
            rejected = true;
        }
        h.assertTrue(rejected, "Out-of-range camera pitch was decoded");
        var applied = transport.control(actor, decodedApply);
        h.assertTrue(applied != null && applied.status() == CameraTransportWire.ControlStatus.APPLIED
                && controller.hasSelection() && transport.control(actor, decodedApply) == null,
                "Apply did not consume its session exactly once");

        var view = transport.openView(actor, monitor);
        h.assertTrue(view != null && view.equals(roundTrip(h, CameraTransportWire.ViewReply.CODEC, view))
                && view.frame() == null, "The authorized open reply did not identify the monitor without leaking frame data");
        var fetch = roundTrip(h, CameraTransportWire.ViewRequest.CODEC,
                new CameraTransportWire.ViewRequest(view.token(), CameraTransportWire.ViewAction.REFRESH));
        h.assertTrue(transport.view(actor, fetch) == null && transport.view(guest, fetch) == null,
                "A monitor sent data before its refresh interval or to a different player");
        h.runAfterDelay(6, () -> {
            var reply = transport.view(actor, fetch);
            h.assertTrue(reply != null && reply.status() == CameraTransportWire.ViewStatus.FRAME
                    && new CameraViewSession.Frame(source, 20, -8).equals(reply.frame())
                    && reply.equals(roundTrip(h, CameraTransportWire.ViewReply.CODEC, reply)),
                    "The routed monitor metadata did not survive the actual wire codec");
            transport.disconnect(actor);
            h.assertTrue(transport.view(actor, fetch) == null, "Disconnected session still held a monitor");
            var fresh = transport.openView(actor, monitor);
            h.assertTrue(fresh != null && fresh.token() != view.token() && transport.view(actor, fetch) == null,
                    "A newly opened monitor accepted stale session packets");
            h.runAfterDelay(62, () -> {
                var notices = new java.util.ArrayList<net.minecraft.network.protocol.common.custom.CustomPacketPayload>();
                transport.tick(world.getServer(), (recipient, packet) -> {
                    h.assertTrue(recipient == actor, "Session close was delivered to a different player");
                    notices.add(packet);
                });
                h.assertTrue(notices.equals(List.of(new CameraTransportWire.ViewReply(
                        fresh.token(), CameraTransportWire.ViewStatus.CLOSED, null, null)))
                        && transport.view(actor, new CameraTransportWire.ViewRequest(
                        fresh.token(), CameraTransportWire.ViewAction.REFRESH)) == null,
                        "The server tick did not expire and remove the idle monitor session");
                actor.discard();
                guest.discard();
                h.succeed();
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void productionCameraControllerCraftsFromOriginalMonitor(GameTestHelper h) {
        var level = h.getLevel();
        var glass = new ItemStack(Blocks.GLASS);
        var whitePanel = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id("white_panel")));
        var basicCircuit = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id("basic_circuit")));
        var steelPlate = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_plate")));
        var wire = new ItemStack(SinguloFabric.COPPER_WIRE);
        var redstone = new ItemStack(Items.REDSTONE);
        var monitorGrid = CraftingInput.of(3, 3, List.of(whitePanel, glass, whitePanel, glass,
                basicCircuit, glass, whitePanel, glass, whitePanel));
        var manager = level.getRecipeManager();
        var monitorRecipe = manager.getRecipeFor(RecipeType.CRAFTING, monitorGrid, level).orElseThrow();
        var monitorStack = monitorRecipe.value().assemble(monitorGrid, level.registryAccess());
        h.assertTrue(monitorRecipe.id().equals(SinguloFabric.id("crafting/camera_monitor"))
                && monitorStack.is(CameraControllerRegistration.MONITOR.asItem()) && monitorStack.getCount() == 4,
                "Original monitor grid did not craft four production blocks");
        var controlGrid = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, monitorStack.copyWithCount(1), ItemStack.EMPTY,
                redstone, basicCircuit, redstone, steelPlate, wire, steelPlate));
        var controlRecipe = manager.getRecipeFor(RecipeType.CRAFTING, controlGrid, level).orElseThrow();
        var controlStack = controlRecipe.value().assemble(controlGrid, level.registryAccess());
        h.assertTrue(controlRecipe.id().equals(SinguloFabric.id("crafting/camera_controller"))
                && controlStack.is(CameraControllerRegistration.CONTROLLER.asItem()) && controlStack.getCount() == 1,
                "Original control grid did not craft a production controller from the original monitor");
        var cpos = new BlockPos(1, 1, 1);
        h.setBlock(cpos, CameraControllerRegistration.CONTROLLER);
        h.setBlock(cpos.south(), CameraControllerRegistration.MONITOR);
        CameraControllerBlockEntity control = h.getBlockEntity(cpos);
        CameraMonitorBlockEntity monitor = h.getBlockEntity(cpos.south());
        h.assertTrue(control.getType() == CameraControllerRegistration.controllerType()
                && monitor.getType() == CameraControllerRegistration.monitorType()
                && net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(control.getType())
                        .equals(SinguloFabric.id("camera_controller"))
                && net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(monitor.getType())
                        .equals(SinguloFabric.id("camera_monitor")),
                "Production controller and monitor block-entity IDs differ from the original");
        h.succeed();
    }

    private static <T> T roundTrip(GameTestHelper h,
            net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, T> codec, T data) {
        var raw = io.netty.buffer.Unpooled.buffer();
        try {
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(raw, h.getLevel().registryAccess());
            codec.encode(buf, data);
            var decoded = codec.decode(buf);
            h.assertTrue(!buf.isReadable(), "Camera payload left unread bytes after a round-trip");
            return decoded;
        } finally {
            raw.release();
        }
    }

}
