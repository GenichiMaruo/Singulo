package io.github.genichimaruo.singulo.android.program;

/** One shared allowance for retained interpreter values on a server's tick thread. Does not hold VM references. */
public final class ProgramMemoryPool {
    public static final int DEFAULT_LIMIT = 8 * 1024 * 1024;
    private final int limit;
    private int reserved;

    public ProgramMemoryPool(int limit) {
        if (limit <= 0) throw new IllegalArgumentException("limit");
        this.limit = limit;
    }

    boolean resize(int oldSize, int newSize) {
        int additional = newSize - oldSize;
        if (additional > 0) return tryReserve(additional);
        release(-additional);
        return true;
    }

    /** Reserve before publishing values retained by a VM or a mailbox. Failed reservations change nothing. */
    public boolean tryReserve(int units) {
        if (units < 0) throw new IllegalArgumentException("units");
        if (units > limit - reserved) return false;
        reserved += units;
        return true;
    }

    /** Return a successful reservation to this server's allowance. */
    public void release(int units) {
        if (units < 0 || units > reserved) throw new IllegalArgumentException("units");
        reserved -= units;
    }

    int reserved() {
        return reserved;
    }
}
