package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** 画面を開いている間だけの下書き。サーバーで参照元と書き込み先の現物を再確認する。 */
final class ConstructionDesign {
    final Blueprints.Kind kind;
    final int source;
    private final ItemStack controller;
    private ItemStack target, before;
    private int size;

    ConstructionDesign(Blueprints.Kind kind, int source, Inventory inventory, ItemStack card) {
        this.kind = kind;
        this.source = source;
        controller = inventory.getItem(source);
        size = kind.defaultSize();
        select(card);
    }

    void select(ItemStack card) {
        target = card;
        before = card.copy();
        if (kind.id().equals(SinguloComponents.get(card, SinguloComponents.CONSTRUCTION_KIND.get()))) {
            size = ConstructionBlueprintItem.size(card, kind);
        }
    }

    int size() { return size; }

    boolean resize(int requested) {
        if (kind.sizes().length == 1 || !kind.validSize(requested)) return false;
        size = requested;
        return true;
    }

    boolean ready(Inventory inventory, ItemStack card) {
        return card == target && card.getCount() == 1 && ItemStack.matches(target, before)
                && !controller.isEmpty() && inventory.getItem(source) == controller
                && ConstructionScannerMenu.controllerKind(controller) == kind;
    }
}
