package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.GlazedTerracottaBlock;
import net.minecraft.world.level.block.HayBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TintedGlassBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.WeatheringCopperFullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;

/** 自由建築の原本。選択した箱の最小座標を原点とし、空気・ブロックエンティティのデータは持たない。 */
public record RecordedStructure(int width, int height, int depth, Direction back, Map<BlockPos, BlockState> blocks) {
    public static final int MAX_SIDE = 32, MAX_CELLS = MAX_SIDE * MAX_SIDE * MAX_SIDE;
    // プロパティの多い MOD ブロックも記録する。同期時の NBT 上限にはパレット全体で余裕を残す。
    private static final int MAX_STATE_LENGTH = 8192, MAX_PALETTE_LENGTH = 512 * 1024;

    public static final class Invalid extends IllegalArgumentException {
        private final String reason;
        @Nullable private final BlockPos pos;

        private Invalid(String reason, @Nullable BlockPos pos) {
            super(reason);
            this.reason = reason;
            this.pos = pos == null ? null : pos.immutable();
        }

        public String reason() { return reason; }
        @Nullable public BlockPos pos() { return pos; }
    }

    public RecordedStructure {
        if (width < 1 || width > MAX_SIDE || height < 1 || height > MAX_SIDE || depth < 1 || depth > MAX_SIDE
                || blocks.size() > width * height * depth) throw new Invalid("large", null);
        if (blocks.isEmpty()) throw new Invalid("empty", null);
        if (!back.getAxis().isHorizontal()) throw new Invalid("unsupported", null);
        var copy = new HashMap<BlockPos, BlockState>();
        var palette = new HashSet<BlockState>();
        int length = 0;
        for (var entry : blocks.entrySet()) {
            var p = entry.getKey();
            if (p.getX() < 0 || p.getX() >= width || p.getY() < 0 || p.getY() >= height || p.getZ() < 0 || p.getZ() >= depth
                    || !supported(entry.getValue())) throw new Invalid("unsupported", p);
            var state = canonical(entry.getValue());
            if (palette.add(state)) {
                var key = BlockStateParser.serialize(state);
                length += key.length();
                if (key.length() > MAX_STATE_LENGTH || length > MAX_PALETTE_LENGTH) throw new Invalid("data_limit", null);
            }
            copy.put(p.immutable(), state);
        }
        // 32³ の連続座標は BlockPos のハッシュが近接する。線形探索型の Map.copyOf への詰め直しを避ける。
        blocks = Collections.unmodifiableMap(copy);
    }

    static void validateBounds(BlockPos a, BlockPos b) {
        BlockPos min = BlockPos.min(a, b), max = BlockPos.max(a, b);
        // 座標差は int で引く前に検査する。不正な始点から巨大な範囲を走査しない。
        if ((long) max.getX() - min.getX() >= MAX_SIDE || (long) max.getY() - min.getY() >= MAX_SIDE
                || (long) max.getZ() - min.getZ() >= MAX_SIDE) throw new Invalid("large", null);
    }

    /** 途中の読み取り結果はスキャナー側だけに持ち、最後の段まで成功してから設計図に書く。 */
    static final class Scan {
        final BlockPos min, max;
        private final Direction back;
        private final Map<BlockPos, BlockState> blocks = new HashMap<>();
        private int y;

        Scan(BlockPos a, BlockPos b, Direction back) {
            validateBounds(a, b);
            min = BlockPos.min(a, b).immutable();
            max = BlockPos.max(a, b).immutable();
            this.back = back;
            y = min.getY();
        }

