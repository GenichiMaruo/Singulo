package io.github.genichimaruo.singulo.platform;

import io.github.genichimaruo.singulo.Singulo;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.gameevent.GameEvent;

/** Vanilla gives a dispenser behavior only to the eggs that exist at bootstrap, before mods register theirs.
 * NeoForge's DeferredSpawnEggItem adds it for each of its own eggs. */
public final class SpawnEggs {
    private SpawnEggs() {}

    public static void registerDispensers() {
        var behavior = new DefaultDispenseItemBehavior() {
            @Override protected ItemStack execute(BlockSource source, ItemStack stack) {
                Direction facing = source.state().getValue(DispenserBlock.FACING);
                var type = ((SpawnEggItem) stack.getItem()).getType(stack);
                try {
                    type.spawn(source.level(), stack, null, source.pos().relative(facing), MobSpawnType.DISPENSER,
                            facing != Direction.UP, false);
                } catch (Exception ex) {
                    Singulo.LOGGER.error("Could not dispense a spawn egg at {}", source.pos(), ex);
                    return ItemStack.EMPTY;
                }
                stack.shrink(1);
                source.level().gameEvent(null, GameEvent.ENTITY_PLACE, source.pos());
                return stack;
            }
        };
        for (var item : BuiltInRegistries.ITEM) {
            if (item instanceof SpawnEggItem && BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Singulo.MODID)) {
                DispenserBlock.registerBehavior(item, behavior);
            }
        }
    }
}
