package io.github.genichimaruo.singulo.platform.event;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;

/**
 * Vanilla mob goals (eating grass, stealing blocks, breaking doors, etc.) ask the world for
 * a boolean without passing the actor. Restrict the answer to this particular mob's tick,
 * including any nested tick, and never write to the world's saved gamerules.
 */
public final class MobGriefing {
    private static final ThreadLocal<GameRules> DENIED = new ThreadLocal<>();

    private MobGriefing() {}

    public static void tick(Entity entity, Operation<Void> original) {
        GameRules previous = DENIED.get();
        GameRules current = null;
        if (entity instanceof Mob && ShieldTowerBlockEntity.denyGriefing(entity)) {
            current = entity.level().getGameRules();
        }
        if (current == previous) {
            original.call(entity);
            return;
        }
        DENIED.set(current);
        try {
            original.call(entity);
        } finally {
            if (previous == null) DENIED.remove();
            else DENIED.set(previous);
        }
    }

    public static boolean denied(GameRules rules) {
        return DENIED.get() == rules;
    }
}
