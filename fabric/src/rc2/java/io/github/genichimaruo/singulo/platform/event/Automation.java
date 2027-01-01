package io.github.genichimaruo.singulo.platform.event;

import io.github.genichimaruo.singulo.android.RuinAndroid;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Use the owner's Fabric fake player for claims and fail closed if a listener handles the action. */
public final class Automation {
    private enum Check { ACTION, PLACEMENT, RETURN_CARGO }
    private static final ThreadLocal<Check> CHECKING = new ThreadLocal<>();
    private static final ThreadLocal<WorkBreak> BREAKING = new ThreadLocal<>();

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

    /** The actor is the customer, while the android must remain the source of the destruction game event. */
    public static @Nullable WorkBreak authorizeWork(ServerLevel level, BlockPos pos, BlockState state,
                                                    Player actor, RuinAndroid worker) {
        int order = worker.workOrder();
        if (!worker.isGuard() || worker.level() != level || !worker.isAlive()
                || !mayBreak(level, pos, state, actor) || worker.workOrder() != order) return null;
        return new WorkBreak(BlockSnapshot.capture(level, pos), actor, worker, order);
    }

    public static final class WorkBreak {
        private final BlockSnapshot block;
        private final Player actor;
        private final RuinAndroid worker;
        private final int order;
        private final long tick;
        private boolean used;

        private WorkBreak(BlockSnapshot block, Player actor, RuinAndroid worker, int order) {
            this.block = block;
            this.actor = actor;
            this.worker = worker;
            this.order = order;
            this.tick = block.level().getGameTime();
        }

        // Another cell's protection listener or the loot function may have replaced this cell.
        public boolean valid() {
            return !used && block.level().getGameTime() == tick && worker.level() == block.level()
                    && worker.isAlive() && worker.isGuard() && worker.workOrder() == order
                    && unchanged(block.level(), actor, block.pos(), block.state(), block.entity());
        }

        public boolean destroy() {
            if (!valid() || BREAKING.get() != null) return false;
            used = true;
            BREAKING.set(this);
            try {
                return block.level().destroyBlock(block.pos(), false, worker);
            } finally {
                BREAKING.remove();
            }
        }
    }

    /** Consume at method entry, before any callbacks. Neither other mobs nor recursive breaks inherit it. */
    public static boolean consumeWorkBreak(Level level, BlockPos pos, Entity worker) {
        var work = BREAKING.get();
        if (work == null || work.worker != worker || work.block.level() != level || !work.block.pos().equals(pos)) return false;
        BREAKING.remove();
        return true;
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
