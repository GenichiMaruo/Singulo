package io.github.genichimaruo.singulo.construction;

import io.github.genichimaruo.singulo.item.SinguloItem;
import net.minecraft.world.item.Item;

/** Original scanner card identity, registered only by the isolated integration profile for now. */
final class ConstructionBlueprintItem extends SinguloItem {
    ConstructionBlueprintItem() { super(new Item.Properties().stacksTo(1), 3, false); }
}
