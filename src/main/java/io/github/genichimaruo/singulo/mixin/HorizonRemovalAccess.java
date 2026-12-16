package io.github.genichimaruo.singulo.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface HorizonRemovalAccess {
    @Accessor("removalReason")
    void singulo$removalReason(Entity.RemovalReason reason);
}
