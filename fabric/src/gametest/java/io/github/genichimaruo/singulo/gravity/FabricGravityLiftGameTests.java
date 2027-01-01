package io.github.genichimaruo.singulo.gravity;

import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

public final class FabricGravityLiftGameTests implements FabricGameTest {
    private static FabricGravityLiftBlock block() {
        return (FabricGravityLiftBlock) BuiltInRegistries.BLOCK.get(SinguloFabric.id("gravity_lift"));
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 120)
    public void gravityLiftPaysForRealCargoAndRestoresItsSettings(GameTestHelper h) {
        var at = new BlockPos(1, 1, 1);
        var pos = h.absolutePos(at);
        var level = h.getLevel();
        h.setBlock(at, block());
        h.setBlock(at.above(5), Blocks.STONE);
        var lift = (FabricGravityLift) h.getBlockEntity(at);
        var fe = EnergyStorage.SIDED.find(level, pos, Direction.WEST);
        h.assertTrue(fe != null && fe.supportsInsertion() && !fe.supportsExtraction(), "No receive-only energy port");
        tick(h, lift, at);
        h.assertTrue(lift.length == 4 && !lit(h, at), "Unpowered shaft failed to stop below roof");

        var item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, new ItemStack(Items.IRON_INGOT));
        item.setDeltaMovement(Vec3.ZERO);
        item.setPickUpDelay(32767);
        level.addFreshEntity(item);
        var rider = (RuinAndroid) BuiltInRegistries.ENTITY_TYPE.get(SinguloFabric.id("blade_android")).create(level);
        rider.setPos(pos.getX() + .5, pos.getY() + 1.8, pos.getZ() + .5);
        rider.setDeltaMovement(Vec3.ZERO);
        rider.setNoAi(true);
        level.addFreshEntity(rider);

        fund(h, fe, 179);
        tick(h, lift, at);
        h.assertTrue(!lit(h, at) && lift.carried == 0 && fe.getAmount() == 179
                && item.getDeltaMovement().equals(Vec3.ZERO) && rider.getDeltaMovement().equals(Vec3.ZERO),
                "Lift spent energy or moved one rider without the full total");
        fund(h, fe, 1);
        tick(h, lift, at);
        h.assertTrue(lit(h, at) && lift.carried == 2 && fe.getAmount() == 0
                && item.getDeltaMovement().y > 0 && rider.getDeltaMovement().y > 0,
                "Lift did not move both actual riders for exactly 180 FE");
        rider.discard();

