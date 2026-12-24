package io.github.genichimaruo.singulo.recipe;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.network.SecretRecipesPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 鍵になる素材を手に入れるまで JEI に出さないレシピ。作れるかどうかには影響しない。
 * 入手の記録は、表示を持たない進捗 {@code secret_recipe/<完成品>} がプレイヤーごとに持つ（一度手に入れれば、手放しても残る）。
 * 表示を持たない進捗はクライアントへ送られないので、見せてよい完成品の一覧だけを送る。
 */
public final class SecretRecipes {
    /** 完成品のID。tools/advancements.py の SECRET_RECIPES と同じ。 */
    public static final List<String> RESULTS = List.of("android_memory_scythe");
    private static final String FOLDER = "secret_recipe/";

    private SecretRecipes() {}

    /** このプレイヤーが鍵の素材を手に入れた完成品。 */
    public static List<String> revealed(ServerPlayer player) {
        List<String> out = new ArrayList<>();
        for (String result : RESULTS) {
            AdvancementHolder found = player.level().getServer().getAdvancements().get(Singulo.id(FOLDER + result));
            if (found != null && player.getAdvancements().getOrStartProgress(found).isDone()) {
                out.add(result);
            }
        }
        return out;
    }

    private static void sync(ServerPlayer player) {
        if (player.connection != null && player.connection.hasChannel(SecretRecipesPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, new SecretRecipesPayload(revealed(player)));
        }
    }

    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            sync(player);
        }
    }

    /** 達成のイベント（AdvancementEarnEvent）は表示のある進捗でしか出ないので、条件の進みを受けて送る。 */
    public static void onAdvancement(AdvancementEvent.AdvancementProgressEvent event) {
        var id = event.getAdvancement().id();
        if (id.getNamespace().equals(Singulo.MODID) && id.getPath().startsWith(FOLDER)
                && event.getEntity() instanceof ServerPlayer player) {
            sync(player);
        }
    }
}
