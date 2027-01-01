package io.github.genichimaruo.singulo.camera;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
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
        for (int x = 2; x < 10; x++) h.setBlock(new BlockPos(x, 5, 4), SinguloFabric.VIDEO_CABLE);
        h.assertTrue(CameraNetwork.canView(guest, receiver, source) && !CameraNetwork.canOperate(guest, receiver, source)
                && CameraNetwork.canOperate(owner, receiver, source), "View and operation differed from endpoint rules");
        var discovered = CameraNetwork.discoverFor(guest, receiver);
        h.assertTrue(inFixture(h, discovered).equals(List.of(source)),
                "Wired discovery must retain the source identity once (discovered positions: "
                        + discovered.stream().map(CameraBlockEntity::getBlockPos).toList() + ")");
        var broken = new BlockPos(5, 5, 4);
        h.setBlock(broken, SinguloFabric.COPPER_WIRE);
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source), "Power cable carried a video feed");
        h.setBlock(broken, Blocks.AIR);
        h.setBlock(new BlockPos(8, 6, 4), SinguloFabric.CAMERA_REPEATER);
        h.assertTrue(CameraNetwork.canView(guest, receiver, source) && !CameraNetwork.canOperate(guest, receiver, source),
                "Repeater must route to the source without extending permissions");
        h.assertTrue(source.configure(owner, "Source", 8, restricted, open, Set.of()), "Could not change source permissions");
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source) && !CameraNetwork.canOperate(guest, receiver, source)
                && inFixture(h, CameraNetwork.discoverFor(guest, receiver)).isEmpty(), "Public operation exposed private source");
        h.assertTrue(receiver.configure(guest, "Receiver", 8, restricted, restricted, Set.of()), "Could not change receiver permissions");
        h.assertTrue(!CameraNetwork.canView(owner, receiver, source), "Source owner bypassed private receiver");
        var outside = h.absolutePos(receivePos).offset(50000, 0, 50000);
        h.assertTrue(!level.isLoaded(outside) && !CameraNetwork.inRange(level, outside, source) && !level.isLoaded(outside),
                "Disconnected/unloaded origin was reached or loaded");
        h.setBlock(sourcePos, Blocks.AIR);
        h.assertTrue(!CameraNetwork.canView(guest, receiver, source) && inFixture(h, CameraNetwork.discoverFor(guest, receiver)).isEmpty(),
                "Removed camera remained available");
        owner.discard(); guest.discard();
        h.succeed();
    }
    @GameTest(template = EMPTY_STRUCTURE)
    public void originalVideoCableAndRepeaterCrafting(GameTestHelper h) {
        var glass = new ItemStack(Blocks.GLASS);
        var wire = new ItemStack(SinguloFabric.COPPER_WIRE);
        var plate = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("steel_plate")));
        var circuit = new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id("basic_circuit")));
        var cable = CraftingInput.of(3, 3, List.of(glass, glass, glass,
                wire, new ItemStack(Items.LAPIS_LAZULI), wire, glass, glass, glass));
        var repeater = CraftingInput.of(3, 3, List.of(ItemStack.EMPTY, new ItemStack(Items.LIGHTNING_ROD), ItemStack.EMPTY,
                wire, new ItemStack(Items.AMETHYST_SHARD), wire, plate, circuit, plate));
        assertOriginalCraft(h, cable, "video_cable", SinguloFabric.VIDEO_CABLE.asItem(), 8);
        assertOriginalCraft(h, repeater, "camera_repeater", SinguloFabric.CAMERA_REPEATER.asItem(), 1);
        h.succeed();
    }

    // Discovery deliberately spans nearby loaded chunks. Other GameTests can have
    // their own public cameras/repeaters in range; assert the complete result in
    // this structure without hiding duplicate sources or an unexpected receiver.
    private static List<CameraBlockEntity> inFixture(GameTestHelper h, List<CameraBlockEntity> discovered) {
        var bounds = h.getBounds();
        return discovered.stream().filter(camera -> bounds.contains(camera.getBlockPos().getCenter())).toList();
    }

    private static void assertOriginalCraft(GameTestHelper h, CraftingInput grid, String id,
                                            net.minecraft.world.item.Item item, int count) {
        var level = h.getLevel();
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        ItemStack result = recipe.value().assemble(grid, level.registryAccess());
        h.assertTrue(recipe.id().equals(SinguloFabric.id("crafting/" + id))
                && result.is(item) && result.getCount() == count, "Expected original recipe and item count: " + id);
    }

}
