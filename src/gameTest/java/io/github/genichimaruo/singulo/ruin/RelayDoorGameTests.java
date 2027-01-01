package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RelayDoorGameTests {
    private static final BlockPos RELAY = new BlockPos(3, 1, 2);

    /** 起動済みの中継器（検査が終わったら取り除く。残すと、近くで続けて走る前室の検査が、施設の中継器として数えてしまう）。 */
    private static RuinRelayBlockEntity active(GameTestHelper h, int distance) throws Exception {
        h.setBlock(RELAY, SinguloBlocks.RUIN_RELAY.get().defaultBlockState().setValue(RuinRelayBlock.ACTIVE, true));
        TestScope.of(h).defer(() -> h.setBlock(RELAY, Blocks.AIR));
        RuinRelayBlockEntity relay = h.getBlockEntity(RELAY);
        relay.loadWithComponents(TagParser.parseTag("{stations:[[0,0,0]],door:[0,0," + distance + "],active:1b}"),
                h.getLevel().registryAccess());
        return relay;
    }

    @GameTest(template = "empty", batch = "wired_door_unloaded")
    public static void relayDefersUnloadedDoor(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var relay = active(h, 61_000);
        var door = relay.getBlockPos().south(61_000);
        h.assertFalse(level.isLoaded(door), "検査前から隔壁のチャンクが読み込まれている");
        relay.openBulkheads(level);
        h.assertTrue(!level.isLoaded(door) && !relay.saveWithoutMetadata(level.registryAccess()).getBoolean("bulkheads_open"),
                "隔壁を開けるために読み込んだか、未読込の隔壁を開放済みにした");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "wired_door_retry", timeoutTicks = 125)
    public static void wiredRelayResumesDoorAndStopsPolling(GameTestHelper h) throws Exception {
        var relay = active(h, 3);
        var door = RELAY.south(3);
        h.setBlock(door, SinguloBlocks.BULKHEAD.get().defaultBlockState().setValue(BulkheadBlock.WIRED, true));
        h.runAfterDelay(105, () -> {
            h.assertTrue(h.getBlockState(door).getValue(BulkheadBlock.OPEN)
                    && relay.saveWithoutMetadata(h.getLevel().registryAccess()).getBoolean("bulkheads_open"),
                    "起動済みの中継器が後から読めた隔壁を開け直さない");
            h.succeed();
        });
    }
}
