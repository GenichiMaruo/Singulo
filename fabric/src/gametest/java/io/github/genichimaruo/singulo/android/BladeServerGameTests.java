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
    private static EntityType<SaberAndroid> saberFixture;
    private static EntityType<WhipAndroid> whipFixture;
    private static net.minecraft.world.level.block.entity.BlockEntityType<FixtureFabricator> fabricatorType;
    private static AndroidFabricatorBlock fabricatorBlock;

    private static final class FixtureFabricator extends AndroidFabricatorBlockEntity {
        FixtureFabricator(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
            super(fabricatorType, pos, state);
        }
        @Override protected boolean variantsAvailable() { return true; }
        @Override protected RuinAndroid createAndroid(net.minecraft.server.level.ServerLevel level, RuinAndroidKind kind) {
            return kind == RuinAndroidKind.BLADE ? fixture.create(level) : null;
        }
    }

    @Override public void onInitialize() {
        var id = ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "actual_blade_fixture");
        fixture = Registry.register(BuiltInRegistries.ENTITY_TYPE, id,
                EntityType.Builder.of(BladeAndroid::new, MobCategory.MONSTER)
                        .sized(RuinAndroidKind.WIDTH, RuinAndroidKind.HEIGHT)
                        .eyeHeight(RuinAndroidKind.EYE_HEIGHT).clientTrackingRange(RuinAndroidKind.TRACKING_RANGE).build(null));
        FabricDefaultAttributeRegistry.register(fixture, RuinAndroid.createAttributes());
        saberFixture = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "actual_saber_fixture"),
                EntityType.Builder.of(SaberAndroid::new, MobCategory.MONSTER)
                        .sized(RuinAndroidKind.WIDTH, RuinAndroidKind.HEIGHT)
                        .eyeHeight(RuinAndroidKind.EYE_HEIGHT).clientTrackingRange(RuinAndroidKind.TRACKING_RANGE).build(null));
        FabricDefaultAttributeRegistry.register(saberFixture, RuinAndroid.createAttributes());
        whipFixture = Registry.register(BuiltInRegistries.ENTITY_TYPE,
                ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "actual_whip_fixture"),
                EntityType.Builder.of(WhipAndroid::new, MobCategory.MONSTER)
                        .sized(RuinAndroidKind.WIDTH, RuinAndroidKind.HEIGHT)
                        .eyeHeight(RuinAndroidKind.EYE_HEIGHT).clientTrackingRange(RuinAndroidKind.TRACKING_RANGE).build(null));
        FabricDefaultAttributeRegistry.register(whipFixture, RuinAndroid.createAttributes());
        var fabricatorId = ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "actual_fabricator_fixture");
        fabricatorBlock = Registry.register(BuiltInRegistries.BLOCK, fabricatorId,
                new AndroidFabricatorBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()
                        .strength(-1, 3_600_000).lightLevel(state -> 7)) {
                    @Override protected net.minecraft.world.level.block.entity.BlockEntityType<FixtureFabricator> fabricatorType() {
                        return fabricatorType;
                    }
                    @Override public <T extends net.minecraft.world.level.block.entity.BlockEntity>
                    net.minecraft.world.level.block.entity.BlockEntityTicker<T> getTicker(net.minecraft.world.level.Level level,
                            net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.block.entity.BlockEntityType<T> type) {
                        return null; // Independently tick this fixture to separate saving and entity removal.
                    }
                });
        fabricatorType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, fabricatorId,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                        .create(FixtureFabricator::new, fabricatorBlock).build());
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

    @GameTest(template = EMPTY_STRUCTURE)
    public void fabricatorPrintsAndRemembersActualBladeAcrossUnload(GameTestHelper h) {
        var level = h.getLevel();
        var top = new BlockPos(2, 1, 2);
        h.setBlock(top, fabricatorBlock);
        FixtureFabricator fabricator = h.getBlockEntity(top);
        fabricator.setKind(RuinAndroidKind.BLADE);
        var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-fabricator");
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        var home = fabricator.getBlockPos();
        try {
            player.setPos(home.getX() + 4, home.getY() + 1, home.getZ());
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            fabricator.tick(level);
            h.assertTrue(fabricator.alive() == 0, "Creative visitors triggered a wave");
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            fabricator.tick(level);
            fabricator.tick(level);
            var around = new net.minecraft.world.phys.AABB(home).inflate(5);
            var wave = level.getEntitiesOfClass(BladeAndroid.class, around);
            h.assertTrue(wave.size() == 1 && fabricator.alive() == 1, "Wave did not print only one actual Blade");
            var blade = wave.getFirst();
            h.assertTrue(!blade.printed() && blade.facilitySpawned() && home.equals(blade.home())
                    && blade.validChargeDock(level, home), "Original print or loaded home link absent");
            for (int i = 0; i < RuinAndroid.PRINT_TICKS; i++) level.tickNonPassenger(blade);
            h.assertTrue(blade.printed(), "Facility Blade did not finish original print");
            blade.setCharge(0);
            for (int i = 0; i < 8 && blade.charge() == 0; i++) level.tickNonPassenger(blade);
            h.assertTrue(blade.state() == RuinAndroid.STATE_CHARGING && blade.charge() >= RuinAndroid.RATE_DOCK,
                    "Facility Blade did not use the physical home dock");
            var nbt = fabricator.saveWithoutMetadata(level.registryAccess());
            var entityNbt = blade.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            blade.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            fabricator.loadWithComponents(nbt, level.registryAccess());
            fabricator.tick(level);
            h.assertTrue(fabricator.alive() == 1 && level.getEntitiesOfClass(BladeAndroid.class, around).isEmpty(),
                    "Unloaded Blade was forgotten or duplicated");
            var restored = fixture.create(level);
            restored.load(entityNbt);
            h.assertTrue(level.addFreshEntity(restored) && restored.getUUID().equals(blade.getUUID())
                    && home.equals(restored.home()) && restored.facilitySpawned(),
                    "Reload lost original UUID, home or facility status");
            restored.discard();
            var lost = fabricator.saveWithoutMetadata(level.registryAccess());
            h.assertTrue(fabricator.alive() == 0 && lost.getBoolean("lost") && lost.getInt("printed") == 1,
                    "Nonlethal removal was counted as a defeat");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void saberGuardsAndCrescentHitsOnceBeforeWall(GameTestHelper h) {
        var level = h.getLevel();
        for (int x = 0; x <= 8; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var saber = saberFixture.create(level);
        saber.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2))));
        h.assertTrue(level.addFreshEntity(saber), "Could not place actual test-only Saber");
        Vec3 forward = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 2))).subtract(saber.position()).normalize();
        var target = EntityType.PIG.create(level);
        target.setNoAi(true);
        target.setPos(saber.position().add(forward.scale(2)));
        h.assertTrue(level.addFreshEntity(target), "Could not place shield and projectile fixture");
        h.assertTrue(saber.hurt(level.damageSources().mobAttack(target), 12) && saber.state() == SaberAndroid.STATE_GUARD
                        && saber.charge() == RuinAndroid.CHARGE_MAX - SaberAndroid.COST_GUARD && saber.getHealth() > 26,
                "Original reactive shield did not pay and reduce the front hit");
        h.setBlock(new BlockPos(6, 3, 2), Blocks.STONE);
        float before = target.getHealth();
        AndroidCrescent.shoot(level, saber, forward);
        var waves = level.getEntitiesOfClass(AndroidCrescent.class, saber.getBoundingBox().inflate(2));
        h.assertTrue(waves.size() == 1 && waves.getFirst().color() == SaberAndroid.ACCENT,
                "The original crescent did not inherit its owner's color");
        var wave = waves.getFirst();
        for (int i = 0; i < 8 && !wave.isRemoved(); i++) level.tickNonPassenger(wave);
        h.assertTrue(wave.isRemoved() && wave.distanceTo(saber) < 5 && target.getHealth() == before - AndroidCrescent.DAMAGE,
                "Crescent did not strike exactly once then stop at the wall: " + target.getHealth() + ", " + wave.distanceTo(saber));
        saber.discard();
        target.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void whipBindsPullsAndReleasesAtOriginalTiming(GameTestHelper h) {
        var level = h.getLevel();
        for (int x = 0; x <= 8; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var whip = whipFixture.create(level);
        whip.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2))));
        var target = EntityType.PIG.create(level);
        target.setNoAi(true);
        target.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 2, 2))));
        h.assertTrue(level.addFreshEntity(whip) && level.addFreshEntity(target), "Could not place actual test-only Whip and target");
        whip.setTarget(target);
        float initialHealth = target.getHealth();
        h.assertTrue(whip.spend(WhipAndroid.COST_BIND), "Bind did not have its original charge budget");
        whip.setState(WhipAndroid.STATE_BIND);
        h.assertTrue(whip.bindAim() == target && whip.linked() == null, "Wind-up did not retain the aim without linking");
        for (int i = 0; i < WhipAndroid.BIND_THROW; i++) level.tickNonPassenger(whip);
        h.assertTrue(whip.linked() == null && target.getHealth() == initialHealth, "Bind struck before its original delay");
        level.tickNonPassenger(whip);
        h.assertTrue(whip.linked() == target && target.getHealth() == initialHealth - WhipAndroid.BIND_DAMAGE
                        && target.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN)
                        && whip.charge() == RuinAndroid.CHARGE_MAX - WhipAndroid.COST_BIND, "Bind did not hit, slow and link");
        level.tickNonPassenger(whip);
        h.assertTrue(target.getDeltaMovement().dot(whip.position().subtract(target.position()).normalize()) > 0.38,
                "Bind did not pull the target towards Whip");
        for (int i = WhipAndroid.BIND_THROW + 2; i <= WhipAndroid.BIND; i++) level.tickNonPassenger(whip);
        h.assertTrue(whip.state() == RuinAndroid.STATE_IDLE && whip.linked() == null && whip.bindAim() == null,
                "Bind did not clear both link and aim at the original release time");
        whip.discard();
        target.discard();
        h.succeed();
    }

    private static BladeAndroid blade(GameTestHelper h) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var blade = fixture.create(h.getLevel());
        blade.setPos(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2))));
        h.assertTrue(h.getLevel().addFreshEntity(blade), "Could not place actual test-only Blade");
        return blade;
    }
}
