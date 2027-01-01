package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class TestBlocks {
    private TestBlocks() {}

    public static boolean breakCharge(Level level, BlockPos pos, Player player) {
        var state = level.getBlockState(pos);
        var charge = (BlackHoleChargeBlock) state.getBlock();
        boolean harvest = charge.disarmForHarvest(level, pos, player);
        charge.playerWillDestroy(level, pos, state, player);
        return level.removeBlock(pos, false) && harvest;
    }

    public static float resistance(BlockState state, Level level, BlockPos pos, Explosion blast) {
        return new ExplosionDamageCalculator().getBlockExplosionResistance(
                blast, level, pos, state, state.getFluidState()).orElseThrow();
    }
}
