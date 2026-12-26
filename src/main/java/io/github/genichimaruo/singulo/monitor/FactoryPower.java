package io.github.genichimaruo.singulo.monitor;

import java.math.BigInteger;

/** 工場内の蓄電の累計。表示とプログラムの整数は long の上限で止め、割合には丸める前の合計を使う。 */
public final class FactoryPower {
    private long stored;
    private long capacity;
    private BigInteger wideStored;
    private BigInteger wideCapacity;

    public void add(long charge, long size) {
        charge = Math.max(0, charge);
        size = Math.max(0, size);
        if (wideStored == null && charge <= Long.MAX_VALUE - stored && size <= Long.MAX_VALUE - capacity) {
            stored += charge;
            capacity += size;
            return;
        }
        // 通常の範囲では多倍長整数を作らない。
        if (wideStored == null) {
            wideStored = BigInteger.valueOf(stored);
            wideCapacity = BigInteger.valueOf(capacity);
        }
        wideStored = wideStored.add(BigInteger.valueOf(charge));
        wideCapacity = wideCapacity.add(BigInteger.valueOf(size));
        stored = wideStored.bitLength() > 63 ? Long.MAX_VALUE : wideStored.longValue();
        capacity = wideCapacity.bitLength() > 63 ? Long.MAX_VALUE : wideCapacity.longValue();
    }

    public long stored() {
        return stored;
    }

    public long capacity() {
        return capacity;
    }

    /** 充電率を最も近い整数に丸める。1 FE 差で境界を取り違えないよう、大きな値も整数のまま扱う。 */
    public long percent() {
        if (capacity == 0) return 0;
        if (stored <= (Long.MAX_VALUE - capacity / 2) / 100 && wideStored == null) {
            return (stored * 100 + capacity / 2) / capacity;
        }
        var charge = wideStored == null ? BigInteger.valueOf(stored) : wideStored;
        var size = wideCapacity == null ? BigInteger.valueOf(capacity) : wideCapacity;
        return charge.multiply(BigInteger.valueOf(100)).add(size.shiftRight(1)).divide(size)
                .min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
    }
}
