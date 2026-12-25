package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.world.LoadedChunks;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.entity.BlockEntity;

/** 遺構の守り手（ホライズン・ウォーデン・ボス部屋の番人・警備ドローン・遺構のアンドロイド。プレイヤーの護衛のアンドロイドは除く）。互いに狙わず、互いの攻撃で傷つかない。 */
public final class RuinGuards {
    private RuinGuards() {}

    /** 出現イベント中も同じ設備から起こせるのは1体。拒否や設備の撤去時は召喚済みにしない。 */
    static final class Summon {
        private boolean adding;
        private int missing;

        /** 旧データに記録だけが残る場合の復旧。1秒おきに、部屋が読み込まれている間だけ調べる。 */
        boolean lost(ServerLevel level, BlockPos pos, int radius, boolean absent) {
            if (!absent || !LoadedChunks.around(level, pos, radius)) {
                missing = 0;
                return false;
            }
            return ++missing >= RuinRelayBlockEntity.LOST_CHECKS;
        }

        boolean add(ServerLevel level, BlockEntity device, Mob guard) {
            if (adding || device.isRemoved()) return false;
            adding = true;
            try {
                if (!level.addFreshEntity(guard) || !guard.isAlive()) return false;
                if (device.isRemoved()) {
                    guard.discard();
                    return false;
                }
                missing = 0;
                return true;
            } finally {
                adding = false;
            }
        }
    }

    static boolean canSummon(ServerLevel level, @Nullable ServerPlayer player) {
        if (level.getDifficulty() != Difficulty.PEACEFUL) return true;
        if (player != null) {
            player.sendOverlayMessage(Component.translatable("gui.singulo.guardian.peaceful"));
        }
        return false;
    }

    public static boolean isGuard(Entity e) {
        return e instanceof HorizonWarden || e instanceof SecurityDrone || e instanceof RuinBoss
                || e instanceof io.github.genichimaruo.singulo.android.RuinAndroid a && !a.isGuard();
    }

    /** 守り手どうしの攻撃（光弾・技・跳ね返した飛び道具も含む）か。 */
    static boolean friendlyFire(DamageSource source) {
        Entity by = source.getEntity();
        return by != null && isGuard(by);
    }
}
