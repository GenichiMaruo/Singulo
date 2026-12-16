package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

/** Original transient blueprint table design for the already ported actual Cooling Tower. */
final class ConstructionDesign {
    static final String KIND = "cooling_tower";
    private static final int[] PRESETS = {7, 11, 15};
    final int source;
    private final ItemStack controller;
    private ItemStack target, before;
    private int size = PRESETS[0];

    ConstructionDesign(int source, Inventory inv, ItemStack card) {
        this.source = source;
        controller = inv.getItem(source);
        select(card);
    }

    static boolean controller(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item
                && BuiltInRegistries.BLOCK.getKey(item.getBlock()).equals(SinguloFabric.id("cooling_tower_controller"));
    }

    void select(ItemStack card) {
        target = card;
        before = card.copy();
        if (KIND.equals(card.get(ConstructionComponents.KIND))) size = size(card);
    }

    static int size(ItemStack card) {
        var exact = card.get(ConstructionComponents.SIZE);
        if (exact != null && valid(exact) && KIND.equals(card.get(ConstructionComponents.KIND))) return exact;
        return PRESETS[Math.floorMod(card.getOrDefault(ConstructionComponents.HOLO_SIZE, 0), PRESETS.length)];
    }

    private static boolean valid(int size) { return size >= PRESETS[0] && size <= PRESETS[PRESETS.length - 1]; }
    int size() { return size; }

    boolean resize(int requested) {
        if (!valid(requested)) return false;
        size = requested;
        return true;
    }

    boolean ready(Inventory inv, ItemStack card) {
        return card == target && !card.isEmpty() && BlueprintCardNbt.accepts(card) && ItemStack.matches(target, before)
                && !controller.isEmpty() && inv.getItem(source) == controller && controller(controller);
    }

    void write(ItemStack card) {
        int index = 0;
        while (index + 1 < PRESETS.length && PRESETS[index + 1] <= size) index++;
        card.set(ConstructionComponents.KIND, KIND);
        card.remove(ConstructionComponents.TRANSFORM);
        card.set(ConstructionComponents.HOLO_SIZE, index);
        if (PRESETS[index] == size) card.remove(ConstructionComponents.SIZE);
        else card.set(ConstructionComponents.SIZE, size);
    }
}
