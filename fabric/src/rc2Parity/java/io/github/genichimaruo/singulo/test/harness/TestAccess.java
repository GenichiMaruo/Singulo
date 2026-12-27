package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.test.harness.mixin.ParityAccessors;
import io.netty.channel.Channel;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;

/** Keep access required only by test fixtures out of the mod's access widener. */
public final class TestAccess {
    private TestAccess() {}

    public static GoalSelector goals(Mob mob) {
        return ((ParityAccessors.Ai) mob).singulo$goals();
    }

    public static GoalSelector targets(Mob mob) {
        return ((ParityAccessors.Ai) mob).singulo$targets();
    }

    public static ChunkHolder visible(ChunkMap map, long key) {
        return ((ParityAccessors.Chunks) map).singulo$visible(key);
    }

    public static GameTestInfo info(GameTestHelper helper) {
        return ((ParityAccessors.Helper) helper).singulo$info();
    }

    public static Connection connection(ServerPlayer player) {
        return ((ParityAccessors.Listener) player.connection).singulo$connection();
    }

    public static Channel channel(Connection connection) {
        return ((ParityAccessors.Network) connection).singulo$channel();
    }
}
