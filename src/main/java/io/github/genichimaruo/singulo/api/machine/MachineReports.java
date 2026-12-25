package io.github.genichimaruo.singulo.api.machine;

import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;

/** Machine diagnostics shared by factory monitors, HUD integrations and android processing cards. */
public final class MachineReports {
    private MachineReports() {}

    /** Unsided capability. Providers may be queried on either side; report data is read on the server. */
    public static final Capability<MachineReport.Source> CAPABILITY =
            CapabilityManager.get(new CapabilityToken<>() {});

    @Nullable public static MachineReport.Source source(@Nullable BlockEntity block) {
        if (block == null || block.isRemoved()) return null;
        if (block instanceof MachineReport.Source source) return source;
        return block.getCapability(CAPABILITY).orElse(null);
    }

    /** Read a report at the machine itself. The position must already be loaded. */
    public static Optional<MachineReport> read(ServerLevel level, BlockPos pos) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("MachineReports.read requires the server thread");
        var provider = source(LoadedChunks.blockEntity(level, pos));
        return provider == null ? Optional.empty() : Optional.of(provider.report());
    }
}
