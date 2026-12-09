package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.cable.ConduitCover;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidFootingGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void programStopsOnDirtPath(GameTestHelper h) {
        programStopsOnFooting(h, Blocks.DIRT_PATH.defaultBlockState(), 15.0 / 16.0);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void programStopsOnFarmland(GameTestHelper h) {
        programStopsOnFooting(h, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE,
                FarmlandBlock.MAX_MOISTURE), 15.0 / 16.0);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void programStopsOnBottomSlab(GameTestHelper h) {
        programStopsOnFooting(h, Blocks.STONE_SLAB.defaultBlockState(), 0.5);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void programStopsOnGlazedCableCover(GameTestHelper h) {
        programStopsOnFooting(h, SinguloBlocks.COPPER_WIRE.get().defaultBlockState().setValue(ConduitCover.PROPERTY, ConduitCover.State.GLASS), 1.0);
    }

    private static RuinAndroid android(GameTestHelper h, BlockPos at, String source) {
        var level = h.getLevel();
        h.setBlock(at.below(), SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity station = h.getBlockEntity(at.below(), AndroidStationBlockEntity.class);
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        UUID owner = UUID.randomUUID();
        var saved = station.saveWithoutMetadata(level.registryAccess());
        saved.store("android0", net.minecraft.core.UUIDUtil.CODEC, a.getUUID());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(station, saved, level.registryAccess());
        station.setOwner(owner);
        ItemStack card = new ItemStack(SinguloItems.PROGRAM_CARD.get());
        ProgramCardItem.setSource(card, source);
        station.items().setStackInSlot(AndroidStationBlockEntity.SLOT_PROGRAM, card);
        station.press(AndroidStationBlockEntity.BUTTON_MODE_PROGRAM);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        a.makeGuard(owner, station.getBlockPos(), RuinAndroid.MODE_PROGRAM, 0);
        a.setCharge(a.maxCharge());
        level.addFreshEntity(a);
        return a;
    }

    private static void programStopsOnFooting(GameTestHelper h, BlockState floor, double height) {
        BlockPos target = new BlockPos(4, 2, 2);
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 3; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        if (floor.is(Blocks.FARMLAND)) {
            // A dry, bare farmland block can randomly revert to dirt during the test,
            // pushing the android up by 1/16. Hydrate it without changing the walking route.
            BlockPos water = target.south(2).below();
            h.setBlock(water.below(), Blocks.STONE);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                h.setBlock(water.relative(side), Blocks.STONE);
            }
            h.setBlock(water, Blocks.WATER);
        }
        h.setBlock(target.below(), floor);
        if (height > 0.5 && height < 1.0) {
            h.setBlock(target.west().below(), floor);
        }
        BlockPos p = h.absolutePos(target);
        Vec3 center = Vec3.atBottomCenterOf(p.below()).add(0, height, 0);
        RuinAndroid a = android(h, new BlockPos(2, 2, 2),
                "say(go(pos(" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")))\nwait(2)");
        h.startSequence().thenWaitUntil(() -> {
            h.assertTrue(a.programStatus() == AndroidProgram.P_WAITING && a.programLog().contains("True"),
                    "go() did not complete on " + floor + ": " + a.position() + ", target " + center);
        }).thenIdle(10).thenExecute(() -> {
            h.assertTrue(h.getBlockState(target.below()).is(floor.getBlock()),
                    "The walking-surface fixture changed: " + h.getBlockState(target.below()));
            h.assertTrue(a.onGround() && a.position().distanceToSqr(center) < 0.09 && Math.abs(a.getY() - center.y) < 1e-3,
                    "Android did not stay on the intended surface: " + a.position() + ", target " + center);
            a.discard();
        }).thenSucceed();
    }
}
