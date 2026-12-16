package io.github.genichimaruo.singulo.construction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/**
 * Original blueprint corner/commit state transitions with no client authority.
 * The actual scanner will handle card ownership, energy, timing and menu access;
 * an in-progress scan must never mutate this record before its final layer.
 */
public final class BlueprintSelection {
    private static final String RECORDED = "recorded";
    private BlueprintSelection() { }

    public static boolean mark(ServerLevel level, ItemStack card, BlockPos pos, Direction back) {
        if (!back.getAxis().isHorizontal() || !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos))
            return false;
        var first = card.get(ConstructionComponents.CORNER);
        if (first == null) {
            card.remove(ConstructionComponents.END);
            card.set(ConstructionComponents.CORNER, GlobalPos.of(level.dimension(), pos.immutable()));
            card.set(ConstructionComponents.BACK, back);
            return true;
        }
        if (!first.dimension().equals(level.dimension())) return false;
        RecordedStructure.validateBounds(first.pos(), pos);
        card.set(ConstructionComponents.END, GlobalPos.of(level.dimension(), pos.immutable()));
        return true;
    }

    public static void clear(ItemStack card) {
        card.remove(ConstructionComponents.CORNER);
        card.remove(ConstructionComponents.END);
        card.remove(ConstructionComponents.BACK);
    }

    static RecordedStructure finish(ItemStack card, RecordedStructure data) {
        card.set(ConstructionComponents.RECORD, data);
        clear(card);
        card.set(ConstructionComponents.KIND, RECORDED);
        card.remove(ConstructionComponents.TRANSFORM);
        card.remove(ConstructionComponents.SIZE);
        card.set(ConstructionComponents.HOLO_SIZE, 0);
        return data;
    }
}
