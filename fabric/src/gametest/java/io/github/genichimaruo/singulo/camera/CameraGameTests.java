package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public final class CameraGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void cameraAccessAndPersistence(GameTestHelper h) {
        var here = new BlockPos(2, 2, 2);
        h.setBlock(here.below(), Blocks.STONE);
        h.setBlock(here, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        var camera = (CameraBlockEntity) h.getBlockEntity(here);
        var owner = h.makeMockServerPlayerInLevel();
        var guest = h.makeMockServerPlayerInLevel();
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        guest.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        owner.setPos(h.absolutePos(here.east()).getCenter());
        guest.setPos(h.absolutePos(here.west()).getCenter());
        h.assertTrue(camera.canView(guest) && camera.canOperate(guest), "Unowned devices start public");
        camera.getBlockState().getBlock().setPlacedBy(h.getLevel(), h.absolutePos(here), camera.getBlockState(), owner,
                new ItemStack(SinguloFabric.SECURITY_CAMERA));
        h.assertTrue(camera.canView(guest) && !camera.canOperate(guest) && camera.canOperate(owner), "Placement must split viewing and control");
        h.assertTrue(!camera.configure(guest, "guest", 64, CameraBlockEntity.Access.PUBLIC,
                CameraBlockEntity.Access.PUBLIC, Set.of()), "Nonowner overwrote access");
        h.assertTrue(camera.configure(owner, "  Lab  ", 16, CameraBlockEntity.Access.PRIVATE,
                CameraBlockEntity.Access.PERMIT, Set.of(guest.getUUID())), "Owner failed to configure");
        h.assertTrue(!camera.canView(guest) && camera.canOperate(guest), "Control permit did not leave view private");
        h.assertTrue(!camera.steerLocally(guest, 91, 0) && camera.steerLocally(guest, 30, -20), "Steering failed angle or access bounds");
        h.assertTrue(!camera.getUpdateTag(h.getLevel().registryAccess()).contains("CameraMembers"), "Client tag exposed permit identities");

        var saved = camera.saveWithoutMetadata(h.getLevel().registryAccess());
        h.setBlock(here, Blocks.AIR);
        h.assertTrue(!camera.canOperate(guest), "Removed block retained access");
        h.setBlock(here, SinguloFabric.SECURITY_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.UP));
        var reopened = (CameraBlockEntity) h.getBlockEntity(here);
        reopened.loadWithComponents(saved, h.getLevel().registryAccess());
        h.assertTrue(reopened.owns(owner) && !reopened.canView(guest) && reopened.canOperate(guest)
                && reopened.yaw() == 30 && reopened.pitch() == -20 && reopened.range() == 16
                && reopened.displayName().equals("Lab"), "Saved camera state was not restored");
        h.setBlock(here.below(), Blocks.AIR);
        h.assertTrue(h.getLevel().getBlockState(h.absolutePos(here)).isAir(), "Unsupported camera did not detach");
        owner.discard();
        guest.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 65)
    public void motionCameraSignalsOnlyVisibleMovement(GameTestHelper h) {
        var cameraPos = new BlockPos(3, 2, 5);
        // Keep other simultaneously running test fixtures out of this sensor's frustum.
        for (int x = 1; x <= 5; x++) for (int y = 1; y <= 4; y++) for (int z = 0; z <= 5; z++) {
            if (x == 1 || x == 5 || y == 1 || y == 4 || z == 0) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        h.setBlock(cameraPos.south(), Blocks.STONE);
        h.setBlock(cameraPos, SinguloFabric.MOTION_CAMERA.defaultBlockState().setValue(CameraBlock.FACING, Direction.NORTH));
        var camera = (MotionCameraBlockEntity) h.getBlockEntity(cameraPos);
        var mob = h.spawn(EntityType.PIG, new BlockPos(3, 2, 1));
        mob.setNoAi(true);
        mob.setNoGravity(true);
        h.runAtTickTime(7, () -> h.assertTrue(!camera.active(), "Stationary pig triggered output"));
        h.runAtTickTime(8, () -> {
            h.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
            mob.setPos(h.absolutePos(new BlockPos(3, 2, 2)).getCenter());
        });
        h.runAtTickTime(13, () -> {
            h.assertTrue(!camera.active(), "An opaque block did not hide movement");
            h.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
            mob.setPos(h.absolutePos(new BlockPos(3, 2, 1)).getCenter());
        });
        h.runAtTickTime(18, () -> {
            var level = h.getLevel();
            var pos = h.absolutePos(cameraPos);
            h.assertTrue(camera.active() && level.getSignal(pos, Direction.NORTH) == 15, "Visible movement failed to power redstone");
        });
        h.runAtTickTime(31, () -> {
            h.assertTrue(!camera.active(), "Motion signal did not expire");
            mob.discard();
            h.succeed();
        });
    }
}
