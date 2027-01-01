package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.fabric.FacilityEntities;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;

public final class AndroidLaserGameTests implements FabricGameTest {
    @GameTest(template = EMPTY_STRUCTURE)
    public void bladePillarWarnsHitsOnceAndSparesFacilityGuards(GameTestHelper h) {
        var level = h.getLevel();
        var center = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2)));
        var laser = FacilityEntities.ANDROID_LASER.create(level);
        var target = EntityType.PIG.create(level);
        var outside = EntityType.PIG.create(level);
        var guard = FacilityEntities.SECURITY_DRONE.create(level);
        laser.setPos(center);
        target.setPos(center.add(0.2, 0.1, 0));
        outside.setPos(center.add(1.6, 0.1, 0));
        guard.setPos(center.add(-0.2, 0.1, 0));
        h.assertTrue(level.addFreshEntity(target) && level.addFreshEntity(outside) && level.addFreshEntity(guard)
                && level.addFreshEntity(laser), "Could not initialize actual pillar test entities");
        h.assertTrue(BuiltInRegistries.ENTITY_TYPE.getKey(laser.getType()).equals(SinguloFabric.id("android_laser"))
                && !laser.shouldBeSaved() && !laser.isPickable(), "Wrong original effect ID or persistence");
        float health = target.getHealth();
        for (int i = 0; i < AndroidLaser.WARN - 1; i++) level.tickNonPassenger(laser);
        h.assertTrue(target.getHealth() == health && guard.getHealth() == guard.getMaxHealth(),
                "Warning phase caused damage");
        level.tickNonPassenger(laser);
        h.assertTrue(target.getHealth() == health - AndroidLaser.DAMAGE, "Original first beam tick did not deal five");
        for (int i = 0; i < AndroidLaser.BEAM - 1; i++) {
            target.invulnerableTime = 0;
            level.tickNonPassenger(laser);
        }
        h.assertTrue(target.getHealth() == health - AndroidLaser.DAMAGE && outside.getHealth() == outside.getMaxHealth()
                && guard.getHealth() == guard.getMaxHealth(), "Repeat, out-of-range or facility friendly-fire hit");
        var later = EntityType.PIG.create(level);
        later.setPos(center);
        level.addFreshEntity(later);
        for (int i = 0; i < 7; i++) level.tickNonPassenger(laser);
        h.assertTrue(laser.isRemoved() && later.getHealth() == later.getMaxHealth(), "Late beam or expiry was incorrect");
        target.discard();
        outside.discard();
        guard.discard();
        later.discard();
        h.succeed();
    }
}
