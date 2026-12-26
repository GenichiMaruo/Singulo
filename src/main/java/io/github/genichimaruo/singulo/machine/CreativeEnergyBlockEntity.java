package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.energy.AdjacentEnergy;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;

/**
 * クリエイティブ電源（クリエイティブ専用）。電力が尽きない。毎tick、隣の6面へ受け取れるだけ送り（mod のケーブルや装置へは
 * int の上限を超えて、ほかの mod の装置へは1面あたり int まで）、
 * ケーブルや装置から取り出すこともできる。検証用。
 */
public class CreativeEnergyBlockEntity extends BlockEntity implements AbstractMachineBlock.MenuOpener {
    private static final Direction[] FACES = Direction.values();
    private final AdjacentEnergy neighbors = new AdjacentEnergy();
    private final io.github.genichimaruo.singulo.energy.LongEnergyStorage infinite = new io.github.genichimaruo.singulo.energy.LongEnergyStorage() {
        @Override
        public long receiveLong(long amount, boolean simulate) { return isRemoved() ? 0 : Math.max(0, amount); }

        @Override
        public long extractLong(long amount, boolean simulate) { return isRemoved() ? 0 : Math.max(0, amount); }

        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            return (int) receiveLong(amount, simulate);     // 何でも飲み込む（捨てる）
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return (int) extractLong(amount, simulate);
        }

        @Override
        public int getEnergyStored() {
            return Integer.MAX_VALUE;
        }

        @Override
        public int getMaxEnergyStored() {
            return Integer.MAX_VALUE;
        }

        @Override
        public boolean canExtract() {
            return !isRemoved();
        }

        @Override
        public boolean canReceive() {
            return false;
        }
    };

    public CreativeEnergyBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.CREATIVE_ENERGY.get(), pos, state);
    }

    public IEnergyStorage energy() {
        return infinite;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CreativeEnergyBlockEntity be) {
        if (be.isRemoved()) return;
        for (Direction dir : FACES) {
            var target = be.neighbors.receiver(level, pos, dir);
            if (target != null && target.canReceive() && !be.isRemoved()) {
                io.github.genichimaruo.singulo.energy.LongEnergyStorage.receive(target.storage(), Long.MAX_VALUE / 4, false);
            }
        }
    }

    @Override
    public void openMenu(ServerPlayer player) {
        player.displayClientMessage(Component.translatable("tooltip.singulo.creative_energy.hint"), true);
    }
}
