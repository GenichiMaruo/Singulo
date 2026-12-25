package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PortLinksGameTests {
    private static final BlockPos AT = new BlockPos(3, 2, 3);

    @GameTest(setupTicks = 20, template = "empty")
    public static void earlierControllerCannotUnlinkNewOwner(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        var level = h.getLevel();
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var pos = port.getBlockPos();
        var oldOwner = new PortLinks();
        var newOwner = new PortLinks();
        oldOwner.update(level, pos.west(), List.of(pos));
        newOwner.update(level, pos.east(), List.of(pos));
        oldOwner.onRemoved(level);
        h.assertTrue(pos.east().equals(port.controllerPos()), "古いコントローラの撤去で新しい接続が切れた");
        oldOwner.update(level, pos.west(), List.of());
        h.assertTrue(pos.east().equals(port.controllerPos()), "古いコントローラの再判定で新しい接続が切れた");
        newOwner.onRemoved(level);
        h.assertTrue(port.controllerPos() == null, "現在のコントローラを撤去しても接続が残った");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void portLinksKeepCoordinatesIndependentOfScanCursor(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        var level = h.getLevel();
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        var pos = port.getBlockPos();
        var cursor = pos.mutable();
        var links = new PortLinks();
        links.update(level, pos.north(), List.of(cursor));
        cursor.move(Direction.EAST);
        h.assertTrue(links.ports().get(0).equals(pos), "走査を続けるとつないだポートの位置が変わった");
        links.onRemoved(level);
        h.assertTrue(port.controllerPos() == null, "探索用の座標が動くと外せない");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void portLinksSkipPendingChunksAndRelinkWhenReady(GameTestHelper h) throws ReflectiveOperationException {
        var level = h.getLevel();
        var links = new PortLinks();
        var owner = h.absolutePos(AT.north());
        PendingChunks.check(h, 94_000, p -> {
            links.update(level, owner, List.of(p));
            links.update(level, owner, List.of(p));
            links.onRemoved(level);
            h.assertTrue(level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null,
                    "ポートの取り付けや取り外しがチャンクを生成した");
        });
        var pos = h.absolutePos(AT);
        links.update(level, owner, List.of(pos));
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        links.update(level, owner, List.of(pos));
        MultiblockPortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, AT);
        h.assertTrue(owner.equals(port.controllerPos()), "同じ位置の新しいポートがつながらない");
        h.succeed();
    }
}
