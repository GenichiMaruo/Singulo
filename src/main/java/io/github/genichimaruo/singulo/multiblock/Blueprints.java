package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * マルチブロックの設計図。コントローラの位置と「奥」の向き（コントローラの正面の反対、置いた人が見ていた向き）から、
 * 正しい形の各位置に置くブロックを返す。空気でなければいけない位置は AIR で入る。
 * クリエイティブの組み立てコマンド（/singulo build）、ホロ投影機、テストが同じ設計図を使う。
 * 形の判定（Structures）が受け付ける形の1つを作るので、判定を変えたらここも合わせる。
 */
public final class Blueprints {
    private Blueprints() {}

    public enum Kind {
        COOLING_TOWER("cooling_tower", new int[]{Shapes.TOWER_MIN_HEIGHT, 11, Shapes.TOWER_MAX_HEIGHT}),
        PARTICLE_ACCELERATOR("particle_accelerator", new int[]{8, 16, 32}),
        DEGENERATE_COMPACTOR("degenerate_compactor", new int[]{5}),
        CASIMIR_CAVITY("casimir_cavity", new int[]{5}),
        DEGENERATE_FURNACE("degenerate_furnace", new int[]{7}),
        PENROSE_REACTOR("penrose_reactor", new int[]{13}),
        SHIELD_TOWER("event_horizon_shield", new int[]{9}),
        TIPLER_CYLINDER("tipler_cylinder", new int[]{9}),
        WORMHOLE_GENERATOR("wormhole_generator", new int[]{5}),
        GENESIS_ENGINE("genesis_engine", new int[]{7}),
        JET_FORGE("accretion_jet_forge", new int[]{io.github.genichimaruo.singulo.forge.JetForgeLayout.H}),
        SUSPENSION_RESERVOIR("suspension_reservoir", new int[]{7}),
        PASTA_ACCUMULATOR("pasta_accumulator", new int[]{7}),
        TIDAL_SPINDLE("tidal_spindle", new int[]{7}),
        OBSERVATORY("observatory", new int[]{5});

        private final String id;
        private final int[] sizes;

        Kind(String id, int[] sizes) {
            this.id = id;
            this.sizes = sizes;
        }

        public String id() {
            return id;
        }

        /** 選べる大きさ（冷却塔は高さ、加速器は一辺。固定の形は1つだけ）。 */
        public int[] sizes() {
            return sizes;
        }

        public int defaultSize() {
            return sizes[0];
        }

        public boolean validSize(int size) {
            return switch (this) {
                case COOLING_TOWER -> size >= Shapes.TOWER_MIN_HEIGHT && size <= Shapes.TOWER_MAX_HEIGHT;
                case PARTICLE_ACCELERATOR -> size >= Structures.RING_MIN_SIDE && size <= Structures.RING_MAX_SIDE;
                default -> size == sizes[0];
            };
        }

        @Nullable
        public static Kind byId(String id) {
            for (Kind k : values()) {
                if (k.id.equals(id)) {
                    return k;
                }
            }
            return null;
        }
    }

    /** コントローラのブロックからマルチブロックの種類を引く。 */
    @Nullable
    public static Kind kindOf(Block controller) {
        for (Kind k : Kind.values()) {
            if (controllerBlock(k) == controller) {
                return k;
            }
        }
        return null;
    }

