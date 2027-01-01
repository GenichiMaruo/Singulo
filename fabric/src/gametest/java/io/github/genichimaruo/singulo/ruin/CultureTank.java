package io.github.genichimaruo.singulo.ruin;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;

/** RC1 GuardianCoreBlockEntity tank, confined to the original glass volume in the test arena. */
final class CultureTank implements GuardianCoreBlockEntity.CultureTank {
    private final Map<BlockPos, BlockState> panes = new LinkedHashMap<>();
    private int stage;

    private static boolean inside(BlockPos home, BlockPos p) {
        long dx = (long) p.getX() - home.getX(), dz = (long) p.getZ() - home.getZ();
        return p.getY() > home.getY() && p.getY() <= home.getY() + 9 && Math.abs(dx) <= 2 && Math.abs(dz) <= 2
                && dx * dx + dz * dz <= 2.6 * 2.6;
    }

    private static boolean glass(BlockState state) {
        return state.is(Blocks.GLASS) || state.is(Blocks.TINTED_GLASS) || state.getBlock() instanceof StainedGlassBlock
                || state.is(CultureGameTests.block("broken_ruin_glass")) || state.is(CultureGameTests.block("intact_ruin_glass"));
    }

    @Override public void prepare(ServerLevel level, BlockPos home) {
        if (panes.isEmpty()) {
            for (var p : BlockPos.betweenClosed(home.offset(-2, 1, -2), home.offset(2, 9, 2))) {
                if (inside(home, p) && level.isLoaded(p) && glass(level.getBlockState(p)))
                    panes.put(p.immutable(), level.getBlockState(p));
            }
        }
        restore(level);
        stage = 0;
    }

    @Override public void restore(ServerLevel level) {
        panes.forEach((p, state) -> {
            if (level.isLoaded(p) && (level.isEmptyBlock(p) || level.getBlockState(p).is(CultureGameTests.block("broken_ruin_glass"))))
                level.setBlock(p, state, Block.UPDATE_ALL);
        });
    }

    @Override public void emerge(ServerLevel level, BlockPos home, float progress) {
        if (stage == 0 && progress >= 0.35F) {
            stage++;
            var cracked = CultureGameTests.block("broken_ruin_glass").defaultBlockState();
            for (var p : panes.keySet()) if (level.isLoaded(p) && glass(level.getBlockState(p)))
                level.setBlock(p, cracked, Block.UPDATE_ALL);
            level.playSound(null, home.above(4), CultureGameTests.sound("containment_tank.crack"), SoundSource.HOSTILE, 2, 1);
        } else if (stage == 1 && progress >= 0.75F) {
            stage++;
            for (var p : panes.keySet()) if (level.isLoaded(p) && glass(level.getBlockState(p))) level.destroyBlock(p, false);
            level.playSound(null, home.above(4), CultureGameTests.sound("containment_tank.shatter"), SoundSource.HOSTILE, 3, 1);
        } else return;
        if (level.getBlockEntity(home) instanceof GuardianCoreBlockEntity core) core.setChanged();
    }

    @Override public void save(CompoundTag tag) {
        var list = new ListTag();
        panes.forEach((p, state) -> {
            var entry = new CompoundTag();
            entry.put("pos", NbtUtils.writeBlockPos(p));
            entry.put("state", NbtUtils.writeBlockState(state));
            list.add(entry);
        });
        tag.put("tank", list);
        tag.putInt("fabric_tank_stage", stage);
    }

    @Override public void load(BlockPos home, CompoundTag tag, HolderLookup.Provider registries) {
        stage = Math.clamp(tag.getInt("fabric_tank_stage"), 0, 2);
        for (var raw : tag.getList("tank", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            var state = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), entry.getCompound("state"));
            if (glass(state)) NbtUtils.readBlockPos(entry, "pos").filter(p -> inside(home, p)).ifPresent(p -> panes.put(p, state));
        }
    }
}
