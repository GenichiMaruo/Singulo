package io.github.genichimaruo.singulo.block;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;

/**
 * 同じガラスどうしの境目を描かない（0.20.0）。バニラのガラスは同じブロックとの間の面だけを消すので、ガラスとその階段の間にも
 * 枠が出ていた。ここでは、ガラスの階段と元のガラス、同じガラスの階段どうしの間の面も消す。
 * 相手の面が部分だけ（階段の上の段の側など）なら、消すと穴が見えるので消さない。
 */
public final class GlassJoin {
    private GlassJoin() {}

    /** 階段 stairs の、toward 側の面がすき間なく埋まっているか（階段の形は状態だけで決まる）。 */
    public static boolean fullFace(BlockState stairs, Direction toward) {
        return Block.isFaceFull(stairs.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), toward);
    }

    /**
     * ガラスの面をつなぐときに使う 2×2×2 の区画。区画 (x, y, z) が埋まっていればビット x + 2y + 4z が立つ。
     * 塀の柱と腕はどの区画も丸ごと覆わない。中心だけで判定すると、柱の角 (4/16, 4/16) が区画の中心に
     * 重なり、下のガラスの上面が 1/4 欠ける。塀の実際の形が必要な水や塀どうしの接続には {@link #grid} を使う。
     */
    public static int filledOctants(BlockState shape) {
        if (shape.getBlock() instanceof WallBlock) return 0;
        Grid grid = grid(shape);
        int bits = 0;
        for (int i = 0; i < 8; i++) {
            if (grid.filledAt((i & 1) * 0.5 + 0.25, (i >> 1 & 1) * 0.5 + 0.25, (i >> 2 & 1) * 0.5 + 0.25)) {
                bits |= 1 << i;
            }
        }
        return bits;
    }

    private static final java.util.Map<BlockState, Grid> GRIDS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * 形（階段・ハーフブロック・塀）を、その箱の境目で切った格子の区画と、ガラスで埋まっている区画（0.24.0。水に浸かったガラスの水を、
     * 空いている区画だけに描くため）。階段・ハーフブロックの境目は 0・0.5・1 なので、2×2×2 の区画（{@link #filledOctants}）と同じ。
     * 塀の柱（4/16〜12/16）と腕（5/16〜11/16、高さ 14/16）のように、半分で切れない形も区画に分けられる。
     */
    public record Grid(float[] xs, float[] ys, float[] zs, boolean[] filled) {
        public int nx() { return xs.length - 1; }
        public int ny() { return ys.length - 1; }
        public int nz() { return zs.length - 1; }

        public boolean filled(int i, int j, int k) {
            return filled[i + nx() * (j + ny() * k)];
        }

        public boolean any() {
            for (boolean f : filled) if (f) return true;
            return false;
        }

        /** 点 (x, y, z)（ブロックの中の座標）がガラスの中か。 */
        public boolean filledAt(double x, double y, double z) {
            int i = find(xs, x), j = find(ys, y), k = find(zs, z);
            return i >= 0 && j >= 0 && k >= 0 && filled(i, j, k);
        }

        private static int find(float[] cuts, double at) {
            for (int i = 0; i + 1 < cuts.length; i++) {
                if (at >= cuts[i] && at < cuts[i + 1]) return i;
            }
            return at == cuts[cuts.length - 1] ? cuts.length - 2 : -1;
        }
    }

    public static Grid grid(BlockState shape) {
        return GRIDS.computeIfAbsent(shape, s -> {
            var boxes = s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs();
            float[][] cuts = new float[3][];
            for (int axis = 0; axis < 3; axis++) {
                java.util.TreeSet<Float> at = new java.util.TreeSet<>(java.util.List.of(0F, 1F));
                for (var box : boxes) {
                    Direction.Axis a = Direction.Axis.values()[axis];
                    at.add((float) Math.max(0, Math.min(1, box.min(a))));
                    at.add((float) Math.max(0, Math.min(1, box.max(a))));
                }
                cuts[axis] = new float[at.size()];
                int n = 0;
                for (float f : at) cuts[axis][n++] = f;
            }
            int nx = cuts[0].length - 1, ny = cuts[1].length - 1, nz = cuts[2].length - 1;
            boolean[] filled = new boolean[nx * ny * nz];
            for (int k = 0; k < nz; k++) {
                for (int j = 0; j < ny; j++) {
                    for (int i = 0; i < nx; i++) {
                        double x = (cuts[0][i] + cuts[0][i + 1]) / 2, y = (cuts[1][j] + cuts[1][j + 1]) / 2, z = (cuts[2][k] + cuts[2][k + 1]) / 2;
                        for (var box : boxes) {
                            if (box.contains(x, y, z)) {
                                filled[i + nx * (j + ny * k)] = true;
                                break;
                            }
                        }
                    }
                }
            }
            return new Grid(cuts[0], cuts[1], cuts[2], filled);
        });
    }

    /**
     * 形を変えたガラス（階段・ハーフブロック・塀）の、向き direction の面を描かないか。元のガラスに接する面と、同じガラスの形に
     * 覆われた面は描かない。どちらでもなければ null（ブロックのふつうの決まりに任せる）。
     */
    @Nullable
    static Boolean skipShaped(Block glass, BlockState state, BlockState adjacent, Direction direction) {
        if (adjacent.is(glass)) {
            return true;
        }
        BlockState part = matchingPart(adjacent, glass);
        return part != null ? covered(state, part, direction) : null;
    }

    /** 元のガラスの形を変えたもの（階段・ハーフブロック・塀）。 */
    public interface Shaped {
        Block base();
    }

    /** s が base のガラスの階段・ハーフブロックか。 */
    public static boolean shapedOf(BlockState s, Block base) {
        return s.getBlock() instanceof Shaped shaped && shaped.base() == base;
    }

    /**
     * 0.23.0: 境目を描かないガラスの仲間か。この作品のガラス（白・黒・コラプサー・四芒星・遺構・研究所のガラス）と、その階段・
     * ハーフブロック・重ねハーフブロックは、種類が違っても同じガラスのように扱い、接する面を描かない。アンドロイド用のガラスは入らない
     * （つながって見える模様と、アンドロイドの通り抜けがあるので）。
     */
    public static boolean inFamily(BlockState state) {
        Block b = state.getBlock();
        return b instanceof Glass || b instanceof MixedGlassSlab || b instanceof MixedPanelGlassSlab
                || b instanceof Shaped shaped && shaped.base() instanceof Glass;
    }

    /**
     * Shape occupied by the requested glass material at this position. Glass of the shared family ({@link #inFamily})
     * counts as the same material, so the whole neighbouring shape is returned.
     */
    @Nullable public static BlockState matchingPart(BlockState state, Block glass) {
        if (state.is(glass) || shapedOf(state, glass)) return state;
        if (glass instanceof Glass && inFamily(state)) return state;
        if (!(state.getBlock() instanceof MixedGlassSlab)) return null;
        // 重ねたハーフブロックのうち、そのガラスの方（違うガラスどうしなので、合うのは多くても1つ）
        for (boolean top : new boolean[] {false, true}) {
            BlockState half = MixedGlassSlab.half(state, top);
            if (shapedOf(half, glass)) return half;
        }
        return null;
    }

    /** self の direction 側の面が、隣の adjacent の形ですき間なく覆われているか（覆われていれば描かない）。 */
    public static boolean covered(BlockState self, BlockState adjacent, Direction direction) {
        return net.minecraft.world.phys.shapes.Shapes.blockOccludes(self.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO),
                adjacent.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), direction);
    }

    /**
     * 透けるガラス（ホワイトガラスパネル・黒色強化ガラスなど）。同じガラスの階段・ハーフブロックの、埋まった面との間も描かない。
     * 0.23.0: 種類の違うガラスの仲間（{@link #inFamily}）との間も描かない。
     */
    public static class Glass extends TransparentBlock {
        public Glass(Properties properties) {
            super(properties);
        }

        @Override
        protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
            BlockState part = matchingPart(adjacent, this);
            if (part != null) return fullFace(part, direction.getOpposite());
            return super.skipRendering(state, adjacent, direction);
        }
    }

    /** ガラスの階段。元のガラスとの間と、同じガラスの階段・ハーフブロックに覆われた面を描かない。 */
    public static class Stairs extends StairBlock implements Shaped {
        private final Supplier<Block> base;

        public Stairs(Supplier<Block> base, Properties properties) {
            super(base.get().defaultBlockState(), properties);
            this.base = base;
        }

        @Override
        public Block base() {
            return base.get();
        }

        @Override
        protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
            Boolean skip = skipShaped(base.get(), state, adjacent, direction);
            return skip != null ? skip : super.skipRendering(state, adjacent, direction);
        }
    }

    /** ガラスのハーフブロック（0.21.0）。元のガラスとの間と、同じガラスの階段・ハーフブロックに覆われた面を描かない。 */
    public static class Slab extends net.minecraft.world.level.block.SlabBlock implements Shaped {
        private final Supplier<Block> base;

        public Slab(Supplier<Block> base, Properties properties) {
            super(properties);
            this.base = base;
        }

        @Override
        public Block base() {
            return base.get();
        }

        @Override
        protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
            Boolean skip = skipShaped(base.get(), state, adjacent, direction);
            return skip != null ? skip : super.skipRendering(state, adjacent, direction);
        }
    }

    /**
     * ガラスの塀（0.24.0）。元のガラスとの間と、同じガラスの塀・階段・ハーフブロックに覆われた面を描かない（塀どうしの腕のつなぎ目など）。
     * 水に浸かると、ガラスの中には水が入っていないように見せる（client/GlassStairsWater）。
     * 腕の端の枠は、描くときに隣を見て決める（client/GlassWallModel。状態を増やさない）。
     */
    public static class Wall extends net.minecraft.world.level.block.WallBlock implements Shaped {
        private final Supplier<Block> base;

        public Wall(Supplier<Block> base, Properties properties) {
            super(properties);
            this.base = base;
        }

        @Override
        public Block base() {
            return base.get();
        }

        @Override
        protected boolean skipRendering(BlockState state, BlockState adjacent, Direction direction) {
            // 氷と薄氷は上面を描くので、同じ高さに重なる塀の底面（表裏）だけを隠す。
            if (direction == Direction.DOWN && adjacent.getBlock() instanceof IceBlock) return true;
            Boolean skip = skipShaped(base.get(), state, adjacent, direction);
            return skip != null ? skip : super.skipRendering(state, adjacent, direction);
        }

        /** 向き d の腕の状態。 */
        public static WallSide side(BlockState state, Direction d) {
            return state.getValue(switch (d) {
                case NORTH -> net.minecraft.world.level.block.WallBlock.NORTH;
                case EAST -> net.minecraft.world.level.block.WallBlock.EAST;
                case SOUTH -> net.minecraft.world.level.block.WallBlock.SOUTH;
                default -> net.minecraft.world.level.block.WallBlock.WEST;
            });
        }

        /** 柱なしの十字だけ、中央を通る腕の軸を返す。上に板ガラスなどがあると高い腕が中央まで続く。 */
        public static Direction.@Nullable Axis crossAxis(BlockState state) {
            if (state.getValue(UP)) return null;
            for (Direction d : Direction.Plane.HORIZONTAL) if (side(state, d) == WallSide.NONE) return null;
            boolean tallX = side(state, Direction.EAST) == WallSide.TALL && side(state, Direction.WEST) == WallSide.TALL;
            boolean tallZ = side(state, Direction.NORTH) == WallSide.TALL && side(state, Direction.SOUTH) == WallSide.TALL;
            return tallX && !tallZ ? Direction.Axis.X : Direction.Axis.Z;
        }

        /**
         * 縦に重ねた同じ塀との境目を描かないか（0.25.0）。アンドロイド用のガラス（隣とつながって1枚に見える無地のガラス）の塀だけ。
         * ほかのガラスの塀は、ブロックごとに枠のあるガラス板に見せるので、重ねても境目を描く。
         */
        public boolean seamless() {
            return false;
        }

        /** 縦の向き vertical（UP か DOWN）に重なった、境目を描かない相手（同じ塀）の状態。なければ null。 */
        @Nullable
        public BlockState stacked(net.minecraft.world.level.BlockGetter level, BlockPos pos, Direction vertical) {
            if (!seamless()) return null;
            BlockState n = level.getBlockState(pos.relative(vertical));
            return n.is(this) ? n : null;
        }

        /**
         * 縦の向き vertical に重なった相手 partner の中へ、自分（self）の面がガラスのまま続くか（0.25.0。続くなら、その境目に縁も面も描かない）。
         * 面は、向き facing と、境目の上の点 (x, z)（ブロックの中の座標。縦の面なら境目の辺の真ん中、上下の面なら面の真ん中）。
         * 縦の面: 相手にも同じ平面の、同じ側にガラスのある面がある。上下の面（境目に重なる面）: 相手のガラスが接して覆う。
         */
        public static boolean continuesInto(BlockState self, BlockState partner, Direction vertical, Direction facing, double x, double z) {
            double mine = vertical == Direction.UP ? 0.99 : 0.01, theirs = vertical == Direction.UP ? 0.01 : 0.99;
            Grid other = grid(partner);
            if (facing.getAxis() == Direction.Axis.Y) {
                return other.filledAt(x, theirs, z);
            }
            double e = 1.0 / 64, dx = facing.getStepX() * e, dz = facing.getStepZ() * e;
            Grid own = grid(self);
            boolean inside = own.filledAt(x - dx, mine, z - dz), outside = own.filledAt(x + dx, mine, z + dz);
            return inside != outside && other.filledAt(x - dx, theirs, z - dz) == inside && other.filledAt(x + dx, theirs, z + dz) == outside;
        }

        /**
         * 腕の端に枠を描く向き（ビット {@code Direction#get2DDataValue}）。腕の先が、同じガラスの塀・元のガラス・同じガラスの
         * 階段とハーフブロックへ続くときは描かず（ひと続きのガラスに見せる）、ほかの種類の塀・ブロックへつながるときだけ描く。
         */
        public int caps(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
            int caps = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (side(state, d) == WallSide.NONE) continue;
                BlockState n = level.getBlockState(pos.relative(d));
                if (!(n.is(this) || n.is(base.get()) || shapedOf(n, base.get()))) caps |= 1 << d.get2DDataValue();
            }
            return caps;
        }
    }

    /** White panel, black reinforced and collapsar reinforced glass slabs share vanilla slab placement rules and stack with each other. */
    public static final class PairSlab extends Slab implements MixedPanelGlassSlab.Stackable {
        public PairSlab(Supplier<Block> base, Properties properties) { super(base, properties); }

        @Override public boolean fits(BlockState existing, BlockPlaceContext context) {
            return super.canBeReplaced(existing, context);
        }

        @Override protected boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
            // Vanilla checks the held item against "this", and the hit against the existing slab's shape.
            // 0.23.0: panel slabs stack onto glass slabs too ({@link MixedPanelGlassSlab}).
            return Block.byItem(context.getItemInHand().getItem()) instanceof MixedPanelGlassSlab.Stackable held && held.fits(state, context);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState existing = context.getLevel().getBlockState(context.getClickedPos());
            BlockState withPanel = MixedPanelGlassSlab.stack(existing, this);
            if (withPanel != null) return withPanel;
            if (existing.getBlock() instanceof PairSlab other && other != this && existing.getValue(TYPE) != SlabType.DOUBLE) {
                MixedGlassSlab.Glass mine = MixedGlassSlab.Glass.of(base()), theirs = MixedGlassSlab.Glass.of(other.base());
                if (mine != null && theirs != null && mine != theirs) {
                    boolean theirsOnTop = existing.getValue(TYPE) == SlabType.TOP;
                    return MixedGlassSlab.of(theirsOnTop ? mine : theirs, theirsOnTop ? theirs : mine);
                }
            }
            return super.getStateForPlacement(context);
        }
    }
}
