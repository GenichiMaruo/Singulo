package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Receiver state must be rebuilt from saved blocks, never from transient bookkeeping alone. */
@GameTestHolder("singulo_panel_review")
@PrefixGameTestTemplate(false)
public final class PanelReceiverRegressionGameTests {
    private static final BlockPos RECEIVER = new BlockPos(1, 1, 1);
    private static final BlockPos PANEL = new BlockPos(2, 1, 1);

    private static GravityReceiverBlockEntity receiver(GameTestHelper helper) {
        helper.setBlock(RECEIVER, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        return helper.getBlockEntity(RECEIVER);
    }

    @GameTest(template = "empty")
    public static void partialPowerPreservesPayerOrderAcrossPanelCosts(GameTestHelper helper) {
        // Pooled receivers at 0, 1 and 3; buffered receivers at 2, 4 and 5; receiver 6 has unloaded.
        long[] balances = {10, 5, 5, 10, 22, 60, -1};
        boolean[] pooled = {true, true, false, true, false, false, false};
        PanelPowerBudget funds = new PanelPowerBudget(balances, pooled, 25);
        helper.assertTrue(funds.pay(3, 20) == 3, "Equal pooled contributions must credit the nearest receiver first");
        helper.assertTrue(funds.pay(6, 27) == 5, "High-cost panel failed to reach the last buffer");
        helper.assertTrue(funds.pay(6, 20) == 4, "High-cost search skipped an eligible buffer for the lower cost");
        helper.assertTrue(funds.pay(6, 27) == 5, "A buffer with enough energy left must be reused");
        helper.assertTrue(funds.pay(6, 5) == 1, "Depleted pooled receivers hid the next contribution");
        helper.assertTrue(funds.pay(6, 5) == 2, "A cheaper panel missed the first eligible buffer");
        helper.assertTrue(funds.pay(6, 20) == -1, "Insufficient buffered balances cannot be combined");
        PanelPowerBudget nextTick = new PanelPowerBudget(balances, pooled, 0);
        helper.assertTrue(nextTick.pay(2, 0) == 2 && nextTick.pay(6, 0) == -1, "Free panels require a present nearest receiver");
        helper.assertTrue(java.util.Arrays.equals(balances, new long[]{0, 0, 0, 0, 2, 6, -1}),
                "Remaining balances do not match the panel charges");
        helper.succeed();
    }

    private static void tick(GameTestHelper helper, GravityReceiverBlockEntity receiver) {
        receiver.requestScan();
        GravityReceiverBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(RECEIVER), helper.getBlockState(RECEIVER), receiver);
    }

    @GameTest(template = "empty")
    public static void savedPoweredPanelsStopWithoutEnergy(GameTestHelper helper) {
        helper.setBlock(PANEL, SinguloBlocks.LOW_GRAVITY_PANEL.get().defaultBlockState().setValue(GravityPanelBlock.POWERED, true));
        GravityReceiverBlockEntity receiver = receiver(helper);
        tick(helper, receiver);
        helper.assertFalse(helper.getBlockState(PANEL).getValue(GravityPanelBlock.POWERED), "A saved powered panel works without power after reload");
        var normalCost = io.github.genichimaruo.singulo.generated.ServerConfig.GRAVITY_PANEL_POWER;
        int previous = normalCost.get();
        try {
            normalCost.set(0);
            helper.setBlock(PANEL.east(), SinguloBlocks.RAYLEIGH_PANEL.get().defaultBlockState().setValue(RayleighPanelBlock.LIT, true));
            tick(helper, receiver);
            helper.assertTrue(helper.getBlockState(PANEL).getValue(GravityPanelBlock.POWERED), "A zero-cost panel needs no supply");
            helper.assertFalse(helper.getBlockState(PANEL.east()).getValue(RayleighPanelBlock.LIT), "A free neighbour powered a paid sky panel");
        } finally {
            normalCost.set(previous);
        }
        helper.succeed();
    }

    private static final class CountingReceiver extends GravityReceiverBlockEntity {
        int scans;

        CountingReceiver(BlockPos pos, BlockState state) { super(pos, state); }

        @Override boolean scan(Level level) {
            scans++;
            return super.scan(level);
        }
    }

