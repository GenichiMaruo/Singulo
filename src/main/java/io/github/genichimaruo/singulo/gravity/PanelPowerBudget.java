package io.github.genichimaruo.singulo.gravity;

import it.unimi.dsi.fastutil.longs.Long2IntArrayMap;

/** Receiver balances for one distribution pass, in position order. Negative balances denote missing receivers. */
final class PanelPowerBudget {
    private final long[] remaining;
    private final boolean[] pooled;
    private long pool;
    private int nextPooled;
    // There are at most three costs in a group. A balance too small for one cost may still cover another.
    private final Long2IntArrayMap nextBufferedByCost = new Long2IntArrayMap();

    PanelPowerBudget(long[] remaining, boolean[] pooled, long pool) {
        this.remaining = remaining;
        this.pooled = pooled;
        this.pool = pool;
    }

    /** Debit the panel's cost and return the receiver credited with powering it, or -1. */
    int pay(int nearest, long cost) {
        if (remaining[nearest] >= cost) {
            remaining[nearest] -= cost;
            if (pooled[nearest]) pool -= cost;
            return nearest;
        }
        if (pool >= cost) return payFromPool(nearest, cost);

        int start = nextBufferedByCost.get(cost);
        int receiver = start;
        while (receiver < remaining.length && (pooled[receiver] || remaining[receiver] < cost)) receiver++;
        if (receiver != start) nextBufferedByCost.put(cost, receiver);
        if (receiver == remaining.length) return -1;
        remaining[receiver] -= cost;
        return receiver;
    }

    private int payFromPool(int nearest, long cost) {
        pool -= cost;
        // If the nearest pooled receiver could cover the bill, pay() already returned. Use its balance first.
        long most = pooled[nearest] ? remaining[nearest] : 0;
        remaining[nearest] -= most;
        int payer = most > 0 ? nearest : -1;
        long need = cost - most;
        while (need > 0 && nextPooled < remaining.length) {
            int receiver = nextPooled;
            if (!pooled[receiver] || remaining[receiver] == 0) {
                nextPooled++;
                continue;
            }
            long take = Math.min(need, remaining[receiver]);
            remaining[receiver] -= take;
            need -= take;
            if (take > most) {
                most = take;
                payer = receiver;
            }
            if (remaining[receiver] == 0) nextPooled++;
        }
        return payer;
    }
}
