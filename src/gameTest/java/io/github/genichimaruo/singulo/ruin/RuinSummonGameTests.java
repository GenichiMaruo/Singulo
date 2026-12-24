package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RuinSummonGameTests {
    private static final BlockPos AT = new BlockPos(3, 1, 3);

    private static RuinRelayBlockEntity relay(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.RUIN_RELAY.get());
        TestScope.of(h).defer(() -> h.setBlock(AT, Blocks.AIR));
        RuinRelayBlockEntity relay = h.getBlockEntity(AT);
        relay.configure(RuinRelayBlockEntity.GUARDED, "hull_repairer");
        return relay;
    }

    private static RuinCacheBlockEntity vault(GameTestHelper h, String ruin) {
        var at = AT.east(2);
        h.setBlock(at, SinguloBlocks.RUIN_CACHE.get().defaultBlockState().setValue(RuinCacheBlock.SEALED, true));
        TestScope.of(h).defer(() -> h.setBlock(at, Blocks.AIR));
        RuinCacheBlockEntity cache = h.getBlockEntity(at);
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
        GuardianCoreBlockEntity core = h.getBlockEntity(AT);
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
        SealConsoleBlockEntity seal = h.getBlockEntity(AT);
        TestScope.onFirstSpawn(h, HorizonWarden.class, event -> seal.activateArchivist(level, null), () -> seal.activate(level, null));
        h.assertTrue(seal.activeWarden(level) != null && seal.activeArchivist(level) == null, "守護機と最後の記録者が同時に出た");
        h.succeed();
    }
}
