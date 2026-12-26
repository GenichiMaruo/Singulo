package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.world.LoadedChunks;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** ブロックを外す前に、支えを失って一緒に外れる松明・草・看板・扉の片割れを調べる。世界は変えず、外した所だけを空気に見せる。 */
public final class LostSupport implements LevelReader, net.minecraft.world.level.ScheduledTickAccess {
    private static final int LIMIT = 512;
    private final ServerLevel level;
    private final LongOpenHashSet gone = new LongOpenHashSet();

    private LostSupport(ServerLevel level) {
        this.level = level;
    }

    /** removed を外すと外れる物を、外れる順に返す。stays に合う物は調べない。多すぎて数え切れなければ null。 */
    @Nullable
    static Map<BlockPos, BlockState> of(ServerLevel level, BlockPos removed, BiPredicate<BlockPos, BlockState> stays) {
        return of(level, removed, stays, (pos, state) -> true);
    }

    /** 連鎖が保護範囲や未読み込みのチャンクに届いたら、その先をたどらず null で中断する。 */
    @Nullable
    public static Map<BlockPos, BlockState> of(ServerLevel level, BlockPos removed, BiPredicate<BlockPos, BlockState> stays,
                                               BiPredicate<BlockPos, BlockState> allowed) {
        var view = new LostSupport(level);
        var falling = new LinkedHashMap<BlockPos, BlockState>();
        var queue = new ArrayList<BlockPos>();
        queue.add(removed);
        view.gone.add(removed.asLong());
        for (int i = 0; i < queue.size(); i++) {
            var from = queue.get(i);
            for (var side : Direction.values()) {
                var pos = from.relative(side);
                if (view.gone.contains(pos.asLong())) continue;
                var state = LoadedChunks.state(level, pos);
                if (state == null) return null;
                if (state.isAir() || stays.test(pos, state) || !view.falls(state, pos, side.getOpposite(), from)) continue;
                if (falling.size() == LIMIT || !allowed.test(pos, state)) return null;
                view.gone.add(pos.asLong());
                falling.put(pos, state);
                queue.add(pos);
            }
        }
        return falling;
    }

    /** 扉や背の高い草の片割れは、支えではなく相方を見て外れる。 */
    private boolean falls(BlockState state, BlockPos pos, Direction side, BlockPos from) {
        // 坂のレールは真下のほかに高い側の隣も支えにする。後者は neighborChanged で初めて判定される。
        if (state.getBlock() instanceof BaseRailBlock rail) {
            var uphill = switch (rail.getRailDirection(state, level, pos, null)) {
                case ASCENDING_EAST -> Direction.EAST;
                case ASCENDING_WEST -> Direction.WEST;
                case ASCENDING_NORTH -> Direction.NORTH;
                case ASCENDING_SOUTH -> Direction.SOUTH;
                default -> null;
            };
            if (side == uphill) return true;
        }
        return !state.canSurvive(this, pos) || !state.isCollisionShapeFullBlock(level, pos)
                && state.updateShape(this, this, pos, side, from, Blocks.AIR.defaultBlockState(), net.minecraft.util.RandomSource.create(pos.asLong())).isAir();
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return gone.contains(pos.asLong()) ? Blocks.AIR.defaultBlockState() : level.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return gone.contains(pos.asLong()) ? Fluids.EMPTY.defaultFluidState() : level.getFluidState(pos);
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return gone.contains(pos.asLong()) ? null : level.getBlockEntity(pos);
    }

    @Nullable
    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
        return level.getChunk(x, z, status, load);
    }

    @SuppressWarnings("deprecation")
    @Override
    public boolean hasChunk(int x, int z) {
        return LoadedChunks.ready(level, x, z);
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return level.getHeight(type, x, z);
    }

    @Override
    public int getSkyDarken() {
        return level.getSkyDarken();
    }

    @Override
    public BiomeManager getBiomeManager() {
        return level.getBiomeManager();
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return level.getUncachedNoiseBiome(x, y, z);
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @SuppressWarnings("deprecation")
    @Override
    public int getSeaLevel() {
        return level.getSeaLevel();
    }

    @Override
    public DimensionType dimensionType() {
        return level.dimensionType();
    }

    @Override
    public RegistryAccess registryAccess() {
        return level.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return level.enabledFeatures();
    }

    @Override
    public net.minecraft.world.attribute.EnvironmentAttributeReader environmentAttributes() {
        return level.environmentAttributes();
    }

    @Override
    public <T> net.minecraft.world.ticks.ScheduledTick<T> createTick(BlockPos pos, T type, int delay,
            net.minecraft.world.ticks.TickPriority priority) {
        return level.createTick(pos, type, delay, priority);
    }

    @Override
    public <T> net.minecraft.world.ticks.ScheduledTick<T> createTick(BlockPos pos, T type, int delay) {
        return level.createTick(pos, type, delay);
    }

    @Override
    public net.minecraft.world.ticks.LevelTickAccess<net.minecraft.world.level.block.Block> getBlockTicks() {
        return net.minecraft.world.ticks.BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public net.minecraft.world.ticks.LevelTickAccess<net.minecraft.world.level.material.Fluid> getFluidTicks() {
        return net.minecraft.world.ticks.BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return level.getWorldBorder();
    }

    @Override
    public List<VoxelShape> getEntityCollisions(@Nullable Entity entity, AABB box) {
        return level.getEntityCollisions(entity, box);
    }
}
