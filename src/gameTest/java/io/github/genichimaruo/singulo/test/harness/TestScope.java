package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.reactor.BlackHoleBomb;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Own resources until the test ends, including assertion failure and timeout. */
public final class TestScope implements GameTestListener {
    private final Deque<Runnable> cleanup = new ArrayDeque<>();
    private boolean closed;

    public static TestScope of(GameTestHelper helper) {
        var scope = new TestScope();
        helper.testInfo.addListener(scope);
        return scope;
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
                    && helper.getBounds().contains(event.getEntity().position())) {
                seen[0] = true;
                callback.accept(event);
            }
        };
        NeoForge.EVENT_BUS.addListener(listener);
        try {
            action.run();
            helper.assertTrue(seen[0], "出現がなかった " + type.getSimpleName());
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    @SuppressWarnings("removal")
    public static ServerPlayer player(GameTestHelper helper) {
        return ownPlayer(helper, helper.makeMockServerPlayerInLevel());
    }

    public static ServerPlayer loggedInPlayer(GameTestHelper helper, String name) {
        return loggedInPlayer(helper, UUID.randomUUID(), name);
    }

    /** Register a named player with the server's player list for the lifetime of the test. */
    public static ServerPlayer loggedInPlayer(GameTestHelper helper, UUID id, String name) {
        var level = helper.getLevel();
        var server = level.getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        var player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        ownPlayer(helper, player);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    public static ServerPlayer ownPlayer(GameTestHelper helper, ServerPlayer player) {
        // A mock client has no loading handshake; make combat tests represent a loaded player.
        if (player.connection != null) player.connection.markClientLoaded();
        of(helper).defer(() -> {
            // discard() removes the entity but leaves vanilla's login/player list populated.
            if (player.level().getServer().getPlayerList().getPlayer(player.getUUID()) == player)
                player.level().getServer().getPlayerList().remove(player);
            player.discard();
        });
        return player;
    }

    /** 保存データから新しい実体に差し替える。ブロックを破壊せず、読み込み前の窓口も無効にする。 */
    public static <B extends BlockEntity> B reload(GameTestHelper helper, B entity, Class<B> type) {
        var level = helper.getLevel();
        var pos = entity.getBlockPos();
        helper.assertTrue(level.getBlockEntity(pos) == entity, "置き換える装置がない");
        var saved = entity.saveWithFullMetadata(level.registryAccess());
        entity.onChunkUnloaded();
        level.removeBlockEntity(pos);
        var next = type.cast(BlockEntity.loadStatic(pos, level.getBlockState(pos), saved, level.registryAccess()));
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
    @Override public void testPassed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testFailed(GameTestInfo test, GameTestRunner runner) { close(); }
    @Override public void testAddedForRerun(GameTestInfo oldTest, GameTestInfo newTest, GameTestRunner runner) { close(); }
}
