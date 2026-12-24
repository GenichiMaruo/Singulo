package io.github.genichimaruo.singulo.ruin.lab;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloBlockItem;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;

/** The uncraftable facility door only. The white door and the relay bulkhead are independent. */
public final class LabDoorGameTests implements ModInitializer, FabricGameTest {
    private static SlidingDoorBlock door;

    @Override
    public void onInitialize() {
        var id = SinguloFabric.id("lab_door");
        door = Registry.register(BuiltInRegistries.BLOCK, id, new SlidingDoorBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).strength(5.0F, 9.0F)
                        .requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK)));
        Registry.register(BuiltInRegistries.ITEM, id, new SinguloBlockItem(door, new Item.Properties(), 1));
        SlidingDoorBlock.type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SinguloFabric.id("sliding_door"),
                FabricBlockEntityTypeBuilder.create(SlidingDoorBlockEntity::new, door).build());
    }

    private static ServerPlayer player(GameTestHelper h) {
        // The vanilla mock always reports creative to playerWillDestroy, even after setGameMode.
        var level = h.getLevel();
        var id = UUID.randomUUID();
        var profile = new GameProfile(id, "labdoor-" + id.toString().substring(0, 8));
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var player = new ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        h.assertTrue(!player.isCreative() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                "Expected Survival for both item placement and upper-half harvest");
        return player;
    }

    private static void approach(ServerPlayer player, BlockPos low, Direction face) {
        var at = Vec3.atBottomCenterOf(low.relative(face, 2));
        player.setPos(at.x, at.y, at.z);
        player.setYRot(face.getOpposite().toYRot());
    }

    private static void place(GameTestHelper h, ServerPlayer player, BlockPos low, Direction face, boolean expected) {
        approach(player, low, face);
        var floor = low.below();
        h.getLevel().setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var stack = new ItemStack(door.asItem(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(floor).relative(Direction.UP, 0.5), Direction.UP, floor, false);
        var result = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        h.assertTrue(result.consumesAction() == expected && stack.getCount() == (expected ? 1 : 2),
                "Unexpected placement or item consumption at " + low);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private static void use(GameTestHelper h, ServerPlayer player, BlockPos low, boolean upper, Direction face) {
        approach(player, low, face);
        var pos = upper ? low.above() : low;
        boolean open = h.getLevel().getBlockState(pos).getValue(SlidingDoorBlock.OPEN);
        // An open door can only be selected on its frame.
        var point = Vec3.atCenterOf(pos).relative(face, (open ? 2.5 : 1.5) / 16);
        if (open) point = point.relative(face.getClockWise(), 7.25 / 16);
        var hit = new BlockHitResult(point, face, pos, false);
        var result = player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(result.consumesAction(), "Door interaction not handled at " + pos);
    }

    private static void checkDoor(GameTestHelper h, BlockPos low, Direction face, boolean open, boolean powered) {
        for (var half : DoubleBlockHalf.values()) {
            var pos = half == DoubleBlockHalf.LOWER ? low : low.above();
            var level = h.getLevel();
            var state = level.getBlockState(pos);
            h.assertTrue(state.is(door) && state.getValue(SlidingDoorBlock.FACING) == face
                    && state.getValue(SlidingDoorBlock.HALF) == half && state.getValue(SlidingDoorBlock.OPEN) == open
                    && state.getValue(SlidingDoorBlock.POWERED) == powered, "Unexpected door state " + state + " at " + pos);
            h.assertTrue(level.getBlockEntity(pos) instanceof SlidingDoorBlockEntity be && be.getType() == SlidingDoorBlock.type
                    && be.getBlockState().equals(state), "Missing or stale door block entity at " + pos);
            var shape = state.getCollisionShape(level, pos);
            var center = Shapes.box(0.25, 0, 0.25, 0.75, 1, 0.75);
            h.assertTrue(!shape.isEmpty() && Shapes.joinIsNotEmpty(shape, center, BooleanOp.AND) != open,
                    "Wrong frame or passage collision at " + pos);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void labDoorPlacementAndManualUseBothFaces(GameTestHelper h) {
        var p = player(h);
        var level = h.getLevel();
        var low = h.absolutePos(new BlockPos(4, 2, 4));
        level.setBlockAndUpdate(low.above(), Blocks.STONE.defaultBlockState());
        place(h, p, low, Direction.NORTH, false);
        h.assertTrue(level.getBlockState(low).isAir() && level.getBlockState(low.above()).is(Blocks.STONE)
                && level.getBlockEntity(low) == null, "Obstructed upper half left a partial door");
        level.removeBlock(low.above(), false);
        for (var face : Direction.Plane.HORIZONTAL) {
            place(h, p, low, face, true);
            checkDoor(h, low, face, false, false);
            use(h, p, low, true, face);
            checkDoor(h, low, face, true, false);
            use(h, p, low, false, face.getOpposite());
            checkDoor(h, low, face, false, false);
            level.removeBlock(low, false);
            h.assertTrue(level.getBlockState(low.above()).isAir(), "Orphaned upper half");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void labDoorManualToggleAndRedstoneEdges(GameTestHelper h) {
        var p = player(h);
        var level = h.getLevel();
        var low = h.absolutePos(new BlockPos(4, 2, 4));
        var topWire = low.above().west();
        var baseWire = low.east();
        level.setBlockAndUpdate(topWire, Blocks.REDSTONE_BLOCK.defaultBlockState());
        place(h, p, low, Direction.SOUTH, true);
        checkDoor(h, low, Direction.SOUTH, true, true);
        use(h, p, low, false, Direction.SOUTH);
        checkDoor(h, low, Direction.SOUTH, false, true);
        level.setBlockAndUpdate(baseWire, Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.removeBlock(topWire, false);
        checkDoor(h, low, Direction.SOUTH, false, true);
        level.removeBlock(baseWire, false);
        checkDoor(h, low, Direction.SOUTH, false, false);
        // Let the falling-edge check drain before timing the next opening.
        h.runAtTickTime(14, () -> {
            level.setBlockAndUpdate(baseWire, Blocks.REDSTONE_BLOCK.defaultBlockState());
            checkDoor(h, low, Direction.SOUTH, true, true);
        });
        h.runAtTickTime(70, () -> {
            checkDoor(h, low, Direction.SOUTH, true, true);
            level.removeBlock(baseWire, false);
            checkDoor(h, low, Direction.SOUTH, true, false);
        });
        h.runAtTickTime(76, () -> checkDoor(h, low, Direction.SOUTH, true, false));
        h.runAtTickTime(83, () -> {
            checkDoor(h, low, Direction.SOUTH, false, false);
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 95)
    public void labDoorAutoCloseWaitsForUpperOccupant(GameTestHelper h) {
        var p = player(h);
        var at = new BlockPos(4, 2, 4);
        var low = h.absolutePos(at);
        var empty = h.absolutePos(at.west(2));
        place(h, p, empty, Direction.NORTH, true);
        use(h, p, empty, false, Direction.NORTH);
        place(h, p, low, Direction.NORTH, true);
        use(h, p, low, true, Direction.NORTH);
        var occupant = h.spawn(EntityType.ARMOR_STAND, at.above());
        occupant.setNoGravity(true);
        h.runAtTickTime(46, () -> checkDoor(h, empty, Direction.NORTH, true, false));
        h.runAtTickTime(55, () -> {
            checkDoor(h, empty, Direction.NORTH, false, false);
            checkDoor(h, low, Direction.NORTH, true, false);
            occupant.discard();
        });
        h.runAtTickTime(65, () -> checkDoor(h, low, Direction.NORTH, true, false));
        h.runAtTickTime(75, () -> {
            checkDoor(h, low, Direction.NORTH, false, false);
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 75)
    public void labDoorEitherHalfDropsOnlyOnceAndOldTickCannotChangeStone(GameTestHelper h) {
        var p = player(h);
        var level = h.getLevel();
        for (int i = 0; i < 3; i++) {
            var low = h.absolutePos(new BlockPos(2 + i * 2, 2, 4));
            place(h, p, low, Direction.NORTH, true);
            use(h, p, low, false, Direction.NORTH);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(i == 2 ? Items.STONE_PICKAXE : Items.IRON_PICKAXE));
            var target = i == 0 ? low : low.above();
            h.assertTrue(p.gameMode.destroyBlock(target), "Could not mine " + target);
            h.assertTrue(level.getBlockState(low).isAir() && level.getBlockState(low.above()).isAir()
                    && level.getBlockEntity(low) == null && level.getBlockEntity(low.above()) == null, "Orphaned half or BE");
            var drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(low).expandTowards(0, 1, 0),
                    e -> e.getItem().is(door.asItem()));
            int count = drops.stream().mapToInt(e -> e.getItem().getCount()).sum();
            h.assertTrue(count == (i == 2 ? 0 : 1), "Unexpected harvest count " + count + " for case " + i);
            level.setBlockAndUpdate(low, Blocks.STONE.defaultBlockState());
        }
        h.runAtTickTime(56, () -> {
            for (int i = 0; i < 3; i++) {
                var low = h.absolutePos(new BlockPos(2 + i * 2, 2, 4));
                h.assertTrue(level.getBlockState(low).is(Blocks.STONE) && level.getBlockState(low.above()).isAir()
                        && level.getBlockEntity(low) == null && level.getBlockEntity(low.above()) == null,
                        "Old close tick changed replacement or resurrected a door");
            }
            h.succeed();
        });
    }
}
