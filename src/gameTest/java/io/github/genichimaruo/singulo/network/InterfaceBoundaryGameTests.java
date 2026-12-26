package io.github.genichimaruo.singulo.network;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.BlockEntityMenu;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class InterfaceBoundaryGameTests {
    @GameTest(template = "empty")
    public static void distantMonitorRequestsDoNotReadTheTarget(GameTestHelper h) throws ReflectiveOperationException {
        var player = TestScope.player(h);
        PendingChunks.check(h, 170_000, p -> {
            MonitorRequestPayload.send(player, p, false);
            h.assertTrue(h.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "範囲外の工場モニターへの要求でチャンクを読み込んだ");
        });
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void menuCannotBindToAPendingBlock(GameTestHelper h) throws ReflectiveOperationException {
        var player = TestScope.player(h);
        PendingChunks.check(h, 172_000, p -> {
            var menu = new BlockEntityMenu(null, 1, player.getInventory(), p) {
                @Override
                public ItemStack quickMoveStack(Player user, int slot) {
                    return ItemStack.EMPTY;
                }
            };
            h.assertTrue(!menu.stillValid(player)
                    && h.getLevel().getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "メニューが準備中のブロックを読み込んだ");
        });
        h.succeed();
    }
}
