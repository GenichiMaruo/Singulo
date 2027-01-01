package io.github.genichimaruo.singulo.fabric.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerGamePacketListenerImpl.class)
public interface GravityLiftConnectionAccessor {
    @Accessor("aboveGroundTickCount")
    void singulo$setAboveGroundTickCount(int ticks);
}
