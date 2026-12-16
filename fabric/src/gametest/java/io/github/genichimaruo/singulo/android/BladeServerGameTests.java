package io.github.genichimaruo.singulo.android;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class BladeServerGameTests implements FabricGameTest, ModInitializer {
    private static EntityType<BladeAndroid> fixture;

    @Override public void onInitialize() {
        var id = ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "actual_blade_fixture");
        fixture = Registry.register(BuiltInRegistries.ENTITY_TYPE, id,
                EntityType.Builder.of(BladeAndroid::new, MobCategory.MONSTER)
                        .sized(RuinAndroidKind.WIDTH, RuinAndroidKind.HEIGHT)
                        .eyeHeight(RuinAndroidKind.EYE_HEIGHT).clientTrackingRange(RuinAndroidKind.TRACKING_RANGE).build(null));
        FabricDefaultAttributeRegistry.register(fixture, RuinAndroid.createAttributes());
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void bladeSwingsAfterPrintingAndChargesPower(GameTestHelper h) {
        var level = h.getLevel();
        var blade = blade(h);
        var target = EntityType.PIG.create(level);
        target.setNoAi(true);
        target.setPos(blade.position().add(0, 0, 1.7));
        h.assertTrue(level.addFreshEntity(target), "Could not place combat fixture");
        float before = target.getHealth();
        blade.startPrinting();
        h.assertTrue(!blade.hurt(level.damageSources().magic(), 5), "Printing Blade was not protected");
        blade.setTarget(target);
        for (int i = 0; i < 59; i++) level.tickNonPassenger(blade);
        h.assertTrue(!blade.printed() && blade.charge() == RuinAndroid.CHARGE_MAX && target.getHealth() == before,
                "Attack occurred before the original print completed");
        level.tickNonPassenger(blade);
        h.assertTrue(blade.printed() && blade.getMaxHealth() == 30, "Original print period or base health changed");
        blade.setTarget(target);
        for (int i = 0; i < 12 && target.getHealth() == before; i++) level.tickNonPassenger(blade);
        h.assertTrue(target.getHealth() == before - 4 && blade.charge() == RuinAndroid.CHARGE_MAX - BladeAndroid.COST_SWING,
                "Actual Blade did not swing once for four and spend the original 60 charge: health "
                        + target.getHealth() + ", charge " + blade.charge() + ", state " + blade.state());
        blade.discard();
        target.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void bladeRestsAndRecoversOriginalCharge(GameTestHelper h) {
        var level = h.getLevel();
        var blade = blade(h);
        blade.setNoAi(true);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
        }
        h.runAfterDelay(10, () -> {
            h.assertTrue(!level.canSeeSky(blade.blockPosition().above()), "Indoor fixture has not received roof lighting");
            blade.setNoAi(false);
            blade.setCharge(0);
            for (int i = 0; i < 8 && blade.state() != RuinAndroid.STATE_RESTING; i++) level.tickNonPassenger(blade);
            h.assertTrue(blade.state() == RuinAndroid.STATE_RESTING && blade.charge() == 0,
                    "Exhausted Blade did not enter indoor rest, state " + blade.state() + ", charge " + blade.charge());
            for (int i = 0; i < 279; i++) level.tickNonPassenger(blade);
            h.assertTrue(blade.charge() == 2790 && !blade.active(), "Indoor charge did not cost 280 actual ticks");
            level.tickNonPassenger(blade);
            h.assertTrue(blade.charge() == 2800 && blade.active(), "Blade did not return to action at full charge");
            blade.discard();
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void bladeRisesToOpenWaterAndRecharges(GameTestHelper h) {
        var level = h.getLevel();
        var blade = floodedFixture(h, false);
        h.assertTrue(blade.hasWaterSurface(), "Open pool lost its water surface");
        double start = blade.getY();
        blade.setCharge(0);
        for (int i = 0; i < 180 && blade.charge() < 50; i++) level.tickNonPassenger(blade);
        h.assertTrue((blade.state() == RuinAndroid.STATE_FLOAT_REST || blade.state() == RuinAndroid.STATE_SOLAR)
                        && blade.getY() > start + 1.5 && blade.charge() >= 50 && blade.getAirSupply() == blade.getMaxAirSupply(),
                "An exhausted Blade did not reach and recharge at the surface: " + blade.getY() + ", " + blade.state() + ", " + blade.charge());
        h.assertTrue(Math.abs(blade.getY() - blade.floatY()) < 0.30, "Blade did not hold at the water line");
        blade.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void bladeSinksAndRechargesUnderSolidCeiling(GameTestHelper h) {
        var level = h.getLevel();
        var blade = floodedFixture(h, true);
        h.assertTrue(!blade.hasWaterSurface(), "Stone ceiling must block the surface route");
        double start = blade.getY();
        blade.setCharge(0);
        for (int i = 0; i < 100 && blade.charge() < 50; i++) level.tickNonPassenger(blade);
        h.assertTrue(blade.state() == RuinAndroid.STATE_SEABED_REST && blade.getY() < start - 1
                        && blade.onGround() && blade.charge() == 50 && blade.getAirSupply() == blade.getMaxAirSupply(),
                "An exhausted Blade did not settle and charge at the bottom: " + blade.getY() + ", " + blade.state() + ", " + blade.charge());
        blade.discard();
        h.succeed();
    }

    private static BladeAndroid floodedFixture(GameTestHelper h, boolean roof) {
        BladeAndroid blade = blade(h);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), Blocks.WATER);
            if (roof) h.setBlock(new BlockPos(x, 6, z), Blocks.STONE);
        }
        if (roof) blade.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 4, 2))));
        return blade;
    }

    private static BladeAndroid blade(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var blade = fixture.create(h.getLevel());
        blade.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2))));
        h.assertTrue(h.getLevel().addFreshEntity(blade), "Could not place actual test-only Blade");
        return blade;
    }
}
