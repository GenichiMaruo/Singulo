package io.github.genichimaruo.singulo.machine;

import io.github.genichimaruo.singulo.registry.SinguloBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** 低電力時は加工速度だけが下がる。生成済みの触媒の寿命や部品は書き換えない。 */
public class TimeCrystalIncubatorBlockEntity extends MachineBlockEntity {
    public TimeCrystalIncubatorBlockEntity(BlockPos pos, BlockState state) {
        super(SinguloBlockEntities.TIME_CRYSTAL_INCUBATOR.get(), pos, state);
    }
}
