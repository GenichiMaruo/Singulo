package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.block.GlassJoin;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * アンドロイド用のガラスの形（階段・ハーフブロック・塀）。透過ガラスの形はアンドロイドだけが通れ、ほかには形のとおりにぶつかる
 * （遮断ガラスなら逆）。
 */
public interface AndroidGlassShape extends GlassJoin.Shaped {
    /** 透過ガラスの形か（遮断ガラスなら false）。 */
    default boolean gate() {
        return AndroidGlassStairs.gate(base());
    }

    /** ぶつかる相手 context にとって、形のとおりにぶつかるか。 */
    default boolean blocks(CollisionContext context) {
        return AndroidGlassStairs.android(context) != gate();
    }

    /** 道探しで mob にとって、形のとおりにぶつかるか。 */
    default boolean blocks(@Nullable Mob mob) {
        return (mob instanceof RuinAndroid) != gate();
    }
}
