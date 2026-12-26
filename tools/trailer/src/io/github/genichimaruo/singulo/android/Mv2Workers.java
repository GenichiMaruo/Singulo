package io.github.genichimaruo.singulo.android;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;

/** 自動撮影時に移動と作業のタイミングを合わせる。 */
public final class Mv2Workers {
    private Mv2Workers() {}

    public static void pose(RuinAndroid actor, BlockPos mine) {
        if (mine != null) {
            // 反重力モジュールで飛んでいた担当者を復元して、飛行中の姿勢と噴射口を同期する。
            var tag = new CompoundTag();
            actor.addAdditionalSaveData(tag);
            tag.put("mining_station", NbtUtils.writeBlockPos(mine));
            tag.put("mining_gate", NbtUtils.writeBlockPos(mine.north()));
            tag.putString("mining_dimension", actor.level().dimension().location().toString());
            tag.putBoolean("mining_flight", true);
            actor.readAdditionalSaveData(tag);
            actor.customServerAiStep();
        }
        actor.setCharge(actor.maxCharge());
        actor.setState(mine != null ? RuinAndroid.STATE_MINING : RuinAndroid.STATE_CRAFTING);
    }
}
