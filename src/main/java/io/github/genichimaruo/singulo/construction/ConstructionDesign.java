package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** 画面を開いている間だけの下書き。サーバーで参照元と書き込み先の現物を再確認する。 */
final class ConstructionDesign {
    static final int PLACED = -2;
    final Blueprints.Kind kind;
    final int source;
    private final ItemStack controller;
    private ItemStack target, before;
    private int size;

    ConstructionDesign(Blueprints.Kind kind, int source, Inventory inventory, ItemStack card, int formedSize) {
        this.kind = kind;
        this.source = source;
        controller = source == PLACED ? ItemStack.EMPTY : inventory.getItem(source);
        select(card);
        // 形成済みなら現物を優先。未形成または携帯中なら同じ機械の設計寸法を引き継ぐ。
        size = kind.validSize(formedSize) ? formedSize
                : kind.id().equals(card.get(SinguloComponents.CONSTRUCTION_KIND.get()))
                ? ConstructionBlueprintItem.size(card, kind) : kind.defaultSize();
    }

    void select(ItemStack card) {
        target = card;
        before = card.copy();
    }

    int size() { return size; }

    boolean resize(int requested) {
        if (kind.sizes().length == 1 || !kind.validSize(requested)) return false;
        size = requested;
        return true;
    }

    boolean ready(Inventory inventory, ItemStack card) {
        return card == target && card.getCount() == 1 && ItemStack.matches(target, before)
                && (source == PLACED || !controller.isEmpty() && inventory.getItem(source) == controller
                        && ConstructionScannerMenu.controllerKind(controller) == kind);
    }
}
