package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.api.machine.MachineReports;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.machine.MachineReport;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;

/** The single-generator subset of the v0.30.1 loaded-chunk scan. Never commit a partial total. */
final class FactoryMonitor {
    static final int BASE_RANGE = 16, RACK_RANGE = 8, MAX_RACKS = 4, RACK_REACH = 2;

    private FactoryMonitor() {}

    private static int racks(ServerLevel level, BlockPos monitor) {
        var rack = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("server_rack")).orElseThrow();
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(monitor.offset(-RACK_REACH, -RACK_REACH, -RACK_REACH),
                monitor.offset(RACK_REACH, RACK_REACH, RACK_REACH))) {
            if (level.isLoaded(p) && level.getBlockState(p).is(rack) && ++n >= MAX_RACKS) break;
        }
        return n;
    }

    static Optional<FactoryMonitorBlockEntity.Sample> sample(ServerLevel level, BlockPos monitor) {
        int range = BASE_RANGE + racks(level, monitor) * RACK_RANGE;
        MachineReport report = null;
        for (int cx = (monitor.getX() - range) >> 4; cx <= (monitor.getX() + range) >> 4; cx++) {
            for (int cz = (monitor.getZ() - range) >> 4; cz <= (monitor.getZ() + range) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (var be : chunk.getBlockEntities().values()) {
                    var p = be.getBlockPos();
                    if (Math.abs(p.getX() - monitor.getX()) > range || Math.abs(p.getY() - monitor.getY()) > range
                            || Math.abs(p.getZ() - monitor.getZ()) > range || be instanceof FactoryMonitorBlockEntity) continue;
                    if (BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).getNamespace().equals("minecraft")) continue;
                    // Any unknown machine or second source requires aggregation beyond this adapter.
                    var source = MachineReports.source(be);
                    if (source == null || report != null) return Optional.empty();
                    report = source.report();
                }
            }
        }
        if (report == null) return Optional.empty();
        return Optional.of(new FactoryMonitorBlockEntity.Sample(report.produce(), report.consume(), report.energy(),
                report.capacity(), report.state().stalled() ? 1 : 0, 0));
    }
}
