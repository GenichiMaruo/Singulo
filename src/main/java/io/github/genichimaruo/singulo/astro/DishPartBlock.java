package io.github.genichimaruo.singulo.astro;

import com.mojang.serialization.MapCodec;
import io.github.genichimaruo.singulo.multiblock.PartBlock;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 天文観測所（電波望遠鏡）の部品（0.26.0）。形ができると、コアが部品を「組み上がった」（{@link #FORMED}）にし、
 * 部品のブロックは見えなくなって、コアの描き手（ObservatoryRenderer）がなめらかなパラボラアンテナとして描く。
 * 当たり判定と選択枠はそのまま（壊したり乗ったりできる）。
 * <p>
 * 組み上がった部品は {@link #RECHECK} ごとに、自分を含む形のできたコアが下にあるかを確かめ、なければ元に戻る
 * （コアを壊した・コアのある所が読み込まれていない、などのとき）。読み込まれていない位置は読まない。
 */
public class DishPartBlock extends PartBlock {
    public static final BooleanProperty FORMED = BooleanProperty.create("formed");
    public static final int RECHECK = 40;

    private final VoxelShape shape;

    public DishPartBlock(Properties properties, Role role, VoxelShape shape) {
        super(properties, role);
        this.shape = shape;
        registerDefaultState(stateDefinition.any().setValue(FORMED, false));
    }

    public DishPartBlock(Properties properties, Role role) {
        this(properties, role, Shapes.block());
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return simpleCodec(p -> new DishPartBlock(p, role(), shape));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FORMED);
    }

    public static boolean formed(BlockState state) {
        return state.hasProperty(FORMED) && state.getValue(FORMED);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(FORMED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shape;
    }

    /** 組み上がっているあいだは、となりの面を隠さない（見えない部品の向こうが抜けて見えないように）。 */
    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(FORMED) ? Shapes.empty() : super.getOcclusionShape(state, level, pos);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(FORMED)) return;
        if (ObservatoryBlockEntity.holds(level, pos)) {
            level.scheduleTick(pos, this, RECHECK);
        } else {
            level.setBlock(pos, state.setValue(FORMED, false), Block.UPDATE_CLIENTS);
        }
    }

    /** 組み上がり（{@code formed}）を変える。変わったときだけ書き、組み上がったら見直しを予約する。 */
    static void set(ServerLevel level, BlockPos pos, boolean formed) {
        BlockState state = LoadedChunks.state(level, pos);
        if (state == null || !(state.getBlock() instanceof DishPartBlock block) || state.getValue(FORMED) == formed) return;
        level.setBlock(pos, state.setValue(FORMED, formed), Block.UPDATE_CLIENTS);
        if (formed) level.scheduleTick(pos, block, RECHECK);
    }
}
