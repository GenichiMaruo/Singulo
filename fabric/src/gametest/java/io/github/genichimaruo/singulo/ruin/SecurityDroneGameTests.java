package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.FacilityEntities;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class SecurityDroneGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void dronePreservesTierHealthHomeAndJam(GameTestHelper h) {
        var drone = FacilityEntities.SECURITY_DRONE.create(h.getLevel());
        var home = h.absolutePos(new BlockPos(2, 2, 2));
        drone.setTier(3);
        drone.setHealth(10);
        drone.restrictTo(home, 20);
        drone.jamFor(8);
        drone.jamFor(3);
        var tag = drone.saveWithoutId(new CompoundTag());
        var restored = FacilityEntities.SECURITY_DRONE.create(h.getLevel());
        restored.load(tag);
        h.assertTrue(restored.tier() == 3 && restored.getHealth() == 10 && restored.getMaxHealth() == 24
                && restored.crippled() && restored.getRestrictCenter().equals(home) && restored.getRestrictRadius() == 20
                && restored.jammed() && tag.getInt("jam_ticks") == 8,
                "Tier, damage, restriction or longer interruption was lost");
        restored.moveTo(home.getX(), home.getY(), home.getZ(), 0, 0);
        for (int i = 0; i < 8; i++) restored.aiStep();
        h.assertTrue(!restored.jammed() && restored.isNoGravity(), "Drone did not resume normal flight after interruption");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void droneBoltUsesOriginalDamageAndGuardRules(GameTestHelper h) {
        var level = h.getLevel();
        var drone = FacilityEntities.SECURITY_DRONE.create(level);
        drone.setTier(3);
        var ally = FacilityEntities.SECURITY_DRONE.create(level);
        var target = EntityType.PIG.create(level);
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        h.setBlock(new BlockPos(2, 1, 2), Blocks.STONE);
        drone.moveTo(pos.getX(), pos.getY(), pos.getZ(), 0, 0);
        target.moveTo(pos.getX() + 2, pos.getY(), pos.getZ(), 0, 0);
        drone.shoot(target);
        var bolts = level.getEntitiesOfClass(HorizonBolt.class, drone.getBoundingBox().inflate(2));
        h.assertTrue(bolts.size() == 1, "Original combat firing did not create one bolt");
        var bolt = bolts.getFirst();
        h.assertTrue(bolt.getOwner() == drone && bolt.damage() == 3 && bolt.armored()
                && bolt.color() == SecurityDrone.COLORS[2] && !bolt.canHitEntity(ally),
                "Original tier-three projectile damage/color/ally filter did not survive");
        float health = target.getHealth();
        var velocity = new Vec3(0.1, 0.2, -0.1);
        target.setDeltaMovement(velocity);
        bolt.onHitEntity(new EntityHitResult(target));
        h.assertTrue(target.getHealth() == health - 3 && target.getDeltaMovement().equals(velocity)
                && !ally.hurt(drone.damageSources().mobAttack(drone), 2),
                "Expected projectile damage without knockback and guard friendly-fire immunity");
        bolt.discard();
        h.succeed();
    }
}
