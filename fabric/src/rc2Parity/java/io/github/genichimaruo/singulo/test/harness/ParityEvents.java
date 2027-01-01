package io.github.genichimaruo.singulo.test.harness;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Fabric callbacks are permanent. Tests need short-lived, often reentrant hooks that
 * TestScope or finally removes even if a test fails. Keep all instrumentation test-only.
 */
public final class ParityEvents {
    public static final List<Consumer<BlockAction>> BREAK = new CopyOnWriteArrayList<>();
    public static final List<Consumer<BlockAction>> USE = new CopyOnWriteArrayList<>();
    public static final List<Consumer<BlockAction>> NEIGHBOR = new CopyOnWriteArrayList<>();
    public static final List<Consumer<Spawn>> SPAWN = new CopyOnWriteArrayList<>();
    public static final List<Consumer<Death>> DEATH = new CopyOnWriteArrayList<>();
    public static final List<Consumer<Sound>> SOUND = new CopyOnWriteArrayList<>();

    private ParityEvents() {}

    public static void register() {
        PlayerBlockBreakEvents.BEFORE.register((level, actor, pos, state, block) -> BREAK.isEmpty()
                || allow(BREAK, new BlockAction(level, actor, pos, state)));
        UseBlockCallback.EVENT.register((actor, level, hand, hit) -> {
            if (USE.isEmpty()) return InteractionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            return allow(USE, new BlockAction(level, actor, pos, level.getBlockState(pos)))
                    ? InteractionResult.PASS : InteractionResult.FAIL;
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((victim, source, amount) ->
                DEATH.isEmpty() || allow(DEATH, new Death(victim)));
    }

    public static boolean spawn(Level level, Entity entity) {
        return SPAWN.isEmpty() || allow(SPAWN, new Spawn(level, entity));
    }

    public static void neighbor(Level level, BlockPos pos) {
        if (!NEIGHBOR.isEmpty()) allow(NEIGHBOR, new BlockAction(level, null, pos, level.getBlockState(pos)));
    }

    public static void sound(Level level, double x, double y, double z, Holder<SoundEvent> sound, float volume) {
        if (SOUND.isEmpty()) return;
        Sound event = new Sound(level, new Vec3(x, y, z), sound, volume);
        for (var listener : SOUND) listener.accept(event);
    }

    private static <T extends Action> boolean allow(List<Consumer<T>> listeners, T event) {
        for (var listener : listeners) {
            listener.accept(event);
            if (event.isCanceled()) return false;
        }
        return true;
    }

    public abstract static class Action {
        private boolean canceled;

        public final void setCanceled(boolean value) { canceled = value; }
        public final boolean isCanceled() { return canceled; }
    }

    public static final class BlockAction extends Action {
        private final Level level;
        private final Player player;
        private final BlockPos pos;
        private final BlockState state;

        private BlockAction(Level level, @Nullable Player player, BlockPos pos, BlockState state) {
            this.level = level;
            this.player = player;
            this.pos = pos.immutable();
            this.state = state;
        }

        public Level getLevel() { return level; }
        @Nullable public Player getEntity() { return player; }
        @Nullable public Player getPlayer() { return player; }
        public BlockPos getPos() { return pos; }
        public BlockState getState() { return state; }
    }

    public static final class Spawn extends Action {
        private final Level level;
        private final Entity entity;

        private Spawn(Level level, Entity entity) {
            this.level = level;
            this.entity = entity;
        }

        public Level getLevel() { return level; }
        public Entity getEntity() { return entity; }
    }

    public static final class Death extends Action {
        private final LivingEntity entity;
        private Death(LivingEntity entity) { this.entity = entity; }
        public LivingEntity getEntity() { return entity; }
    }

    public record Sound(Level getLevel, Vec3 getPosition, Holder<SoundEvent> getSound, float getVolume) {}
}
