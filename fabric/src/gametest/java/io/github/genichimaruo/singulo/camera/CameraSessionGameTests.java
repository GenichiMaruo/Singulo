package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class CameraSessionGameTests implements FabricGameTest {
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
        h.setBlock(controlPos, CameraTransportGameTestRegistration.CAMERA_CONTROLLER);
        var tile = CameraTransportGameTestRegistration.CAMERA_MONITOR.defaultBlockState().setValue(CameraMonitorBlock.FACING, Direction.SOUTH);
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
        for (int x = 2; x < 10; x++) h.setBlock(new BlockPos(x, 15, 4), CameraTransportGameTestRegistration.VIDEO_CABLE);
        h.assertTrue(!control.select(guest, sourceAbs, 20, -8) && control.select(owner, sourceAbs, 20, -8),
                "Controller did not separate view from steering");
        var saved = control.saveWithoutMetadata(level.registryAccess());
        h.assertTrue(saved.getLong("Camera") == sourceAbs.asLong() && !control.getUpdateTag(level.registryAccess()).contains("Camera"),
                "Controller failed to save or leaked the source position to tracking clients");
        h.setBlock(controlPos, Blocks.AIR);
        h.setBlock(controlPos, CameraTransportGameTestRegistration.CAMERA_CONTROLLER);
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
            h.setBlock(wire, CameraTransportGameTestRegistration.VIDEO_CABLE);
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
}
