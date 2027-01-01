package io.github.genichimaruo.singulo.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlockEntity;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.platform.MixedSlab;
import io.github.genichimaruo.singulo.platform.entity.LeviathanParts;
import io.github.genichimaruo.singulo.platform.event.Automation;
import io.github.genichimaruo.singulo.platform.event.GameEvents;
import io.github.genichimaruo.singulo.platform.event.ShieldedItemUse;
import io.github.genichimaruo.singulo.ruin.LeviathanSegment;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
abstract class LevelEventsMixin implements LeviathanParts.Holder, ShieldedItemUse.Holder, ArtificialSkyPanelBlockEntity.PendingLoads {
    @Unique private List<ArtificialSkyPanelBlockEntity> singulo$pendingPanels;

    @Override
    public void singulo$deferSkyPanel(ArtificialSkyPanelBlockEntity panel) {
        if (singulo$pendingPanels == null) singulo$pendingPanels = new ArrayList<>();
        singulo$pendingPanels.add(panel);
    }

    // Run before receivers can power a restored panel, as in NeoForge's fresh-BE queue.
    // Detach this batch first so a not-yet-ready chunk can retry on the next tick.
    @Inject(method = "tickBlockEntities", at = @At("HEAD"))
    private void singulo$restoreSkyPanels(CallbackInfo ci) {
        var pending = singulo$pendingPanels;
        if (pending == null) return;
        singulo$pendingPanels = null;
        for (var panel : pending) {
            if (!panel.isRemoved() && panel.getLevel() == (Level) (Object) this) panel.onLoad();
        }
    }

    @Unique private ShieldedItemUse singulo$itemUse;

    @Override
    public ShieldedItemUse singulo$swapItemUse(ShieldedItemUse use) {
        var previous = singulo$itemUse;
        singulo$itemUse = use;
        return previous;
    }

    // Reuse vanilla's early rejection path so ordinary world edits need only a null check.
    @ModifyExpressionValue(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;isOutsideBuildHeight(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean singulo$shieldToolEdit(boolean outside, BlockPos pos) {
        var use = singulo$itemUse;
        return outside || use != null && use.denyEdit(pos);
    }

    @ModifyExpressionValue(method = "explode(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;Lnet/minecraft/world/level/ExplosionDamageCalculator;DDDFZLnet/minecraft/world/level/Level$ExplosionInteraction;ZLnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/core/particles/ParticleOptions;Lnet/minecraft/core/Holder;)Lnet/minecraft/world/level/Explosion;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/GameRules;getBoolean(Lnet/minecraft/world/level/GameRules$Key;)Z"))
    private boolean singulo$permitMobExplosion(boolean vanilla, Entity source) {
        return vanilla && (source == null || !ShieldTowerBlockEntity.denyGriefing(source));
    }

    @Unique private final LeviathanParts singulo$parts = new LeviathanParts();

    @Override
    public LeviathanParts singulo$leviathanParts() {
        return singulo$parts;
    }

    // Vanilla only looks for dragon parts if the head intersects the search area. A Leviathan
    // can be hit even when its head is several chunks away from the player or projectile.
    @Inject(method = "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;",
            at = @At("RETURN"))
    private void singulo$includeSegments(Entity except, AABB area, Predicate<? super Entity> filter,
                                         CallbackInfoReturnable<List<Entity>> cir) {
        for (var part : singulo$parts.all()) {
            if (part != except && part.getParent() != except && !part.getParent().isRemoved()
                    && area.intersects(part.getBoundingBox()) && filter.test(part)) cir.getReturnValue().add(part);
        }
    }

    @Inject(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V",
            at = @At("RETURN"))
    private <T extends Entity> void singulo$includeTypedSegments(EntityTypeTest<Entity, T> type, AABB area,
            Predicate<? super T> filter, List<? super T> result, int limit, CallbackInfo ci) {
        // A segment borrows the parent's registry type but is not an instance of its class.
        if (singulo$parts.all().length == 0 || type instanceof EntityType<?>
                || !type.getBaseClass().isAssignableFrom(LeviathanSegment.class)) return;
        for (var part : singulo$parts.all()) {
            if (result.size() >= limit) break;
            if (part.getParent().isRemoved() || !area.intersects(part.getBoundingBox())) continue;
            T candidate = type.tryCast(part);
            if (candidate != null && filter.test(candidate)) result.add(candidate);
        }
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At("HEAD"), cancellable = true)
    private void singulo$protectStructures(BlockPos pos, boolean drops, Entity actor, int recursion,
                                            CallbackInfoReturnable<Boolean> cir) {
        if (!(actor instanceof Mob)) return;
        var level = (Level) (Object) this;
        boolean work = !drops && Automation.consumeWorkBreak(level, pos, actor);
        var state = level.getBlockState(pos);
        if (GameEvents.protectedStructure(state) || !MixedSlab.destroyable(state, level, pos, actor)
                || !work && ShieldTowerBlockEntity.denyGriefing(actor)) {
            cir.setReturnValue(false);
        }
    }
}
