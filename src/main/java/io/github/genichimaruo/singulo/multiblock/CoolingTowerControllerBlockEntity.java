package io.github.genichimaruo.singulo.multiblock;

import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 極低温冷却塔のコントローラ。双曲面の塔（高さ7〜15、形は Shapes.tower）。高いほど速い（高さ÷5倍。1回あたりの電力は同じなので、
 * 毎tickの電力もそのぶん増える）。
 * 高さ10以上で液体ヘリウムを作れる。形は20 tick ごとに確かめ、崩れたら止まる。
 */
public class CoolingTowerControllerBlockEntity extends MachineBlockEntity {
    static final int CHECK_INTERVAL = 20;

    private int height;
    /** コラプサー内張りの数（形を確かめるたびに数え直す）。 */
    private int linings;
    private final PortLinks ports = new PortLinks();
    private long nextCheck;
    /** 保存データから読み込んだ直後の最初の判定か（そのときは形成の演出を出さない。新しく置いたコントローラでは出す）。 */
    private boolean firstCheck;

    public CoolingTowerControllerBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.COOLING_TOWER_CONTROLLER.get(), pos, state);
    }

    @Override
    protected boolean canOperate(Level level) {
        if (level.getGameTime() >= nextCheck) {
            nextCheck = level.getGameTime() + CHECK_INTERVAL;
            Shapes.Found tower = Shapes.find(Blueprints.Kind.COOLING_TOWER, level, worldPosition);
            int newHeight = tower == null ? 0 : tower.size();
            int newLinings = tower == null ? 0 : tower.linings(level, worldPosition);
            if (newLinings != linings) {
                linings = newLinings;
                markDirty();
            }
            boolean relinked = ports.update(level, worldPosition, tower == null ? List.of() : tower.ports());
            if (newHeight != height || relinked) {
                if (level instanceof net.minecraft.server.level.ServerLevel server) {
                    FormationEffect.onChange(server, worldPosition, height > 0, newHeight > 0, firstCheck, 4, 1, 15);
                }
                height = newHeight;
                markDirty();
            }
            firstCheck = false;
        }
        return height > 0;
    }

    @Override
    public void load(net.minecraft.nbt.CompoundTag tag) {
        super.load(tag);
        firstCheck = true;
    }

    @Override
    public int structureSize() {
        return height;
    }

    @Override
    public int liningCount() {
        return height > 0 ? linings : 0;
    }

    /** 高さ÷5 倍（高さ7で1.4倍、高さ10で2倍、高さ15で3倍）に、コラプサー内張りの倍率（最大2倍）を掛ける。 */
    @Override
    protected double speedMultiplier() {
        return height / 5.0 * CollapsarLining.factor(liningCount());
    }

    /**
     * 材料なしで作る液体窒素だけは、高い塔でも1 mBあたりの電力が同じ（そのぶん毎tickの電力が増える）。
     * 液体窒素は極低温タービンで電力に戻せるので、高い塔で安く作れると電力が増えてしまう。
     * コイルや液体ヘリウムなどほかの加工は、これまでどおり高い塔ほど少ない電力で済む。
     */
    @Override
    protected boolean fixedEnergyPerCraft(io.github.genichimaruo.singulo.recipe.MachineRecipe recipe) {
        return isFree(recipe);
    }

    @Override
    public void onChunkUnloaded() {
        ports.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        ports.onRemoved(level);
        super.setRemoved();
    }

    /** 塔の内側の光と、上へ立ちのぼる湯気まで。 */
    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(worldPosition).inflate(6, 3, 6).expandTowards(0, Shapes.TOWER_MAX_HEIGHT + 6, 0);
    }
}
