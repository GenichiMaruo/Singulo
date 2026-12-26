package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import io.github.genichimaruo.singulo.test.harness.PendingNoticeCheck;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RuinSummonGameTests {
    private static final BlockPos AT = new BlockPos(3, 1, 3);

    private static RuinRelayBlockEntity relay(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.RUIN_RELAY.get());
        TestScope.of(h).defer(() -> h.setBlock(AT, Blocks.AIR));
        RuinRelayBlockEntity relay = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        relay.configure(RuinRelayBlockEntity.GUARDED, "hull_repairer");
        return relay;
    }

    @GameTest(template = "empty")
    public static void ruinFightSkipsDamagedNotices(GameTestHelper h) {
        var at = h.absolutePos(new BlockPos(2, 2, 2));
        var notice = new PendingRuinFights.Notice(at, java.util.UUID.randomUUID(), PendingRuinFights.End.DEFEATED, null);
        PendingNoticeCheck.check(h, notice, PendingRuinFights::load, "pos");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "relay_summon")
    public static void staleGuardDoesNotUnlockReplacementRelay(GameTestHelper h) {
        var level = h.getLevel();
        var relay = relay(h);
        h.assertTrue(relay.summon(level, null), "中ボスの準備に失敗した");
        var old = (HullRepairer) relay.guardAlive(level);
        h.setBlock(AT, Blocks.AIR);
        var replacement = relay(h);
        h.assertTrue(replacement.summon(level, null), "置き直した台の準備に失敗した");
        var current = replacement.guardId();
        old.skipEmerging();
        old.kill(h.getLevel());
        h.assertTrue(!replacement.guardDefeated() && current.equals(replacement.guardId()), "先代の撃破で別の中継器を解除した");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_summon")
    public static void staleBossCannotReleaseReplacementVault(GameTestHelper h) {
        var level = h.getLevel();
        var vault = vault(h, "research_building");
        h.setBlock(AT, SinguloBlocks.GUARDIAN_CORE.get());
        GuardianCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var old = core.awaken(level);
        h.setBlock(AT, Blocks.AIR);
        h.setBlock(AT, SinguloBlocks.GUARDIAN_CORE.get());
        GuardianCoreBlockEntity replacement = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var current = replacement.awaken(level);
        h.assertTrue(old != null && current != null, "封印核の準備に失敗した");
        old.skipEmerging();
        old.kill(h.getLevel());
        h.assertTrue(vault.isSealed() && replacement.activeBoss(level) == current, "先代の撃破で新しい封印核の保管庫を開けた");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "warden_summon")
    public static void staleWardenCannotReleaseReplacementVault(GameTestHelper h) {
        var level = h.getLevel();
        var vault = vault(h, "final_lab");
        h.setBlock(AT, SinguloBlocks.SEAL_CONSOLE.get());
        SealConsoleBlockEntity seal = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var old = seal.activate(level, null);
        h.setBlock(AT, Blocks.AIR);
        h.setBlock(AT, SinguloBlocks.SEAL_CONSOLE.get());
        SealConsoleBlockEntity replacement = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var current = replacement.activate(level, null);
        h.assertTrue(old != null && current != null, "封印コンソールの準備に失敗した");
        old.skipEmerging();
        old.kill(h.getLevel());
        h.assertTrue(vault.isSealed() && replacement.activeWarden(level) == current, "先代の撃破で新しい守護機の保管庫を開けた");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_summon")
    public static void guardianWaitsForUnloadedBoss(GameTestHelper h) {
        var level = h.getLevel();
        vault(h, "research_building");
        h.setBlock(AT, SinguloBlocks.GUARDIAN_CORE.get());
        GuardianCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var boss = core.awaken(level);
        h.assertTrue(boss != null, "封印核の準備に失敗した");
        boss.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(core, core.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(core.awaken(level) == null, "読み込み待ちの番人がいるのにもう1体出た");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "warden_summon")
    public static void consoleWaitsForUnloadedWarden(GameTestHelper h) {
        var level = h.getLevel();
        vault(h, "final_lab");
        h.setBlock(AT, SinguloBlocks.SEAL_CONSOLE.get());
        SealConsoleBlockEntity seal = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var warden = seal.activate(level, null);
        h.assertTrue(warden != null, "封印コンソールの準備に失敗した");
        warden.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(seal, seal.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        h.assertTrue(seal.activateArchivist(level, null) == null, "読み込み待ちの守護機がいるのに最後の記録者が出た");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_notice")
    public static void bossDeathDoesNotLoadDistantCore(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var boss = h.spawn(io.github.genichimaruo.singulo.registry.SinguloEntities.ECHO_SENTINEL.get(), AT.above());
        PendingChunks.check(h, 276_000, pos -> {
            boss.awaken(pos);
            boss.skipEmerging();
            boss.kill(h.getLevel());
            h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                    "撃破通知が遠い封印核を読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty", batch = "saved_guardian_notice")
    public static void restoredBossNoticeUnlocksOnlyItsOwnVault(GameTestHelper h) {
        var level = h.getLevel();
        var vault = vault(h, "research_building");
        h.setBlock(AT, SinguloBlocks.GUARDIAN_CORE.get());
        GuardianCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var boss = core.awaken(level);
        h.assertTrue(boss != null, "番人を起こせない");
        var result = new PendingRuinFights.Notice(core.getBlockPos(), boss.getUUID(), PendingRuinFights.End.DEFEATED, null);
        var data = new PendingRuinFights();
        data.keep(result);
        data.keep(result);
        var registry = level.registryAccess();
        var saved = data.save(new CompoundTag(), registry);
        var invalid = result.save(registry);
        invalid.putString("end", "unknown");
        saved.getListOrEmpty("pending").add(invalid);
        var restored = PendingRuinFights.load(saved, registry);
        restored.deliverReady(level);
        h.assertTrue(!vault.isSealed() && core.activeBoss(level) == null, "再読込後に正しい撃破が届かない");
        vault.setSealed(true);
        restored.keep(result);
        restored.deliverReady(level);
        h.assertTrue(vault.isSealed(), "同じ撃破で次の保管庫を開いた");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "saved_console_notice")
    public static void abandonedFightRefundSurvivesReloadExactlyOnce(GameTestHelper h) {
        var level = h.getLevel();
        vault(h, "final_lab");
        h.setBlock(AT, SinguloBlocks.SEAL_CONSOLE.get());
        SealConsoleBlockEntity seal = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        var boss = seal.activateAwakened(level, null);
        h.assertTrue(boss != null, "覚醒戦を始められない");
        var item = SealConsoleBlockEntity.awakeningCore();
        var result = new PendingRuinFights.Notice(seal.getBlockPos(), boss.getUUID(), PendingRuinFights.End.ABANDONED, item);
        var data = new PendingRuinFights();
        data.keep(result);
        var registry = level.registryAccess();
        var restored = PendingRuinFights.load(data.save(new CompoundTag(), registry), registry);
        restored.deliverReady(level);
        restored.keep(result);
        restored.deliverReady(level);
        var drops = level.getEntitiesOfClass(ItemEntity.class, h.getBounds(), e -> e.getItem().is(item));
        h.assertTrue(!seal.bossAwake() && drops.size() == 1 && drops.getFirst().getItem().getCount() == 1,
                "離脱した覚醒戦の核が一度だけ返らない");
        h.succeed();
    }

    private static RuinCacheBlockEntity vault(GameTestHelper h, String ruin) {
        var at = AT.east(2);
        h.setBlock(at, SinguloBlocks.RUIN_CACHE.get().defaultBlockState().setValue(RuinCacheBlock.SEALED, true));
        TestScope.of(h).defer(() -> h.setBlock(at, Blocks.AIR));
        RuinCacheBlockEntity cache = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        cache.setRuin(ruin);
        return cache;
    }

    @GameTest(template = "empty", batch = "relay_summon")
    public static void relayForgetsRejectedGuard(GameTestHelper h) {
        var relay = relay(h);
        var level = h.getLevel();
        TestScope.cancelSpawn(h, HullRepairer.class, () -> h.assertFalse(relay.summon(level, null), "拒否された中ボスを召喚済みにした"));
        h.assertTrue(relay.guardId() == null && relay.summon(level, null), "出現しなかった中ボスの記録が残った");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "relay_summon")
    public static void missingGuardBlocksDirectResummon(GameTestHelper h) {
        var level = h.getLevel();
        var relay = relay(h);
        h.assertTrue(relay.summon(level, null), "初回の起動に失敗した");
        var id = relay.guardId();
        relay.guardAlive(level).remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        relay.tickGuard(level);
        h.assertTrue(!relay.summon(level, null) && id.equals(relay.guardId()), "読み込み待ちの中ボスを二重召喚した");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "relay_summon")
    public static void relaySummonCannotReenter(GameTestHelper h) {
        var level = h.getLevel();
        var relay = relay(h);
        TestScope.onFirstSpawn(h, HullRepairer.class, event -> relay.summon(level, null), () -> relay.summon(level, null));
        var guards = level.getEntitiesOfClass(HullRepairer.class, h.getBounds());
        h.assertTrue(guards.size() == 1 && guards.getFirst() == relay.guardAlive(level), "中継器から2体出た");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "relay_summon")
    public static void replacedRelayDoesNotLeaveAnOrphanedGuard(GameTestHelper h) {
        var level = h.getLevel();
        var relay = relay(h);
        TestScope.onFirstSpawn(h, HullRepairer.class, event -> h.setBlock(AT, Blocks.AIR),
                () -> h.assertFalse(relay.summon(level, null), "召喚中に中継器がなくなったのに成功した"));
        h.assertTrue(level.getEntitiesOfClass(HullRepairer.class, h.getBounds()).isEmpty(), "撤去した中継器の中ボスが残った");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "guardian_summon")
    public static void guardianCoreCannotSummonTwiceDuringSpawn(GameTestHelper h) {
        var level = h.getLevel();
        vault(h, "research_building");
        h.setBlock(AT, SinguloBlocks.GUARDIAN_CORE.get());
        GuardianCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        TestScope.onFirstSpawn(h, EchoSentinel.class, event -> core.awaken(level), () -> core.awaken(level));
        var guards = level.getEntitiesOfClass(EchoSentinel.class, h.getBounds());
        h.assertTrue(guards.size() == 1 && guards.getFirst() == core.activeBoss(level), "封印核から2体出た");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "warden_summon")
    public static void wardenAndArchivistCannotSpawnTogether(GameTestHelper h) {
        var level = h.getLevel();
        vault(h, "final_lab");
        h.setBlock(AT, SinguloBlocks.SEAL_CONSOLE.get());
        SealConsoleBlockEntity seal = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, AT);
        TestScope.onFirstSpawn(h, HorizonWarden.class, event -> seal.activateArchivist(level, null), () -> seal.activate(level, null));
        h.assertTrue(seal.activeWarden(level) != null && seal.activeArchivist(level) == null, "守護機と最後の記録者が同時に出た");
        h.succeed();
    }
}
