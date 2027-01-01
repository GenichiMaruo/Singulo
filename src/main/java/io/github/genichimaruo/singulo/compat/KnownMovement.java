package io.github.genichimaruo.singulo.compat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * 実体の実際の動き（1tick あたり）。1.21.1 の {@code Entity.getKnownMovement()} にあたる。プレイヤーの歩きと跳びは手元で計算するので、
 * サーバーの側の {@code getDeltaMovement()} には入らない。手元から届いた移動の通知（{@code KnownMovementMixin}）を使う。
 */
public final class KnownMovement {
    private KnownMovement() {}

    /** プレイヤーの通信の受け口が覚えている、最後に届いた動き。 */
    public interface Source {
        Vec3 singulo$knownMovement();
    }

    public static Vec3 of(Entity entity) {
        if (entity instanceof ServerPlayer player) {
            Entity vehicle = player.getVehicle();
            if (vehicle != null && vehicle.getControllingPassenger() != player) return of(vehicle);
            // ほかの MOD の偽のプレイヤーには、通信の受け口がない
            return player.connection instanceof Source source ? source.singulo$knownMovement() : player.getDeltaMovement();
        }
        if (entity.isAlive() && entity.getControllingPassenger() instanceof Player rider) return of(rider);
        return entity.getDeltaMovement();
    }
}
