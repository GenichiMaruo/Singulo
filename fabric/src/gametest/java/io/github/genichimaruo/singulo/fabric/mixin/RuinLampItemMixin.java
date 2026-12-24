package io.github.genichimaruo.singulo.fabric.mixin;

import io.github.genichimaruo.singulo.fabric.RuinBuilding;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.item.SinguloBlockItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Use the authored item at construction, before the single registry and block-to-item bindings. */
@Mixin(RuinBuilding.class)
abstract class RuinLampItemMixin {
    @Redirect(method = "register", at = @At(value = "NEW", target = "net/minecraft/world/item/BlockItem"))
    private static BlockItem singulo$lampItem(Block block, Item.Properties properties) {
        if (SinguloFabric.id("ruin_lamp_crimson").equals(BuiltInRegistries.BLOCK.getKey(block))) {
            return new SinguloBlockItem(block, properties, 1);
        }
        return new BlockItem(block, properties);
    }
}
