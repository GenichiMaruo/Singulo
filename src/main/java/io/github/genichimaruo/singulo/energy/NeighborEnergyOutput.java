package io.github.genichimaruo.singulo.energy;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import io.github.genichimaruo.singulo.pipe.FluidPumpBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** One generator export pass, including all of its ports. Pumps receive the remaining power last. */
public final class NeighborEnergyOutput {
    private static final Direction[] FACES = Direction.values();
    private final Level level;
    private final LongSupplier available;
    private final LongConsumer spend;
    private List<AdjacentEnergy.Receiver> pumps;

    public NeighborEnergyOutput(Level level, LongSupplier available, LongConsumer spend) {
        this.level = level;
        this.available = available;
        this.spend = spend;
    }

    public void pushFrom(BlockPos pos, Predicate<BlockPos> acceptsPosition) {
        for (Direction face : FACES) {
            long offer = available.getAsLong();
            if (offer <= 0) return;
            BlockPos targetPos = pos.relative(face);
            var block = LoadedChunks.target(level, targetPos);
            if (block == null || !acceptsPosition.test(targetPos)) continue;
            var target = AdjacentEnergy.Receiver.at(block, face.getOpposite());
            if (target == null) continue;
            if (target.storage() instanceof FluidPumpBlockEntity.PowerInput) {
                if (pumps == null) pumps = new ArrayList<>();
                pumps.add(target);
            } else {
                // 窓口の取得中に送り手が撤去されることがある。
                send(target, Math.min(offer, available.getAsLong()));
            }
        }
    }

    public void sendSurplusToPumps() {
        if (pumps == null) return;
        for (var pump : pumps) {
            long offer = available.getAsLong();
            if (offer <= 0) return;
            send(pump, offer);
        }
    }

    private void send(AdjacentEnergy.Receiver target, long offer) {
        if (offer <= 0 || !target.connected()) return;
        try (var tx = Transaction.openRoot()) {
            long sent = LongEnergyHandler.insert(target.storage(), offer, tx);
            if (sent <= 0 || sent > offer || !target.connected() || sent > available.getAsLong()) return;
            spend.accept(sent);
            tx.commit();
        }
    }
}
