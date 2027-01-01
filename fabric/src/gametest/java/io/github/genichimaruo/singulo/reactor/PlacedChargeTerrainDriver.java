package io.github.genichimaruo.singulo.reactor;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Test-only analogue of the separate black hole that owns the placed charge's terrain phases. */
final class PlacedChargeTerrainDriver extends Entity {
    private Set<BlockPos> cells = Set.of();
    private BlockPos source;
    private int pellets;
    private PlacedChargeTerrain.Phase phase = PlacedChargeTerrain.Phase.SWALLOW;
    private PlacedChargeTerrain.TerrainScan scan;
    private PlacedChargeTerrain.Wave wave;

    PlacedChargeTerrainDriver(EntityType<? extends PlacedChargeTerrainDriver> type, Level level) {
        super(type, level);
    }

    void configure(BlockPos origin, int count, Set<BlockPos> allowed) {
        source = origin.immutable();
        pellets = count;
        cells = Set.copyOf(allowed);
        var center = source.getCenter();
        setPos(center.x, center.y, center.z);
    }

    private boolean permits(BlockPos pos) {
        return !pos.equals(source) && cells.contains(pos);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel server)) return;
        if (source == null || cells.isEmpty()) {
            discard();
            return;
        }
        long deadline = System.nanoTime() + 1_000_000L;
        if (wave == null) {
            if (scan == null) scan = new PlacedChargeTerrain.TerrainScan(server, source.getCenter(), pellets, phase, this::permits);
            if (!scan.advance(256, deadline)) return;
            wave = new PlacedChargeTerrain.Wave(server, scan.result(), pellets, phase);
            scan = null;
            return;
        }
        if (!wave.advance(this::permits, deadline)) return;
        wave = null;
        if (phase == PlacedChargeTerrain.Phase.SWALLOW) phase = PlacedChargeTerrain.Phase.FINAL_WAVE;
        else discard();
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
}
