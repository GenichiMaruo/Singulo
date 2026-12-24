package io.github.genichimaruo.singulo.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** 固定されたブロックエンティティの六面。使った方角の座標だけを本体と同じ寿命で持ち、接続先や向きは保存しない。 */
public final class AdjacentPositions {
    private static final int COUNT = Direction.values().length;
    private final BlockPos origin;
    private final BlockPos[] sides = new BlockPos[COUNT];

    public AdjacentPositions(BlockPos origin) {
        this.origin = origin.immutable();
    }

    public BlockPos at(Direction side) {
        int index = side.ordinal();
        BlockPos pos = sides[index];
        if (pos == null) sides[index] = pos = origin.relative(side);
        return pos;
    }
}
