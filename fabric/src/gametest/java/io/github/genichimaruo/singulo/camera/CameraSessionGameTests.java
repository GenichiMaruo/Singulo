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
