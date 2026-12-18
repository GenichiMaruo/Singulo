package io.github.genichimaruo.singulo.block;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 耳から音源までの線分が、防音パネルを1枚でも通れば音量を1/4にする。普通の壁では探索を打ち切らない。 */
public final class Soundproofing {
    private Soundproofing() {}

    public static float volume(BlockGetter level, Vec3 ear, Vec3 source, float volume) {
        double length = ear.distanceTo(source);
        if (length == 0 || !Double.isFinite(length)) return volume;
        // 遠くの雷などでも、クライアントの読み込み範囲を大きく超えてたどらない。
        Vec3 end = length > 1024 ? ear.lerp(source, 1024 / length) : source;
        return BlockGetter.traverseBlocks(ear, end, level, (world, pos) -> {
            if (!world.getBlockState(pos).is(SinguloBlocks.SOUNDPROOF_PANEL.get())) return null;
            // 格子の角に触れるだけのマスを除く。壁の継ぎ目に沿う軸は縮めない。
            AABB box = new AABB(pos).deflate(ear.x == end.x ? 0 : 1e-6,
                    ear.y == end.y ? 0 : 1e-6, ear.z == end.z ? 0 : 1e-6);
            return box.clip(ear, end).isPresent() ? volume * 0.25F : null;
        }, world -> volume);
    }
}
