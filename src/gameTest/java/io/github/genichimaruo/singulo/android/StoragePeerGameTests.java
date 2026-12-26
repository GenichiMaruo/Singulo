package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.work.StorageAccess;
import io.github.genichimaruo.singulo.multiblock.PortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class StoragePeerGameTests {
    private static final BlockPos POS = new BlockPos(2, 3, 3);
    private static final BlockPos PEER = POS.east();

    private static void onPeer(GameTestHelper h, Consumer<PlayerInteractEvent.RightClickBlock> action) {
        Consumer<PlayerInteractEvent.RightClickBlock> listener = event -> {
            if (event.getLevel() == h.getLevel() && event.getPos().equals(h.absolutePos(PEER))) action.accept(event);
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        TestScope.of(h).defer(() -> MinecraftForge.EVENT_BUS.unregister(listener));
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void secondHalfCannotReplaceAnApprovedChest(GameTestHelper h) {
        var level = h.getLevel();
        var left = h.absolutePos(POS);
        h.setBlock(POS, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.LEFT));
        h.setBlock(PEER, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.TYPE, ChestType.RIGHT));
        var initial = level.getBlockEntity(left);
        onPeer(h, event -> level.setBlockEntity(new ChestBlockEntity(left, level.getBlockState(left))));
        boolean allowed = StorageAccess.allowed(level, left, io.github.genichimaruo.singulo.test.harness.TestFixtures.survivalPlayer(h));
        h.assertTrue(level.getBlockEntity(left) != initial, "反対側の確認に進まなかった");
        h.assertFalse(allowed, "反対側を確認中に交換されたチェストを開けられた");
        h.succeed();
    }

    private static PortBlockEntity port(GameTestHelper h) {
        h.setBlock(POS, SinguloBlocks.MULTIBLOCK_PORT.get());
        h.setBlock(PEER, SinguloBlocks.JET_FORGE_CORE.get());
        PortBlockEntity port = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, POS);
        port.link(h.absolutePos(PEER));
        return port;
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void checkingControllerCannotRedirectAPort(GameTestHelper h) {
        var port = port(h);
        var to = h.absolutePos(POS.west());
        onPeer(h, event -> port.link(to));
        boolean allowed = StorageAccess.allowed(h.getLevel(), port.getBlockPos(), io.github.genichimaruo.singulo.test.harness.TestFixtures.survivalPlayer(h));
        h.assertTrue(to.equals(port.controllerPos()), "コントローラーの確認に進まなかった");
        h.assertFalse(allowed, "確認中につなぎ替えたポートから接続先を操作できた");
        h.succeed();
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void programCannotBypassControllerViaPort(GameTestHelper h) {
        var port = port(h);
        var worker = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel());
        worker.makeGuard(new UUID(15, 363), h.absolutePos(POS.south()), RuinAndroid.MODE_GUARD, 20);
        worker.moveTo(h.absolutePos(POS.south()).getCenter());
        onPeer(h, event -> event.setCanceled(true));
        h.assertFalse(worker.program.mayAccessStorage(h.getLevel(), port.getBlockPos()), "コントローラーを経由する許可を確認しなかった");
        h.succeed();
    }
}
