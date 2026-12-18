package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import java.util.List;
import java.util.Set;

public final class CameraGraphGameTests implements FabricGameTest {
    @GameTest(template = "singulo:cold_chain")
    public void cableRepeaterAndCameraEndpointPermissions(GameTestHelper h) {
        var level = h.getLevel();
        var receivePos = new BlockPos(1, 5, 4);
        var sourcePos = new BlockPos(10, 5, 4);
        var state = SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP);
        h.setBlock(receivePos.below(), Blocks.STONE);
        h.setBlock(sourcePos.below(), Blocks.STONE);
        h.setBlock(receivePos, state);
        h.setBlock(sourcePos, state);
        CameraBlockEntity receiver = h.getBlockEntity(receivePos), source = h.getBlockEntity(sourcePos);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setGameMode(GameType.SURVIVAL);
        guest.setGameMode(GameType.SURVIVAL);
        owner.setPos(h.absoluteVec(sourcePos.above().getCenter()));
        guest.setPos(h.absoluteVec(receivePos.above().getCenter()));
        var open = CameraBlockEntity.Access.PUBLIC;
        var restricted = CameraBlockEntity.Access.PRIVATE;
        h.assertTrue(source.configure(owner, "Source", 8, open, restricted, Set.of()), "Could not set original range");
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source), "Outside direct range without transport");
        for (int x = 2; x < 10; x++) h.setBlock(new BlockPos(x, 5, 4), CameraTransportGameTestRegistration.VIDEO_CABLE);
        h.assertTrue(CameraNetwork.canView(guest, receiver, source) && !CameraNetwork.canOperate(guest, receiver, source)
                && CameraNetwork.canOperate(owner, receiver, source), "View and operation differed from endpoint rules");
        h.assertTrue(CameraNetwork.discoverFor(guest, receiver).equals(List.of(source)), "Wired discovery must retain the source identity once");
        var broken = new BlockPos(5, 5, 4);
        h.setBlock(broken, SinguloFabric.COPPER_WIRE);
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source), "Power cable carried a video feed");
        h.setBlock(broken, Blocks.AIR);
        h.setBlock(new BlockPos(8, 6, 4), CameraTransportGameTestRegistration.CAMERA_REPEATER);
        h.assertTrue(CameraNetwork.canView(guest, receiver, source) && !CameraNetwork.canOperate(guest, receiver, source),
                "Repeater must route to the source without extending permissions");
        h.assertTrue(source.configure(owner, "Source", 8, restricted, open, Set.of()), "Could not change source permissions");
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source) && !CameraNetwork.canOperate(guest, receiver, source)
                && CameraNetwork.discoverFor(guest, receiver).isEmpty(), "Public operation exposed private source");
        h.assertTrue(receiver.configure(guest, "Receiver", 8, restricted, restricted, Set.of()), "Could not change receiver permissions");
        h.assertTrue(!CameraNetwork.canView(owner, receiver, source), "Source owner bypassed private receiver");
        var outside = h.absolutePos(receivePos).offset(50000, 0, 50000);
        h.assertTrue(!level.isLoaded(outside) && !CameraNetwork.inRange(level, outside, source) && !level.isLoaded(outside),
                "Disconnected/unloaded origin was reached or loaded");
        h.setBlock(sourcePos, Blocks.AIR);
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source) && CameraNetwork.discoverFor(guest, receiver).isEmpty(),
                "Removed camera remained available");
        owner.discard(); guest.discard();
        h.succeed();
    }
}
