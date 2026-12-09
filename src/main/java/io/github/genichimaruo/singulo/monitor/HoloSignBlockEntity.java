package io.github.genichimaruo.singulo.monitor;

import io.github.genichimaruo.singulo.machine.MachineReport;
import io.github.genichimaruo.singulo.monitor.StatusProbe.Status;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * ホログラム看板（0.26.0）。短い名前（金床で名前を付けた物で使って書く）と、付けた先の装置の様子（状態の言葉・蓄電・進み具合）を、
 * 看板の前の空中に映す。様子は1秒ごとに読み、変わったときだけ手元へ送る（保存しない）。
 */
public class HoloSignBlockEntity extends io.github.genichimaruo.singulo.compat.LegacyBlockEntity {
    /** 名前の長さの上限（文字）。 */
    public static final int MAX_TEXT = 32;
    /** 表示: 名前だけ・名前と様子・名前と様子と数値。 */
    public static final int MODE_LABEL = 0, MODE_STATUS = 1, MODE_DETAIL = 2, MODES = 3;

    private String text = "";
    private int mode = MODE_STATUS;
    // 付けた先の様子（サーバーが読み、手元へ送る。保存しない）
    private Status status = Status.NONE;
    private Component line = Component.empty();
    private int energy = -1;
    private int progress = -1;

    public HoloSignBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.HOLO_SIGN.get(), pos, state);
    }

    public String text() {
        return text;
    }

    public int mode() {
        return mode;
    }

    public Status status() {
        return status;
    }

    public Component line() {
        return line;
    }

    /** 蓄電の割合（0〜100）。電力を持たなければ -1。 */
    public int energyPercent() {
        return energy;
    }

    /** 進み具合（0〜100）。なければ -1。 */
    public int progressPercent() {
        return progress;
    }

    /** 見る装置の場所（看板の後ろの隣）。 */
    public BlockPos target() {
        return worldPosition.relative(getBlockState().getValue(HoloSignBlock.FACING).getOpposite());
    }

    /** 名前を書き換える（制御文字と書式の記号を除き、{@link #MAX_TEXT} 文字まで）。 */
    public void setText(String raw) {
        String t = clean(raw);
        if (!t.equals(text)) {
            text = t;
            changed();
        }
    }

    /** 表示を決める（範囲の外なら名前と様子）。 */
    public void setMode(int next) {
        int m = next >= 0 && next < MODES ? next : MODE_STATUS;
        if (m == mode) return;
        mode = m;
        if (mode == MODE_LABEL) clearStatus();
        changed();
        if (level instanceof ServerLevel) refresh();
    }

    public void cycleMode() {
        mode = (mode + 1) % MODES;
        if (mode == MODE_LABEL) clearStatus();
        changed();
        if (level instanceof ServerLevel) refresh();
    }

    static String clean(String raw) {
        StringBuilder b = new StringBuilder();
        raw.codePoints().filter(cp -> cp >= 0x20 && cp != 0x7F && cp != 0xA7 && !Character.isISOControl(cp))
                .limit(MAX_TEXT).forEach(b::appendCodePoint);
        return b.toString().strip();
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void clearStatus() {
        status = Status.NONE;
        line = Component.empty();
        energy = -1;
        progress = -1;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, HoloSignBlockEntity be) {
        if ((level.getGameTime() + pos.asLong()) % StatusLampBlock.POLL == 0) be.refresh();
    }

    /** 付けた先の様子を読み直し、変わっていれば手元へ送る。名前だけの表示では読まない。 */
    public void refresh() {
        if (level == null || level.isClientSide()) return;
        Status s = Status.NONE;
        Component l = Component.empty();
        int e = -1, p = -1;
        if (mode != MODE_LABEL) {
            MachineReport r = StatusProbe.read(level, target());
            s = Status.of(r);
            if (r != null) {
                l = r.label();
                if (r.capacity() > 0) e = (int) Mth.clamp(r.energy() * 100 / r.capacity(), 0, 100);
                if (r.maxProgress() > 0) p = (int) Mth.clamp((long) r.progress() * 100 / r.maxProgress(), 0, 100);
            }
        }
        if (s != status || !Objects.equals(l, line) || e != energy || p != progress) {
            status = s;
            line = l;
            energy = e;
            progress = p;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!text.isEmpty()) tag.putString("text", text);
        tag.putInt("mode", mode);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        text = clean(tag.getStringOr("text", ""));
        mode = tag.contains("mode") ? Math.floorMod(tag.getIntOr("mode", 0), MODES) : MODE_STATUS;
        if (tag.contains("status")) {           // 手元へ送った様子
            status = Status.values()[Math.floorMod(tag.getByteOr("status", (byte) 0), Status.values().length)];
            var ops = registries.createSerializationContext(NbtOps.INSTANCE);
            line = tag.contains("line") ? ComponentSerialization.CODEC.parse(ops, tag.get("line")).result().orElse(Component.empty())
                    : Component.empty();
            energy = tag.getIntOr("energy", 0);
            progress = tag.getIntOr("progress", 0);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putString("text", text);
        tag.putInt("mode", mode);
        tag.putByte("status", (byte) status.ordinal());
        var ops = registries.createSerializationContext(NbtOps.INSTANCE);
        ComponentSerialization.CODEC.encodeStart(ops, line).result().ifPresent(t -> tag.put("line", t));
        tag.putInt("energy", energy);
        tag.putInt("progress", progress);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
