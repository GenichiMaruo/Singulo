package io.github.genichimaruo.singulo.test.harness.mixin;

import io.netty.channel.Channel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

public final class ParityAccessors {
    @Mixin(Mob.class)
    public interface Ai {
        @Accessor("goalSelector") GoalSelector singulo$goals();
        @Accessor("targetSelector") GoalSelector singulo$targets();
    }

    @Mixin(ChunkMap.class)
    public interface Chunks {
        @Invoker("getVisibleChunkIfPresent") ChunkHolder singulo$visible(long key);
    }

    @Mixin(GameTestHelper.class)
    public interface Helper {
        @Accessor("testInfo") GameTestInfo singulo$info();
    }

    @Mixin(ServerCommonPacketListenerImpl.class)
    public interface Listener {
        @Accessor("connection") Connection singulo$connection();
    }

    @Mixin(Connection.class)
    public interface Network {
        @Accessor("channel") Channel singulo$channel();
    }
}
