package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import java.util.BitSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/** 鉱石抽出モジュールの探索。採掘場の範囲にある鉱石を、地表の5×5の区画ごとに覚える。読み込み直したら探し直す。 */
final class PitOres {
    /** 1 tick に中まで調べるチャンクの区切り（16×16×16）の数。鉱石のない区切りは、種類の一覧だけを見て飛ばす。 */
    private static final int SECTIONS = 12, SKIPS = 256;
    private static final Direction[] SIDES = Direction.values();
    private static final Block[] HOSTS = {Blocks.STONE, Blocks.DEEPSLATE, Blocks.NETHERRACK, Blocks.END_STONE, Blocks.BASALT, Blocks.BLACKSTONE};
    private final Int2ObjectOpenHashMap<LongArrayList> tiles = new Int2ObjectOpenHashMap<>();
    private int cursor;

    void reset() {
        tiles.clear();
        cursor = 0;
    }

    /** まだ抜き取っていない鉱石の数。 */
    int left() {
        int left = 0;
        for (var list : tiles.values()) left += list.size();
        return left;
    }

    static boolean ore(BlockState state) {
        return state.is(Tags.Blocks.ORES) || state.is(Blocks.ANCIENT_DEBRIS);
    }

    /** 範囲を少しずつ調べる。全部済んだら true。 */
    boolean scan(ServerLevel server, OpenPitPlan plan) {
        var rim = plan.rim;
        int cx0 = rim.x0() >> 4, cz0 = rim.z0() >> 4, width = (rim.x1() >> 4) - cx0 + 1, length = (rim.z1() >> 4) - cz0 + 1;
        int low = plan.low(plan.lastLift()), high = Math.min(server.getMaxBuildHeight() - 1, plan.datum + OpenPitPlan.RISE);
        if (low > high) return true;
        int s0 = server.getSectionIndex(low), layers = server.getSectionIndex(high) - s0 + 1, total = width * length * layers;
        net.minecraft.world.level.chunk.LevelChunk chunk = null;
        for (int full = SECTIONS, skips = SKIPS; cursor < total; cursor++) {
            if (full <= 0 || --skips < 0) return false;
            int column = cursor / layers, index = s0 + cursor % layers;
            int cx = cx0 + column % width, cz = cz0 + column / width;
            // 同じ列の区切りはまとめて読む。準備中なら今の区切りからやり直す。
            if (chunk == null || index == s0) {
                chunk = LoadedChunks.get(server, cx, cz);
                if (chunk == null) return false;
            }
            var section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(PitOres::ore)) continue;
            full--;
            int x0 = cx << 4, y0 = SectionPos.sectionToBlockCoord(server.getSectionYFromSectionIndex(index)), z0 = cz << 4;
            for (int y = Math.max(y0, low); y <= Math.min(y0 + 15, high); y++) {
                var area = plan.area(plan.liftAt(y));
                for (int z = Math.max(z0, area.z0()); z <= Math.min(z0 + 15, area.z1()); z++) {
                    for (int x = Math.max(x0, area.x0()); x <= Math.min(x0 + 15, area.x1()); x++) {
                        if (!ore(section.getBlockState(x & 15, y & 15, z & 15))) continue;
                        tiles.computeIfAbsent(plan.tileAt(0, x, z), k -> new LongArrayList()).add(BlockPos.asLong(x, y, z));
                    }
                }
            }
        }
        // 浅い所から抜き取る。一覧の後ろから取り出すので、低い順に並べる。
        it.unimi.dsi.fastutil.longs.LongComparator shallowLast = (a, b) -> Integer.compare(BlockPos.getY(a), BlockPos.getY(b));
        for (var list : tiles.values()) list.sort(shallowLast);
        return true;
    }

    /** 鉱石のない区画を、最初から済んだことにする。 */
    void markEmpty(BitSet done, int count) {
        for (int i = 0; i < count; i++) if (!tiles.containsKey(i)) done.set(i);
    }

    /** 区画に残る鉱石のうち、いちばん浅い物から順に試す。なければ null。 */
    LongArrayList tile(int index) {
        return tiles.computeIfAbsent(index, k -> new LongArrayList());
    }

    /** 抜き取った跡を埋める石。鉱石の種類で決め、分からなければ隣にいちばん多い石に合わせる。 */
    static BlockState host(ServerLevel server, BlockPos pos, BlockState ore) {
        Block block = null;
        if (ore.is(Tags.Blocks.ORES_IN_GROUND_STONE)) block = Blocks.STONE;
        else if (ore.is(Tags.Blocks.ORES_IN_GROUND_DEEPSLATE)) block = Blocks.DEEPSLATE;
        else if (ore.is(Tags.Blocks.ORES_IN_GROUND_NETHERRACK)) block = Blocks.NETHERRACK;
        if (block == null) {
            // 六面を一度ずつ読む。同数のときは従来どおり HOSTS の先頭を優先する。
            int[] count = new int[HOSTS.length];
            var next = new BlockPos.MutableBlockPos();
            for (var side : SIDES) {
                var state = LoadedChunks.state(server, next.setWithOffset(pos, side));
                if (state == null) continue;
                for (int i = 0; i < HOSTS.length; i++) {
                    if (state.is(HOSTS[i])) {
                        count[i]++;
                        break;
                    }
                }
            }
            int most = 0;
            for (int i = 0; i < HOSTS.length; i++) {
                if (count[i] > most) {
                    most = count[i];
                    block = HOSTS[i];
                }
            }
        }
        if (block == null) {
            block = server.dimension() == Level.NETHER ? Blocks.NETHERRACK : server.dimension() == Level.END ? Blocks.END_STONE
                    : pos.getY() < 0 ? Blocks.DEEPSLATE : Blocks.STONE;
        }
        return block.defaultBlockState();
    }
}
