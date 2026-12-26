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
    // Dedicated GameTests have no client world tick event.
    private static void advance(MonitorCaptureSession client, int ticks) {
        for (int i = 0; i < ticks; i++) client.tick();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void monitorSurvivesClockCorrectionAndHonorsClose(GameTestHelper h) {
        var world = h.getLevel();
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, CameraControllerRegistration.MONITOR);
        var tile = h.absolutePos(pos);
        var client = new MonitorCaptureSession();
        var open = new CameraTransportWire.ViewReply(73, CameraTransportWire.ViewStatus.OPEN, tile, null);
        var frame = new CameraViewSession.Frame(tile.east(), 45, 0);
        var reply = new CameraTransportWire.ViewReply(open.token(), CameraTransportWire.ViewStatus.FRAME, null, frame);
        // Only read this subscription during the correction. Restore time before any server tick.
        var data = world.getServer().getWorldData().overworldData();
        long saved = data.getGameTime();
        try {
            data.setGameTime(100);
            client.receive(world, open);
            client.receive(world, reply);
            h.assertTrue(world.getGameTime() == 100 && frame.equals(client.metadata(world)), "Missing initial frame");
            data.setGameTime(99);
            h.assertTrue(world.getGameTime() == 99 && tile.equals(client.position(world))
                    && frame.equals(client.metadata(world)), "Clock correction 100 -> 99 closed an active monitor");
        } finally {
            data.setGameTime(saved);
        }
        var close = client.close(world);
        client.receive(world, reply);
        h.assertTrue(close != null && close.action() == CameraTransportWire.ViewAction.CLOSE
                && close.token() == open.token() && client.position(world) == null
                && client.refresh(world, true) == null, "Late frame revived an explicitly closed monitor");
        client.receive(world, open);
        client.receive(world, reply);
        for (int t = 1; t < CameraViewSession.MAX_IDLE_TICKS; t++) {
            client.tick();
            var refresh = client.refresh(world, true);
            h.assertTrue(tile.equals(client.position(world)) && client.refresh(world, true) == null
                    && (refresh != null) == (t % CameraViewSession.MIN_REFRESH_TICKS == 0),
                    "Repeated demand changed the refresh budget or expired the view early at " + t);
            h.assertTrue((client.metadata(world) != null) == (t < 2 * CameraViewSession.MIN_REFRESH_TICKS),
                    "Unexpected frame lifetime at " + t);
        }
        client.tick();
        client.receive(world, reply);
        h.assertTrue(client.position(world) == null && client.refresh(world, true) == null,
                "Requests or a late response kept an unanswered view alive");
        h.succeed();
    }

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
        var client = new MonitorCaptureSession();
        var tile = monitor.getBlockPos();
        client.receive(world, roundTrip(h, CameraTransportWire.ViewReply.CODEC, view));
        h.assertTrue(tile.equals(client.position(world)) && client.poll(world, tile) == null
                && client.refresh(world, true) == null, "OPEN granted a capture or bypassed the initial cooldown");
        var fetch = roundTrip(h, CameraTransportWire.ViewRequest.CODEC,
                new CameraTransportWire.ViewRequest(view.token(), CameraTransportWire.ViewAction.REFRESH));
        h.assertTrue(transport.view(actor, fetch) == null && transport.view(guest, fetch) == null,
                "A monitor sent data before its refresh interval or to a different player");
        h.runAfterDelay(6, () -> {
            advance(client, 6);
            var automatic = client.refresh(world, false);
            h.assertTrue(fetch.equals(automatic) && client.refresh(world, true) == null,
                    "Client tick and explicit demand did not share one refresh budget");
            var reply = transport.view(actor, roundTrip(h, CameraTransportWire.ViewRequest.CODEC, automatic));
            h.assertTrue(reply != null && reply.status() == CameraTransportWire.ViewStatus.FRAME
                    && new CameraViewSession.Frame(source, 20, -8).equals(reply.frame())
                    && reply.equals(roundTrip(h, CameraTransportWire.ViewReply.CODEC, reply)),
                    "The routed monitor metadata did not survive the actual wire codec");
            client.receive(world, roundTrip(h, CameraTransportWire.ViewReply.CODEC, reply));
            h.assertTrue(client.poll(world, tile.east()) == null, "Another monitor consumed the request");
            var capture = client.poll(world, tile);
            h.assertTrue(capture != null && capture.camera() == camera && capture.monitor().equals(tile)
                    && capture.yaw() == 20 && capture.pitch() == -8 && client.isCurrent(world, capture)
                    && client.poll(world, tile) == null, "Expected one local capture with the authorized pose");
            // Same coordinates and token in another world cannot revive a previously issued request.
            var other = world.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
            h.assertTrue(other != null && !client.isCurrent(other, capture) && !client.canDisplay(other, capture)
                    && client.position(world) == null,
                    "Changing levels retained the previous world's request");
            transport.disconnect(actor);
            h.assertTrue(transport.view(actor, fetch) == null, "Disconnected session still held a monitor");
            var fresh = transport.openView(actor, monitor);
            h.assertTrue(fresh != null && fresh.token() != view.token() && transport.view(actor, fetch) == null,
                    "A newly opened monitor accepted stale session packets");
            client.receive(world, fresh);
            client.receive(world, reply);
            h.assertTrue(client.metadata(world) == null, "Old session supplied metadata to a reopened monitor");
            h.runAfterDelay(6, () -> {
                advance(client, 6);
                var next = transport.view(actor, client.refresh(world, false));
                h.assertTrue(next != null && next.frame() != null, "The new session failed to renew");
                client.receive(world, next);
                var second = client.poll(world, tile);
                h.assertTrue(second != null && client.canDisplay(world, second)
                        && !client.canDisplay(world, capture) && client.isCurrent(world, second)
                        && !client.isCurrent(world, capture),
                        "The same camera and pose reused the previous session's capture");
                client.receive(world, next);
                h.assertTrue(!client.isCurrent(world, second) && client.canDisplay(world, second)
                        && client.poll(world, tile) == null,
                        "Equal pose renewal blanked the texture or bypassed the capture cooldown");
                h.runAfterDelay(2 * CameraViewSession.MIN_REFRESH_TICKS, () -> {
                    advance(client, 2 * CameraViewSession.MIN_REFRESH_TICKS);
                    h.assertTrue(client.metadata(world) == null && !client.canDisplay(world, second)
                            && !client.isCurrent(world, second)
                            && client.poll(world, tile) == null, "A stale frame remained available for display or capture");
                    client.clear();
                    client.receive(world, next);
                    h.assertTrue(client.position(world) == null && client.refresh(world, true) == null,
                            "Disconnect left enough state for a late frame to restart polling");
                });
            });
            h.runAfterDelay(68, () -> {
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
    public void closeSharedCaptureOwnerBeforeNextRefresh(GameTestHelper h) {
        var world = h.getLevel();
        var pos = new BlockPos(1, 1, 1);
        h.setBlock(pos, CameraControllerRegistration.MONITOR);
        h.setBlock(pos.east(), CameraControllerRegistration.MONITOR);
        h.setBlock(pos.south().below(), Blocks.STONE);
        h.setBlock(pos.south(), SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        var a = h.absolutePos(pos);
        var b = h.absolutePos(pos.east());
        var client = new MonitorSubscriptions();
        var frame = new CameraViewSession.Frame(h.absolutePos(pos.south()), 10, 0);
        for (int token = 1; token <= 2; token++) {
            client.receive(world, new CameraTransportWire.ViewReply(token, CameraTransportWire.ViewStatus.OPEN,
                    token == 1 ? a : b, null));
        }
        for (int i = 0; i < CameraViewSession.MIN_REFRESH_TICKS; i++) client.tick();
        var reply = new CameraTransportWire.ViewReply(2, CameraTransportWire.ViewStatus.FRAME, null, frame);
        client.receive(world, new CameraTransportWire.ViewReply(1, CameraTransportWire.ViewStatus.FRAME, null, frame));
        client.receive(world, reply);
        var issued = client.poll(world, b);
        h.assertTrue(issued != null && client.poll(world, a) == null && client.canDisplayOn(world, a, issued),
                "Second tile did not reuse the issued request");
        client.receive(world, new CameraTransportWire.ViewReply(1, CameraTransportWire.ViewStatus.FRAME, null,
                new CameraViewSession.Frame(frame.source(), 15, 0)));
        h.assertTrue(!client.canDisplayOn(world, a, issued), "Shared pixels crossed a pose change");
        client.receive(world, new CameraTransportWire.ViewReply(1, CameraTransportWire.ViewStatus.FRAME, null, frame));
        var close = client.close(world);
        client.receive(world, reply);
        var survivor = client.poll(world, a);
        h.assertTrue(close != null && close.token() == 2 && survivor != null && client.isCurrent(world, survivor)
                        && !client.canDisplay(world, issued) && !client.canDisplayOn(world, b, survivor),
                "Owner's close must allow an immediate fresh capture without waiting for another reply");
        var last = client.close(world);
        h.assertTrue(last != null && last.token() == 1 && client.position(world) == null
                        && !client.canDisplay(world, survivor) && client.poll(world, a) == null,
                "Final close left a live capture");
        client.refreshAll(world, ignored -> { throw new AssertionError("Refresh after final close"); });
        h.succeed();
    }

    @GameTest(template = "singulo:cold_chain")
    public void twoRoutedMonitorsShareUntilCaptureOwnerUnlinks(GameTestHelper h) {
        var level = h.getLevel();
        var left = new BlockPos(1, 15, 4);
        var right = left.east(2);
        var source = left.east(4);
        for (var pos : List.of(left, right)) {
            h.setBlock(pos, CameraControllerRegistration.CONTROLLER);
            h.setBlock(pos.south(), CameraControllerRegistration.MONITOR);
        }
        h.setBlock(source.below(), Blocks.STONE);
        h.setBlock(source, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        CameraControllerBlockEntity first = h.getBlockEntity(left);
        CameraControllerBlockEntity second = h.getBlockEntity(right);
        CameraMonitorBlockEntity a = h.getBlockEntity(left.south());
        CameraMonitorBlockEntity b = h.getBlockEntity(right.south());
        var viewer = h.makeMockServerPlayerInLevel();
        viewer.setGameMode(GameType.SURVIVAL);
        viewer.setPos(h.absoluteVec(left.east().south().above().getCenter()));
        var camera = h.absolutePos(source);
        h.assertTrue(first.select(viewer, camera, 15, 0) && second.select(viewer, camera, 15, 0),
                "Both independent routes must select the same camera");
        var transport = new CameraTransportServer();
        var client = new MonitorSubscriptions();
        var open = transport.openView(viewer, a);
        h.assertTrue(open != null && transport.openView(viewer, b) == null, "Opening bypassed the per-player throttle");
        client.receive(level, roundTrip(h, CameraTransportWire.ViewReply.CODEC, open));
        h.runAfterDelay(21, () -> {
            for (int i = 0; i < 21; i++) client.tick();
            var next = transport.openView(viewer, b);
            h.assertTrue(next != null && next.token() != open.token(), "Second monitor reused the first grant");
            client.receive(level, roundTrip(h, CameraTransportWire.ViewReply.CODEC, next));
            h.assertTrue(client.poll(level, a.getBlockPos()) == null && client.poll(level, b.getBlockPos()) == null,
                    "OPEN alone allowed capture");
            h.runAfterDelay(6, () -> {
                for (int i = 0; i < 6; i++) client.tick();
                var requests = new java.util.ArrayList<CameraTransportWire.ViewRequest>();
                client.refreshAll(level, requests::add);
                h.assertTrue(requests.size() == 2, "Visible monitors need independent grants");
                var firstFrame = transport.view(viewer, roundTrip(h, CameraTransportWire.ViewRequest.CODEC, requests.getFirst()));
                h.assertTrue(firstFrame != null && firstFrame.token() == open.token(), "Second OPEN evicted the first grant");
                client.receive(level, roundTrip(h, CameraTransportWire.ViewReply.CODEC, firstFrame));
                var capture = client.poll(level, a.getBlockPos());
                h.assertTrue(capture != null && !client.canDisplayOn(level, b.getBlockPos(), capture),
                        "Second monitor borrowed a frame without authorization");
                var otherFrame = transport.view(viewer, roundTrip(h, CameraTransportWire.ViewRequest.CODEC, requests.getLast()));
                h.assertTrue(otherFrame != null && otherFrame.token() == next.token(), "Missing second grant");
                client.receive(level, roundTrip(h, CameraTransportWire.ViewReply.CODEC, otherFrame));
                h.assertTrue(client.poll(level, b.getBlockPos()) == null && client.canDisplayOn(level, b.getBlockPos(), capture)
                                && client.canDisplayOn(level, a.getBlockPos(), capture), "Expected one shared directional capture");
                h.assertTrue(first.select(viewer, null, 0, 0), "Could not unlink capture owner");
                h.runAfterDelay(6, () -> {
                    for (int i = 0; i < 6; i++) client.tick();
                    requests.clear();
                    client.refreshAll(level, requests::add);
                    h.assertTrue(requests.size() == 2, "Lost refresh demand");
                    for (var request : requests) {
                        var reply = transport.view(viewer, roundTrip(h, CameraTransportWire.ViewRequest.CODEC, request));
                        h.assertTrue(reply != null, "Missing close or live reply");
                        client.receive(level, roundTrip(h, CameraTransportWire.ViewReply.CODEC, reply));
                    }
                    client.receive(level, firstFrame);
                    var takeover = client.poll(level, b.getBlockPos());
                    h.assertTrue(takeover != null && client.isCurrent(level, takeover) && !client.canDisplay(level, capture)
                                    && !client.canDisplayOn(level, a.getBlockPos(), takeover)
                                    && client.canDisplayOn(level, b.getBlockPos(), takeover), "Unlink leaked or lost a feed");
                    var other = level.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
                    h.assertTrue(other != null && client.position(other) == null && !client.canDisplay(level, takeover),
                            "World change retained the old capture");
                    transport.disconnect(viewer);
                    client.clear();
                    client.receive(level, otherFrame);
                    h.assertTrue(client.position(level) == null && transport.view(viewer, requests.getLast()) == null,
                            "Disconnected viewer accepted stale work");
                    viewer.discard();
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "singulo:cold_chain")
    public void monitorCaptureFollowsPoseAndViewRevocation(GameTestHelper h) {
        var world = h.getLevel();
        var controlPos = new BlockPos(1, 15, 4);
        var sourcePos = controlPos.east(3);
        h.setBlock(controlPos, CameraControllerRegistration.CONTROLLER);
        h.setBlock(controlPos.south(), CameraControllerRegistration.MONITOR);
        h.setBlock(sourcePos.below(), Blocks.STONE);
        h.setBlock(sourcePos, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        CameraMonitorBlockEntity display = h.getBlockEntity(controlPos.south());
        CameraControllerBlockEntity controller = h.getBlockEntity(controlPos);
        CameraBlockEntity source = h.getBlockEntity(sourcePos);
        var owner = h.makeMockServerPlayerInLevel();
        var viewer = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        viewer.setGameMode(GameType.SURVIVAL);
        owner.setPos(h.absoluteVec(controlPos.east().above().getCenter()));
        viewer.setPos(h.absoluteVec(controlPos.south().above().getCenter()));
        var locked = CameraBlockEntity.Access.PRIVATE;
        h.assertTrue(source.configure(owner, "Lens", 64, CameraBlockEntity.Access.PUBLIC, locked, Set.of())
                && controller.select(owner, source.getBlockPos(), 5, -8), "Could not link a publicly viewable camera");
        var server = new CameraTransportServer();
        var open = server.openView(viewer, display);
        h.assertTrue(open != null, "View-only user could not open the monitor");
        var client = new MonitorCaptureSession();
        var tile = display.getBlockPos();
        client.receive(world, open);
        h.runAfterDelay(6, () -> {
            advance(client, 6);
            var first = server.view(viewer, client.refresh(world, false));
            client.receive(world, first);
            var before = client.poll(world, tile);
            h.assertTrue(before != null && before.yaw() == 5 && source.steerLocally(owner, 40, 12),
                    "Missing initial capture or failed steering");
            h.runAfterDelay(6, () -> {
                advance(client, 6);
                var update = server.view(viewer, client.refresh(world, false));
                client.receive(world, update);
                h.assertTrue(!client.canDisplay(world, before), "Prior pose visible before the next capture");
                var after = client.poll(world, tile);
                h.assertTrue(!client.isCurrent(world, before) && client.isCurrent(world, after)
                        && after.yaw() == 40 && after.pitch() == 12, "Old pose survived a live update");
                h.assertTrue(source.configure(owner, "Lens", 64, locked, locked, Set.of()), "Could not revoke viewing");
                h.runAfterDelay(6, () -> {
                    advance(client, 6);
                    var closed = server.view(viewer, client.refresh(world, false));
                    h.assertTrue(closed.status() == CameraTransportWire.ViewStatus.CLOSED, "Server did not revoke viewing");
                    client.receive(world, closed);
                    client.receive(world, update);
                    h.assertTrue(!client.isCurrent(world, after) && !client.canDisplay(world, after)
                            && client.position(world) == null
                            && client.poll(world, tile) == null, "A late frame revived a revoked monitor");
                    owner.discard();
                    viewer.discard();
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "singulo:cold_chain", timeoutTicks = 80)
    public void monitorKeepsMetadataForPanoramicAndUnloadedSources(GameTestHelper h) {
        var world = h.getLevel();
        var display = new BlockPos(1, 15, 4);
        var lens = display.east(2);
        h.setBlock(display, CameraControllerRegistration.MONITOR);
        h.setBlock(lens.below(), Blocks.STONE);
        h.setBlock(lens, SinguloFabric.PANORAMIC_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        var tile = h.absolutePos(display);
        var panorama = h.absolutePos(lens);
        var remote = panorama.offset(50_000, 0, 50_000);
        h.assertTrue(!world.isLoaded(remote) && h.getBlockEntity(lens) instanceof CameraBlockEntity camera
                && camera.panoramic(), "Invalid local source fixtures");

        // Exercise the client codec boundary without enabling panoramic routes on the server.
        var clients = List.of(new MonitorCaptureSession(), new MonitorCaptureSession());
        var sources = List.of(panorama, remote);
        var open = new CameraTransportWire.ViewReply(71, CameraTransportWire.ViewStatus.OPEN, tile, null);
        for (var client : clients) client.receive(world, open);
        h.runAfterDelay(6, () -> {
            for (int i = 0; i < clients.size(); i++) {
                var client = clients.get(i);
                advance(client, 6);
                var frame = new CameraViewSession.Frame(sources.get(i), 23, -6);
                var packet = new CameraTransportWire.ViewReply(open.token(), CameraTransportWire.ViewStatus.FRAME, null, frame);
                client.receive(world, roundTrip(h, CameraTransportWire.ViewReply.CODEC, packet));
                h.assertTrue(tile.equals(client.position(world)) && frame.equals(client.metadata(world))
                        && client.poll(world, tile) == null && !world.isLoaded(remote)
                        && new CameraTransportWire.ViewRequest(open.token(), CameraTransportWire.ViewAction.REFRESH)
                        .equals(client.refresh(world, true)), "Local capture eligibility changed monitor data for " + sources.get(i));
            }
            h.runAfterDelay(2 * CameraViewSession.MIN_REFRESH_TICKS, () -> {
                for (var client : clients) {
                    advance(client, 2 * CameraViewSession.MIN_REFRESH_TICKS);
                    h.assertTrue(tile.equals(client.position(world)) && client.metadata(world) == null
                            && client.poll(world, tile) == null, "Expired metadata survived or ended an active session");
                }
            });
            h.runAfterDelay(CameraViewSession.MAX_IDLE_TICKS, () -> {
                for (var client : clients) {
                    advance(client, CameraViewSession.MAX_IDLE_TICKS - 2 * CameraViewSession.MIN_REFRESH_TICKS);
                    h.assertTrue(client.position(world) == null && client.refresh(world, true) == null,
                            "Idle metadata-only session still active");
                }
                h.succeed();
            });
        });
    }

    @GameTest(template = "singulo:cold_chain")
    public void replacingLocalCameraInvalidatesOnlyCapture(GameTestHelper h) {
        var world = h.getLevel();
        var display = new BlockPos(1, 15, 4);
        var lens = display.east(2);
        var state = SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP);
        h.setBlock(display, CameraControllerRegistration.MONITOR);
        h.setBlock(lens.below(), Blocks.STONE);
        h.setBlock(lens, state);
        var tile = h.absolutePos(display);
        var client = new MonitorCaptureSession();
        var open = new CameraTransportWire.ViewReply(72, CameraTransportWire.ViewStatus.OPEN, tile, null);
        var frame = new CameraViewSession.Frame(h.absolutePos(lens), 12, -4);
        var packet = new CameraTransportWire.ViewReply(open.token(), CameraTransportWire.ViewStatus.FRAME, null, frame);
        client.receive(world, open);
        h.runAfterDelay(6, () -> {
            advance(client, 6);
            client.receive(world, packet);
            var issued = client.poll(world, tile);
            h.assertTrue(client.isCurrent(world, issued), "Initial directional capture was missing");
            h.setBlock(lens, Blocks.AIR);
            h.setBlock(lens, state);
            h.assertTrue(!client.isCurrent(world, issued) && !client.canDisplay(world, issued)
                    && frame.equals(client.metadata(world))
                    && tile.equals(client.position(world)), "Camera replacement invalidated the wrong state");
            h.runAfterDelay(6, () -> {
                advance(client, 6);
                // A delayed reply cannot authorize the new device at the old coordinates.
                client.receive(world, packet);
                h.assertTrue(frame.equals(client.metadata(world)) && client.poll(world, tile) == null
                        && client.refresh(world, true) != null, "Replacement camera inherited an old capture");
                h.setBlock(display, Blocks.AIR);
                h.assertTrue(client.position(world) == null && client.metadata(world) == null
                        && client.refresh(world, true) == null, "Removing the monitor retained its subscription");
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

    private static net.minecraft.server.level.ServerPlayer accessPlayer(GameTestHelper h, String name, BlockPos pos) {
        var world = h.getLevel();
        var profile = new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes(
                name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        var player = new net.minecraft.server.level.ServerPlayer(world.getServer(), world, profile, cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        world.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(pos.getCenter());
        return player;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cameraOwnerSettingsSurviveReopen(GameTestHelper h) {
        var world = h.getLevel();
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        var pos = phase.equals("standard") ? h.absolutePos(new BlockPos(3, 2, 3)) : new BlockPos(188, -57, 188);
        var control = pos.west(2);
        var display = control.south();
        world.getChunkAt(pos);
        var owner = accessPlayer(h, "CameraOwner", pos.west());
        var guest = accessPlayer(h, "CameraGuest", pos.west().south());
        var transport = new CameraTransportServer();
        var everyone = CameraBlockEntity.Access.PUBLIC;
        var locked = CameraBlockEntity.Access.PRIVATE;
        try {
            if (!phase.equals("reopen")) {
                world.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                world.setBlockAndUpdate(pos, SinguloFabric.SECURITY_CAMERA.defaultBlockState()
                        .setValue(CameraBlock.FACING, Direction.UP));
                world.setBlockAndUpdate(control, CameraControllerRegistration.CONTROLLER.defaultBlockState());
                world.setBlockAndUpdate(display, CameraControllerRegistration.MONITOR.defaultBlockState());
                for (var p : List.of(pos, control)) {
                    var state = world.getBlockState(p);
                    state.getBlock().setPlacedBy(world, p, state, owner, new ItemStack(state.getBlock()));
                }
            }
            var camera = (CameraBlockEntity) world.getBlockEntity(pos);
            var panel = (CameraControllerBlockEntity) world.getBlockEntity(control);
            var monitor = (CameraMonitorBlockEntity) world.getBlockEntity(display);
            h.assertTrue(camera.owns(owner) && panel.owns(owner) && transport.openAccess(guest, camera) == null
                    && transport.openAccess(guest, panel) == null, "Only the placer can edit owned endpoints");
            if (!phase.equals("reopen")) {
                h.assertTrue(panel.select(owner, pos, 45, 0), "Owner could not select the camera");
                var active = transport.openView(guest, monitor);
                h.assertTrue(active != null && !camera.canOperate(guest), "A placed camera permits viewing only");
                var board = world.getScoreboard();
                var team = board.addPlayerTeam("cam_access");
                try {
                    board.addPlayerToTeam(owner.getScoreboardName(), team);
                    var access = transport.openAccess(owner, camera);
                    h.assertTrue(transport.access(owner, new CameraTransportWire.AccessRequest(access.token(),
                            new CameraTransportWire.Settings("Lens", 32, CameraBlockEntity.Access.TEAM, locked)))
                            && !camera.canView(guest), "Outsider viewed a team-only lens");
                    board.addPlayerToTeam(guest.getScoreboardName(), team);
                    h.assertTrue(CameraViewSession.open(guest, monitor) != null && !camera.canOperate(guest),
                            "Team membership did not grant viewing alone");
                } finally {
                    board.removePlayerTeam(team);
                }
                var old = transport.openAccess(owner, camera);
                var open = roundTrip(h, CameraTransportWire.AccessOpen.CODEC, transport.openAccess(owner, camera));
                h.assertTrue(open.device().equals(pos), "Opened the wrong camera");
                var request = roundTrip(h, CameraTransportWire.AccessRequest.CODEC,
                        new CameraTransportWire.AccessRequest(open.token(),
                                new CameraTransportWire.Settings("  入口  ", 16, locked, locked)));
                h.assertTrue(!transport.access(guest, request)
                        && !transport.access(owner, new CameraTransportWire.AccessRequest(old.token(), request.edit()))
                        && transport.access(owner, request) && !transport.access(owner, request),
                        "Edit was not owner-bound, current and single-use");
                var closed = new java.util.ArrayList<CameraTransportWire.ViewReply>();
                transport.tick(world.getServer(), (recipient, packet) -> {
                    if (recipient == guest && packet instanceof CameraTransportWire.ViewReply reply) closed.add(reply);
                });
                h.assertTrue(closed.size() == 1 && closed.getFirst().token() == active.token()
                        && closed.getFirst().status() == CameraTransportWire.ViewStatus.CLOSED
                        && transport.view(guest, new CameraTransportWire.ViewRequest(active.token(),
                                CameraTransportWire.ViewAction.REFRESH)) == null,
                        "Revocation did not close the guest monitor subscription");
            }
            h.assertTrue(camera.displayName().equals("入口") && camera.range() == 16
                    && camera.viewing() == locked && camera.operating() == locked
                    && CameraViewSession.open(guest, monitor) == null && CameraViewSession.open(owner, monitor) != null,
                    "Private viewing or the selected route did not survive save and reopen");
            if (!phase.equals("seed")) {
                var reopen = transport.openAccess(owner, camera);
                h.assertTrue(transport.access(owner, new CameraTransportWire.AccessRequest(reopen.token(),
                        new CameraTransportWire.Settings("入口", 16, everyone, locked)))
                        && CameraViewSession.open(guest, monitor) != null && !camera.steerLocally(guest, 30, 0),
                        "Public viewing also granted steering");
                var panelEdit = transport.openAccess(owner, panel);
                h.assertTrue(transport.access(owner, new CameraTransportWire.AccessRequest(panelEdit.token(),
                        new CameraTransportWire.Settings("Panel", panel.range(), locked, locked)))
                        && CameraViewSession.open(guest, monitor) == null && CameraViewSession.open(owner, monitor) != null,
                        "Controller view permission did not gate the linked monitor");
            }
        } finally {
            world.getServer().getPlayerList().remove(guest);
            world.getServer().getPlayerList().remove(owner);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cameraEditsRequireLiveOwnerAndPreserveRoster(GameTestHelper h) {
        var pos = new BlockPos(2, 2, 2);
        h.setBlock(pos.below(), Blocks.STONE);
        var state = SinguloFabric.MOTION_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP);
        h.setBlock(pos, state);
        CameraBlockEntity camera = h.getBlockEntity(pos);
        var actor = h.makeMockServerPlayerInLevel();
        var other = h.makeMockServerPlayerInLevel();
        actor.setGameMode(GameType.SURVIVAL);
        actor.setPos(h.absolutePos(pos).getCenter());
        var transport = new CameraTransportServer();
        var list = CameraBlockEntity.Access.PERMIT;
        var locked = CameraBlockEntity.Access.PRIVATE;
        var settings = new CameraTransportWire.Settings("Lens", 32, list, locked);
        var claim = transport.openAccess(actor, camera);
        h.assertTrue(!transport.access(actor, new CameraTransportWire.AccessRequest(claim.token(), settings))
                && !camera.owns(actor), "Created a permit list from a client choice");
        h.assertTrue(camera.configure(actor, "Old", 64, locked, locked, Set.of(other.getUUID())), "Missing saved roster");
        var blocked = transport.openAccess(actor, camera);
        h.assertTrue(!transport.access(actor, new CameraTransportWire.AccessRequest(blocked.token(), settings))
                && !camera.canView(other), "A saved roster enabled a new permit choice");
        h.assertTrue(camera.configure(actor, "Old", 64, list, locked, Set.of(other.getUUID())), "Missing old restriction");
        var edit = transport.openAccess(actor, camera);
        h.assertTrue(transport.access(actor, new CameraTransportWire.AccessRequest(edit.token(), settings))
                && camera.canView(other) && !camera.canOperate(other) && camera.memberCount() == 1
                && !camera.getUpdateTag(h.getLevel().registryAccess()).contains("CameraMembers"),
                "Saved permit was lost or disclosed");
        var cancel = transport.openAccess(actor, camera);
        h.assertTrue(transport.access(actor, roundTrip(h, CameraTransportWire.AccessRequest.CODEC,
                new CameraTransportWire.AccessRequest(cancel.token(), null)))
                && !transport.access(actor, new CameraTransportWire.AccessRequest(cancel.token(), settings)), "Cancel kept an editor");
        var away = transport.openAccess(actor, camera);
        actor.setPos(h.absolutePos(pos.east(20)).getCenter());
        h.assertTrue(!transport.access(actor, new CameraTransportWire.AccessRequest(away.token(), settings)),
                "Out-of-range edit succeeded");
        actor.setPos(h.absolutePos(pos).getCenter());
        var stale = transport.openAccess(actor, camera);
        h.setBlock(pos, Blocks.AIR);
        h.setBlock(pos, state);
        h.assertTrue(!transport.access(actor, new CameraTransportWire.AccessRequest(stale.token(), settings))
                && !((CameraBlockEntity) h.getBlockEntity(pos)).owns(actor), "Replaced block accepted an old edit");
        actor.discard();
        other.discard();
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