    @GameTest(template = "empty", batch = "panel_topology", timeoutTicks = 80)
    public static void sharedScansHandlePanelSplitsAndJoins(GameTestHelper helper) {
        BlockPos far = RECEIVER.east(4);
        BlockPos bridge = PANEL.east();
        helper.setBlock(RECEIVER, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        helper.setBlock(far, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        for (int i = 0; i < 3; i++) helper.setBlock(PANEL.east(i), SinguloBlocks.LOW_GRAVITY_PANEL.get());
        var left = new CountingReceiver(helper.absolutePos(RECEIVER), helper.getBlockState(RECEIVER));
        var right = new CountingReceiver(helper.absolutePos(far), helper.getBlockState(far));
        helper.getLevel().setBlockEntity(left);
        helper.getLevel().setBlockEntity(right);
        helper.onEachTick(() -> right.energy().receiveLong(3L * GravityReceiverBlockEntity.perPanel(), false));
        helper.runAtTickTime(26, () -> {
            var leader = left.leader() ? left : right;
            var follower = left.leader() ? right : left;
            int firstScans = leader.scans, otherScans = follower.scans;
            helper.runAfterDelay(24, () -> {
                helper.assertTrue(leader.scans > firstScans && follower.scans == otherScans, "Followers repeated the leader's discovery");
                helper.assertTrue(left.activePanels() == 3 && right.activePanels() == 3, "The shared group did not receive power");
                helper.setBlock(bridge, Blocks.AIR);
                helper.runAfterDelay(3, () -> {
                    helper.assertTrue(left.leader() && right.leader() && left.panels() == 1 && right.panels() == 1, "Bridge removal did not split the group");
                    helper.assertTrue(!helper.getBlockState(PANEL).getValue(GravityPanelBlock.POWERED)
                            && helper.getBlockState(bridge.east()).getValue(GravityPanelBlock.POWERED), "The disconnected branch drew power");
                    helper.setBlock(bridge, SinguloBlocks.RAYLEIGH_PANEL.get());
                    helper.runAfterDelay(3, () -> {
                        helper.assertTrue(left.leader() != right.leader() && left.activePanels() == 3 && right.activePanels() == 3,
                                "A crafted sky panel did not reconnect the groups");
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = "empty")
    public static void replacementDuringBranchShutdownDefersPayment(GameTestHelper helper) {
        BlockPos replaced = RECEIVER.south(), cable = PANEL.east(), detached = cable.east();
        var sky = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get();
        helper.setBlock(RECEIVER, SinguloBlocks.IMPACT_GENERATOR.get());
        helper.setBlock(replaced, sky);
        helper.setBlock(PANEL, sky);
        helper.setBlock(cable, SinguloBlocks.SKY_PANEL_CABLE.get());
        helper.setBlock(detached, sky);
        ImpactGeneratorBlockEntity receiver = helper.getBlockEntity(RECEIVER);
        long cost = GravityReceiverBlockEntity.RAYLEIGH_COST;
        receiver.stored = 5 * cost;
        tick(helper, receiver);
        helper.assertTrue(receiver.activePanels() == 3 && receiver.stored() == 2 * cost, "Fixture did not power all panels");
        helper.setBlock(cable, Blocks.AIR);
        // Replace one of the newly discovered panels inside the detached panel's synchronous neighbor update.
        BlockPos trigger = helper.absolutePos(detached);
        Consumer<BlockEvent.NeighborNotifyEvent> replace = event -> {
            if (event.getLevel() == helper.getLevel() && event.getPos().equals(trigger)
                    && event.getState().is(sky) && !event.getState().getValue(ArtificialSkyPanelBlock.LIT)) {
                helper.setBlock(replaced, Blocks.STONE);
            }
        };
        NeoForge.EVENT_BUS.addListener(replace);
        try {
            tick(helper, receiver);
        } finally {
            NeoForge.EVENT_BUS.unregister(replace);
        }
        helper.assertTrue(helper.getBlockState(replaced).is(Blocks.STONE), "The shutdown callback did not replace the panel");
        helper.assertTrue(receiver.stored() == 2 * cost, "An invalidated scan spent buffered power");
        GravityReceiverBlockEntity.serverTick(helper.getLevel(), helper.absolutePos(RECEIVER), helper.getBlockState(RECEIVER), receiver);
        helper.assertTrue(receiver.panels() == 1 && receiver.activePanels() == 1 && receiver.demand() == cost
                && receiver.stored() == cost, "The retry must pay only for the remaining panel");
        helper.assertTrue(helper.getBlockState(PANEL).getValue(ArtificialSkyPanelBlock.LIT)
                && !helper.getBlockState(detached).getValue(ArtificialSkyPanelBlock.LIT), "Wrong branch powered after retry");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void savedRayleighPanelsStopWithoutEnergy(GameTestHelper helper) {
        helper.setBlock(PANEL, SinguloBlocks.RAYLEIGH_PANEL.get().defaultBlockState().setValue(RayleighPanelBlock.LIT, true));
        GravityReceiverBlockEntity receiver = receiver(helper);
        tick(helper, receiver);
        helper.assertFalse(helper.getBlockState(PANEL).getValue(RayleighPanelBlock.LIT), "A saved sky panel supplies sunlight without power after reload");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void unloadingReceiverStopsItsLoadedPanels(GameTestHelper helper) {
        helper.setBlock(PANEL, SinguloBlocks.ZERO_GRAVITY_BLOCK.get());
        GravityReceiverBlockEntity receiver = receiver(helper);
        tick(helper, receiver);
        receiver.energy().receiveLong(ZeroGravity.BASE_COST, false);
        tick(helper, receiver);
        BlockPos p = helper.absolutePos(PANEL).above();
        helper.assertTrue(ZeroGravity.inZone(helper.getLevel(), p.getX() + 0.5, p.getY(), p.getZ() + 0.5), "Fixture was not powered");
        receiver.onChunkUnloaded();
        helper.assertFalse(helper.getBlockState(PANEL).getValue(GravityPanelBlock.POWERED), "An unloaded receiver leaves loaded panels powered");
        helper.assertFalse(ZeroGravity.inZone(helper.getLevel(), p.getX() + 0.5, p.getY(), p.getZ() + 0.5), "An unloaded receiver leaves a weightless zone behind");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void impactGeneratorReservesActualPanelDemand(GameTestHelper helper) {
        helper.setBlock(PANEL, SinguloBlocks.ZERO_GRAVITY_BLOCK.get());
        BlockPos control = PANEL.south();
        helper.setBlock(control, SinguloBlocks.ZERO_GRAVITY_CONTROLLER.get());
        ((ZeroGravityControllerBlockEntity) helper.getBlockEntity(control)).setHeight(8);
        helper.setBlock(RECEIVER, SinguloBlocks.IMPACT_GENERATOR.get());
        ImpactGeneratorBlockEntity receiver = helper.getBlockEntity(RECEIVER);
        receiver.absorb(20);
        tick(helper, receiver);
        long expected = receiver.stored() - ZeroGravity.costPerBlock(8) * ImpactGeneratorBlockEntity.RESERVE_TICKS;
        helper.assertTrue(receiver.surplus() == expected, "Impact generator must reserve the actual zero-gravity cost: " + receiver.surplus() + " vs " + expected);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fastLandingInsideWeightlessZoneDoesNotHurt(GameTestHelper helper) {
        helper.setBlock(PANEL, SinguloBlocks.ZERO_GRAVITY_BLOCK.get());
        BlockPos control = PANEL.south();
        helper.setBlock(control, SinguloBlocks.ZERO_GRAVITY_CONTROLLER.get());
        ((ZeroGravityControllerBlockEntity) helper.getBlockEntity(control)).setHeight(1);
        GravityReceiverBlockEntity receiver = receiver(helper);
        tick(helper, receiver);
        receiver.energy().receiveLong(ZeroGravity.costPerBlock(1), false);
        tick(helper, receiver);
        var zombie = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, PANEL.above(5));
        try {
            float health = zombie.getHealth();
            zombie.fallDistance = 30;
            zombie.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -8, 0));
            helper.assertTrue(zombie.onGround(), "Fixture did not land");
            helper.assertTrue(zombie.getHealth() == health, "Crossing a thin weightless zone and landing in one tick still causes fall damage");
        } finally {
            zombie.discard();
        }
        BlockPos outside = PANEL.east(3);
        helper.setBlock(outside, net.minecraft.world.level.block.Blocks.STONE);
        var controlZombie = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.ZOMBIE, outside.above(5));
        try {
            float health = controlZombie.getHealth();
            controlZombie.fallDistance = 30;
            controlZombie.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -8, 0));
            helper.assertTrue(controlZombie.getHealth() < health, "Ordinary falls outside the powered zone must still cause damage");
        } finally {
            controlZombie.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void saturatedDemandDoesNotCreateFreePower(GameTestHelper helper) {
        helper.setBlock(PANEL, SinguloBlocks.ZERO_GRAVITY_BLOCK.get());
        BlockPos second = PANEL.east();
        helper.setBlock(second, SinguloBlocks.ZERO_GRAVITY_BLOCK.get());
        BlockPos control = PANEL.south();
        helper.setBlock(control, SinguloBlocks.ZERO_GRAVITY_CONTROLLER.get());
        ((ZeroGravityControllerBlockEntity) helper.getBlockEntity(control)).setHeight(10_000);
        GravityReceiverBlockEntity receiver = receiver(helper);
        tick(helper, receiver);
        receiver.energy().receiveLong(Long.MAX_VALUE, false);
        tick(helper, receiver);
        helper.assertTrue(receiver.activePanels() == 1, "One full buffer must power only one maximum-cost panel");
        receiver.energy().receiveLong(Long.MAX_VALUE, false);
        // Shrink the group to let the old fast path cache allOn, then restore the second expensive panel.
        helper.setBlock(second, net.minecraft.world.level.block.Blocks.AIR);
        tick(helper, receiver);
        helper.setBlock(second, SinguloBlocks.ZERO_GRAVITY_BLOCK.get());
        receiver.energy().receiveLong(Long.MAX_VALUE, false);
        tick(helper, receiver);
        helper.assertTrue(receiver.activePanels() == 1, "Saturated demand must not activate two panels for the price of one");
        helper.succeed();
    }
}
