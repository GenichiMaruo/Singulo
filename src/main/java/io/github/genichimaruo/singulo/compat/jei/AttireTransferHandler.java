package io.github.genichimaruo.singulo.compat.jei;

import io.github.genichimaruo.singulo.network.LegacyMenuButtonPayload;
import io.github.genichimaruo.singulo.network.SinguloNetwork;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.registry.SinguloMenus;
import io.github.genichimaruo.singulo.tailor.TailoringPlan;
import io.github.genichimaruo.singulo.tailor.TailoringTableMenu;
import java.util.Optional;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;

/** JEI の転送ボタン。画面の一覧を押したときと同じ番号を送る（サーバーに JEI がなくても動く）。 */
final class AttireTransferHandler implements IRecipeTransferHandler<TailoringTableMenu, AttireRecipe> {
    private final IRecipeTransferHandlerHelper helper;

    AttireTransferHandler(IRecipeTransferHandlerHelper helper) {
        this.helper = helper;
    }

    @Override public Class<? extends TailoringTableMenu> getContainerClass() { return TailoringTableMenu.class; }
    @Override public Optional<MenuType<TailoringTableMenu>> getMenuType() { return Optional.of(SinguloMenus.ANDROID_TAILORING_TABLE.get()); }
    @Override public RecipeType<AttireRecipe> getRecipeType() { return AttireRecipeCategory.TYPE; }

    @Override
    @SuppressWarnings("removal")
    public IRecipeTransferError transferRecipe(TailoringTableMenu menu, AttireRecipe recipe, IRecipeSlotsView slots,
                                               Player player, boolean maxTransfer, boolean doTransfer) {
        var all = AttireRecipe.all(player.level());
        int index = 0;
        while (index < all.size() && !all.get(index).getId().equals(recipe.getId())) index++;
        if (player.isSpectator() || index == all.size()) return helper.createInternalError();
        if (TailoringPlan.of(menu.items(), player.getInventory(), recipe, maxTransfer) == null) {
            return helper.createUserErrorWithTooltip(Component.translatable("jei.tooltip.error.recipe.transfer.missing")
                    .append(" / ").append(Component.translatable("jei.tooltip.error.recipe.transfer.inventory.full")));
        }
        if (doTransfer) SinguloNetwork.sendToServer(new LegacyMenuButtonPayload(menu.containerId, maxTransfer ? index | TailoringTableMenu.ALL : index));
        return null;
    }
}
