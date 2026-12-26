package io.github.genichimaruo.singulo.pipe;

import io.github.genichimaruo.singulo.compat.TransactionalFluidTank;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/** 自動排出用。排出するタンク自身が受け入れの終わりまで中身を確保する。 */
public interface FluidOutlet extends IFluidHandler {
    void pushTo(IFluidHandler dest);

    /** 複数のタンクを排出するときは、受け入れ処理による隣の交換に備え、1本ごとに取り直す。 */
    default void pushEachTo(Supplier<IFluidHandler> target) {
        var dest = target.get();
        if (dest != null) pushTo(dest);
    }

    /** 同じタンクを見ている別の面・ポートからも、受け渡し中の液体を取り出せない。 */
    class Tank extends TransactionalFluidTank implements FluidOutlet {
        private boolean sending;

        public Tank(int capacity) {
            super(capacity);
        }

        public Tank(int capacity, Predicate<FluidStack> validator) {
            super(capacity, validator);
        }

        @Override
        public FluidStack drain(int amount, FluidAction action) {
            return sending ? FluidStack.EMPTY : super.drain(amount, action);
        }

        @Override
        public int extract(int index, FluidResource resource, int amount, TransactionContext tx) {
            return sending ? 0 : super.extract(index, resource, amount, tx);
        }

        @Override
        public void pushTo(IFluidHandler dest) {
            if (sending || isEmpty() || dest == this) return;
            sending = true;
            try {
                if (!PipeFluidFilter.accepts(dest, getFluid())) return;
                int offered = getFluidAmount();
                int moved = Math.clamp(dest.fill(getFluid().copy(), FluidAction.EXECUTE), 0, offered);
                if (moved > 0) super.drain(moved, FluidAction.EXECUTE);
            } finally {
                sending = false;
            }
        }
    }
}