        @Nullable
        RecordedStructure readLayer(ServerLevel level) {
            for (var pos : BlockPos.betweenClosed(min.atY(y), max.atY(y))) {
                if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) throw new Invalid("unloaded", pos);
                var state = LoadedChunks.state(level, pos);
                if (state == null) throw new Invalid("unloaded", pos);
                if (state.isAir()) continue;
                blocks.put(pos.subtract(min).immutable(), state);
            }
            if (++y <= max.getY()) return null;
            return new RecordedStructure(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1,
                    max.getZ() - min.getZ() + 1, back, blocks);
        }
    }

    public static RecordedStructure capture(ServerLevel level, BlockPos a, BlockPos b, Direction back) {
        var scan = new Scan(a, b, back);
        RecordedStructure result;
        do result = scan.readLayer(level);
        while (result == null);
        return result;
    }

    /** 空気はセル番号0で表す。ブロックの種類やアイテムの有無は読み取りの条件にしない。 */
    public static boolean supported(BlockState state) {
        return !state.isAir();
    }

    /** 従来から1個単位で扱える通常建材。記録対象を広げても撤去の許可までは広げない。 */
    static boolean ordinaryMaterial(BlockState state) {
        Block block = state.getBlock();
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || !(block.asItem() instanceof BlockItem item) || item.getBlock() != block) return false;
        if (block == Blocks.BEDROCK || block == Blocks.REINFORCED_DEEPSLATE || block == Blocks.MELON) return false;
        Class<?> type = block.getClass();
        if (type == Block.class || type == TransparentBlock.class || type == StainedGlassBlock.class
                || type == TintedGlassBlock.class || type == RotatedPillarBlock.class || type == HayBlock.class
                || type == GlazedTerracottaBlock.class || type == WeatheringCopperFullBlock.class) return true;
        // 柵・階段等の独自派生ブロックには追加の動作や状態があり得る。
        if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft")) return false;
        if (block instanceof SlabBlock) return state.getValue(SlabBlock.TYPE) != SlabType.DOUBLE;
        return block instanceof StairBlock || block instanceof FenceBlock || block instanceof WallBlock
                || block instanceof IronBarsBlock || block instanceof LeavesBlock;
    }

    /** 手で決めた軸・向き・上下は保持する。接続形は設置先で計算し、葉はプレイヤーが置いた状態にする。 */
    static BlockState canonical(BlockState state) {
        if (!ordinaryMaterial(state)) return state;
        Block block = state.getBlock();
        if (block instanceof StairBlock) return state.setValue(StairBlock.SHAPE, StairsShape.STRAIGHT);
        if (block instanceof FenceBlock || block instanceof WallBlock || block instanceof IronBarsBlock) return block.defaultBlockState();
        if (block instanceof LeavesBlock) return block.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        return state;
    }

    public static boolean matches(BlockState want, BlockState have) {
        return want.getBlock() == have.getBlock() && supported(want) && supported(have)
                && canonical(want) == canonical(have);
    }

    /** X、Y、Z の順に進む密な配列。0 は空気、それ以外は符号なしパレット番号。最大でも 64 KiB。 */
    private record Packed(int width, int height, int depth, Direction back, List<String> palette, ByteBuffer cells) {
        private static final Codec<Integer> SIDE = Codec.intRange(1, MAX_SIDE);
        private static final Codec<Packed> CODEC = RecordCodecBuilder.create(i -> i.group(
                SIDE.fieldOf("width").forGetter(Packed::width),
                SIDE.fieldOf("height").forGetter(Packed::height),
                SIDE.fieldOf("depth").forGetter(Packed::depth),
                Direction.CODEC.fieldOf("back").forGetter(Packed::back),
                Codec.string(1, MAX_STATE_LENGTH).listOf(1, MAX_CELLS).fieldOf("palette").forGetter(Packed::palette),
                Codec.BYTE_BUFFER.fieldOf("cells").forGetter(Packed::cells)
        ).apply(i, Packed::new));

        DataResult<RecordedStructure> unpack() {
            int volume = width * height * depth;
            boolean wide = palette.size() > 255;
            if (!back.getAxis().isHorizontal() || palette.isEmpty() || palette.size() > volume
                    || cells.remaining() != volume * (wide ? 2 : 1)) {
                return DataResult.error(() -> "Invalid construction record dimensions");
            }
            var states = new ArrayList<BlockState>();
            var distinct = new HashSet<BlockState>();
            int length = 0;
            try {
                for (String key : palette) {
                    // 数値のレジストリ ID は保存しない。未知の名前・状態・余分な文字を空気や既定値で置き換えない。
                    // 天井専用だった人工空パネルの記録だけ、当時の投影方向を補ってから通常通り照合する。
                    if (key.startsWith("singulo:artificial_sky_panel[lit=")) {
                        key = key.replace("[lit=", "[facing=down,lit=");
                    }
                    length += key.length();
                    if (length > MAX_PALETTE_LENGTH) return DataResult.error(() -> "Construction palette too large");
                    // 数値のレジストリ ID は保存しない。未知の名前・状態・余分な文字を空気や既定値で置き換えない。
                    var state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, key, false).blockState();
                    if (!supported(state) || !BlockStateParser.serialize(canonical(state)).equals(key) || !distinct.add(state)) {
                        return DataResult.error(() -> "Invalid construction record palette");
                    }
                    states.add(state);
                }
            } catch (CommandSyntaxException e) {
                return DataResult.error(() -> "Unknown block or invalid block state in construction record");
            }
            ByteBuffer data = cells.duplicate();
            var blocks = new HashMap<BlockPos, BlockState>();
            for (var pos : BlockPos.betweenClosed(0, 0, 0, width - 1, height - 1, depth - 1)) {
                int index = wide ? Short.toUnsignedInt(data.getShort()) : Byte.toUnsignedInt(data.get());
                if (index == 0) continue;
                if (index > states.size()) return DataResult.error(() -> "Invalid construction record palette index");
                BlockState state = states.get(index - 1);
                distinct.remove(state);
                blocks.put(pos.immutable(), state);
            }
            if (!distinct.isEmpty()) return DataResult.error(() -> "Unused construction record palette entry");
            return DataResult.success(new RecordedStructure(width, height, depth, back, blocks));
        }
    }

    private Packed pack() {
        var indices = new LinkedHashMap<BlockState, Integer>();
        for (var pos : BlockPos.betweenClosed(0, 0, 0, width - 1, height - 1, depth - 1)) {
            var state = blocks.get(pos);
            if (state != null) indices.putIfAbsent(state, indices.size() + 1);
        }
        boolean wide = indices.size() > 255;
        ByteBuffer data = ByteBuffer.allocate(width * height * depth * (wide ? 2 : 1));
        for (var pos : BlockPos.betweenClosed(0, 0, 0, width - 1, height - 1, depth - 1)) {
            int index = indices.getOrDefault(blocks.get(pos), 0);
            if (wide) data.putShort((short) index);
            else data.put((byte) index);
        }
        return new Packed(width, height, depth, back, indices.keySet().stream().map(BlockStateParser::serialize).toList(), data.flip());
    }

    public static final Codec<RecordedStructure> CODEC = Packed.CODEC.comapFlatMap(Packed::unpack, RecordedStructure::pack);
    public static final StreamCodec<ByteBuf, RecordedStructure> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);
}