    public static Block controllerBlock(Kind kind) {
        return switch (kind) {
            case COOLING_TOWER -> SinguloBlocks.CONTROLLERS.get(MachineType.CRYOGENIC_COOLING_TOWER).get();
            case PARTICLE_ACCELERATOR -> SinguloBlocks.CONTROLLERS.get(MachineType.PARTICLE_ACCELERATOR).get();
            case DEGENERATE_COMPACTOR -> SinguloBlocks.CONTROLLERS.get(MachineType.DEGENERATE_COMPACTOR).get();
            case CASIMIR_CAVITY -> SinguloBlocks.CONTROLLERS.get(MachineType.CASIMIR_CAVITY).get();
            case DEGENERATE_FURNACE -> SinguloBlocks.DEGENERATE_FURNACE_CONTROLLER.get();
            case PENROSE_REACTOR -> SinguloBlocks.CORE_CONTROLLER.get();
            case SHIELD_TOWER -> SinguloBlocks.SHIELD_TOWER_CORE.get();
            case TIPLER_CYLINDER -> SinguloBlocks.TIPLER_CORE.get();
            case WORMHOLE_GENERATOR -> SinguloBlocks.WORMHOLE_GENERATOR_CORE.get();
            case GENESIS_ENGINE -> SinguloBlocks.GENESIS_CORE.get();
            case JET_FORGE -> SinguloBlocks.JET_FORGE_CORE.get();
            case SUSPENSION_RESERVOIR -> SinguloBlocks.SUSPENSION_RESERVOIR.get();
            case PASTA_ACCUMULATOR -> SinguloBlocks.PASTA_ACCUMULATOR.get();
            case TIDAL_SPINDLE -> SinguloBlocks.TIDAL_SPINDLE.get();
            case OBSERVATORY -> SinguloBlocks.OBSERVATORY_CORE.get();
        };
    }

    /**
     * 設計図。controller はコントローラの位置、back は奥の向き（水平）。コントローラ自身も含む。
     * size が無効なら既定の大きさにする。
     */
    public static Map<BlockPos, BlockState> layout(Kind kind, BlockPos controller, Direction back, int size) {
        if (!kind.validSize(size)) {
            size = kind.defaultSize();
        }
        Builder b = new Builder(controller, back);
        if (kind == Kind.GENESIS_ENGINE) {
            genesis(b, controller);
            return b.out;
        }
        b.put(0, 0, 0, controllerBlock(kind).defaultBlockState().setValue(AbstractMachineBlock.FACING, back.getOpposite()));
        switch (kind) {
            case PARTICLE_ACCELERATOR -> accelerator(b, size);
            case PENROSE_REACTOR -> reactor(b, controller);
            default -> Shapes.spec(kind, size).place(controller, back, b.out::put);
        }
        return b.out;
    }

    /** 加速器: コントローラの奥に一辺 side の正方形のリング。周に沿って4つおきと四隅が収束磁石。 */
    private static void accelerator(Builder b, int side) {
        int left = -(side / 2);
        int k = 0;
        // 周を順にたどる（手前の辺 → 右の辺 → 奥の辺 → 左の辺）
        java.util.List<int[]> perimeter = new java.util.ArrayList<>();
        for (int r = 0; r < side; r++) {
            perimeter.add(new int[]{1, left + r});
        }
        for (int f = 2; f <= side; f++) {
            perimeter.add(new int[]{f, left + side - 1});
        }
        for (int r = side - 2; r >= 0; r--) {
            perimeter.add(new int[]{side, left + r});
        }
        for (int f = side - 1; f >= 2; f--) {
            perimeter.add(new int[]{f, left});
        }
        for (int[] p : perimeter) {
            boolean corner = (p[0] == 1 || p[0] == side) && (p[1] == left || p[1] == left + side - 1);
            b.put(p[0], 0, p[1], corner || k % 4 == 0 ? SinguloBlocks.FOCUSING_MAGNET : SinguloBlocks.ACCELERATOR_TUBE);
            k++;
        }
    }

    /** 創世炉: 核を中心に、同じ高さの八角形の枠8と、斜めの枠の上の柱（4本×3段）。向きはない（どの向きでも同じ形）。 */
    private static void genesis(Builder b, BlockPos core) {
        b.world(core, SinguloBlocks.GENESIS_CORE);
        for (BlockPos p : io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity.FRAMES) {
            b.world(core.offset(p), () -> SinguloBlocks.SIMPLE.get("genesis_frame").get());
        }
        for (BlockPos p : io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity.PYLONS) {
            b.world(core.offset(p), () -> SinguloBlocks.SIMPLE.get("genesis_pylon").get());
        }
    }

