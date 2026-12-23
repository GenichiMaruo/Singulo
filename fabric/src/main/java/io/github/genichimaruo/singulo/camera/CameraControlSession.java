package io.github.genichimaruo.singulo.camera;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * A controller interaction owned by one player and one live controller. It exposes only the
 * camera metadata that player may both view and operate. No packet or preview renderer is
 * registered by this class. Call on the server thread; a screen transport owns its lifetime.
 */
public final class CameraControlSession {
    public static final int MAX_SOURCES = 128;
    public static final int MIN_QUERY_TICKS = 20;
    public static final int MAX_IDLE_TICKS = 60;

    public record Source(BlockPos position, String name, int yaw, int pitch, int range) {}

    public record Selection(BlockPos source, int yaw, int pitch, int roll, int quality) {}

    public record Snapshot(boolean panoramic, boolean linked, Selection selection, List<Source> sources) {}

    private final CameraControllerBlockEntity controller;
    private final ServerPlayer owner;
    private long lastQuery;
    private long lastUse;
    private boolean queried;
    private boolean closed;

    private CameraControlSession(CameraControllerBlockEntity controller, ServerPlayer player) {
        this.controller = controller;
        owner = player;
        lastUse = player.serverLevel().getGameTime();
    }

    public static CameraControlSession open(ServerPlayer player, CameraControllerBlockEntity controller) {
        return controller != null && controller.canControl(player) ? new CameraControlSession(controller, player) : null;
    }

    public Snapshot query(ServerPlayer actor) {
        if (!usableBy(actor)) return null;
        long now = actor.serverLevel().getGameTime();
        if (queried && now - lastQuery < MIN_QUERY_TICKS) return null;
        queried = true;
        lastQuery = lastUse = now;
        boolean panoramic = controller.panoramic();
        var remote = controller.selectedSource(actor);
        boolean selectedAvailable = remote != null && controller.canControlSource(actor, remote);
        var selection = selectedAvailable
                ? controller.selectionFor(remote)
                : null; // A saved link must not disclose an unauthorized coordinate.
        var sources = CameraNetwork.discoverFor(actor, controller).stream()
                .filter(source -> controller.canControlSource(actor, source))
                .limit(MAX_SOURCES)
                .map(source -> new Source(source.getBlockPos(), source.displayName(), source.yaw(), source.pitch(), source.range()))
                .toList();
        return new Snapshot(panoramic, controller.hasSelection(), selection, sources);
    }

    public boolean apply(ServerPlayer actor, BlockPos source, int yaw, int pitch, int roll, int quality) {
        if (!usableBy(actor) || !controller.select(actor, source, yaw, pitch, roll, quality)) return false;
        // Like the original Apply/Unlink action, a successful commit closes the interaction.
        closed = true;
        return true;
    }

    private boolean usableBy(ServerPlayer actor) {
        if (closed || actor != owner) return false;
        if (!controller.canControl(actor)) {
            closed = true;
            return false;
        }
        long idle = actor.serverLevel().getGameTime() - lastUse;
        if (idle < 0 || idle >= MAX_IDLE_TICKS) {
            closed = true;
            return false;
        }
        return true;
    }

    public boolean closed() { return closed; }

    public void close(ServerPlayer actor) {
        if (actor == owner) closed = true;
    }
}
