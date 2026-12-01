package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import javax.annotation.Nullable;

final class NineTailsJetImpact {
    private NineTailsJetImpact() {}

    static void apply(ServerLevel level, BlockHitResult hit) {
        BlockPos pos = hit.getBlockPos();
        Direction face = hit.getDirection();
        BlockState state = level.getBlockState(pos);
        if (state.hasBlockEntity()) return;
        Block replacement = heatedBlock(state);
        if (replacement != null) {
            if (!level.setBlockAndUpdate(pos, replacement.defaultBlockState())) return;
        } else if (!igniteWood(level, pos, face, state)) {
            return;
        }

        Vec3 at = hit.getLocation().relative(face, 0.06);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 5, .09, .09, .09, .025);
        float pitch = 2.6F + (level.getRandom().nextFloat() - level.getRandom().nextFloat()) * .8F;
        level.playSound(null, at.x, at.y, at.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, .5F, pitch);
    }

    @Nullable
    private static Block heatedBlock(BlockState state) {
        if (state.is(BlockTags.STONE_BRICKS) && !state.is(Blocks.CRACKED_STONE_BRICKS)) return Blocks.CRACKED_STONE_BRICKS;
        if (state.is(Blocks.DEEPSLATE_BRICKS)) return Blocks.CRACKED_DEEPSLATE_BRICKS;
        if (state.is(Blocks.DEEPSLATE_TILES)) return Blocks.CRACKED_DEEPSLATE_TILES;
        if (state.is(Blocks.NETHER_BRICKS)) return Blocks.CRACKED_NETHER_BRICKS;
        if (state.is(Blocks.POLISHED_BLACKSTONE_BRICKS)) return Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS;
        if (state.is(SinguloBlocks.INTACT_RUIN_GLASS.get())) return SinguloBlocks.RUIN_GLASS.get();
        if (state.is(SinguloBlocks.RUIN_PANEL.get()) || state.is(SinguloBlocks.MOSSY_RUIN_PANEL.get())
                || state.is(SinguloBlocks.TILED_RUIN_PANEL.get()) || state.is(SinguloBlocks.VENTED_RUIN_PANEL.get())
                || state.is(SinguloBlocks.STRIPED_RUIN_PANEL.get()) || state.is(SinguloBlocks.SCORCHED_RUIN_PANEL.get())
                || state.is(SinguloBlocks.PRISTINE_RUIN_PANEL.get()) || state.is(SinguloBlocks.PRISTINE_RUIN_TILES.get())
                || state.is(SinguloBlocks.PRISTINE_RUIN_PILLAR.get())) return SinguloBlocks.CRACKED_RUIN_PANEL.get();
        if (state.is(BlockTags.SAND)) return SinguloBlocks.FULGURITE_BLOCK.get();
        if (state.is(Blocks.GRASS_BLOCK)) return Blocks.DIRT;
        if (state.is(Blocks.MUD)) return Blocks.CLAY;
        return null;
    }

    private static boolean igniteWood(ServerLevel level, BlockPos pos, Direction face, BlockState state) {
        if (!state.isFlammable(level, pos, face) || !(state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS)
                || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
                || state.is(BlockTags.WOODEN_FENCES) || state.is(BlockTags.FENCE_GATES))) return false;
        BlockPos air = pos.relative(face);
        if (!level.isEmptyBlock(air)) return false;
        BlockState fire = BaseFireBlock.getState(level, air);
        if (!fire.canSurvive(level, air)) return false;
        // Schedule before onPlace: vanilla keeps the first pending fire tick for this position.
        // Water or a player can still put it out immediately.
        if (fire.is(Blocks.FIRE)) level.scheduleTick(air, Blocks.FIRE, 160);
        return level.setBlockAndUpdate(air, fire);
    }
}
