package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import io.github.genichimaruo.singulo.gravity.GravityLiftMenu;
import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.monitor.StatusLampBlock;
import io.github.genichimaruo.singulo.monitor.StatusProbe;
import io.github.genichimaruo.singulo.network.HoloSignPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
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
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 拠点の物理インフラ（0.26.0 Phase 5）: 重力リフトの道の長さ・電力・運び方・向きの切り替え・止め方・保存。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class InfraGameTests {
    private InfraGameTests() {}

    static GravityLiftBlockEntity lift(GameTestHelper h, BlockPos at, Direction facing) {
        h.setBlock(at, SinguloBlocks.GRAVITY_LIFT.get().defaultBlockState().setValue(GravityLiftBlock.FACING, facing));
        return io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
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

        BlockPos abs = h.absolutePos(at);
        ItemEntity load = new ItemEntity(h.getLevel(), abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5, new ItemStack(Items.IRON_INGOT));
        load.setDeltaMovement(Vec3.ZERO);
        h.getLevel().addFreshEntity(load);
        int loadedCost = GravityLiftBlockEntity.IDLE_FE + GravityLiftBlockEntity.CARRY_FE;
        be.energy().receiveEnergy(loadedCost - 1, false);
        tickLift(h, at);
        h.assertTrue(!lit(h, at) && be.report().state() == MachineReport.State.NO_POWER
                && be.carried() == 0 && load.getDeltaMovement().equals(Vec3.ZERO)
                && be.energy().getEnergyStored() == loadedCost - 1, "A lift moved cargo without its full energy cost");
        be.energy().receiveEnergy(1, false);
        tickLift(h, at);
        h.assertTrue(lit(h, at) && be.report().state() == MachineReport.State.RUN
                && be.carried() == 1 && load.getDeltaMovement().y > 0
                && be.energy().getEnergyStored() == 0, "The lift did not resume for the exact cost of its cargo");
        load.discard();

        for (int i = 0; i < 10; i++) be.energy().receiveEnergy(GravityLiftBlockEntity.MAX_INTAKE, false);
        int before = be.energy().getEnergyStored();
        tickLift(h, at);
        h.assertTrue(lit(h, at) && be.carried() == 0, "A powered lift did not open its shaft");
        h.assertTrue(before - be.energy().getEnergyStored() == GravityLiftBlockEntity.IDLE_FE, "An empty shaft used the wrong power");

        // プレイヤー: 落下の勢いと浮いている時間を消し、運んだ数に入れる
        ServerPlayer player = TestScope.loggedInPlayer(h, "lift_rider");
        player.snapTo(abs.getX() + 0.5, abs.getY() + 2, abs.getZ() + 0.5);
        player.fallDistance = 12;
        floatingTicks(player, 60);
        before = be.energy().getEnergyStored();
        tickLift(h, at);
        h.assertTrue(be.carried() == 1 && player.fallDistance == 0 && floatingTicks(player, null) == 0,
                "The rider kept its fall or float time: " + be.carried() + "/" + player.fallDistance);
        h.assertTrue(before - be.energy().getEnergyStored() == GravityLiftBlockEntity.IDLE_FE + GravityLiftBlockEntity.CARRY_FE,
                "A rider used the wrong power");
        // 道から外れた人は運ばない
        player.snapTo(abs.getX() + 2.5, abs.getY() + 2, abs.getZ() + 0.5);
        tickLift(h, at);
        h.assertTrue(be.carried() == 0, "A player beside the shaft was carried");
        player.setGameMode(GameType.SPECTATOR);
        player.snapTo(abs.getX() + 0.5, abs.getY() + 2, abs.getZ() + 0.5);
        tickLift(h, at);
        h.assertTrue(be.carried() == 0, "A spectator was carried");
        player.setGameMode(GameType.SURVIVAL);
        player.snapTo(abs.getX() + 6.5, abs.getY() + 1, abs.getZ() + 6.5);

        CompoundTag saved = be.saveWithFullMetadata(h.getLevel().registryAccess());
        BlockEntity loaded = BlockEntity.loadStatic(abs, h.getBlockState(at), saved, h.getLevel().registryAccess());
        h.assertTrue(loaded instanceof GravityLiftBlockEntity l && l.length() == 4
                && l.energy().getEnergyStored() == be.energy().getEnergyStored(), "The saved lift lost its shaft or power");

        // アイテムは上へ運ばれ、天井の手前で止まる
        ItemEntity item = new ItemEntity(EntityType.ITEM, h.getLevel());
        item.setItem(new ItemStack(Items.IRON_INGOT));
        item.setPickUpDelay(32767);
        item.snapTo(abs.getX() + 0.5, abs.getY() + 1.1, abs.getZ() + 0.5);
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

    /**
     * 速さ: 道の中ほどで最も速く、出口の手前で遅くなり、出口で止まって浮く（隣の床へ降りられる）。台へ向かう流れは台の上で止まる。
     * 向きを変えると逆へ、スニーク中は止まる。軸から外れると引き戻す。
     */
    @GameTest(template = "empty")
    public static void liftSlowsBeforeTheExit(GameTestHelper h) {
        Vec3 up = new Vec3(0, 1, 0);
        double begin = GravityLiftBlockEntity.PLATE;
        double mid = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 5, 20.5, 1, false, begin).y;
        double exit = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 20.2, 20.5, 1, false, begin).y;
        double top = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 20.5, 20.5, 1, false, begin).y;
        double back = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 10, 20.5, -1, false, begin).y;
        double landed = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, begin + 0.5, 20.5, -1, false, begin).y;
        double hold = GravityLiftBlockEntity.velocity(up, Vec3.ZERO, 10, 20.5, 1, true, begin).y;
        Vec3 pull = GravityLiftBlockEntity.velocity(up, new Vec3(0.4, 0, 0), 10, 20.5, 1, false, begin);
        h.assertTrue(mid == GravityLiftBlockEntity.SPEED && exit > 0 && exit < 0.25, "The lift did not slow before the exit: " + exit);
        h.assertTrue(top == 0 && landed == 0, "Riders were pushed past the exit or into the plate: " + top + " / " + landed);
        h.assertTrue(back < 0 && hold == 0 && pull.x < 0, "Reverse, hold or centering is wrong");
        h.succeed();
    }

    /** 画面を開く（テストのプレイヤーは画面を開く通信を受けられないので、メニューを直接作る）。 */
    static void open(ServerPlayer player, GravityLiftBlockEntity be) {
        player.containerMenu = be.createMenu(1, player.getInventory(), player);
    }

    /** 手元の画面が読む値: サーバーの枠を、バニラの同期と同じく short にして手元の写しへ送り、手元のメニューで読む。 */
    static int clientValue(GravityLiftBlockEntity be, ServerPlayer player, int index) {
        var server = be.syncData();
        var client = io.github.genichimaruo.singulo.machine.SyncedInts.client(GravityLiftBlockEntity.COUNT);
        for (int slot = 0; slot < server.getCount(); slot++) client.set(slot, (short) server.get(slot));
        return new GravityLiftMenu(2, player.getInventory(), be.getBlockPos(), client).value(index);
    }

    static boolean press(GameTestHelper h, ServerPlayer player, int button) {
        return player.containerMenu instanceof GravityLiftMenu menu && menu.clickMenuButton(player, button);
    }

    /**
     * 素手で使うと画面が開き、ボタンで流れの向き・斜め・道の高さ・運ぶ速さ・光の見た目が変わる（1 tick に1回）。上向きのリフトは傾けられず、壁のリフトは斜め上へ傾く。
     * 横向き・斜めの道は高さ2ブロックの空きが要る。高さの上限で道が止まり、保存される。観戦者は開けず、離れると画面が閉じる。
     */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void liftSwitchesFlowAndAngle(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        GravityLiftBlockEntity up = lift(h, at, Direction.UP);
        ServerPlayer player = TestScope.loggedInPlayer(h, "lift_switch");
        BlockPos abs = h.absolutePos(at);
        player.snapTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() - 1.5);
        BlockPos side = new BlockPos(1, 1, 3);
        GravityLiftBlockEntity be = lift(h, side, Direction.EAST);
        h.startSequence()
                .thenExecute(() -> {
                    open(player, up);
                    h.assertTrue(press(h, player, GravityLiftMenu.BUTTON_FLOW) && h.getBlockState(at).getValue(GravityLiftBlock.REVERSE),
                            "The flow button did not reverse the flow");
                    h.assertFalse(press(h, player, GravityLiftMenu.BUTTON_FLOW), "Two presses were taken in one tick");
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    h.assertFalse(press(h, player, GravityLiftMenu.BUTTON_ANGLE) || h.getBlockState(at).getValue(GravityLiftBlock.ANGLED),
                            "An upright lift was angled");
                    h.assertTrue(press(h, player, GravityLiftMenu.BUTTON_LOWER_4) && up.limit() == GravityLiftBlockEntity.MAX_LENGTH - 4,
                            "The height did not go down by 4: " + up.limit());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    h.assertFalse(press(h, player, GravityLiftMenu.BUTTON_STYLE + 1), "An unknown button changed the lift");
                    // 速さ: 1段上げる（断った知らないボタンは数えない）。いちばん遅い・速い段の先へは進まず、押しても断る
                    h.assertTrue(press(h, player, GravityLiftMenu.BUTTON_FASTER) && up.speed() == GravityLiftBlockEntity.DEFAULT_SPEED + 1
                            && up.topSpeed() == GravityLiftBlockEntity.SPEEDS[GravityLiftBlockEntity.DEFAULT_SPEED + 1], "The faster button did not speed up");
                    // 画面は16bitの枠2つから値を組み立て直す（前は枠をそのまま読み、高さが1・流れの印が0に見えていた）
                    h.assertTrue(clientValue(up, player, GravityLiftBlockEntity.D_SPEED) == GravityLiftBlockEntity.DEFAULT_SPEED + 1
                            && clientValue(up, player, GravityLiftBlockEntity.D_LIMIT) == up.limit()
                            && clientValue(up, player, GravityLiftBlockEntity.D_ENERGY) == up.energy().getEnergyStored(),
                            "The lift screen reads the wrong values");
                    // 高さの上限: 空の上でも3ブロックで止まり、保存して読める
                    up.setLimit(3);
                    up.energy().receiveEnergy(GravityLiftBlockEntity.MAX_INTAKE, false);
                    tickLift(h, at);
                    h.assertTrue(up.length() == 3, "The height limit did not stop the shaft: " + up.length());
                    up.setLimit(0);
                    h.assertTrue(up.limit() == 1, "The height went below one block");
                    up.setLimit(3);
                    CompoundTag saved = up.saveWithFullMetadata(h.getLevel().registryAccess());
                    BlockEntity loaded = BlockEntity.loadStatic(abs, h.getBlockState(at), saved, h.getLevel().registryAccess());
                    h.assertTrue(loaded instanceof GravityLiftBlockEntity l && l.limit() == 3
                            && l.speed() == GravityLiftBlockEntity.DEFAULT_SPEED + 1, "The saved lift lost its height limit or speed");
                    up.setSpeed(-3);
                    h.assertTrue(up.speed() == 0, "The speed went below the slowest step");
                    up.setSpeed(99);
                    h.assertTrue(up.speed() == GravityLiftBlockEntity.SPEEDS.length - 1, "The speed went past the fastest step");
                    // 横向き（東向き）: 頭の高さがふさがるところで止まる
                    h.setBlock(side.east(3).above(), Blocks.STONE);
                    tickLift(h, side);
                    h.assertTrue(be.length() == 2, "A sideways shaft ignored the headroom: " + be.length());
                    open(player, be);
                    h.assertTrue(press(h, player, GravityLiftMenu.BUTTON_ANGLE), "The angle button was refused on a wall lift");
                    BlockState angled = h.getBlockState(side);
                    h.assertTrue(angled.getValue(GravityLiftBlock.ANGLED), "The angle button did not angle a wall lift");
                    h.assertTrue(GravityLiftBlockEntity.step(angled).equals(new net.minecraft.core.Vec3i(1, 1, 0)), "The angled step is wrong");
                    h.setBlock(side.offset(2, 2, 0), Blocks.STONE);
                    tickLift(h, side);
                    h.assertTrue(be.length() == 1, "The angled shaft did not stop below the stone: " + be.length());
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    // 光の見た目: 初めは光の筒。押すたびに次の種類へ（最後の次は最初）。手元の画面と描き手へ送り、保存して読める
                    open(player, up);
                    h.assertTrue(up.style() == 0 && press(h, player, GravityLiftMenu.BUTTON_STYLE) && up.style() == 1,
                            "The style button did not switch the shaft light");
                    h.assertTrue(clientValue(up, player, GravityLiftBlockEntity.D_STYLE) == 1, "The lift screen reads the wrong style");
                    h.assertTrue(up.getUpdateTag(h.getLevel().registryAccess()).getIntOr("style", -1) == 1, "The style is not sent to the renderer");
                    CompoundTag saved = up.saveWithFullMetadata(h.getLevel().registryAccess());
                    BlockEntity loaded = BlockEntity.loadStatic(abs, h.getBlockState(at), saved, h.getLevel().registryAccess());
                    h.assertTrue(loaded instanceof GravityLiftBlockEntity l && l.style() == 1, "The saved lift lost its style");
                    up.setStyle(GravityLiftBlockEntity.STYLES);
                    h.assertTrue(up.style() == 0, "The style did not wrap around to the first one");
                    up.setStyle(-1);
                    h.assertTrue(up.style() == GravityLiftBlockEntity.STYLES - 1, "The style did not wrap around to the last one");
                    saved.putInt("style", 99);
                    loaded = BlockEntity.loadStatic(abs, h.getBlockState(at), saved, h.getLevel().registryAccess());
                    h.assertTrue(loaded instanceof GravityLiftBlockEntity l && l.style() == GravityLiftBlockEntity.STYLES - 1,
                            "A broken saved style was not clamped");
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    // 離れると閉じ、ボタンは効かない。観戦者は開けない
                    player.snapTo(abs.getX() + 20.5, abs.getY() + 1, abs.getZ() + 0.5);
                    h.assertFalse(player.containerMenu.stillValid(player), "The lift screen stayed open from 20 blocks away");
                    h.assertFalse(press(h, player, GravityLiftMenu.BUTTON_FLOW), "A far player pressed a lift button");
                    h.assertFalse(press(h, player, GravityLiftMenu.BUTTON_FASTER), "A far player pressed a lift button");
                    player.containerMenu = player.inventoryMenu;
                    player.snapTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() - 1.5);
                    player.setGameMode(GameType.SPECTATOR);
                    h.assertTrue(use(h, player, at) == InteractionResult.PASS && !(player.containerMenu instanceof GravityLiftMenu),
                            "A spectator opened the lift screen");
                    player.setGameMode(GameType.SURVIVAL);
                })
                .thenSucceed();
    }

    /**
     * 状態表示灯は、付けた先の装置の状態（なし・停止・待機・稼働・警告）とコンパレーター出力を反映し、
     * 未形成マルチブロックも警告として検出する。
     */
    @GameTest(template = "empty")
    public static void statusLampTracksMachineStatesAndComparator(GameTestHelper h) {
        BlockPos lampPos = new BlockPos(2, 2, 2);
        BlockPos targetPos = lampPos.south();
        h.setBlock(targetPos, Blocks.STONE);
        h.setBlock(lampPos, SinguloBlocks.STATUS_LAMP.get().defaultBlockState().setValue(StatusLampBlock.FACING, Direction.NORTH));
        BlockPos absLamp = h.absolutePos(lampPos);

        StatusProbe.Status s0 = StatusLampBlock.refresh(h.getLevel(), absLamp, h.getLevel().getBlockState(absLamp));
        h.assertTrue(s0 == StatusProbe.Status.NONE, "Stone should report NONE");
        h.assertTrue(h.getBlockState(lampPos).getAnalogOutputSignal(h.getLevel(), absLamp, Direction.NORTH) == 0, "NONE comparator should be 0");

        // 未紐づけの待機ドック（停止） -> STOP (1)
        h.setBlock(targetPos, SinguloBlocks.STANDBY_DOCK.get());
        StatusProbe.Status sStop = StatusLampBlock.refresh(h.getLevel(), absLamp, h.getLevel().getBlockState(absLamp));
        h.assertTrue(sStop == StatusProbe.Status.STOP, "Unlinked dock should report STOP, got " + sStop);
        h.assertTrue(h.getBlockState(lampPos).getAnalogOutputSignal(h.getLevel(), absLamp, Direction.NORTH) == 1, "STOP comparator should be 1");

        // 誘引ビーコン（待機） -> IDLE (2)
        h.setBlock(targetPos, SinguloBlocks.LURE_BEACON.get());
        StatusProbe.Status sIdle = StatusLampBlock.refresh(h.getLevel(), absLamp, h.getLevel().getBlockState(absLamp));
        h.assertTrue(sIdle == StatusProbe.Status.IDLE, "Idle beacon should report IDLE, got " + sIdle);
        h.assertTrue(h.getBlockState(lampPos).getAnalogOutputSignal(h.getLevel(), absLamp, Direction.NORTH) == 2, "IDLE comparator should be 2");

        // 重力リフト（電力なし -> WARN (4) / 電力ありで待機 -> IDLE (2) / アイテム運搬中 -> RUN (3)）
        GravityLiftBlockEntity liftBe = lift(h, targetPos, Direction.UP);
        tickLift(h, targetPos);
        StatusProbe.Status sWarn = StatusLampBlock.refresh(h.getLevel(), absLamp, h.getLevel().getBlockState(absLamp));
        h.assertTrue(sWarn == StatusProbe.Status.WARN, "Unpowered lift should report WARN, got " + sWarn);
        h.assertTrue(h.getBlockState(lampPos).getAnalogOutputSignal(h.getLevel(), absLamp, Direction.NORTH) == 4, "WARN comparator should be 4");

        for (int i = 0; i < 10; i++) liftBe.energy().receiveEnergy(GravityLiftBlockEntity.MAX_INTAKE, false);
        BlockPos absTarget = h.absolutePos(targetPos);
        ItemEntity item = new ItemEntity(h.getLevel(), absTarget.getX() + 0.5, absTarget.getY() + 1.5, absTarget.getZ() + 0.5,
                new ItemStack(Items.IRON_INGOT));
        h.getLevel().addFreshEntity(item);
        TestScope.of(h).defer(item::discard);
        tickLift(h, targetPos);
        StatusProbe.Status sRun = StatusLampBlock.refresh(h.getLevel(), absLamp, h.getLevel().getBlockState(absLamp));
        h.assertTrue(sRun == StatusProbe.Status.RUN, "Carrying lift should report RUN, got " + sRun);
        h.assertTrue(h.getBlockState(lampPos).getAnalogOutputSignal(h.getLevel(), absLamp, Direction.NORTH) == 3, "RUN comparator should be 3");

        // 未形成マルチブロック（天文観測所コア単体） -> WARN (4)
        h.setBlock(targetPos, SinguloBlocks.OBSERVATORY_CORE.get());
        StatusProbe.Status sUnformed = StatusLampBlock.refresh(h.getLevel(), absLamp, h.getLevel().getBlockState(absLamp));
        h.assertTrue(sUnformed == StatusProbe.Status.WARN, "Unformed multiblock should report WARN, got " + sUnformed);
        h.succeed();
    }

    /**
     * ホログラム看板は名前付きアイテムでラベルを設定（非消費・制御文字除去・32文字上限）、編集画面の送信（{@link HoloSignPayload}）で
     * 名前と表示を書き換え（遠く・観戦者は断る）、素手で使っても看板を変えず（手元で画面を開くだけ）、スニークで消去、保存復元・状態読み取りを正しく行う。
     */
    @GameTest(template = "empty")
    public static void holoSignWritesLabelCyclesModeAndChecksPermissions(GameTestHelper h) {
        BlockPos signPos = new BlockPos(2, 2, 2);
        BlockPos targetPos = signPos.south();
        h.setBlock(targetPos, SinguloBlocks.LURE_BEACON.get());
        h.setBlock(signPos, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, Direction.NORTH));
        HoloSignBlockEntity sign = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, signPos);
        sign.refresh();
        h.assertTrue(sign.status() == StatusProbe.Status.IDLE, "Sign did not read idle beacon status");

        ServerPlayer player = TestScope.loggedInPlayer(h, "holo_sign_user");
        BlockPos abs = h.absolutePos(signPos);
        player.snapTo(abs.getX() + 0.5, abs.getY(), abs.getZ() - 1.5);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false);

        // 名前付きアイテムでラベル設定（アイテムは消費されず、§ や長文は整形される）
        ItemStack named = new ItemStack(Items.PAPER);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("§aReactor-01_ABCDEFGHIJKLMNOPQRSTUVWXYZ"));
        player.setItemInHand(InteractionHand.MAIN_HAND, named);
        InteractionResult res = h.getLevel().getBlockState(abs).useItemOn(named, h.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(res == InteractionResult.SUCCESS, "Named item use did not succeed");
        h.assertTrue(named.getCount() == 1, "Named item was consumed");
        h.assertTrue(sign.text().length() == HoloSignBlockEntity.MAX_TEXT && !sign.text().contains("§"),
                "Label was not sanitized/truncated: " + sign.text());

        // 素手で使っても看板は変わらない（手元で編集画面を開く）
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        String before = sign.text();
        use(h, player, signPos);
        h.assertTrue(sign.mode() == HoloSignBlockEntity.MODE_STATUS && sign.text().equals(before), "Bare-hand use changed the sign on the server");

        // 編集画面の送信: 名前と表示を書く（§ は除く）。範囲の外の表示は名前と様子に戻す
        h.assertTrue(HoloSignPayload.apply(player, abs, "§cGate A", HoloSignBlockEntity.MODE_DETAIL), "Edit payload was refused");
        h.assertTrue(sign.text().equals("cGate A") && sign.mode() == HoloSignBlockEntity.MODE_DETAIL, "Edit payload did not write: " + sign.text());
        h.assertTrue(HoloSignPayload.apply(player, abs, "Gate A", 99) && sign.mode() == HoloSignBlockEntity.MODE_STATUS,
                "Out-of-range mode was not reset to STATUS");
        h.assertTrue(HoloSignPayload.apply(player, abs, "Gate A", HoloSignBlockEntity.MODE_LABEL)
                && sign.status() == StatusProbe.Status.NONE, "LABEL mode did not clear status");
        // 手の届かない所からは書けない
        player.snapTo(abs.getX() + 0.5, abs.getY(), abs.getZ() - 20.5);
        h.assertTrue(!HoloSignPayload.apply(player, abs, "Far", HoloSignBlockEntity.MODE_DETAIL) && sign.text().equals("Gate A"),
                "Edit payload was accepted from out of reach");
        player.snapTo(abs.getX() + 0.5, abs.getY(), abs.getZ() - 1.5);

        // 保存と復元
        CompoundTag saved = sign.saveWithFullMetadata(h.getLevel().registryAccess());
        BlockEntity loaded = BlockEntity.loadStatic(abs, h.getBlockState(signPos), saved, h.getLevel().registryAccess());
        h.assertTrue(loaded instanceof HoloSignBlockEntity hs && hs.text().equals(sign.text()) && hs.mode() == HoloSignBlockEntity.MODE_LABEL,
                "Saved holo sign lost label or mode");

        // 観戦者は書き換え・消去できない
        player.setGameMode(GameType.SPECTATOR);
        player.setShiftKeyDown(true);
        use(h, player, signPos);
        h.assertTrue(!sign.text().isEmpty(), "Spectator cleared the sign");
        player.setShiftKeyDown(false);
        h.assertTrue(!HoloSignPayload.apply(player, abs, "Spy", HoloSignBlockEntity.MODE_DETAIL)
                && sign.mode() == HoloSignBlockEntity.MODE_LABEL, "Spectator changed the sign");

        // サバイバルに戻してスニークで消去
        player.setGameMode(GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        use(h, player, signPos);
        player.setShiftKeyDown(false);
        h.assertTrue(sign.text().isEmpty(), "Sneak-use did not clear the label");
        h.succeed();
    }
    // 26.1.2 exposes resetFlyingTicks publicly, but does not expose the counters.
    // Seed and read the mapped field only in this regression test.
    private static int floatingTicks(net.minecraft.server.level.ServerPlayer player, Integer set) {
        try {
            var count = net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredField("aboveGroundTickCount");
            count.setAccessible(true);
            if (set != null) count.setInt(player.connection, set);
            return count.getInt(player.connection);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Could not read the vanilla anti-flight counter", e);
        }
    }
}
