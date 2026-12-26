package io.github.genichimaruo.singulo.nature;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 虚空捕集器。ジ・エンドの浮島の縁など、真下が奈落まで何もない所に置くと、虚空から湧く塵を集める。
 * ジ・エンドの外や、真下に1ブロックでも何かある所では動かない。MAX_TICKS tick（既定1分）に1個。
 */
public class VoidCollectorBlockEntity extends EnvironmentCollectorBlockEntity {
    public static final int MAX_TICKS = 1200;

    public VoidCollectorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.VOID_COLLECTOR.get(), pos, state);
    }

    /** 真下が奈落まで空いているか（ジ・エンドだけ）。 */
    public static boolean overVoid(Level level, BlockPos pos) {
        if (level.dimension() != Level.END) {
            return false;
        }
        var chunk = LoadedChunks.get(level, pos);
        if (chunk == null) return false;
        // 同じ列だけを調べる。空気しかない区切りは16段まとめて飛ばす。
        int top = pos.getY() - 1;
        int first = level.getSectionIndex(top);
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        for (int i = first; i >= 0; i--) {
            var section = chunk.getSection(i);
            if (section.hasOnlyAir()) continue;
            for (int y = i == first ? top & 15 : 15; y >= 0; y--) {
                if (!section.getBlockState(x, y, z).isAir()) return false;
            }
        }
        return true;
    }

    @Override
    protected double rateAt(Level level, BlockPos pos) {
        return overVoid(level, pos) ? 1.0 : 0.0;
    }

    @Override
    protected String product() {
        return "void_dust";
    }

    @Override
    protected String collectSound() {
        return "void_collector.collect";
    }

    @Override
    protected int ticksAtMax() {
        return MAX_TICKS;
    }

    @Override
    protected String messageKey() {
        return "message.singulo.void_collector";
    }
}
