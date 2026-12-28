package io.github.genichimaruo.singulo.platform.capabilities;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;

/**
 * Carry a Fabric transaction through the simulation-based machine APIs.
 * Roll back in reverse mutation order, including all committed children.
 * Dirty flags and neighbor updates run only after the outermost commit.
 */
public final class TransferScope {
    private static final ThreadLocal<TransactionContext> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<IdentityHashMap<TransactionContext, Changes>> LOG =
            ThreadLocal.withInitial(IdentityHashMap::new);

    private TransferScope() {}

    public static boolean active() { return ACTIVE.get() != null; }

    /** Fabric disallows opening either a nested or a new outer transaction in close callbacks. */
    public static boolean closing() {
        var phase = Transaction.getLifecycle();
        return phase == Transaction.Lifecycle.CLOSING || phase == Transaction.Lifecycle.OUTER_CLOSING;
    }

    public static <T> T with(TransactionContext transaction, Supplier<T> operation) {
        var parent = ACTIVE.get();
        ACTIVE.set(transaction);
        try {
            return operation.get();
        } finally {
            if (parent == null) ACTIVE.remove();
            else ACTIVE.set(parent);
        }
    }

    /**
     * A route can touch a supplier or an intermediate pump before finding that its
     * destination is full. Restore every participant when no transfer completed.
     */
    static long move(TransactionContext parent, long max, LongSupplier operation) {
        try (var child = parent.openNested()) {
            long moved = with(child, operation::getAsLong);
            if (moved <= 0 || moved > max) return 0;
            child.commit();
            return moved;
        }
    }

    /** Simulation-based getters receive no transaction even when called from a Fabric transaction. */
    @SuppressWarnings("deprecation")
    public static Transaction open() {
        var current = Transaction.getLifecycle() == Transaction.Lifecycle.OPEN
                ? Transaction.getCurrentUnsafe() : ACTIVE.get();
        return Transaction.openNested(current);
    }

    /**
     * Direct machine operations have no enclosing Fabric transaction. Delay external
     * final-commit callbacks until the source has debited the delivery, so a neighbor
     * removing it cannot collect the delivered fluid a second time in block loot.
     * Keep normal world pickups synchronous outside a caller-owned TransferScope.
     */
    @Nullable
    public static Transaction deferExternalCommits() {
        return !active() && Transaction.getLifecycle() == Transaction.Lifecycle.NONE ? open() : null;
    }

    private static Changes changes(TransactionContext transaction) {
        return LOG.get().computeIfAbsent(transaction, tx -> {
            Changes entry = new Changes();
            tx.addCloseCallback(entry);
            return entry;
        });
    }

    /** Restore state directly without starting another transfer. */
    public static void rollback(Runnable undo) {
        var transaction = ACTIVE.get();
        if (transaction != null) changes(transaction).undo.add(undo);
    }

    public static void committed(Runnable action) {
        committed(ACTIVE.get(), action);
    }

    /** Discard the callback if any enclosing transaction aborts, including this one. */
    public static void committed(TransactionContext transaction, Runnable action) {
        if (transaction == null) action.run();
        else changes(transaction).notify.add(action);
    }

    private static final class Changes implements TransactionContext.CloseCallback {
        private final ArrayList<Runnable> undo = new ArrayList<>();
        private final ArrayList<Runnable> notify = new ArrayList<>();

        @Override public void onClose(TransactionContext transaction, TransactionContext.Result result) {
            LOG.get().remove(transaction);
            if (result.wasAborted()) {
                for (var action : undo.reversed()) action.run();
            } else if (transaction.nestingDepth() > 0) {
                var parent = changes(transaction.getOpenTransaction(transaction.nestingDepth() - 1));
                parent.undo.addAll(undo);
                parent.notify.addAll(notify);
            } else if (!notify.isEmpty()) {
                transaction.addOuterCloseCallback(done -> notify.forEach(Runnable::run));
            }
            if (LOG.get().isEmpty()) LOG.remove();
        }
    }
}
