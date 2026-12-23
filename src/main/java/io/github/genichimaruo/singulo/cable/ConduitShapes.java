package io.github.genichimaruo.singulo.cable;

import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * ケーブルとパイプの、中心と腕を合わせた形。中心4通り×つながる面64通りだけなので、一度作った形を使い回す。
 * バニラはタグを読み直すたび（ワールドを開くときなど）に、全部のブロックの全部の状態で形を尋ねる。水やカバーの違いまで含めて
 * 毎回合わせ直すと、それだけで何秒も止まる。
 */
public final class ConduitShapes {
    private final VoxelShape[] cores, arms;
    /** 描画のスレッドとサーバーのスレッドの両方が使う。同じ形を2回作ってしまっても害はない。 */
    private final AtomicReferenceArray<VoxelShape> joined;

    /** cores は {@link CableProfile.Straight} の順、arms は向きの順。 */
    public ConduitShapes(VoxelShape[] cores, VoxelShape[] arms) {
        this.cores = cores;
        this.arms = arms;
        joined = new AtomicReferenceArray<>(cores.length << arms.length);
    }

    /** カバーのない状態の形。 */
    public VoxelShape of(BlockState state) {
        int core = state.getValue(CableBlock.STRAIGHT).ordinal(), sides = 0;
        for (var e : CableBlock.CONNECTIONS.entrySet()) {
            if (state.getValue(e.getValue())) sides |= 1 << e.getKey().ordinal();
        }
        int index = core << arms.length | sides;
        VoxelShape shape = joined.get(index);
        if (shape != null) return shape;
        shape = cores[core];
        for (int i = 0; i < arms.length; i++) {
            if ((sides & 1 << i) != 0) shape = Shapes.or(shape, arms[i]);
        }
        joined.set(index, shape);
        return shape;
    }
}
