package io.github.genichimaruo.singulo.ruin.lab;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * 地下アンドロイド研究所の電力。施設の範囲（耐圧殻で包んだ箱）の中の仕掛けを、まとめて切り替える。
 * <ul>
 *   <li>{@link #restore}: 中央動力炉を起動したとき。施設灯・炉心・サーバーラック・制御盤・自販機・天井のレイリー散乱パネルが動き出し、
 *       非常灯が消え、隔壁が開く</li>
 *   <li>{@link #unseal}: 研究所のボスを倒したとき。耐圧殻の封じが解け、掘れるようになる</li>
 * </ul>
 */
public final class LabPower extends net.minecraft.world.level.saveddata.SavedData {
    private static final net.minecraft.world.level.saveddata.SavedDataType<LabPower> TYPE =
            io.github.genichimaruo.singulo.compat.LegacySavedDataTypes.create("singulo_lab_power", LabPower::new, LabPower::load, LabPower::save);

    private LabPower() {}

    /** 施設の電力を戻す。切り替えたブロックの数を返す。 */
    public static int restore(ServerLevel level, BoundingBox box) {
        return schedule(level, box, Action.RESTORE);
    }

    /** 起動の途中: 炉心と動力導管だけを先に光らせる（施設の明かりはまだ）。 */
    public static int ignite(ServerLevel level, BoundingBox box) {
        return schedule(level, box, Action.IGNITE);
    }

    private enum Action implements Predicate<BlockState> {
        IGNITE, RESTORE, UNSEAL;

        @Override
        public boolean test(BlockState state) {
            return result(state) != state;
        }

        BlockState result(BlockState s) {
            if (this == UNSEAL) {
                return PressureHullBlock.isSealed(s) ? s.setValue(PressureHullBlock.SEALED, false) : s;
            }
            if (this == IGNITE && !s.is(SinguloBlocks.REACTOR_CORE.get()) && !s.is(SinguloBlocks.POWER_CONDUIT.get())) return s;
            if (s.getBlock() instanceof LabPoweredBlock || s.getBlock() instanceof LabFacingBlock || s.getBlock() instanceof ReactorConsoleBlock) {
                return s.setValue(LabPoweredBlock.POWERED, true);
            }
            if (s.getBlock() instanceof VendingMachineBlock) return s.setValue(VendingMachineBlock.POWERED, true);
            if (s.getBlock() instanceof RayleighPanelBlock panel && panel.lab()) return s.setValue(RayleighPanelBlock.LIT, true);
            if (s.getBlock() instanceof BulkheadBlock && !s.getValue(BulkheadBlock.WIRED)) return s.setValue(BulkheadBlock.OPEN, true);
            return s;
        }
    }

    private record Section(BoundingBox box, Action action) {}
    private final java.util.ArrayDeque<Section> pending = new java.util.ArrayDeque<>();

    private static LabPower get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    private static int schedule(ServerLevel level, BoundingBox box, Action action) {
        int changed = 0;
        int scanned = 0;
        var data = get(level);
        for (int x = box.minX(); x <= box.maxX(); x = (x | 15) + 1) {
            for (int z = box.minZ(); z <= box.maxZ(); z = (z | 15) + 1) {
                for (int y = box.minY(); y <= box.maxY(); y = (y | 15) + 1) {
                    var bounds = new BoundingBox(x, y, z, Math.min(x | 15, box.maxX()),
                            Math.min(y | 15, box.maxY()), Math.min(z | 15, box.maxZ()));
                    int volume = bounds.getXSpan() * bounds.getYSpan() * bounds.getZSpan();
                    var chunk = scanned + volume <= 8192 ? LoadedChunks.get(level, x >> 4, z >> 4) : null;
                    if (chunk != null) {
                        changed += apply(level, chunk, bounds, action);
                        scanned += volume;
                    } else {
                        data.pending.addLast(new Section(bounds, action));
                        data.setDirty();
                    }
                }
            }
        }
        return changed;
    }

    public static void tick(net.neoforged.neoforge.event.tick.LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        var data = get(level);
        int limit = Math.min(2, data.pending.size());
        for (int i = 0; i < limit; i++) {
            var section = data.pending.removeFirst();
            var box = section.box();
            var chunk = LoadedChunks.get(level, box.minX() >> 4, box.minZ() >> 4);
            if (chunk == null) {
                data.pending.addLast(section);
            } else {
                apply(level, chunk, box, section.action());
                data.setDirty();
            }
        }
    }

    public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var entries = new net.minecraft.nbt.ListTag();
        for (var section : pending) {
            var entry = new net.minecraft.nbt.CompoundTag();
            entry.putIntArray("box", write(section.box()));
            entry.putString("action", section.action().name());
            entries.add(entry);
        }
        tag.put("pending", entries);
        return tag;
    }

    private static LabPower load(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
        var data = new LabPower();
        for (var raw : tag.getListOrEmpty("pending")) {
            if (!(raw instanceof net.minecraft.nbt.CompoundTag entry)) continue;
            var box = read(entry.getIntArray("box").orElse(new int[0]));
            // 保存単位は必ず1セクションの中。別の列のブロックを同じチャンクから読まない。
            if (box == null || (box.minX() >> 4) != (box.maxX() >> 4) || (box.minY() >> 4) != (box.maxY() >> 4)
                    || (box.minZ() >> 4) != (box.maxZ() >> 4)) continue;
            for (Action action : Action.values()) {
                if (action.name().equals(entry.getStringOr("action", ""))) data.pending.add(new Section(box, action));
            }
        }
        return data;
    }

    /** 対象の状態が一つもないセクションでは全座標の参照を省く。操作順と走査量の上限は変えない。 */
    private static int apply(ServerLevel level, LevelChunk chunk, BoundingBox box, Action action) {
        if (level.isOutsideBuildHeight(box.minY())) return 0;
        var section = chunk.getSection(level.getSectionIndex(box.minY()));
        if (section.hasOnlyAir() || !section.maybeHas(action)) return 0;
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = chunk.getBlockState(p);
            BlockState next = action.result(state);
            if (next != state && level.setBlock(p, next, Block.UPDATE_CLIENTS)) n++;
        }
        return n;
    }

    /** 耐圧殻の封じを解く（掘れるようになる）。解いたブロックの数を返す。 */
    public static int unseal(ServerLevel level, BoundingBox box) {
        return schedule(level, box, Action.UNSEAL);
    }

    /** 箱を NBT に（int 6つ）。 */
    public static int[] write(BoundingBox box) {
        return new int[] {box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()};
    }

    @org.jspecify.annotations.Nullable
    public static BoundingBox read(int[] a) {
        int maxWidth = 2 * (LabLayout.REACH + LabStructure.HULL) + 1;
        if (a.length != 6 || a[0] > a[3] || a[1] > a[4] || a[2] > a[5]
                || a[0] < -Level.MAX_LEVEL_SIZE || a[3] >= Level.MAX_LEVEL_SIZE
                || a[2] < -Level.MAX_LEVEL_SIZE || a[5] >= Level.MAX_LEVEL_SIZE
                || (long) a[3] - a[0] >= maxWidth || (long) a[5] - a[2] >= maxWidth
                || a[1] < DimensionType.MIN_Y || a[4] > DimensionType.MAX_Y) return null;
        return new BoundingBox(a[0], a[1], a[2], a[3], a[4], a[5]);
    }
}
