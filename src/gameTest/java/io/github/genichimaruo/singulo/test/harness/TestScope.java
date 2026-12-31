package io.github.genichimaruo.singulo.test.harness;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;

/** Own resources until the test ends, including assertion failure and timeout. */
public final class TestScope implements GameTestListener {
    private final Deque<Runnable> cleanup = new ArrayDeque<>();
    private boolean closed;

    public static TestScope of(GameTestHelper helper) {
        var scope = new TestScope();
        try { TestFixtures.addCleanupListener(info(helper), scope); }
        catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        return scope;
    }

    public static GameTestInfo info(GameTestHelper helper) {
        try {
            var field = java.util.Arrays.stream(GameTestHelper.class.getDeclaredFields())
                    .filter(f -> f.getType() == GameTestInfo.class).findFirst().orElseThrow();
            field.setAccessible(true);
            return (GameTestInfo) field.get(helper);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    public void defer(Runnable action) {
        if (closed) throw new IllegalStateException("Test scope already closed");
        cleanup.push(action);
    }

    /** 指定の処理中だけ、この試験の範囲で指定した種類の最初の出現を拒否する。 */
    public static void cancelSpawn(GameTestHelper helper, Class<? extends Entity> type, Runnable action) {
        onFirstSpawn(helper, type, event -> event.setCanceled(true), action);
    }

    /** 再入の試験でも、最初の出現だけに介入する。 */
    public static void onFirstSpawn(GameTestHelper helper, Class<? extends Entity> type, Consumer<EntityJoinLevelEvent> callback, Runnable action) {
        boolean[] seen = {false};
        Consumer<EntityJoinLevelEvent> listener = event -> {
            if (!seen[0] && event.getLevel() == helper.getLevel() && type.isInstance(event.getEntity())
                    && io.github.genichimaruo.singulo.test.harness.TestFixtures.fixtureBounds(helper).contains(event.getEntity().position())) {
                seen[0] = true;
                callback.accept(event);
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            action.run();
            helper.assertTrue(seen[0], "出現がなかった " + type.getSimpleName());
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
    }

    @SuppressWarnings("removal")
    public static ServerPlayer player(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new ServerPlayer(level.getServer(), level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"));
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        var channel = new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        var pos = helper.absolutePos(net.minecraft.core.BlockPos.ZERO);
        player.teleportTo(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        of(helper).defer(channel::finishAndReleaseAll);
        return ownPlayer(helper, player);
    }

    public static ServerPlayer loggedInPlayer(GameTestHelper helper, String name) {
        return loggedInPlayer(helper, UUID.randomUUID(), name);
    }

    /** Register a named player with the server's player list for the lifetime of the test. */
    public static ServerPlayer loggedInPlayer(GameTestHelper helper, UUID id, String name) {
        var level = helper.getLevel();
        var server = level.getServer();
        var player = new ServerPlayer(server, level, new GameProfile(id, name));
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player);
        of(helper).defer(channel::finishAndReleaseAll);
        return ownPlayer(helper, player);
    }

    public static ServerPlayer ownPlayer(GameTestHelper helper, ServerPlayer player) {
        of(helper).defer(() -> {
            // discard() removes the entity but leaves vanilla's login/player list populated.
            if (player.getServer().getPlayerList().getPlayers().contains(player))
                player.getServer().getPlayerList().remove(player);
            player.discard();
        });
        return player;
    }

    /** 保存データから新しい実体に差し替える。ブロックを破壊せず、読み込み前の窓口も無効にする。 */
    public static <B extends BlockEntity> B reload(GameTestHelper helper, B entity, Class<B> type) {
        var level = helper.getLevel();
        var pos = entity.getBlockPos();
        helper.assertTrue(level.getBlockEntity(pos) == entity, "置き換える装置がない");
        var saved = entity.saveWithFullMetadata();
        entity.onChunkUnloaded();
        level.removeBlockEntity(pos);
        var next = type.cast(BlockEntity.loadStatic(pos, level.getBlockState(pos), saved));
        helper.assertTrue(next != null, "装置を復元できない");
        level.setBlockEntity(next);
        of(helper).ownBlockEntity(helper, next);
        return next;
    }

    public void ownBlockEntity(GameTestHelper helper, BlockEntity entity) {
        var level = helper.getLevel();
        var pos = entity.getBlockPos();
        defer(() -> {
            if (level.getBlockEntity(pos) == entity) level.removeBlock(pos, false);
        });
    }

    /**
     * 検査が終わるときに、残っている爆弾とブラックホールをワールドから外す。どちらも通常の消去を受け付けず、次の検査場を置くときの
     * 掃除でも消えないので、残すと次のバッチの床を飲み込む。ワールド全体を片付けるため、専用のバッチの検査だけが使う。
     */
    public static void clearBlackHoles(GameTestHelper helper) {
        of(helper).defer(() -> {
            var left = new java.util.ArrayList<Entity>();
            for (Entity entity : helper.getLevel().getAllEntities()) {
                if (entity instanceof BlackHoleBomb || entity instanceof MicroBlackHole) left.add(entity);
            }
            left.forEach(entity -> entity.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK));
        });
    }

    public void close() {
        if (closed) return;
        closed = true;
        RuntimeException error = null;
        while (!cleanup.isEmpty()) {
            try { cleanup.pop().run(); }
            catch (RuntimeException e) {
                if (error == null) error = e; else error.addSuppressed(e);
            }
        }
        if (error != null) throw error;
    }

    @Override public void testStructureLoaded(GameTestInfo test) {}
    @Override public void testPassed(GameTestInfo test) { close(); }
    @Override public void testFailed(GameTestInfo test) { close(); }
}
