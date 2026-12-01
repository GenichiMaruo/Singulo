package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 戦いの間だけ、ボス部屋の床の欠けた所を埋めるホログラムの床（{@link ArenaHologramBlock}。最後の記録者と、九尾の力場 {@link ArenaHold}）。
 * 埋めた所と、そこにもとあったもの（水・草など）を覚え、戦いが終わったら戻す。覚えは保存する。
 */
final class HologramFloor {
    private final Map<BlockPos, BlockState> placed = new LinkedHashMap<>();

    boolean isEmpty() {
        return placed.isEmpty();
    }

    /** pos が欠けて（空気・水・草など置き換えられるもの）いれば、ホログラムで埋める。埋めたら true。 */
    boolean patch(ServerLevel level, BlockPos pos) {
        BlockState holo = SinguloBlocks.ARENA_HOLOGRAM.get().defaultBlockState();
        BlockState state = level.getBlockState(pos);
        if (state.is(holo.getBlock()) || !(state.isAir() || state.canBeReplaced())) {
            return false;
        }
        placed.putIfAbsent(pos.immutable(), state);
        level.setBlock(pos, holo, Block.UPDATE_ALL);
        return true;
    }

    /**
     * ホログラムを消し、もとあったものに戻す。いまもホログラムの所だけ戻す。読み込まれていないチャンクの所も読み込んで戻す
     * （飛ばすと、覚えを捨てたあとにホログラムが残り続ける）。
     */
    void clear(ServerLevel level) {
        Block holo = SinguloBlocks.ARENA_HOLOGRAM.get();
        for (var e : placed.entrySet()) {
            BlockPos pos = e.getKey();
            if (level.getBlockState(pos).is(holo)) {
                level.setBlock(pos, e.getValue(), Block.UPDATE_ALL);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 2, 0.3, 0.2, 0.3, 0.05);
            }
        }
        placed.clear();
    }

    /** 以前の版の保存（もとのものを覚えていない）から読んだ所: 空気に戻す。 */
    void rememberAir(BlockPos pos) {
        placed.putIfAbsent(pos, Blocks.AIR.defaultBlockState());
    }

    void save(CompoundTag tag, String key) {
        ListTag list = new ListTag();
        placed.forEach((pos, was) -> {
            CompoundTag e = new CompoundTag();
            e.putLong("pos", pos.asLong());
            e.put("was", NbtUtils.writeBlockState(was));
            list.add(e);
        });
        tag.put(key, list);
    }

    void load(Level level, CompoundTag tag, String key) {
        placed.clear();
        var blocks = level.holderLookup(Registries.BLOCK);
        for (Tag t : tag.getList(key, Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            placed.put(BlockPos.of(e.getLong("pos")), NbtUtils.readBlockState(blocks, e.getCompound("was")));
        }
    }
}
