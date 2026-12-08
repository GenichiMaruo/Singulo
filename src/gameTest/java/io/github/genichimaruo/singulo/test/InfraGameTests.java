package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 拠点の物理インフラ（0.26.0 Phase 5）: 重力リフトの道の長さ・電力・運び方・向きの切り替え・止め方・保存。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class InfraGameTests {
    private InfraGameTests() {}

    static GravityLiftBlockEntity lift(GameTestHelper h, BlockPos at, Direction facing) {
        h.setBlock(at, SinguloBlocks.GRAVITY_LIFT.get().defaultBlockState().setValue(GravityLiftBlock.FACING, facing));
        return h.getBlockEntity(at);
    }

    static void tickLift(GameTestHelper h, BlockPos at) {
        BlockPos abs = h.absolutePos(at);
        GravityLiftBlockEntity be = (GravityLiftBlockEntity) h.getLevel().getBlockEntity(abs);
        be.rescanSoon();
        GravityLiftBlockEntity.tick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);
    }

    static boolean lit(GameTestHelper h, BlockPos at) {
        return h.getBlockState(at).getValue(GravityLiftBlock.LIT);
    }

    static InteractionResult use(GameTestHelper h, ServerPlayer player, BlockPos at) {
        BlockPos abs = h.absolutePos(at);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        return h.getLevel().getBlockState(abs).useWithoutItem(h.getLevel(), player, hit);
    }

    /**
     * 上向きのリフトは、ふさがれる手前まで道を伸ばす。電力がなければ道を出さず、電力が入ると出す。中のアイテムを上へ運び、
     * プレイヤーの落下の勢いと「浮いている時間」を消し、運んだ数だけ電力を使う。レッドストーンで止まる。保存して読める。
     */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void liftCarriesUpAndUsesPower(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        GravityLiftBlockEntity be = lift(h, at, Direction.UP);
        h.setBlock(at.above(5), Blocks.STONE);
        tickLift(h, at);
        h.assertTrue(be.length() == 4, "The shaft did not stop below the roof: " + be.length());
        h.assertFalse(lit(h, at), "An unpowered lift opened its shaft");

        for (int i = 0; i < 10; i++) be.energy().receiveEnergy(GravityLiftBlockEntity.MAX_INTAKE, false);
        int before = be.energy().getEnergyStored();
        tickLift(h, at);
        h.assertTrue(lit(h, at) && be.carried() == 0, "A powered lift did not open its shaft");
        h.assertTrue(before - be.energy().getEnergyStored() == GravityLiftBlockEntity.IDLE_FE, "An empty shaft used the wrong power");

        // プレイヤー: 落下の勢いと浮いている時間を消し、運んだ数に入れる
        ServerPlayer player = TestScope.loggedInPlayer(h, "lift_rider");
        BlockPos abs = h.absolutePos(at);
        player.moveTo(abs.getX() + 0.5, abs.getY() + 2, abs.getZ() + 0.5);
        player.fallDistance = 12;
        player.connection.aboveGroundTickCount = 60;
        before = be.energy().getEnergyStored();
        tickLift(h, at);
        h.assertTrue(be.carried() == 1 && player.fallDistance == 0 && player.connection.aboveGroundTickCount == 0,
                "The rider kept its fall or float time: " + be.carried() + "/" + player.fallDistance);
        h.assertTrue(before - be.energy().getEnergyStored() == GravityLiftBlockEntity.IDLE_FE + GravityLiftBlockEntity.CARRY_FE,
                "A rider used the wrong power");
        // 道から外れた人は運ばない
        player.moveTo(abs.getX() + 2.5, abs.getY() + 2, abs.getZ() + 0.5);
        tickLift(h, at);
        h.assertTrue(be.carried() == 0, "A player beside the shaft was carried");
        player.setGameMode(GameType.SPECTATOR);
        player.moveTo(abs.getX() + 0.5, abs.getY() + 2, abs.getZ() + 0.5);
        tickLift(h, at);
        h.assertTrue(be.carried() == 0, "A spectator was carried");
        player.setGameMode(GameType.SURVIVAL);
        player.moveTo(abs.getX() + 6.5, abs.getY() + 1, abs.getZ() + 6.5);

        CompoundTag saved = be.saveWithFullMetadata(h.getLevel().registryAccess());
        BlockEntity loaded = BlockEntity.loadStatic(abs, h.getBlockState(at), saved, h.getLevel().registryAccess());
        h.assertTrue(loaded instanceof GravityLiftBlockEntity l && l.length() == 4
                && l.energy().getEnergyStored() == be.energy().getEnergyStored(), "The saved lift lost its shaft or power");

        // アイテムは上へ運ばれ、天井の手前で止まる
        ItemEntity item = new ItemEntity(EntityType.ITEM, h.getLevel());
        item.setItem(new ItemStack(Items.IRON_INGOT));
        item.setPickUpDelay(32767);
        item.moveTo(abs.getX() + 0.5, abs.getY() + 1.1, abs.getZ() + 0.5);
        h.getLevel().addFreshEntity(item);
        double startY = item.getY();
        h.runAfterDelay(40, () -> {
            h.assertTrue(item.isAlive() && item.getY() > startY + 1.5 && item.getY() < abs.getY() + 5,
                    "The item was not lifted under the roof: " + startY + " → " + item.getY());
            // レッドストーンで止まる
            h.setBlock(at.east(), Blocks.REDSTONE_BLOCK);
            tickLift(h, at);
            h.assertTrue(h.getBlockState(at).getValue(GravityLiftBlock.POWERED) && !lit(h, at) && be.carried() == 0,
                    "A redstone signal did not stop the lift");
            item.discard();
            h.succeed();
        });
    }

    /** 速さ: 道の中ほどで最も速く、出口の手前で遅くなる。向きを変えると逆へ、スニーク中は止まる。軸から外れると引き戻す。 */
    @GameTest(template = "empty")
    public static void liftSlowsBeforeTheExit(GameTestHelper h) {
        Vec3 up = new Vec3(0, 1, 0);
        double mid = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 5, 20.5, 1, false).y;
        double exit = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 20.2, 20.5, 1, false).y;
        double back = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 10, 20.5, -1, false).y;
        double hold = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 10, 20.5, 1, true).y;
        Vec3 pull = GravityLiftBlockEntity.velocity(up, new Vec3(0.4, 0, 0), 10, 20.5, 1, false);
        h.assertTrue(mid == GravityLiftBlockEntity.SPEED && exit > 0 && exit < 0.25, "The lift did not slow before the exit: " + exit);
        h.assertTrue(back < 0 && hold == 0 && pull.x < 0, "Reverse, hold or centering is wrong");
        h.succeed();
    }

    /**
     * 素手で使うと流れの向きが変わる。上向きのリフトは傾けられず、壁のリフトはスニークで斜め上へ傾く。横向き・斜めの道は高さ2ブロックの空きが要る。
     * 観戦者は切り替えられない。
     */
    @GameTest(template = "empty")
    public static void liftSwitchesFlowAndAngle(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        lift(h, at, Direction.UP);
        ServerPlayer player = TestScope.loggedInPlayer(h, "lift_switch");
        BlockPos abs = h.absolutePos(at);
        player.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() - 1.5);
        use(h, player, at);
        h.assertTrue(h.getBlockState(at).getValue(GravityLiftBlock.REVERSE), "Use did not reverse the flow");
        player.setShiftKeyDown(true);
        use(h, player, at);
        h.assertFalse(h.getBlockState(at).getValue(GravityLiftBlock.ANGLED), "An upright lift was angled");
        player.setShiftKeyDown(false);
        player.setGameMode(GameType.SPECTATOR);
        h.assertTrue(use(h, player, at) == InteractionResult.PASS && h.getBlockState(at).getValue(GravityLiftBlock.REVERSE),
                "A spectator switched the flow");
        player.setGameMode(GameType.SURVIVAL);

        // 横向き（東向き）: 頭の高さがふさがるところで止まる。斜めにすると前へ1・上へ1ずつ進む
        BlockPos side = new BlockPos(1, 1, 3);
        GravityLiftBlockEntity be = lift(h, side, Direction.EAST);
        h.setBlock(side.east(3).above(), Blocks.STONE);
        tickLift(h, side);
        h.assertTrue(be.length() == 2, "A sideways shaft ignored the headroom: " + be.length());
        player.setShiftKeyDown(true);
        use(h, player, side);
        BlockState angled = h.getBlockState(side);
        h.assertTrue(angled.getValue(GravityLiftBlock.ANGLED), "Sneak-use did not angle a wall lift");
        h.assertTrue(GravityLiftBlockEntity.step(angled).equals(new net.minecraft.core.Vec3i(1, 1, 0)), "The angled step is wrong");
        h.setBlock(side.offset(2, 2, 0), Blocks.STONE);
        tickLift(h, side);
        h.assertTrue(be.length() == 1, "The angled shaft did not stop below the stone: " + be.length());
        h.succeed();
    }
}
