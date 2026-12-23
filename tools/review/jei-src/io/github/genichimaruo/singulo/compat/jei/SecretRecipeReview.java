package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/** 隠しレシピが、ほかの素材では出ず、鍵の素材（最後に渡す光輪）を手に入れたときに、サーバーからの通知だけで JEI に出ることを確かめる。 */
final class SecretRecipeReview {
    private static final List<String> MATERIALS = List.of("crystal_memory", "hawking_condensate",
            "exotic_matter", "quantum_computing_module", "archivist_halo");
    private static int given = -1, wait;
    private static boolean cleared;

    private SecretRecipeReview() {}

    /** 終わったら true。 */
    static boolean tick(Minecraft mc) {
        if (--wait > 0) return false;
        if (!cleared) {
            // 前回の検査の記録を消して、未入手から始める
            var server = mc.getSingleplayerServer();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(mc.player.getUUID());
                player.getInventory().clearContent();
                var found = server.getAdvancements().get(Singulo.id("secret_recipe/android_memory_scythe"));
                for (String key : found.value().criteria().keySet()) player.getAdvancements().revoke(found, key);
            });
            cleared = true;
            wait = 20;
            return false;
        }
        boolean all = given == MATERIALS.size() - 1;
        if (SinguloJeiPlugin.SECRET.size() != 1) throw new IllegalStateException("Secret recipe is not registered");
        if (visible() != all) throw new IllegalStateException("Secret recipe visible=" + visible() + " after " + (given + 1)
                + " materials; client knows=" + io.github.genichimaruo.singulo.client.ClientSecretRecipes.revealed(SinguloJeiPlugin.SECRET.getFirst().result())
                + ", server paused=" + mc.isPaused() + ", server knows=" + io.github.genichimaruo.singulo.recipe.SecretRecipes.revealed(
                        mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID())));
        if (all) {
            Singulo.LOGGER.info("SINGULO_JEI_SECRET_RECIPE_COMPLETE {} materials", MATERIALS.size());
            return true;
        }
        String id = MATERIALS.get(++given);
        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
        // 前の素材を手放してから次を渡す（同時に持つ必要がないことも確かめる）
        player.server.execute(() -> player.getInventory().setItem(0, new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id(id)))));
        wait = 20;
        return false;
    }

    private static boolean visible() {
        var secret = SinguloJeiPlugin.SECRET.getFirst();
        return JeiSearch.runtime.getRecipeManager().createRecipeLookup(secret.type()).get().anyMatch(r -> r == secret.recipe());
    }
}
