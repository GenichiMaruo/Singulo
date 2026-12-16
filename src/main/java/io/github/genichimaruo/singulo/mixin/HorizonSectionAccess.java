package io.github.genichimaruo.singulo.mixin;

import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.LevelCallback;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PersistentEntitySectionManager.class)
public interface HorizonSectionAccess<T extends EntityAccess> {
    @Accessor("sectionStorage")
    EntitySectionStorage<T> singulo$sectionStorage();
    @Accessor("callbacks")
    LevelCallback<T> singulo$callbacks();
    @Accessor("knownUuids")
    Set<UUID> singulo$knownUuids();
    @Invoker("stopTicking")
    void singulo$stopTicking(T entity);
    @Invoker("stopTracking")
    void singulo$stopTracking(T entity);
    @Invoker("removeSectionIfEmpty")
    void singulo$removeSectionIfEmpty(long key, EntitySection<T> section);
}
