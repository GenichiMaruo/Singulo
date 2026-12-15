package io.github.genichimaruo.singulo.construction;

import net.minecraft.core.BlockPos;

/** 仮設床を張った装置。持ち主が使っている間、床は自分で消えない。 */
interface ScaffoldOwner {
    boolean ownsFloor(BlockPos pos);
}