        fund(h, fe, 4000);
        lift.limit = 4;
        lift.speed = 1;
        lift.style = 2;
        var restored = BlockEntity.loadStatic(pos, h.getBlockState(at),
                lift.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(restored instanceof FabricGravityLift loaded && loaded.energy.amount == 4000
                && loaded.limit == 4 && loaded.speed == 1 && loaded.style == 2 && loaded.length == 4
                && loaded.carried == 0, "Lift did not preserve saved energy, shaft or settings");
        double originalY = item.getY();
        h.runAfterDelay(32, () -> {
            h.assertTrue(item.getY() > originalY + 1.25 && item.getY() < pos.getY() + 5, "Item did not travel through the live shaft");
            h.setBlock(at.east(), Blocks.REDSTONE_BLOCK);
            long before = fe.getAmount();
            tick(h, lift, at);
            h.assertTrue(h.getBlockState(at).getValue(FabricGravityLiftBlock.POWERED) && !lit(h, at)
                    && lift.carried == 0 && fe.getAmount() == before, "Redstone pause did not stop carriage and FE debit");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void angledGravityLiftRequiresHeadroomAndReversesVelocity(GameTestHelper h) {
        var at = new BlockPos(1, 1, 1);
        var state = block().defaultBlockState().setValue(FabricGravityLiftBlock.FACING, Direction.EAST)
                .setValue(FabricGravityLiftBlock.ANGLED, true);
        h.setBlock(at, state);
        h.setBlock(at.offset(2, 3, 0), Blocks.STONE);
        h.assertTrue(FabricGravityLift.scan(h.getLevel(), h.absolutePos(at), h.getBlockState(at), 4) == 1,
                "Diagonal shaft ignored obstruction at head height");
        var u = FabricGravityLift.axis(state);
        var forward = FabricGravityLift.velocity(u, Vec3.ZERO, 1, 4, 1, false, FabricGravityLift.start(state));
        var reverse = FabricGravityLift.velocity(u, Vec3.ZERO, 1, 4, -1, false, FabricGravityLift.start(state));
        h.assertTrue(forward.x > 0 && forward.y > 0 && reverse.x < 0 && reverse.y < 0,
                "Diagonal forward or return axis diverged from original");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void gravityLiftChargesForNearbyPlayerAndSyncsOnlyShaftSettings(GameTestHelper h) {
        var at = new BlockPos(1, 1, 1);
        h.setBlock(at, block());
        h.setBlock(at.above(5), Blocks.STONE);
        var level = h.getLevel();
        var pos = h.absolutePos(at);
        var lift = (FabricGravityLift) h.getBlockEntity(at);
        var fe = EnergyStorage.SIDED.find(level, pos, Direction.WEST);
        var player = h.makeMockServerPlayerInLevel();
        try {
            player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
            player.setDeltaMovement(Vec3.ZERO);
            player.fallDistance = 7;
            fund(h, fe, 99);
            tick(h, lift, at);
            h.assertTrue(!lit(h, at) && fe.getAmount() == 99 && player.fallDistance == 7,
                    "Player received lift behavior without the full tariff");
            fund(h, fe, 1);
            tick(h, lift, at);
            h.assertTrue(lit(h, at) && lift.carried == 1 && fe.getAmount() == 0
                    && player.fallDistance == 0 && player.getDeltaMovement().equals(Vec3.ZERO),
                    "Paid shaft must count player and stop fall damage without forcing server velocity");
            player.getAbilities().flying = true;
            fund(h, fe, 100);
            tick(h, lift, at);
            h.assertTrue(lift.carried == 0 && fe.getAmount() == 80,
                    "A flying player must not be counted or charged");
            var menu = new GravityLiftMenu(12, pos, lift);
            h.assertTrue(!menu.clickMenuButton(player, GravityLiftMenu.BUTTON_FLOW),
                    "An unopened menu must not control the lift");
            player.containerMenu = menu;
            h.assertTrue(!menu.clickMenuButton(player, GravityLiftMenu.BUTTON_ANGLE)
                    && menu.clickMenuButton(player, GravityLiftMenu.BUTTON_FLOW)
                    && h.getBlockState(at).getValue(FabricGravityLiftBlock.REVERSE)
                    && !menu.clickMenuButton(player, GravityLiftMenu.BUTTON_STYLE),
                    "Menu did not apply legal flow, reject vertical angle and limit same-tick edits");
            player.setPos(pos.getX() + 10.0, pos.getY(), pos.getZ());
            h.assertTrue(!menu.stillValid(player), "Lift menu stayed valid from beyond reach");
            player.containerMenu = player.inventoryMenu;
            lift.speed = 4;
            var sync = lift.getUpdateTag(level.registryAccess());
            h.assertTrue(sync.getInt("length") == 4 && sync.getInt("speed") == 4
                    && !sync.contains("energy") && lift.getUpdatePacket() != null,
                    "Lift must synchronize motion inputs, not its private energy");
        } finally {
            player.discard();
        }
        h.succeed();
    }

    private static void fund(GameTestHelper h, EnergyStorage fe, long amount) {
        try (var tx = Transaction.openOuter()) {
            h.assertTrue(fe.insert(amount, tx) == amount && fe.extract(amount, tx) == 0, "Unexpected power port behavior");
            tx.commit();
        }
    }

    private static void tick(GameTestHelper h, FabricGravityLift lift, BlockPos at) {
        lift.rescanSoon();
        FabricGravityLift.tick(h.getLevel(), h.absolutePos(at), h.getBlockState(at), lift);
    }

    private static boolean lit(GameTestHelper h, BlockPos at) { return h.getBlockState(at).getValue(FabricGravityLiftBlock.LIT); }
}
