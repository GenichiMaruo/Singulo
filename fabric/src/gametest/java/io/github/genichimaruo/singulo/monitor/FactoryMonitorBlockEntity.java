package io.github.genichimaruo.singulo.monitor;

import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** v0.30.1 history and signals with isolated sampling for one supported generator. */
public final class FactoryMonitorBlockEntity extends BlockEntity {
    public static final int SAMPLE_TICKS = 100, HISTORY = 72;

    /** 1回分の記録: 発電・消費（FE/t）・蓄電・蓄電の上限・止まっている装置・困っているドローンの枠。 */
    public record Sample(long produce, long consume, long stored, long capacity, int stalled, int trouble) {
        /** 電力不足: 使う量が作る量を上回り、蓄電が1割を切っている。 */
        public boolean shortage() {
            return consume > produce && capacity > 0 && stored * 10 < capacity;
        }

        /** 困りごとの数。 */
        public int problems() {
            return stalled + trouble + (shortage() ? 1 : 0);
        }
    }

    private boolean active;
    private final ArrayDeque<Sample> history = new ArrayDeque<>();
    /** コンパレーターの強さ（困りごとの数、15まで）。 */
    private int signal;
    private long nextSample;

    public FactoryMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(FactoryMonitorBlock.TYPE, pos, state);
    }

    public boolean active() {
        return active;
    }

    /** 動き出す（置いた・使った）。 */
    public void activate() {
        if (!active) {
            active = true;
            nextSample = 0;
            setChanged();
        }
    }

    public List<Sample> history() {
        return List.copyOf(history);
    }

    /** レッドストーンの強さ（困りごとがあれば15）。 */
    public int alarm() {
        return signal > 0 ? 15 : 0;
    }

    /** コンパレーターの強さ。 */
    public int signal() {
        return signal;
    }

    void serverTick(ServerLevel server, BlockPos pos) {
        if (!active) return;
        long now = server.getGameTime();
        if (now < nextSample) return;
        FactoryMonitor.sample(server, pos).ifPresent(this::record);
        nextSample = now + SAMPLE_TICKS - Math.floorMod(pos.hashCode() + now, 7);
    }

    public void record(Sample sample) {
        if (level != null) nextSample = level.getGameTime() + SAMPLE_TICKS;
        history.addLast(sample);
        while (history.size() > HISTORY) history.removeFirst();
        setSignal(Math.min(15, sample.problems()));
        setChanged();
    }

    private void setSignal(int value) {
        if (value == signal) return;
        signal = value;
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!active) return;
        tag.putBoolean("active", true);
        tag.putInt("signal", signal);
        int n = history.size();
        long[] produce = new long[n], consume = new long[n], stored = new long[n], capacity = new long[n];
        int[] stalled = new int[n], trouble = new int[n];
        int i = 0;
        for (Sample s : history) {
            produce[i] = s.produce();
            consume[i] = s.consume();
            stored[i] = s.stored();
            capacity[i] = s.capacity();
            stalled[i] = s.stalled();
            trouble[i] = s.trouble();
            i++;
        }
        tag.putLongArray("produce", produce);
        tag.putLongArray("consume", consume);
        tag.putLongArray("stored", stored);
        tag.putLongArray("capacity", capacity);
        tag.putIntArray("stalled", stalled);
        tag.putIntArray("trouble", trouble);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        active = tag.getBoolean("active");
        signal = Math.clamp(tag.getInt("signal"), 0, 15);
        history.clear();
        nextSample = 0;
        if (!active || !tag.contains("produce", Tag.TAG_LONG_ARRAY)) return;
        long[] produce = tag.getLongArray("produce"), consume = tag.getLongArray("consume"), stored = tag.getLongArray("stored"),
                capacity = tag.getLongArray("capacity");
        int[] stalled = tag.getIntArray("stalled"), trouble = tag.getIntArray("trouble");
        int n = Math.min(HISTORY, produce.length);
        for (int i = produce.length - n; i < produce.length; i++) {
            history.addLast(new Sample(produce[i], at(consume, i), at(stored, i), at(capacity, i), at(stalled, i), at(trouble, i)));
        }
    }

    private static long at(long[] a, int i) {
        return i < a.length ? Math.max(0, a[i]) : 0;
    }

    private static int at(int[] a, int i) {
        return i < a.length ? Math.max(0, a[i]) : 0;
    }
}
