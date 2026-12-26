package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 机のモニターの記録（0.26.0）。プレイヤーが置くか使うと動き出し（遺構の研究所のモニターは使われるまで眠ったまま）、
 * {@link #SAMPLE_TICKS} ごとに工場モニターのまとめを取って、電力と困りごとの数を {@link #HISTORY} 回分の輪の記録に残す。
 * 困りごと（止まっている装置・困っているドローン・電力不足）があると、まわりへレッドストーン信号（15）を出し、
 * コンパレーターには困りごとの数（15まで）を出す。まとめは読み込まれているチャンクの中だけを見る（チャンクを読み込まない）。
 */
public class FactoryMonitorBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    /** 記録する間隔（tick）と、残す回数（5秒ごとに72回 = 6分）。 */
    public static final int SAMPLE_TICKS = 100, HISTORY = 72;

    /** 1回分の記録: 発電・消費（FE/t）・蓄電・蓄電の上限・止まっている装置・困っているドローンの枠。 */
    public record Sample(long produce, long consume, long stored, long capacity, int stalled, int trouble) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Sample> CODEC = new StreamCodec<>() {
            @Override
            public Sample decode(RegistryFriendlyByteBuf buf) {
                return new Sample(buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong(), buf.readVarInt(), buf.readVarInt());
            }

            @Override
            public void encode(RegistryFriendlyByteBuf buf, Sample s) {
                buf.writeVarLong(Math.max(0, s.produce()));
                buf.writeVarLong(Math.max(0, s.consume()));
                buf.writeVarLong(Math.max(0, s.stored()));
                buf.writeVarLong(Math.max(0, s.capacity()));
                buf.writeVarInt(Math.max(0, s.stalled()));
                buf.writeVarInt(Math.max(0, s.trouble()));
            }
        };

        /** 電力不足: 使う量が作る量を上回り、蓄電が1割を切っている。 */
        public boolean shortage() {
            return consume > produce && capacity > 0 && stored <= (capacity - 1) / 10;
        }

        /** 困りごとの数。 */
        public int problems() {
            return stalled + trouble + (shortage() ? 1 : 0);
        }

        static Sample of(FactoryMonitor.Snapshot s) {
            return new Sample(s.produce(), s.consume(), s.stored(), s.capacity(), s.stalled().size(), s.droneTotals().trouble());
        }
    }

    private boolean active;
    private final ArrayDeque<Sample> history = new ArrayDeque<>();
    /** コンパレーターの強さ（困りごとの数、15まで）。 */
    private int signal;
    private long nextSample;

    public FactoryMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.FACTORY_MONITOR.get(), pos, state);
    }

    public boolean active() {
        return active;
    }

    /** 動き出す（置いた・使った）。次の tick にすぐ記録する。 */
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

    public static void serverTick(Level level, BlockPos pos, BlockState state, FactoryMonitorBlockEntity be) {
        if (!be.active || !(level instanceof ServerLevel server)) return;
        long now = level.getGameTime();
        if (now < be.nextSample) return;
        be.record(FactoryMonitor.scan(server, pos));
        // 置いた場所ごとにずらし、たくさんのモニターが同じ tick に数えないようにする（record が決めた次の時刻を上書きする）
        be.nextSample = now + SAMPLE_TICKS - Math.floorMod(pos.hashCode() + now, 7);
    }

    /** まとめを記録し、困りごとの信号を変える。 */
    public void record(FactoryMonitor.Snapshot snapshot) {
        Sample sample = Sample.of(snapshot);
        if (level != null) nextSample = level.getGameTime() + SAMPLE_TICKS;
        history.addLast(sample);
        while (history.size() > HISTORY) history.removeFirst();
        setSignal(Math.min(15, sample.problems()));
        setChanged();
    }

    private void setSignal(int value) {
        if (value == signal) return;
        signal = value;
        if (level != null && !level.isClientSide()) {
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
        active = tag.getBooleanOr("active", false);
        signal = Math.clamp(tag.getIntOr("signal", 0), 0, 15);
        history.clear();
        nextSample = 0;
        if (!active || !tag.getLongArray("produce").isPresent()) return;
        long[] produce = tag.getLongArray("produce").orElse(new long[0]), consume = tag.getLongArray("consume").orElse(new long[0]), stored = tag.getLongArray("stored").orElse(new long[0]),
                capacity = tag.getLongArray("capacity").orElse(new long[0]);
        int[] stalled = tag.getIntArray("stalled").orElse(new int[0]), trouble = tag.getIntArray("trouble").orElse(new int[0]);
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
