package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.multiblock.MultiblockPortBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class PortLifetimeGameTests {
    private static final BlockPos AT = new BlockPos(3, 1, 3);

    @GameTest(template = "empty")
    public static void removedPortNoLongerReachesItsController(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        h.setBlock(AT.west(), SinguloBlocks.SMES_CELL.get());
        MultiblockPortBlockEntity port = h.getBlockEntity(AT);
        SmesCellBlockEntity cell = h.getBlockEntity(AT.west());
        port.link(cell.getBlockPos());
        var view = port.energyProxy();
        h.assertTrue(view.receiveEnergy(10, false) == 10, "接続中のポートが受電できない");
        h.setBlock(AT, Blocks.AIR);
        h.assertTrue(port.isRemoved() && !view.canReceive() && view.receiveEnergy(10, false) == 0
                && view.extractEnergy(10, false) == 0 && cell.energy().getEnergyStored() == 10,
                "撤去済みのポートから接続先の蓄電池を操作できた");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void portStoresAnImmutableControllerPosition(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        MultiblockPortBlockEntity port = h.getBlockEntity(AT);
        var original = port.getBlockPos().west();
        var position = original.mutable();
        port.link(position);
        position.move(Direction.SOUTH);
        h.assertTrue(original.equals(port.controllerPos()), "探索に使った座標と一緒にポートの接続先が動いた");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void portsNeverDelegateInACircle(GameTestHelper h) {
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        h.setBlock(AT.east(), SinguloBlocks.MULTIBLOCK_PORT.get());
        MultiblockPortBlockEntity a = h.getBlockEntity(AT), b = h.getBlockEntity(AT.east());
        a.link(b.getBlockPos());
        b.link(a.getBlockPos());
        try {
            h.assertTrue(a.delegate(Capabilities.EnergyStorage.BLOCK) == null && b.delegate(Capabilities.ItemHandler.BLOCK) == null,
                    "別のポートへ循環する接続をそのまま返した");
        } finally {
            a.link(null);
            b.link(null);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void portIgnoresPendingController(GameTestHelper h) throws ReflectiveOperationException {
        h.setBlock(AT, SinguloBlocks.MULTIBLOCK_PORT.get());
        MultiblockPortBlockEntity port = h.getBlockEntity(AT);
        var level = h.getLevel();
        PendingChunks.check(h, 90_000, pos -> {
            port.link(pos);
            try {
                h.assertFalse(port.energyProxy().canReceive(), "未読込のコントローラを操作できた");
                MultiblockPortBlockEntity.serverTick(level, port.getBlockPos(), port.getBlockState(), port);
                h.assertTrue(level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null,
                        "生成中のコントローラをポートが読み込んだ");
            } finally {
                port.link(null);
            }
        });
        h.succeed();
    }

}
