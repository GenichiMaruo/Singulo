package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** 任意の工程から撮影を始められるよう、本番の設計範囲と手すりの判定で足場を復元する。 */
public final class Mv2Scaffolds {
    private Mv2Scaffolds() {}

    public static List<BlockPos> raise(ServerLevel level, BlockPos station, ConstructionPlan plan, int layer) {
        var scaffold = SinguloBlocks.CONSTRUCTION_SCAFFOLD.get();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        var floor = new ArrayList<BlockPos>();
        int y = station.getY() + layer - 1;
        for (var pos : BlockPos.betweenClosed(plan.low.atY(y), plan.high.atY(y))) {
            if (level.getBlockState(pos.below()).is(scaffold)) {
                level.setBlock(pos.below(), Blocks.AIR.defaultBlockState(), flags);
            }
            if (level.isEmptyBlock(pos) && plan.onFloor(pos.above(), layer)) {
                level.setBlock(pos, scaffold.defaultBlockState(), flags);
                floor.add(pos.immutable());
            }
        }
        for (var pos : floor) {
            level.setBlock(pos, scaffold.connected(level, pos, plan.low, plan.high, plan.shaft), flags);
            if (level.getBlockEntity(pos) instanceof ConstructionScaffoldBlock.Anchor anchor) anchor.station = station;
        }
        return floor;
    }
}
