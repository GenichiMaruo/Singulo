package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.test.harness.TestBlocks;
import io.github.genichimaruo.singulo.test.harness.TestNbt;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class ConstructionGameTests {
    private static final BlockPos BASE = new BlockPos(7, 1, 2);

    private static ItemStack card(Blueprints.Kind kind, int sizeIndex) {
        ItemStack card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), kind.id());
        card.set(SinguloComponents.HOLO_SIZE.get(), sizeIndex);
        return card;
    }

    @GameTest(template = "empty")
    public static void allConstructionPlansFaceAwayAndStartAtGround(GameTestHelper h) {
        for (var kind : Blueprints.Kind.values()) {
            for (int i = 0; i < kind.sizes().length; i++) {
                for (var back : Direction.Plane.HORIZONTAL) {
                    var plan = new ConstructionPlan(BASE, back, card(kind, i));
                    h.assertTrue(plan.size == kind.sizes()[i] && plan.low.getY() == BASE.getY(), "Wrong size or floor " + kind);
                    h.assertTrue(plan.layout.get(plan.controller).is(Blueprints.controllerBlock(kind)), "No controller " + kind);
                    h.assertTrue(plan.layout.keySet().stream().mapToInt(plan::depth).min().orElseThrow() == plan.depth(BASE) + 2,
                            "No access lane " + kind);
                    h.assertTrue(plan.total == plan.layers.stream().mapToInt(java.util.List::size).sum(), "Incomplete plan " + kind);
                    h.assertTrue(plan.offset == 0 && plan.minOffset <= 0 && plan.maxOffset >= 0, "Default plan shifted " + kind);
                    for (int requested : new int[]{Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                        var shifted = new ConstructionPlan(BASE, back, card(kind, i), requested);
                        int edge = requested < 0 ? plan.minOffset : plan.maxOffset;
                        var right = back.getClockWise();
                        h.assertTrue(shifted.offset == edge && shifted.controller.equals(plan.controller.relative(right, edge))
                                && shifted.total == plan.total && shifted.low.equals(plan.low.relative(right, edge))
                                && shifted.high.equals(plan.high.relative(right, edge)), "Shift changed plan shape " + kind);
                        var span = shifted.layout.keySet().stream().mapToInt(p -> (p.getX() - BASE.getX()) * right.getStepX()
                                + (p.getZ() - BASE.getZ()) * right.getStepZ()).summaryStatistics();
                        h.assertTrue((requested < 0 ? span.getMax() : span.getMin()) == 0, "Station is not at body edge " + kind);
                        var landing = BASE.relative(right).relative(back);
                        h.assertTrue(landing.getX() >= shifted.low.getX() && landing.getX() <= shifted.high.getX()
                                && landing.getZ() >= shifted.low.getZ() && landing.getZ() <= shifted.high.getZ(),
                                "Shaft does not reach the outside scaffold " + kind);
                    }
                    for (int y = 0; y < plan.layers.size(); y++) {
                        for (var p : plan.layers.get(y)) {
                            h.assertTrue(p.getY() == BASE.getY() + y && plan.layout.get(p).getBlock().asItem() != Items.AIR,
                                    "Unbuildable part " + kind + " at " + p);
                        }
                    }
                }
            }
        }
        h.succeed();
    }

    private static ConstructionStationBlockEntity station(GameTestHelper h, int offset) {
        h.setBlock(BASE, SinguloBlocks.CONSTRUCTION_STATION.get());
        h.setBlock(BASE.west().below(), Blocks.STONE);
        ConstructionStationBlockEntity be = TestBlocks.get(h, BASE);
        be.setOwner(new UUID(0x517E, be.getBlockPos().asLong()));
        be.energy().receiveEnergy(2000, false);
        be.inventory().insertItem(0, card(Blueprints.Kind.GENESIS_ENGINE, 0), false);
        if (offset != 0) h.assertTrue(be.shift(offset), "Failed to shift before start");
        h.assertTrue(be.start(), "Failed to start");
        return be;
    }

    @GameTest(template = "huge")
    public static void constructionNeverReplacesObstaclesOrSpendsOnThem(GameTestHelper h) {
        var be = station(h, 1);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0), 1);
        h.assertTrue(plan.controller.getX() == be.getBlockPos().getX() - 1, "Right of a north-facing station is west");
        var p = plan.controller;
        var item = new ItemStack(plan.layout.get(p).getBlock());
        h.assertTrue(be.input().insertItem(0, item, false).isEmpty(), "Cannot supply material");
        h.assertTrue(be.input().extractItem(0, 1, false).isEmpty(), "Input extracted a reserved part");
        h.assertFalse(be.input().insertItem(1, be.inventory().getStackInSlot(0).copy(), false).isEmpty(), "Automation inserted a blueprint");
        h.getLevel().setBlock(p, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        h.runAfterDelay(10, () -> {
            h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.BLOCKED && h.getLevel().getBlockState(p).is(Blocks.CHEST),
                    "Construction overwrote the chest");
            h.assertTrue(be.inventory().getStackInSlot(1).getCount() == 1 && be.energy().getEnergyStored() == 2000, "Lost materials");
            var packed = be.collectComponents().get(DataComponents.BLOCK_ENTITY_DATA);
            h.assertTrue(packed != null && packed.copyTagWithoutId().getIntOr("energy", 0) == 2000 && packed.copyTagWithoutId().contains("items"),
                    "Station drop did not preserve its contents");
            be.cancel();
            h.succeed();
        });
    }

    @GameTest(template = "huge")
    public static void protectedGroundResumesAndCancelWaitsForOccupiedShaft(GameTestHelper h) {
        var level = h.getLevel();
        var be = station(h, 0);
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0));
        var shaft = plan.shaft.below();
        var last = plan.high.atY(plan.low.getY() - 1);
        var player = TestScope.player(h);
        h.setBlock(BASE.west().below(), Blocks.AIR);
        h.setBlock(BASE.north().below(), Blocks.STONE);
        player.setPos(Vec3.atBottomCenterOf(h.absolutePos(BASE.north())));
        var gate = new Object() { boolean open; };
        Consumer<BlockEvent.EntityPlaceEvent> deny = event -> {
            if (!gate.open && event.getLevel() == level && last.equals(event.getPos())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(deny);
        TestScope.of(h).defer(() -> NeoForge.EVENT_BUS.unregister(deny));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.PROTECTED,
                "Did not honor the denied foundation cell " + last + " at " + be.status()))
                .thenExecute(() -> {
                    h.assertTrue(level.isEmptyBlock(last) && be.ownsFloor(shaft) && be.energy().getEnergyStored() == 2000,
                            "Placed a protected floor or spent energy on a scaffold");
                    gate.open = true;
                    TestNbt.load(be, be.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
                }).thenWaitUntil(() -> h.assertTrue(be.ownsFloor(last), "Lost partial foundation on reload"))
                .thenExecute(() -> {
                    player.setPos(Vec3.atBottomCenterOf(plan.shaft));
                    player.setOnGround(true);
                    be.cancel();
                }).thenWaitUntil(() -> h.assertTrue(be.status() == ConstructionStationBlockEntity.Status.BLOCKED,
                        "Did not wait for the occupied lift footing"))
                .thenExecute(() -> {
                    h.assertTrue(be.ownsFloor(shaft) && level.getBlockState(shaft).is(SinguloBlocks.CONSTRUCTION_SCAFFOLD.get()),
                            "Removed the ground beneath a player");
                    player.setPos(Vec3.atBottomCenterOf(h.absolutePos(BASE.north())));
                }).thenWaitUntil(() -> h.assertTrue(!be.active() && level.isEmptyBlock(shaft)
                        && level.isEmptyBlock(last) && level.isEmptyBlock(plan.approach.below()), "Left a temporary floor"))
                .thenSucceed();
    }

    @GameTest(template = "huge")
    public static void connectedFloorSurvivesReloadAndCancelOnlyRemovesItsOwnBlocks(GameTestHelper h) {
        var be = station(h, -1);
        var level = h.getLevel();
        var plan = new ConstructionPlan(be.getBlockPos(), Direction.SOUTH, be.inventory().getStackInSlot(0), -1);
        for (var p : plan.layers.getFirst()) level.setBlock(p, plan.layout.get(p), Block.UPDATE_ALL);
        var floor = plan.controller.west();
        var scaffold = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        h.runAfterDelay(30, () -> {
            var state = level.getBlockState(floor);
            h.assertTrue(state.propagatesSkylightDown() && state.getLightDampening() == 0
                    && state.getShadeBrightness(level, floor) == 1.0F, "Scaffold darkened the floor underneath");
            h.assertTrue(be.layer() == 1 && state.is(scaffold) && state.getValue(BlockStateProperties.NORTH)
                    && !state.getValue(BlockStateProperties.EAST), "Scaffold does not connect to the adjacent floor");
            var saved = be.saveWithoutMetadata(level.registryAccess());
            TestNbt.load(be, saved, level.registryAccess());
            h.assertTrue(be.active() && be.ownsFloor(floor) && be.layer() == 1 && be.locked(0) && be.offset() == -1,
                    "Lost shifted construction after reload");
            level.setBlock(floor, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            be.cancel();
        });
        h.runAfterDelay(45, () -> {
            h.assertTrue(!be.active() && !be.locked(0) && be.inventory().getStackInSlot(0).is(SinguloItems.CONSTRUCTION_BLUEPRINT.get()),
                    "Did not release blueprint after cancel");
            h.assertTrue(level.getBlockState(floor).is(Blocks.STONE) && level.isEmptyBlock(floor.north()), "Removed foreign block or left scaffold");
            h.assertTrue(plan.matches(level, plan.controller), "Removed installed component");
            h.succeed();
        });
    }
}
