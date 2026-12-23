package io.github.genichimaruo.singulo.client;

import java.util.List;
import java.util.Set;

/** クライアントが知っている、JEI に出してよい隠しレシピの完成品（サーバーから送られる。ログアウトで空に戻す）。 */
public final class ClientSecretRecipes {
    private static Set<String> revealed = Set.of();
    /** 変わったときに JEI の表示を直す処理。JEI がなければ何もしない。 */
    public static Runnable onChange = () -> {};

    private ClientSecretRecipes() {}

    public static boolean revealed(String result) {
        return revealed.contains(result);
    }

    public static void set(List<String> list) {
        revealed = Set.copyOf(list);
        onChange.run();
    }
}