    private static void reactor(Builder b, BlockPos controller) {
        BlockPos c = controller.above(Structures.CONTROLLER_BELOW_CENTER);
        for (Map.Entry<BlockPos, MultiblockPart.Role> e : Structures.reactorLayout(c).entrySet()) {
            Supplier<? extends Block> block = switch (e.getValue()) {
                case GYRO_DRIVE -> SinguloBlocks.GYRO_DRIVE;
                case REACTOR_STABILIZER -> SinguloBlocks.REACTOR_STABILIZER;
                default -> SinguloBlocks.REACTOR_SHELL;
            };
            b.world(e.getKey(), block);
        }
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
            b.out.put(p.immutable(), Blocks.AIR.defaultBlockState());
        }
    }

    /** 奥（f）・上（y）・右（r）の座標でブロックを置く。 */
    private static final class Builder {
        final Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        final BlockPos origin;
        final Direction back;
        final Direction right;

        Builder(BlockPos origin, Direction back) {
            this.origin = origin;
            this.back = back;
            this.right = back.getClockWise();
        }

        BlockPos at(int f, int y, int r) {
            return origin.relative(back, f).relative(right, r).above(y);
        }

        void put(int f, int y, int r, BlockState state) {
            out.put(at(f, y, r), state);
        }

        void put(int f, int y, int r, Supplier<? extends Block> block) {
            put(f, y, r, block.get().defaultBlockState());
        }

        void air(int f, int y, int r) {
            put(f, y, r, Blocks.AIR.defaultBlockState());
        }

        void world(BlockPos p, Supplier<? extends Block> block) {
            out.put(p.immutable(), block.get().defaultBlockState());
        }
    }

    /** 設計図の位置が今のワールドで正しいか（空気の位置は空気、ブロックの位置は同じブロック）。 */
    /** 形成済みなら大きさ（冷却塔は高さ、加速器は一辺、ほかは決まった大きさ）、未完成なら 0。ブロックの並びだけで判定する。 */
    public static int formedSize(net.minecraft.world.level.Level level, BlockPos c, Kind kind) {
        Block block = controllerBlock(kind);
        var state = LoadedChunks.state(level, c);
        if (state == null || !state.is(block)) {
            return 0;
        }
        return switch (kind) {
            case PARTICLE_ACCELERATOR -> Structures.findRing(level, c);
            case PENROSE_REACTOR -> Structures.findReactor(level, c) == null ? 0 : 13;
            case GENESIS_ENGINE -> io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity.checkShape(level, c) ? 7 : 0;
            default -> {
                Shapes.Found f = Shapes.find(kind, level, c);
                yield f == null ? 0 : f.size();
            }
        };
    }

    /** どれかのマルチブロックに部品として使われるブロック（コントローラーを除く）。 */
    private static java.util.Set<Block> partBlocks;

    public static boolean isPartBlock(Block block) {
        if (partBlocks == null) {
            java.util.Set<Block> set = new java.util.HashSet<>();
            for (Kind k : Kind.values()) {
                if (k == Kind.GENESIS_ENGINE) {
                    continue;   // 創世炉には画面がない（枠や柱を右クリックしても核の画面は開かない）
                }
                for (int size : k.sizes()) {
                    for (BlockState s : layout(k, BlockPos.ZERO, Direction.NORTH, size).values()) {
                        if (!s.isAir() && kindOf(s.getBlock()) == null) {
                            set.add(s.getBlock());
                        }
                    }
                }
            }
            partBlocks = set;
        }
        return partBlocks.contains(block) || block == SinguloBlocks.MULTIBLOCK_PORT.get()
                || block == SinguloBlocks.WORMHOLE_GENERATOR_PORT.get() || block == SinguloBlocks.EXTRACTION_PORT.get()
                || block == SinguloBlocks.REACTOR_MASS_ALARM.get();
    }

    /** 部品から、その部品を使う機械のコントローラーまでの水平距離の最大（チェビシェフ距離）。 */
    private static Map<Block, Integer> partReach;

    /** 設計図に現れない部品は、探索範囲いっぱいを持ち主の候補とみなす。 */
    public static int partReach(Block block) {
        var reach = partReach;
        if (reach == null) {
            var found = new java.util.HashMap<Block, Integer>();
            for (Kind k : Kind.values()) {
                if (k == Kind.GENESIS_ENGINE) {
                    continue;   // isPartBlock と同じく、創世炉の枠と柱は部品として扱わない
                }
                for (int size : k.sizes()) {
                    for (Map.Entry<BlockPos, BlockState> e : layout(k, BlockPos.ZERO, Direction.NORTH, size).entrySet()) {
                        Block b = e.getValue().getBlock();
                        if (e.getValue().isAir() || kindOf(b) != null) {
                            continue;
                        }
                        BlockPos p = e.getKey();
                        found.merge(b, Math.max(Math.abs(p.getX()), Math.abs(p.getZ())), Math::max);
                    }
                }
            }
            partReach = reach = Map.copyOf(found);
        }
        return Math.min(SEARCH, reach.getOrDefault(block, SEARCH));
    }

    /**
     * 部品 part を含みうるコントローラーのチャンクがすべて読み込まれているか。
     * 未読込のチャンクは {@link #controllersOf} が飛ばすので、使用中の機械の部品を持ち主のない部品と取り違える。
     */
    public static boolean controllersLoaded(net.minecraft.world.level.Level level, BlockPos part, Block block) {
        return LoadedChunks.at(level, part) && LoadedChunks.around(level, part, partReach(block));
    }

    /**
     * 画面を開いたままでいられる、コントローラーからの距離（ブロック）。
     * どの部品を右クリックしても画面が開くので、ふつうの 8 ブロックに構造物の大きさを足す。
     */
    public static double menuReach(net.minecraft.world.level.Level level, BlockPos controller) {
        var state = LoadedChunks.state(level, controller);
        Kind kind = state == null ? null : kindOf(state.getBlock());
        if (kind == null) {
            return 8;
        }
        int extent = switch (kind) {
            case PARTICLE_ACCELERATOR -> Structures.RING_MAX_SIDE + 2;
            case COOLING_TOWER -> Shapes.TOWER_MAX_HEIGHT + 1;
            case PENROSE_REACTOR -> Structures.REACTOR_RADIUS * 2 + 2;
            case JET_FORGE -> io.github.genichimaruo.singulo.forge.JetForgeLayout.W;
            default -> kind.defaultSize() + 1;
        };
        return 8 + extent;
    }

    /** 画面を開いたままでいられるか（プレイヤーとコントローラーの距離）。 */
    public static boolean withinMenuReach(net.minecraft.world.entity.player.Player player, BlockPos pos) {
        double reach = menuReach(player.level(), pos);
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= reach * reach;
    }

    /** 加速器の一辺の上限（部品からコントローラーを探す範囲）。 */
    private static final int SEARCH = 33;

    /**
     * 部品 part を含む、形成済みのマルチブロックのコントローラーの位置。なければ null。
     * 近くのコントローラーを探し、設計図（4つの向きのうち、いちばん一致するもの）に part が入っているかで決める。
     */
    @Nullable
    public static BlockPos controllerOf(net.minecraft.world.level.Level level, BlockPos part) {
        return controllersOf(level, part).stream().min(Comparator.comparingDouble(part::distSqr)).orElse(null);
    }

    /** 画面は最寄りの1台を使うが、撤去時には同じ部品を使うほかの機械も保護する。 */
    public static List<BlockPos> controllersOf(net.minecraft.world.level.Level level, BlockPos part) {
        if (!LoadedChunks.at(level, part) || !isPartBlock(level.getBlockState(part).getBlock())) {
            return List.of();
        }
        // 搬入出ポートは、つながっているコントローラーがわかっている（クライアントにも同期している）
        if (level.getBlockEntity(part) instanceof PortBlockEntity port && port.controllerPos() != null) {
            BlockPos c = port.controllerPos();
            if (!LoadedChunks.at(level, c)) return List.of();
            Kind kind = kindOf(level.getBlockState(c).getBlock());
            return kind != null && formedSize(level, c, kind) > 0 ? List.of(c) : List.of();
        }
        var controllers = new ArrayList<BlockPos>();
        int minCx = (part.getX() - SEARCH) >> 4, maxCx = (part.getX() + SEARCH) >> 4;
        int minCz = (part.getZ() - SEARCH) >> 4, maxCz = (part.getZ() + SEARCH) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                var chunk = LoadedChunks.get(level, cx, cz);
                if (chunk == null) continue;
                for (BlockPos c : chunk.getBlockEntitiesPos()) {
                    if (Math.abs(c.getX() - part.getX()) > SEARCH || Math.abs(c.getY() - part.getY()) > SEARCH
                            || Math.abs(c.getZ() - part.getZ()) > SEARCH) {
                        continue;
                    }
                    Kind kind = kindOf(level.getBlockState(c).getBlock());
                    if (kind == null) {
                        continue;
                    }
                    if (contains(level, c, kind, part)) controllers.add(c.immutable());
                }
            }
        }
        return controllers;
    }

    private static boolean contains(net.minecraft.world.level.Level level, BlockPos c, Kind kind, BlockPos part) {
        int size = formedSize(level, c, kind);
        if (size <= 0) {
            return false;
        }
        Map<BlockPos, BlockState> bestLayout = null;
        int bestScore = -1;
        for (Direction back : Direction.Plane.HORIZONTAL) {
            Map<BlockPos, BlockState> layout = layout(kind, c, back, size);
            int score = 0;
            for (Map.Entry<BlockPos, BlockState> e : layout.entrySet()) {
                var actual = LoadedChunks.state(level, e.getKey());
                if (actual != null && matches(e.getValue(), actual)) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestLayout = layout;
            }
        }
        BlockState want = bestLayout == null ? null : bestLayout.get(part);
        return want != null && !want.isAir();
    }

    /** 組むのに要るブロックと個数（いちばん小さい形で数える。コントローラーが先頭）。JEI の説明に使う。 */
    public static java.util.LinkedHashMap<Block, Integer> partCounts(Kind kind) {
        java.util.LinkedHashMap<Block, Integer> counts = new java.util.LinkedHashMap<>();
        counts.put(controllerBlock(kind), 1);
        for (BlockState s : layout(kind, BlockPos.ZERO, Direction.NORTH, kind.defaultSize()).values()) {
            if (!s.isAir() && s.getBlock() != controllerBlock(kind)) {
                counts.merge(s.getBlock(), 1, Integer::sum);
            }
        }
        return counts;
    }

    public static boolean matches(BlockState want, BlockState have) {
        return want.isAir() ? have.isAir() : have.is(want.getBlock());
    }

    /**
     * 外装板の位置（panel）では、形の判定と同じく、マルチブロック搬入出ポート・ワームホール生成器のポート・
     * （受け付ける形なら）コラプサー内張りも正しいブロックと見なす。投影とチャットの報告が使う。
     */
    public static boolean matches(BlockState want, BlockState have, boolean panel, boolean lining) {
        if (matches(want, have)) {
            return true;
        }
        if (!panel) {
            return false;
        }
        return have.is(SinguloBlocks.MULTIBLOCK_PORT.get())
                || have.is(SinguloBlocks.WORMHOLE_GENERATOR_PORT.get()) && want.is(SinguloBlocks.WORMHOLE_GENERATOR_SHELL.get())
                || lining && have.is(SinguloBlocks.COLLAPSAR_LINING.get());
    }
}
