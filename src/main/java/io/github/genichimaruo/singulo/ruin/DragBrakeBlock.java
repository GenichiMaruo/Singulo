package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 制動器。沈んだ炉心区画の環状回廊の各区画の終わりにあり、壊せない。触れて下ろす（engaged）と、同じ区画（segment）の
 * 回転流の床（{@link FrameDragFloorBlock}）が {@value #REACH} ブロック以内で止まる。一度下ろすと戻らない。
 */
public class DragBrakeBlock extends Block {
    public static final BooleanProperty ENGAGED = BooleanProperty.create("engaged");
    public static final IntegerProperty SEGMENT = FrameDragFloorBlock.SEGMENT;
    /** 止める床を探す広さ（水平のブロック数と、上下のブロック数）。 */
    public static final int REACH = 48, REACH_Y = 8;

    public DragBrakeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(ENGAGED, false).setValue(SEGMENT, 0));
    }

    @Override
    public void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ENGAGED, SEGMENT);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        // 旧セーブで取り残された床も、下ろした制動器をもう一度調べると止まる。
        boolean engaged = state.getValue(ENGAGED);
        if (!engaged && !level.setBlock(pos, state.setValue(ENGAGED, true), Block.UPDATE_ALL)) return InteractionResult.CONSUME;
        int stopped = stop((ServerLevel) level, pos, state.getValue(SEGMENT));
        if (!engaged) {
            level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.6F, 0.5F);
            ((ServerLevel) level).sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0.02);
        }
        player.displayClientMessage(Component.translatable(!engaged || stopped > 0 ? "gui.singulo.brake.engaged" : "gui.singulo.brake.already"), true);
        return InteractionResult.CONSUME;
    }

    /** pos の周りの回転流の床を止める。今すぐ止めた数を返し、まだ読めないチャンクには停止を予約する。 */
    public static int stop(ServerLevel level, BlockPos pos, int segment) {
        int stopped = 0;
        for (int x = (pos.getX() - REACH) >> 4; x <= (pos.getX() + REACH) >> 4; x++) {
            for (int z = (pos.getZ() - REACH) >> 4; z <= (pos.getZ() + REACH) >> 4; z++) {
                var chunk = LoadedChunks.get(level, x, z);
                if (chunk == null) {
                    PendingBrakeStops.defer(level, x, z, pos, segment);
                } else {
                    stopped += stopInChunk(level, chunk, pos, segment);
                }
            }
        }
        return stopped;
    }

    static int stopInChunk(ServerLevel level, LevelChunk chunk, BlockPos pos, int segment) {
        Block floor = SinguloBlocks.FRAME_DRAG_FLOOR.get();
        java.util.function.Predicate<BlockState> moving = s -> s.is(floor) && s.getValue(FrameDragFloorBlock.ACTIVE)
                && s.getValue(SEGMENT) == segment;
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        int minY = Math.max(level.getMinBuildHeight(), pos.getY() - REACH_Y);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, pos.getY() + REACH_Y);
        int stopped = 0;
        for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
            var section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
            if (section.hasOnlyAir() || !section.maybeHas(moving)) continue;
            int y0 = sy << 4;
            // チャンク全体を走査せず、制動器の範囲と重なる部分だけを見る。
            for (var p : BlockPos.betweenClosed(Math.max(x0, pos.getX() - REACH), Math.max(y0, minY),
                    Math.max(z0, pos.getZ() - REACH), Math.min(x0 + 15, pos.getX() + REACH), Math.min(y0 + 15, maxY),
                    Math.min(z0 + 15, pos.getZ() + REACH))) {
                var state = section.getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
                if (moving.test(state)
                        && level.setBlock(p, state.setValue(FrameDragFloorBlock.ACTIVE, false), Block.UPDATE_CLIENTS)) {
                    stopped++;
                }
            }
        }
        return stopped;
    }
}
