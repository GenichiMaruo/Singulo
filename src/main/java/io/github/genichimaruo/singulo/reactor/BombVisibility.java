package io.github.genichimaruo.singulo.reactor;

import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityTypeTest;

/** 爆弾を検索した呼び出し元を判定する。実体の登録・追跡・保存には手を加えない。 */
public final class BombVisibility {
    private static final StackWalker CALLERS = StackWalker.getInstance();
    /** 描画用の列挙（ClientLevel.entitiesForRendering）を呼んでいるスレッド。毎フレーム呼び出し元を調べずに済ませる。 */
    private static volatile Thread rendering;

    private BombVisibility() {}

    public static boolean isBomb(EntityAccess entity) {
        return entity instanceof BlackHoleBomb || entity instanceof MicroBlackHole;
    }

    /** 範囲・型検索では、爆弾が実際に見つかったときだけ呼び出し元を調べる。 */
    public static boolean visible(EntityAccess entity) {
        return !isBomb(entity) || allowLookup(false);
    }

    /** 独自の型判定にも爆弾を渡さない。無関係な型（生き物・プレイヤーなど）の検索はそのまま通す。 */
    public static <T extends EntityAccess, U extends T> EntityTypeTest<T, U> filter(EntityTypeTest<T, U> test) {
        var base = test.getBaseClass();
        if (!base.isAssignableFrom(BlackHoleBomb.class) && !base.isAssignableFrom(MicroBlackHole.class)
                && !base.isAssignableFrom(ChargeBlackHole.class)) return test;
        return new EntityTypeTest<>() {
            @Override public Class<? extends T> getBaseClass() { return base; }
            @Override public U tryCast(T entity) { return visible(entity) ? test.tryCast(entity) : null; }
        };
    }

    /** 描画用の列挙を始めるとき（true）と終えたとき（false）。 */
    public static void rendering(boolean active) {
        rendering = active ? Thread.currentThread() : null;
    }

    /** 検索を始めた最初のクラスで判定する。同期・描画に使う直接参照と全件列挙はゲーム本体にも許す。 */
    public static boolean allowLookup(boolean includeEngine) {
        if (includeEngine && rendering == Thread.currentThread()) return true;
        return CALLERS.walk(frames -> {
            var it = frames.iterator();
            while (it.hasNext()) {
                var frame = it.next();
                String name = frame.getClassName();
                if (queryFrame(frame, name)) continue;
                return name.startsWith("io.github.genichimaruo.singulo.")
                        || includeEngine && (name.startsWith("net.minecraft.") || name.startsWith("net.minecraftforge."));
            }
            return false;
        });
    }

    private static boolean queryFrame(StackWalker.StackFrame frame, String name) {
        // 描画用の列挙と同期時の ID の入れ替えは、描画・通信 Mod を経由してもクライアント本体の処理。
        if (name.equals("net.minecraft.client.multiplayer.ClientLevel")) {
            return frame.getMethodName().equals("getEntity");
        }
        return name.startsWith(BombVisibility.class.getName()) || name.startsWith("net.minecraft.world.level.entity.")
                || name.equals("net.minecraft.util.AbortableIterationConsumer")
                || name.equals("net.minecraft.world.level.EntityGetter") || name.equals("net.minecraft.world.level.Level")
                || name.equals("net.minecraft.server.level.ServerLevel");
    }
}
