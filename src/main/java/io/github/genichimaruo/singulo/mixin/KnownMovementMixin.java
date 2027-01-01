package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.compat.KnownMovement;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 手元から届いたプレイヤーの動きを覚える（{@link KnownMovement}）。ほかの MOD が処理を差し替えていても、起動は止めない。 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class KnownMovementMixin implements KnownMovement.Source {
    @Shadow public ServerPlayer player;
    @Unique private Vec3 singulo$movement = Vec3.ZERO;
    /** 動きを覚えた相手。復活すると別の実体になるので、前の動きを引き継がない。 */
    @Unique private ServerPlayer singulo$mover;
    @Unique private Vec3 singulo$vehicleAt;

    @ModifyArg(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;setOnGroundWithKnownMovement(ZLnet/minecraft/world/phys/Vec3;)V"),
            index = 1, require = 0)
    private Vec3 singulo$rememberStep(Vec3 movement) {
        singulo$remember(movement);
        return movement;
    }

    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"),
            require = 0)
    private void singulo$beforeVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        singulo$vehicleAt = player.getRootVehicle().position();
    }

    @Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;checkMovementStatistics(DDD)V"), require = 0)
    private void singulo$rememberVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        Entity vehicle = player.getRootVehicle();
        if (singulo$vehicleAt != null) singulo$remember(vehicle.position().subtract(singulo$vehicleAt));
    }

    @Unique
    private void singulo$remember(Vec3 movement) {
        singulo$mover = player;
        singulo$movement = movement;
    }

    @Override
    public Vec3 singulo$knownMovement() {
        return singulo$mover == player ? singulo$movement : Vec3.ZERO;
    }
}
