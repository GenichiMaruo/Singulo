package io.github.genichimaruo.singulo.reactor;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A real ticking fuse in the test mod. Zero is deliberately inert until the complete detonation path is ported. */
final class PlacedChargeFixtureEntity extends BlockEntity {
    static final int DEFAULT_SECONDS = 10, MAX_SECONDS = 300, IDLE = -1;
    private int seconds = DEFAULT_SECONDS, fuse = IDLE;
    private boolean powered;
    private UUID owner;

    PlacedChargeFixtureEntity(BlockPos pos, BlockState state) {
        super(PlacedChargeGameTestRegistration.TYPE, pos, state);
    }

    int fuse() {
        return fuse;
    }

    void capturePlacement(boolean signal, UUID placer) {
        powered = signal;
        owner = placer;
        setChanged();
    }

    void setSeconds(int value) {
        if (fuse == IDLE && level instanceof ServerLevel) {
            seconds = Math.clamp(value, 0, MAX_SECONDS);
            setChanged();
        }
    }

    void onSignal(boolean signal) {
        if (signal != powered && level instanceof ServerLevel) {
            powered = signal;
            setChanged();
            if (signal && fuse == IDLE) {
                changeFuse(seconds * 20);
            }
        }
    }

    void disarm() {
        if (fuse != IDLE && level instanceof ServerLevel) {
            changeFuse(IDLE);
        }
    }

    private void changeFuse(int next) {
        fuse = next;
        setChanged();
        level.setBlock(worldPosition, getBlockState().setValue(PlacedChargeFixtureBlock.LIT, next != IDLE), Block.UPDATE_ALL);
    }

    static void tick(Level level, BlockPos pos, BlockState state, PlacedChargeFixtureEntity charge) {
        if (charge.fuse > 0) {
            charge.fuse--;
            charge.setChanged();
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("seconds", seconds);
        tag.putInt("fuse", fuse);
        tag.putBoolean("powered", powered);
        if (owner != null) tag.putUUID("owner", owner);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        seconds = tag.contains("seconds") ? Math.clamp(tag.getInt("seconds"), 0, MAX_SECONDS) : DEFAULT_SECONDS;
        fuse = tag.contains("fuse") ? Math.clamp(tag.getInt("fuse"), IDLE, MAX_SECONDS * 20) : IDLE;
        powered = tag.getBoolean("powered");
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
}
