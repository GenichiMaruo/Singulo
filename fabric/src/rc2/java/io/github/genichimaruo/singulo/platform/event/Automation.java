package io.github.genichimaruo.singulo.platform.event;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.platform.common.util.BlockSnapshot;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Use the owner's Fabric fake player for claims and fail closed if a listener handles the action. */
public final class Automation {
    private enum Check { ACTION, PLACEMENT, RETURN_CARGO }
    private static final ThreadLocal<Check> CHECKING = new ThreadLocal<>();

    private Automation() {}

    public static boolean checking() {
        return CHECKING.get() != null;
    }

    private static boolean allowed(Check kind, BooleanSupplier check) {
        var outer = CHECKING.get();
        // Cancelling a placement can synchronously return the uninstalled cargo.
        // Check its original store normally, but never recurse from that check.
        if (outer != null && !(outer == Check.PLACEMENT && kind == Check.RETURN_CARGO)) return false;
        CHECKING.set(kind);
        try {
            return check.getAsBoolean();
        } finally {
            if (outer == null) CHECKING.remove();
            else CHECKING.set(outer);
        }
    }

    private static boolean accessible(ServerLevel level, Player actor, BlockPos pos) {
        return actor.level() == level && !BlockSnapshot.restoring(level)
                && level.getWorldBorder().isWithinBounds(pos) && level.mayInteract(actor, pos)
                && !ShieldTowerBlockEntity.locked(level, pos, actor);
    }

    // A permission listener may remove the target, change ownership or unload the chunk.
    // Only act on the exact cell we asked it about, without loading that chunk again.
    private static boolean unchanged(ServerLevel level, Player actor, BlockPos pos, BlockState before,
                                     @Nullable BlockEntity target) {
        return LoadedChunks.state(level, pos) == before && level.getBlockEntity(pos) == target
                && (target == null || !target.isRemoved()) && accessible(level, actor, pos);
    }

    public static boolean mayUse(Player actor, BlockHitResult hit) {
        return mayUse(actor, hit, Check.ACTION);
    }

    public static boolean mayReturnCargo(Player actor, BlockHitResult hit) {
        return mayUse(actor, hit, Check.RETURN_CARGO);
    }

    private static boolean mayUse(Player actor, BlockHitResult hit, Check kind) {
        if (!(actor.level() instanceof ServerLevel level)) return false;
        BlockPos pos = hit.getBlockPos();
        var before = LoadedChunks.state(level, pos);
        if (before == null || !accessible(level, actor, pos)) return false;
        var target = level.getBlockEntity(pos);
        return allowed(kind, () -> UseBlockCallback.EVENT.invoker()
                .interact(actor, level, InteractionHand.MAIN_HAND, hit) == InteractionResult.PASS)
                && unchanged(level, actor, pos, before, target);
    }

    public static boolean mayPlace(ServerLevel level, Player actor, BlockPos pos) {
        // Fabric has no cancellable post-placement event. Check each cell before redstone or
        // block entities can observe a placement, and reject a listener's replacement.
        return actor.level() == level && mayUse(actor,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false), Check.PLACEMENT);
    }

    public static boolean mayBreak(ServerLevel level, BlockPos pos, BlockState state, Player actor) {
        if (LoadedChunks.state(level, pos) != state || !accessible(level, actor, pos)) return false;
        var target = level.getBlockEntity(pos);
        return allowed(Check.ACTION, () -> PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, actor, pos, state, target))
                && unchanged(level, actor, pos, state, target);
    }

    public static boolean mayTend(Player actor, Entity target, boolean attack) {
        var level = actor.level();
        if (target.level() != level || !target.isAlive() || ShieldTowerBlockEntity.locked(level, target.blockPosition(), actor)) {
            return false;
        }
        return allowed(Check.ACTION, () -> (attack ? AttackEntityCallback.EVENT.invoker().interact(
                actor, level, InteractionHand.MAIN_HAND, target, null)
                : UseEntityCallback.EVENT.invoker().interact(actor, level, InteractionHand.MAIN_HAND, target, null))
                == InteractionResult.PASS) && target.isAlive() && target.level() == level && actor.level() == level
                && !ShieldTowerBlockEntity.locked(level, target.blockPosition(), actor);
    }
}
