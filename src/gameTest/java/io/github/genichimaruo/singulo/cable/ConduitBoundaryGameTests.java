package io.github.genichimaruo.singulo.cable;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.function.IntSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ConduitBoundaryGameTests {
    /** 送受信は同じチャンク。間の3本だけが東隣を通る。 */
    private static void cross(GameTestHelper h, boolean fluid, boolean built) {
        var level = h.getLevel();
        var start = new BlockPos(3, 2, 3);
        var pos = start.east(15 - (h.absolutePos(start).getX() & 15));
        var origin = h.absolutePos(pos);
        h.assertTrue(h.getBounds().contains(origin.getCenter()) && h.getBounds().contains(origin.east().south(2).getCenter()),
                "接続が検査用の範囲を外れている");
        var line = fluid ? SinguloBlocks.FLUID_PIPE.get() : SinguloBlocks.SUPERCONDUCTING_CABLE.get();
        h.setBlock(pos, line);
        for (int z = 0; z <= 2; z++) h.setBlock(pos.east().south(z), line);
        h.setBlock(pos.south(2), fluid ? SinguloBlocks.CREATIVE_FLUID_TRASH.get().defaultBlockState()
                : SinguloBlocks.SMES_MODULE.get().defaultBlockState().setValue(AbstractMachineBlock.FACING, Direction.SOUTH));
        IntSupplier offer;
        if (fluid) {
            var inlet = level.getCapability(Capabilities.FluidHandler.BLOCK, origin, Direction.WEST);
            offer = () -> inlet.fill(new FluidStack(Fluids.WATER, 16), FluidAction.SIMULATE);
        } else {
            var inlet = level.getCapability(Capabilities.EnergyStorage.BLOCK, origin, Direction.WEST);
            offer = () -> inlet.receiveEnergy(16, true);
        }
        if (built) h.assertTrue(offer.getAsInt() == 16, "初期経路がつながっていない");

        outside(h, origin, () -> h.assertTrue(offer.getAsInt() == 0, "読み取り範囲から外れた中継部分を使い続けた"));
        h.assertTrue(offer.getAsInt() == 16, "読み取り範囲に戻った中継部分が再接続されない");
        if (!fluid && built) {
            var inlet = level.getCapability(Capabilities.EnergyStorage.BLOCK, origin, Direction.WEST);
            h.assertTrue(inlet.receiveEnergy(1_000_000, false) == 1_000_000, "導線の容量を使い切れない");
            outside(h, origin, () -> {});
            h.assertTrue(inlet.receiveEnergy(1, false) == 0, "要求が一瞬外れただけで同じ tick に容量が補充された");
        }
        h.succeed();
    }

    private static void outside(GameTestHelper h, BlockPos origin, Runnable whileOutside) {
        var level = h.getLevel();
        var source = level.getChunkSource();
        // このテスト専用のバッチで、同一 tick の間だけ隣のチャンクを読み取り範囲から外す。
        var key = ChunkPos.asLong(origin.east());
        var holder = source.chunkMap.getVisibleChunkIfPresent(key);
        int before = holder.getTicketLevel(), outside = ChunkLevel.byStatus(FullChunkStatus.FULL) + 1;
        try {
            holder.setTicketLevel(outside);
            EventHooks.fireChunkTicketLevelUpdated(level, key, before, outside, holder);
            h.assertFalse(level.isLoaded(origin.east()), "中継部分を読み取り範囲から外せない");
            whileOutside.run();
        } finally {
            holder.setTicketLevel(before);
            EventHooks.fireChunkTicketLevelUpdated(level, key, outside, before, holder);
        }
    }

    @GameTest(template = "forge", batch = "cable_ticket_exit")
    public static void cableStopsAtInaccessibleMiddleChunk(GameTestHelper h) {
        cross(h, false, true);
    }

    @GameTest(template = "forge", batch = "cable_ticket_entry")
    public static void cableReconnectsToResidentMiddleChunk(GameTestHelper h) {
        cross(h, false, false);
    }

    @GameTest(template = "forge", batch = "pipe_ticket_exit")
    public static void pipeStopsAtInaccessibleMiddleChunk(GameTestHelper h) {
        cross(h, true, true);
    }

    @GameTest(template = "forge", batch = "pipe_ticket_entry")
    public static void pipeReconnectsToResidentMiddleChunk(GameTestHelper h) {
        cross(h, true, false);
    }
}
