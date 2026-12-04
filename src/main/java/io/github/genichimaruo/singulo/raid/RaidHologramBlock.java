package io.github.genichimaruo.singulo.raid;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * ホログラムの足場（0.25.0）。防衛戦の架橋係が、足場のない所（谷・堀・崖・空中）に置く光の床。上を歩ける（部隊もプレイヤーも）。
 * アイテムはなく、壊しても何も落ちない。防衛戦が終わると（ビーコンが壊される＝負け・撤収・ビーコンが外される）消える。
 * ビーコンが覚えている分はその場で消し、そのとき読み込まれていなかった分は、{@link #CHECK} tick ごとの見回りで、
 * 近くに防衛戦をしているビーコンがなければ自分で消える。
 */
public class RaidHologramBlock extends HalfTransparentBlock {
    /** 近くに防衛戦をしているビーコンがあるか見回る間隔（tick）。 */
    static final int CHECK = 100;

    public RaidHologramBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
        super.onPlace(state, level, pos, old, moving);
        if (!level.isClientSide()) {
            level.scheduleTick(pos, this, CHECK);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (LureBeaconBlockEntity.defendingWithin(level, pos, LureBeaconBlockEntity.HOLOGRAM_RANGE + 8)) {
            level.scheduleTick(pos, this, CHECK);
        } else {
            vanish(level, pos);
        }
    }

    /** 光がほどけて消える。 */
    public static void vanish(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 3, 0.3, 0.3, 0.3, 0.01);
        if (level.getRandom().nextInt(4) == 0) {
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.BLOCKS, 0.4F, 1.8F);
        }
    }
}
