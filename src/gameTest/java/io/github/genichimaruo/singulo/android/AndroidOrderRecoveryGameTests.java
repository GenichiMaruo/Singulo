package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidWorkshopFixture.staffedWorkshop;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.AndroidEscrowData;
import io.github.genichimaruo.singulo.android.work.WorkJob;
import io.github.genichimaruo.singulo.api.android.AndroidEscrows;
import io.github.genichimaruo.singulo.api.android.AndroidOrders;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.PendingNoticeCheck;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidOrderRecoveryGameTests {
    private static RuinAndroid previousWorker(GameTestHelper h) {
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        var home = h.absolutePos(new BlockPos(2, 1, 4));
        worker.setPos(home.getCenter());
        worker.makeGuard(UUID.randomUUID(), home, RuinAndroid.MODE_GUARD, 30);
        return worker;
    }

    @GameTest(template = "empty")
    public static void androidLossSkipsDamagedNotices(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(2, 2, 2));
        var notice = new PendingAndroidLosses.Notice(at, UUID.randomUUID(), 3, null, true);
        PendingNoticeCheck.check(h, notice, PendingAndroidLosses::load, "pos", "order");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void recoveredWorkerReturnsCargoWithoutLoadingTheConsole(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var worker = previousWorker(h);
        var data = AndroidEscrowData.get(level);
        var request = UUID.randomUUID();
        PendingChunks.check(h, 252_000, pos -> {
            var entry = data.create(request, worker.owner(), pos, UUID.randomUUID(), new ItemStack(Items.OAK_PLANKS), 4,
                    List.of(new ItemStack(Items.OAK_LOG)));
            data.bind(entry, 1, worker.getUUID());
            worker.assignWork(pos, 1);
            worker.bindEscrow(request);
            int slot = worker.carrySlots()[0];
            worker.inventory().setItem(slot, data.inputHandler(entry).extractItem(0, 1, false));
            h.assertTrue(worker.recoverEscrowCargo() && worker.inventory().getItem(slot).isEmpty(), "現物を返せない");
            h.assertTrue(data.claim(worker.owner(), request, false, 0, 1).is(Items.OAK_LOG)
                    && data.claim(worker.owner(), request, false, 0, 1).isEmpty(), "原木を一度だけ取り戻せない");
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null, "返却のために指令台を読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void restoredConsoleDropsCancelledPrivateOrder(GameTestHelper h) {
        var level = h.getLevel();
        var shop = staffedWorkshop(h, false);
        var c = shop.console();
        var request = UUID.randomUUID();
        var order = AndroidEscrows.submit(level, c.getBlockPos(), c.owner(), request, new ItemStack(Items.OAK_PLANKS), 4,
                List.of(new ItemStack(Items.OAK_LOG)), shop.worker().getUUID());
        h.assertTrue(order.acceptedNow(), "預かり注文を作れない");
        var saved = c.saveWithoutMetadata(level.registryAccess());
        // 指令台が読み込まれていない間に、作業者が材料を返して台帳上の注文が取り消された。
        h.assertTrue(shop.worker().recoverEscrowCargo(), "現物を返せない");
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(c, saved, level.registryAccess());
        h.succeedWhen(() -> {
            h.assertTrue(c.order(order.receipt().orderId()) == null, "再読込した指令台で取消済みの注文が動作中のまま");
            h.assertTrue(c.externalOrderStatus(c.owner(), request).state() == AndroidOrders.State.CANCELLED, "取消記録が一致しない");
            var state = AndroidEscrows.snapshot(level, c.owner(), request);
            h.assertTrue(state.phase() == AndroidEscrows.Phase.RECOVERABLE && state.materials().getFirst().is(Items.OAK_LOG)
                    && state.materials().getFirst().getCount() == 1 && state.products().isEmpty(), "返却済みの原木が変化した");
        });
    }

    private static void oldRequest(GameTestHelper h, boolean workerReturn) {
        var level = h.getLevel();
        var shop = staffedWorkshop(h, false);
        var c = shop.console();
        var receipt = AndroidOrders.submit(level, c.getBlockPos(), c.owner(), UUID.randomUUID(),
                new ItemStack(Items.OAK_PLANKS), 4, List.of(shop.worker().getUUID()), null);
        h.assertTrue(receipt.state() == AndroidOrders.State.RUNNING, "通常注文を開始できない");
        // 先に更新された台帳と、巻き戻った台に同じ番号の別の注文がある。
        var old = previousWorker(h);
        var request = UUID.randomUUID();
        var data = AndroidEscrowData.get(level);
        var entry = data.create(request, c.owner(), c.getBlockPos(), c.escrowConsoleIdentity(),
                new ItemStack(Items.OAK_PLANKS), 4, List.of(new ItemStack(Items.OAK_LOG)));
        data.bind(entry, receipt.orderId(), old.getUUID());
        old.assignWork(c.getBlockPos(), receipt.orderId());
        old.bindEscrow(request);
        if (!workerReturn) {
            AndroidEscrows.cancel(level, c.owner(), request);
            h.assertTrue(c.order(receipt.orderId()) != null, "預かり注文の取消が別の通常注文に及んだ");
        }
        h.assertTrue(old.recoverEscrowCargo(), "元の預かり注文を終了できない");
        h.assertTrue(c.order(receipt.orderId()) != null, "作業者の返却で別の通常注文を取り消した");
        h.assertTrue(AndroidEscrows.snapshot(level, c.owner(), request).phase() == AndroidEscrows.Phase.RECOVERABLE,
                "元の材料を回収できない");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void escrowCancellationRequiresTheSameRequest(GameTestHelper h) {
        oldRequest(h, false);
    }

    @GameTest(template = "empty")
    public static void escrowReturnRequiresTheSameRequest(GameTestHelper h) {
        oldRequest(h, true);
    }

    @GameTest(template = "empty")
    public static void lostWorkerCannotCancelReplacementOrder(GameTestHelper h) {
        var shop = staffedWorkshop(h, false);
        var console = shop.console();
        var assigned = shop.worker();
        var receipt = AndroidOrders.submit(h.getLevel(), console.getBlockPos(), console.owner(), UUID.randomUUID(),
                new ItemStack(Items.OAK_PLANKS), 4, List.of(assigned.getUUID()), null);
        h.assertTrue(receipt.state() == AndroidOrders.State.RUNNING && assigned.workOrder() == receipt.orderId(), "注文の割当失敗");
        // 同じ場所に置き直した指令台で、前の台と同じ注文番号が発行された場合。
        var old = previousWorker(h);
        old.assignWork(console.getBlockPos(), receipt.orderId());
        old.dropEquipment(h.getLevel());
        h.assertTrue(console.order(receipt.orderId()) != null, "古い担当者の死亡で別の注文を取り消した");
        assigned.dropEquipment(h.getLevel());
        h.assertTrue(console.order(receipt.orderId()) == null, "本来の担当者を失った注文が残った");
        h.succeed();
    }

    private static void transfer(GameTestHelper h, boolean replacement, boolean legacy) {
        var shop = staffedWorkshop(h, false);
        var c = shop.console();
        var original = shop.worker();
        var receipt = AndroidOrders.submit(h.getLevel(), c.getBlockPos(), c.owner(), UUID.randomUUID(),
                new ItemStack(Items.OAK_PLANKS), 4, List.of(original.getUUID()), null);
        var job = c.requestJob(original);
        h.assertTrue(job.jobId() >= 0 && receipt.orderId() == job.orderId(), "引き継ぎ前に作業を開始できない");
        var work = original.saveWorkState();
        if (legacy) work.remove("work_console_identity");
        var registry = h.getLevel().registryAccess();
        var state = c.saveWithoutMetadata(registry);
        // 同じ座標・同じ注文番号・同じ作業番号の指令台を、台の識別子だけで区別できるか。
        if (replacement) state.store("escrow_console_identity", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(c, state, registry);
        var next = previousWorker(h);
        next.makeGuard(c.owner(), original.home(), RuinAndroid.MODE_GUARD, 30);
        next.assignWork(c.getBlockPos(), job.orderId());
        next.restoreWorkState(work);
        if (replacement) {
            h.assertFalse(c.heartbeat(next, job), "別の指令台で同じ番号の作業を引き継いだ");
            h.assertTrue(c.requestJob(next).type() == WorkJob.Type.EXIT
                    && !c.order(job.orderId()).workers.contains(next.getUUID()), "別の台の注文に参加した");
        } else {
            h.assertTrue(c.heartbeat(next, job), "同じ台での再印刷後に作業を引き継げない");
            c.requestJob(next);
            h.assertTrue(c.order(job.orderId()).workers.contains(next.getUUID()), "再印刷後の担当者が記録されない");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void reprintedWorkerRejectsUnrelatedConsoleWithSameJobNumber(GameTestHelper h) {
        transfer(h, true, false);
    }

    @GameTest(template = "empty")
    public static void reprintedWorkerKeepsTheOriginalConsoleAfterLoad(GameTestHelper h) {
        transfer(h, false, false);
    }

    @GameTest(template = "empty")
    public static void reprintedWorkerCanResumeLegacyWorkWithoutConsoleId(GameTestHelper h) {
        transfer(h, false, true);
    }

    @GameTest(template = "empty")
    public static void lostWorkerDoesNotWaitForConsoleTerrain(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var worker = previousWorker(h);
        PendingChunks.check(h, 254_000, pos -> {
            worker.assignWork(pos, 1);
            worker.dropEquipment(h.getLevel());
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null, "死亡時に指令台を読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dismissedAndroidDoesNotWaitForItsFabricator(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var worker = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(h.absolutePos(new BlockPos(1, 1, 1)).getCenter());
        PendingChunks.check(h, 256_000, pos -> {
            worker.setHome(pos);
            worker.discard();
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null, "消滅時に印刷台を読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pendingWorkLossSurvivesReloadWithoutCancellingOtherOrders(GameTestHelper h) {
        var level = h.getLevel();
        var registry = level.registryAccess();
        var shop = staffedWorkshop(h, false);
        var c = shop.console();
        var receipt = AndroidOrders.submit(level, c.getBlockPos(), c.owner(), UUID.randomUUID(),
                new ItemStack(Items.OAK_PLANKS), 4, List.of(shop.worker().getUUID()), null);
        int order = receipt.orderId();
        h.assertTrue(order > 0 && c.order(order) != null, "指令台に作業を割り当てられない");
        var data = new PendingAndroidLosses();
        var stale = new PendingAndroidLosses.Notice(c.getBlockPos(), shop.worker().getUUID(), order, UUID.randomUUID(), false);
        data.keep(stale);
        data.keep(stale);
        var saved = data.save(new CompoundTag(), registry);
        h.assertTrue(saved.getListOrEmpty("pending").size() == 1, "消滅通知を重複して記録した");
        var restored = PendingAndroidLosses.load(saved, registry);
        restored.deliverReady(level);
        h.assertTrue(c.order(order) != null, "古い台に宛てた通知で今の注文を取り消した");
        restored.keep(new PendingAndroidLosses.Notice(c.getBlockPos(), shop.worker().getUUID(), order, c.escrowConsoleIdentity(), false));
        restored = PendingAndroidLosses.load(restored.save(new CompoundTag(), registry), registry);
        restored.deliverReady(level);
        h.assertTrue(c.order(order) == null && restored.save(new CompoundTag(), registry).getListOrEmpty("pending").isEmpty(),
                "担当者を失った注文か処理済みの通知が残った");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pendingFabricatorDistinguishesDefeatFromDisappearance(GameTestHelper h) {
        var level = h.getLevel();
        var registry = level.registryAccess();
        var pos = new BlockPos(3, 1, 3);
        h.setBlock(pos, SinguloBlocks.RUIN_ANDROID_FABRICATOR.get());
        var fabricator = (AndroidFabricatorBlockEntity) level.getBlockEntity(h.absolutePos(pos));
        for (boolean killed : new boolean[]{true, false}) {
            var id = UUID.randomUUID();
            var tag = fabricator.saveWithoutMetadata(registry);
            var ids = new ListTag();
            ids.add(io.github.genichimaruo.singulo.compat.NbtCompat.createUUID(id));
            tag.put("androids", ids);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(fabricator, tag, registry);
            h.assertTrue(fabricator.alive() == 1, "印刷台の出撃記録を用意できない");
            var data = new PendingAndroidLosses();
            data.keep(new PendingAndroidLosses.Notice(fabricator.getBlockPos(), id, 0, null, killed));
            PendingAndroidLosses.load(data.save(new CompoundTag(), registry), registry).deliverReady(level);
            h.assertTrue(fabricator.alive() == 0 && fabricator.saveWithoutMetadata(registry).getBooleanOr("lost", false) != killed,
                    "倒された個体と消えた個体を区別できない");
        }
        h.succeed();
    }
}
