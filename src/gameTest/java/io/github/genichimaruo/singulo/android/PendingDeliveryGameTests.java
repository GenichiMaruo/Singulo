package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.GuardDockBlockEntity;
import io.github.genichimaruo.singulo.ruin.SecurityDrone;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PendingDeliveryGameTests {
    @GameTest(template = "empty")
    public static void dockReceivesEachSavedLossOnlyOnce(GameTestHelper h) {
        var level = h.getLevel();
        var registry = level.registryAccess();
        var pos = new BlockPos(3, 1, 3);
        h.setBlock(pos, SinguloBlocks.RUIN_GUARD_DOCK.get());
        GuardDockBlockEntity dock = h.getBlockEntity(pos);
        dock.launch(level);
        var wave = level.getEntitiesOfClass(SecurityDrone.class, h.getBounds());
        h.assertTrue(wave.size() == 2, "ドックの出撃数が違う");
        var data = new PendingAndroidLosses();
        var kill = new PendingAndroidLosses.Notice(dock.getBlockPos(), wave.getFirst().getUUID(), 0, null, true);
        data.keep(kill);
        data.keep(new PendingAndroidLosses.Notice(dock.getBlockPos(), wave.getLast().getUUID(), 0, null, false));
        data.keep(new PendingAndroidLosses.Notice(dock.getBlockPos(), UUID.randomUUID(), 0, null, true));
        var restored = PendingAndroidLosses.load(data.save(new CompoundTag(), registry), registry);
        restored.deliverReady(level);
        restored.keep(kill);
        restored.deliverReady(level);
        h.assertTrue(dock.aliveDrones() == 0 && dock.saveWithoutMetadata(registry).getList("killed", Tag.TAG_INT_ARRAY).size() == 1,
                "行方不明、別の機体、重複した撃破のいずれかを誤って記録した");
        h.succeed();
    }

    private static boolean pending(PendingAndroidLosses data, GameTestHelper h, UUID id) {
        var tag = data.save(new CompoundTag(), h.getLevel().registryAccess());
        for (var entry : tag.getList("pending", Tag.TAG_COMPOUND)) {
            if (id.equals(((CompoundTag) entry).getUUID("worker"))) return true;
        }
        return false;
    }

    @GameTest(template = "empty", batch = "pending_delivery")
    public static void returningToAResidentChunkWakesPendingDeliveries(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var source = level.getChunkSource();
        var at = h.absolutePos(new BlockPos(3, 5, 3)).offset(268_000, 0, 58_000);
        var target = new ChunkPos(at);
        var next = new ChunkPos(target.x + 1, target.z);
        var ticket = TicketType.create("singulo_resident_chunk", Comparator.comparingLong(ChunkPos::toLong));
        var update = ServerChunkCache.class.getDeclaredMethod("runDistanceManagerUpdates");
        update.setAccessible(true);
        var original = level.getChunkAt(at);
        try {
            // 隣のチャンクにだけ要求を残し、対象はメモリに残したまま読み取り範囲から外す。
            source.addRegionTicket(ticket, next, 0, next);
            source.removeRegionTicket(TicketType.UNKNOWN, target, 0, target);
            update.invoke(source);
            h.assertFalse(source.hasChunk(target.x, target.z), "対象が読み取り範囲に残っている");
            // ブロックは置かない。空の座標を確認できたら、印刷台の消滅通知は処理済みになる。
            var worker = UUID.randomUUID();
            PendingAndroidLosses.facility(level, at, worker, true);
            var factory = new SavedData.Factory<>(PendingAndroidLosses::new, PendingAndroidLosses::load, null);
            var data = level.getDataStorage().get(factory, "singulo_pending_android_losses");
            h.assertTrue(data != null && pending(data, h, worker), "消滅通知が保存されない");
            data.deliverReady(level);
            h.assertTrue(pending(data, h, worker), "読み取り範囲外の通知を消費した");
            source.addRegionTicket(ticket, target, 0, target);
            update.invoke(source);
            h.assertTrue(source.hasChunk(target.x, target.z) && source.getChunkNow(target.x, target.z) == original,
                    "同じチャンクを再読込せずに読み取り範囲へ戻せない");
            h.assertTrue(pending(data, h, worker), "読み込み要求の途中で通知を処理した");
            data.deliverReady(level);
            h.assertFalse(pending(data, h, worker), "読み取り範囲に戻っても通知が待機したまま");
        } finally {
            source.removeRegionTicket(ticket, target, 0, target);
            source.removeRegionTicket(ticket, next, 0, next);
            update.invoke(source);
        }
        h.succeed();
    }
}
