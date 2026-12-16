package io.github.genichimaruo.singulo.fabric;

import io.github.genichimaruo.singulo.nature.Fulgurite;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

public final class OpticalSubstrateGameTests implements FabricGameTest, ModInitializer {
    private static Block ore;

    @Override public void onInitialize() { ore = Fulgurite.registerIsolated(); }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700)
    public void originalLightningFeedsOpticsAndQuantumContainer(GameTestHelper h) {
        var level = h.getLevel();
        var sand = h.absolutePos(new BlockPos(3, 2, 3));
        var stone = h.absolutePos(new BlockPos(1, 2, 6));
        level.setBlockAndUpdate(sand, Blocks.RED_SAND.defaultBlockState());
        level.setBlockAndUpdate(sand.above(), Blocks.LIGHTNING_ROD.defaultBlockState());
        level.setBlockAndUpdate(sand.above(2), Blocks.LIGHTNING_ROD.defaultBlockState());
        level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        strike(h, stone.above());
        h.assertTrue(level.getBlockState(stone).is(Blocks.STONE), "Lightning must not turn stone into a reward");
        strike(h, sand.above(3));
        h.assertTrue(level.getBlockState(sand).is(ore) && level.getBlockState(sand.above(2)).is(Blocks.LIGHTNING_ROD),
                "Actual vanilla bolt did not reach sand underneath stacked lightning rods");
        h.assertTrue(level.destroyBlock(sand, true), "Could not harvest the formed glass with standard block drops");
        var harvest = level.getEntitiesOfClass(ItemEntity.class, new AABB(sand).inflate(1),
                drop -> drop.getItem().is(item("fulgurite", 1).getItem()));
        h.assertTrue(harvest.size() == 1 && harvest.getFirst().getItem().getCount() >= 2
                && harvest.getFirst().getItem().getCount() <= 3, "Normal loot must be two or three real Fulgurite");
        var shard = harvest.getFirst().getItem().copyWithCount(1);
        harvest.getFirst().getItem().shrink(1);

        var laserPos = new BlockPos(2, 2, 2);
        var boardPos = new BlockPos(5, 2, 4);
        h.setBlock(laserPos, BuiltInRegistries.BLOCK.get(SinguloFabric.id("laser_cooler")));
        h.setBlock(boardPos, SinguloFabric.PRECISION_ASSEMBLER);
        ProcessingMachine laser = h.getBlockEntity(laserPos), board = h.getBlockEntity(boardPos);
        var laserPower = EnergyStorage.SIDED.find(level, h.absolutePos(laserPos), Direction.DOWN);
        var boardPower = EnergyStorage.SIDED.find(level, h.absolutePos(boardPos), Direction.DOWN);
        h.assertTrue(laserPower != null && boardPower != null, "Original power ports unavailable");
        laser.inventory().setItem(0, shard);
        laser.inventory().setItem(1, new ItemStack(Items.QUARTZ));
        laser.inventory().setItem(2, item("entangled_element", 1));
        int[] paid = {0, 0};
        boolean[] assembly = {false};
        h.onEachTick(() -> {
            if (!assembly[0] && laser.energy().getAmount() == 0 && laser.inventory().getItem(laser.outputSlot()).isEmpty()) {
                feed(h, laserPower, 4000); paid[0]++;
            }
            if (assembly[0] && board.energy().getAmount() == 0 && board.inventory().getItem(board.outputSlot()).isEmpty()) {
                feed(h, boardPower, 2000); paid[1]++;
            }
        });
        h.startSequence().thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(
                laser.inventory().getItem(laser.outputSlot()), "optical_lattice_substrate", 2), "Original optical recipe did not finish"))
          .thenExecute(() -> {
            h.assertTrue(paid[0] == 400 && laser.energy().getAmount() == 0 && laser.heliumAmount() == 0 && laser.nitrogenAmount() == 0
                    && java.util.stream.IntStream.range(0, 4).allMatch(i -> laser.inventory().getItem(i).isEmpty()),
                    "Optical cycle did not consume exactly the original components and 400×4000 FE without fluid");
            var grid = board.inventory();
            grid.setItem(5, laser.inventory().removeItem(laser.outputSlot(), 1));
            grid.setItem(9, item("entangled_element", 1));
            grid.setItem(10, item("sealed_container_1", 1));
            grid.setItem(11, item("entangled_element", 1));
            assembly[0] = true;
          }).thenWaitUntil(() -> h.assertTrue(EntanglementSynthesizer.matches(board.inventory().getItem(board.outputSlot()),
                "sealed_container_2", 1), "Original Tier-2 sealed container assembly did not finish"))
          .thenExecute(() -> {
            h.assertTrue(paid[1] == 240 && board.energy().getAmount() == 0
                    && java.util.stream.IntStream.range(0, board.outputSlot()).allMatch(i -> board.inventory().getItem(i).isEmpty())
                    && laser.inventory().getItem(laser.outputSlot()).getCount() == 1,
                    "Assembly discarded the extra substrate or failed exact 240×2000 FE/material consumption");
          }).thenSucceed();
    }

    private static void strike(GameTestHelper h, BlockPos pos) {
        var bolt = EntityType.LIGHTNING_BOLT.create(h.getLevel());
        if (bolt == null) throw new IllegalStateException("Vanilla lightning not available");
        bolt.moveTo(Vec3.atBottomCenterOf(pos));
        h.assertTrue(h.getLevel().addFreshEntity(bolt), "Could not add an ordinary vanilla lightning bolt");
    }

    private static ItemStack item(String id, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.get(SinguloFabric.id(id)), count);
    }

    private static void feed(GameTestHelper h, EnergyStorage port, int amount) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(port.insert(amount, tx) == amount, "Did not accept one full original energy tick");
            tx.commit();
        }
    }
}
