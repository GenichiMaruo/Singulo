package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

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
        if (!level.isInWorldBounds(pos)) return false;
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

    /** Arena anchors from disk must be local to the boss before they can drive world lookups. */
    static boolean localAnchor(Entity boss, Vec3 point) {
        return point.distanceToSqr(boss.position()) <= 64 * 64
                && boss.level().isInWorldBounds(BlockPos.containing(point));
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

    void load(Level level, CompoundTag tag, String key, @Nullable Vec3 center, double radius, @Nullable String legacyKey) {
        placed.clear();
        if (center == null) return;
        int side = 2 * (int) Math.ceil(radius) + 1;
        int limit = side * side;
        var blocks = level.holderLookup(Registries.BLOCK);
        ListTag list = tag.getListOrEmpty(key);
        for (int i = 0; i < Math.min(list.size(), limit); i++) {
            CompoundTag e = list.getCompoundOrEmpty(i);
            if (!(e.get("pos") instanceof LongTag) || !(e.get("was") instanceof CompoundTag original)) continue;
            BlockPos pos = BlockPos.of(e.getLongOr("pos", 0));
            if (!level.isInWorldBounds(pos) || !onFloor(pos, center, radius)) continue;
            BlockState state = readOriginal(blocks, original);
            if (state != null && (state.isAir() || state.canBeReplaced())) placed.putIfAbsent(pos, state);
        }
        if (legacyKey != null) {
            // Older Archivists recorded only positions. Restore air for those cells.
            long[] old = tag.getLongArray(legacyKey).orElseGet(() -> new long[0]);
            for (int i = 0; i < Math.min(old.length, limit); i++) {
                BlockPos pos = BlockPos.of(old[i]);
                if (level.isInWorldBounds(pos) && onFloor(pos, center, radius)) placed.putIfAbsent(pos, Blocks.AIR.defaultBlockState());
            }
        }
    }

    @Nullable
    private static BlockState readOriginal(HolderGetter<Block> blocks, CompoundTag saved) {
        if (!(saved.get("Name") instanceof StringTag)) return null;
        Identifier name = Identifier.tryParse(saved.getStringOr("Name", ""));
        if (name == null) return null;
        var holder = blocks.get(ResourceKey.create(Registries.BLOCK, name));
        if (holder.isEmpty()) return null;
        Block block = holder.get().value();
        BlockState state = block.defaultBlockState();
        if (!saved.contains("Properties")) return state;
        if (!(saved.get("Properties") instanceof CompoundTag values)) return null;
        if (values.size() > state.getProperties().size()) return null;
        for (String key : values.getAllKeys()) {
            Property<?> property = block.getStateDefinition().getProperty(key);
            if (property == null || !(values.get(key) instanceof StringTag)) return null;
            state = withSavedValue(state, property, values.getStringOr(key, ""));
            if (state == null) return null;
        }
        return state;
    }

    @Nullable
    private static <T extends Comparable<T>> BlockState withSavedValue(BlockState state, Property<T> property, String text) {
        return property.getValue(text).map(value -> state.setValue(property, value)).orElse(null);
    }

    private static boolean onFloor(BlockPos pos, Vec3 center, double radius) {
        double dx = pos.getX() + .5 - center.x, dz = pos.getZ() + .5 - center.z;
        return pos.getY() == (int) center.y && dx * dx + dz * dz <= radius * radius;
    }
}
