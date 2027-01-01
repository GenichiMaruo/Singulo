package io.github.genichimaruo.singulo.api.machine;

import io.github.genichimaruo.singulo.fabric.ThermoelectricGenerator;
import io.github.genichimaruo.singulo.fabric.ThermoelectricReport;
import io.github.genichimaruo.singulo.machine.MachineReport;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/** Isolated server lookup. Never retain providers across a chunk unload or a block replacement. */
public final class MachineReports {
    private MachineReports() {}

    @Nullable
    public static MachineReport.Source source(@Nullable BlockEntity block) {
        if (!(block instanceof ThermoelectricGenerator generator) || block.isRemoved()
                || !(block.getLevel() instanceof ServerLevel level)) return null;
        var pos = block.getBlockPos();
        if (!level.getServer().isSameThread() || !level.isLoaded(pos) || level.getBlockEntity(pos) != block) return null;
        return new ThermoelectricReport(generator);
    }

    public static Optional<MachineReport> read(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("MachineReports.read requires the server thread");
        if (!level.isLoaded(pos)) return Optional.empty();
        var provider = source(level.getBlockEntity(pos));
        return provider == null ? Optional.empty() : Optional.of(provider.report());
    }
}
