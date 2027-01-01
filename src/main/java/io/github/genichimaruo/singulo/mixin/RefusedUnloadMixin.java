package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.world.EntityRegistration;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * チャンクの読み込みを終えるとき、本体は実体を削除してから、結果を確かめずに登録との連絡を切る。消去耐性のある MOD の実体は
 * この削除まで断るので、登録だけが残り、あとで消えても外せなくなる（近づくたびに「Fetching packet for removed entity」、
 * 読み込み直すと「UUID of added entity already exists」）。断られて残った登録を、ここで外す。
 */
@Mixin(PersistentEntitySectionManager.class)
public abstract class RefusedUnloadMixin {
    @Shadow @Final Set<UUID> knownUuids;

    /** ほかの MOD がこの処理を差し替えていても起動は止めない（require = 0）。 */
    @SuppressWarnings("unchecked")
    @Inject(method = "unloadEntity", at = @At("TAIL"), require = 0)
    private void singulo$finishRefusedUnload(EntityAccess entity, CallbackInfo ci) {
        if (!knownUuids.contains(entity.getUUID()) || !(entity instanceof Entity body) || body instanceof Player) return;
        EntityRegistration.release((PersistentEntitySectionManager<Entity>) (Object) this, body, Entity.RemovalReason.UNLOADED_TO_CHUNK);
    }
}
