package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.storage.ItemOutlet;
import io.github.genichimaruo.singulo.pipe.FluidOutlet;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.AdjacentPositions;
import io.github.genichimaruo.singulo.energy.AdjacentEnergy;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import io.github.genichimaruo.singulo.compat.Capabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;

/**
 * マルチブロック搬入出ポート。つないだパイプやケーブルはコントローラへ届き（搬入）、コントローラの出力
 * （できたアイテム・液体と、発電機の電力）は隣のブロックへ自動で押し出す（搬出）。
 * 隣が同じ構造物の部品やほかのポートなら押し出さない（行ったり来たりしないように）。
 */
public class MultiblockPortBlockEntity extends PortBlockEntity {
    /** アイテムを押し出す間隔（tick）。液体と電力は毎 tick。 */
    static final int ITEM_INTERVAL = 8;
    private static final Direction[] SIDES = Direction.values();
    @Nullable private AdjacentPositions ejectTargets;

    public MultiblockPortBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.MULTIBLOCK_PORT.get(), pos, state);
    }

    /** コントローラが押し出させてよい出力（できたアイテム・液体）。入力や触媒は含めない。 */
    public interface Outputs {
        @Nullable
        default IItemHandler ejectItems() {
            return null;
        }

        @Nullable
        default IFluidHandler ejectFluids() {
            return null;
        }

        /** ポートごとに入出力を決められる装置は、このポートから押し出してよい物を返す。 */
        @Nullable
        default IItemHandler ejectItems(BlockPos port) {
            return ejectItems();
        }

        @Nullable
        default IFluidHandler ejectFluids(BlockPos port) {
            return ejectFluids();
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MultiblockPortBlockEntity port) {
        BlockEntity owner = port.controllerEntity();
        if (owner == null) return;
        BlockPos controller = owner.getBlockPos();
        IEnergyStorage energy = port.delegate(owner, Capabilities.EnergyStorage.BLOCK);
        boolean slow = (level.getGameTime() + pos.asLong()) % ITEM_INTERVAL == 0;
        Outputs outputs = owner instanceof Outputs o ? o : null;
        IItemHandler items = slow && outputs != null ? outputs.ejectItems(pos) : null;
        IFluidHandler fluids = outputs == null ? null : outputs.ejectFluids(pos);
        if (fluids != null && !hasStoredFluid(fluids)) fluids = null;
        if (!hasPower(energy) && items == null && fluids == null) {
            return;
        }
        if (port.ejectTargets == null) port.ejectTargets = new AdjacentPositions(pos);
        for (Direction dir : SIDES) {
            if (port.isRemoved() || owner.isRemoved()) return;
            BlockPos target = port.ejectTargets.at(dir);
            if (target.equals(controller)) continue;
            Direction from = dir.getOpposite();
            if (hasPower(energy)) {
                var receiver = AdjacentEnergy.Receiver.at(destination(level, target, controller), from);
                if (receiver != null) port.pushEnergy(owner, energy, receiver);
            }
            if (items != null && !port.isRemoved() && !owner.isRemoved()) {
                pushItems(level, target, items, destination(level, target, from, controller, Capabilities.ItemHandler.BLOCK));
            }
            if (fluids != null) {
                pushFluids(fluids, () -> port.isRemoved() || owner.isRemoved() ? null :
                        destination(level, target, from, controller, Capabilities.FluidHandler.BLOCK));
            }
        }
    }

    /** 自分の部品への逆流を防ぐ。別の構造物のポートには送れる。転送中の交換に備え、次の種類を送る前に取り直す。 */
    @Nullable
    private static LoadedChunks.Target destination(Level level, BlockPos target, BlockPos controller) {
        var block = LoadedChunks.target(level, target);
        if (block == null) return null;
        if (block.state().getBlock() instanceof MultiblockPart
                && !(block.entity() instanceof PortBlockEntity other && other.controllerPos() != null && !other.controllerPos().equals(controller))) {
            return null;
        }
        return block;
    }

    @Nullable
    private static <T> T destination(Level level, BlockPos target, Direction from, BlockPos controller, net.minecraftforge.common.capabilities.Capability<T> type) {
        var block = destination(level, target, controller);
        return block == null ? null : block.capability(type, from);
    }

    /** 正面や充電枠と同じ上限・残量を使う蓄電器では、送り元に送電を任せる。 */
    public interface EnergyOutput extends IEnergyStorage {
        /** 今の tick で送り出せる残量がなければ、受け手を探さない。 */
        default boolean hasOutput() { return true; }

        void pushTo(IEnergyStorage target);
    }

    private static boolean hasPower(@Nullable IEnergyStorage energy) {
        return energy != null && energy.canExtract() && (!(energy instanceof EnergyOutput output) || output.hasOutput());
    }

    private boolean linked(BlockEntity owner) {
        return !isRemoved() && !owner.isRemoved() && owner.getBlockPos().equals(controllerPos());
    }

    private void pushEnergy(BlockEntity owner, IEnergyStorage source, AdjacentEnergy.Receiver dest) {
        if (!dest.canReceive() || !linked(owner)) return;
        if (source instanceof EnergyOutput output) {
            output.pushTo(dest.storage());
            return;
        }
        int offer = source.extractEnergy(Integer.MAX_VALUE, true);
        if (offer > 0 && linked(owner) && dest.connected()) {
            int taken = dest.storage().receiveEnergy(offer, false);
            if (taken > 0) source.extractEnergy(taken, false);
        }
    }

    private static void pushItems(Level level, BlockPos target, IItemHandler source, @Nullable IItemHandler handler) {
        if (handler == null) return;
        var dest = ItemOutlet.Target.at(level, target, handler);
        for (int slot = 0; slot < source.getSlots(); slot++) {
            ItemStack offer = source.extractItem(slot, 64, true);
            if (offer.isEmpty()) {
                continue;
            }
            if (source instanceof ItemOutlet outlet) {
                outlet.deliver(slot, offer, dest);
                continue;
            }
            ItemStack rest = dest.insert(offer);
            int moved = offer.getCount() - rest.getCount();
            if (moved > 0) {
                source.extractItem(slot, moved, false);
            }
        }
    }

    private static boolean hasStoredFluid(IFluidHandler source) {
        for (int tank = 0; tank < source.getTanks(); tank++) {
            if (!source.getFluidInTank(tank).isEmpty()) return true;
        }
        return false;
    }

    public static void pushFluids(Level level, BlockPos target, Direction from, IFluidHandler source) {
        pushFluids(source, () -> LoadedChunks.capability(level, target, Capabilities.FluidHandler.BLOCK, from));
    }

    private static void pushFluids(IFluidHandler source, Supplier<IFluidHandler> target) {
        if (source instanceof FluidOutlet outlet) {
            outlet.pushEachTo(target);
            return;
        }
        for (int tank = 0; tank < source.getTanks(); tank++) {
            FluidStack fluid = source.getFluidInTank(tank);
            if (fluid.isEmpty()) continue;
            var dest = target.get();
            if (dest == null) return;
            if (!io.github.genichimaruo.singulo.pipe.PipeFluidFilter.accepts(dest, fluid)) continue;
            FluidStack offer = source.drain(io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(fluid, Integer.MAX_VALUE), IFluidHandler.FluidAction.SIMULATE);
            if (offer.isEmpty()) continue;
            int moved = dest.fill(offer, IFluidHandler.FluidAction.EXECUTE);
            if (moved > 0) {
                source.drain(io.github.genichimaruo.singulo.compat.Legacy.copyWithAmount(offer, moved), IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }
}
