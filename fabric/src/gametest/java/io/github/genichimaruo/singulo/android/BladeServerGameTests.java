package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.gravity.ZeroGravity;
import io.github.genichimaruo.singulo.android.work.PathRule;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class BladeServerGameTests implements FabricGameTest, ModInitializer {
    private static RuinAndroidRegistration variants;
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

    private static net.minecraft.world.level.block.Block realStation;
    private static net.minecraft.world.level.block.Block stationBlock;
    private static net.minecraft.world.inventory.MenuType<OwnedAndroidStationMenu> stationMenu;
    private static io.github.genichimaruo.singulo.item.ShieldPermitItem permitItem;

    private static net.minecraft.world.level.block.entity.BlockEntityType<FixtureStation> stationType;

    private static final class FixtureStation extends OwnedAndroidStation {
        FixtureStation(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) { super(stationType, pos, state); }
        boolean sharing;
        @Override protected boolean useOriginalSharing() { return sharing; }
        @Override protected net.minecraft.world.inventory.MenuType<OwnedAndroidStationMenu> menuType() { return stationMenu; }
        @Override protected RuinAndroid createAndroid(net.minecraft.server.level.ServerLevel level, RuinAndroidKind kind) {
            return switch (kind) {
                case BLADE -> variants.blade().create(level);
                case WHIP -> variants.whip().create(level);
                case SABER -> variants.saber().create(level);
            };
        }
    }

    private static final class StationTestBlock extends net.minecraft.world.level.block.BaseEntityBlock {
        private static final com.mojang.serialization.MapCodec<StationTestBlock> CODEC = simpleCodec(StationTestBlock::new);
        StationTestBlock(Properties properties) { super(properties); }
        @Override protected com.mojang.serialization.MapCodec<? extends StationTestBlock> codec() { return CODEC; }
        @Override public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
            return new FixtureStation(pos, state);
        }
    }

    @Override public void onInitialize() {
        variants = RuinAndroidRegistration.registered();
        fixture = variants.blade();
        saberFixture = variants.saber();
        whipFixture = variants.whip();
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
        stationMenu = OwnedAndroidStationMenus.menu();
        realStation = OwnedAndroidStationMenus.block();
        permitItem = io.github.genichimaruo.singulo.item.ShieldPermitItem.registerIsolated();
        var stationId = ResourceLocation.fromNamespaceAndPath("singulo-fabric-test", "owned_station_fixture");
        stationBlock = Registry.register(BuiltInRegistries.BLOCK, stationId,
                new StationTestBlock(net.minecraft.world.level.block.state.BlockBehaviour.Properties.of()));
        stationType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, stationId,
                net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder
                        .create(FixtureStation::new, stationBlock).build());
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
        // Sky light propagates asynchronously. Keep the original timeout and start the
        // charge experiment only after the roof is both present and effective.
        var head = h.absolutePos(new BlockPos(2, 3, 2));
        h.startSequence().thenIdle(10).thenWaitUntil(() -> {
            h.assertTrue(!level.canSeeSky(head), "Indoor fixture has not received roof lighting");
        }).thenExecute(() -> {
            h.assertTrue(level.getBlockState(head.above()).is(Blocks.STONE)
                    && head.equals(blade.blockPosition().above()) && !level.canSeeSky(blade.blockPosition().above()),
                    "Blade must be under the original stone roof");
            blade.setNoAi(false);
            blade.setCharge(0);
            for (int i = 0; i < 8 && blade.state() != RuinAndroid.STATE_RESTING; i++) level.tickNonPassenger(blade);
            h.assertTrue(blade.state() == RuinAndroid.STATE_RESTING && blade.charge() == 0,
                    "Exhausted Blade did not enter indoor rest, state " + blade.state() + ", charge " + blade.charge());
            for (int i = 0; i < 279; i++) level.tickNonPassenger(blade);
            h.assertTrue(blade.charge() == 2790 && !blade.active(), "Indoor charge did not cost 280 actual ticks");
            level.tickNonPassenger(blade);
            h.assertTrue(blade.charge() == 2800 && blade.active(), "Blade did not return to action at full charge");
            System.out.println("SINGULO_BLADE_INDOOR_OK setup=" + h.getTick() + " ticks=280 charge=" + blade.charge());
            blade.discard();
        }).thenSucceed();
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
                    && home.equals(restored.home()) && restored.facilitySpawned() && restored.originStage() == 1
                    && restored.getDefaultLootTable().equals(RuinAndroid.FACILITY_LOOT),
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

    @GameTest(template = EMPTY_STRUCTURE)
    public void ownedStationConservesAuthorizedSuppliesAndPrintsOnce(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, stationBlock);
        FixtureStation station = h.getBlockEntity(pos);
        var home = station.getBlockPos();
        var owner = stationPlayer(h, "station-owner", home);
        var other = stationPlayer(h, "station-guest", home);
        h.assertTrue(station.claim(owner) && !station.claim(other), "Station owner was not exclusive");
        var type = (net.minecraft.world.inventory.MenuType<?>) null;
        var guestMenu = new OwnedAndroidStationMenu(type, 0, other.getInventory(), station);
        var menu = new OwnedAndroidStationMenu(type, 0, owner.getInventory(), station);
        var registry = net.minecraft.core.registries.BuiltInRegistries.ITEM;
        var memory = new net.minecraft.world.item.ItemStack(registry.get(RuinAndroidKind.BLADE.memoryId), 2);
        var kits = new net.minecraft.world.item.ItemStack(registry.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT)), 2);
        other.getInventory().setItem(0, memory.copy());
        h.assertTrue(!guestMenu.stillValid(other) && guestMenu.quickMoveStack(other, OwnedAndroidStationMenu.INPUTS + 27).isEmpty()
                        && other.getInventory().getItem(0).getCount() == 2 && station.slots().isEmpty(),
                "Untrusted visitor inserted or consumed inventory");
        owner.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE));
        h.assertTrue(menu.stillValid(owner) && menu.quickMoveStack(owner, OwnedAndroidStationMenu.INPUTS + 27).isEmpty() && station.slots().isEmpty(),
                "Invalid station material was accepted");
        owner.getInventory().setItem(0, memory.copy());
        menu.quickMoveStack(owner, OwnedAndroidStationMenu.INPUTS + 27);
        h.assertTrue(station.slots().getItem(OwnedAndroidStation.MEMORY).getCount() == 1
                        && owner.getInventory().getItem(0).getCount() == 1, "Station memory slot did not enforce exactly one");
        owner.getInventory().setItem(0, kits.copy());
        menu.quickMoveStack(owner, OwnedAndroidStationMenu.INPUTS + 27);
        var backup = station.saveWithoutMetadata(level.registryAccess());
        backup.putInt("energy", 38_000);
        station.loadWithComponents(backup, level.registryAccess());
        var energy = station.powerInput();
        try (var rollback = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            h.assertTrue(energy.insert(10_000, rollback) == 4_000 && energy.extract(1, rollback) == 0, "Invalid FE input rate or extraction");
        }
        h.assertTrue(energy.getAmount() == 38_000 && energy.getCapacity() == 400_000, "Rolled-back transfer changed stored FE");
        try (var commit = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            h.assertTrue(energy.insert(10_000, commit) == 4_000 && energy.insert(1, commit) == 0, "Per-tick power cap or rollback failed");
            commit.commit();
        }
        h.runAfterDelay(10 - Math.floorMod(level.getGameTime(), 10), () -> {
            h.setBlock(pos.above(), Blocks.STONE);
            station.tick(level);
            h.assertTrue(station.linkedAndroid() == null && energy.getAmount() == 42_000
                    && station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 2,
                    "Blocked output consumed energy, a kit, or a linked slot");
            h.setBlock(pos.above(), Blocks.AIR);
            station.tick(level);
            station.tick(level);
            var id = station.linkedAndroid();
            h.assertTrue(id != null && level.getEntity(id) instanceof BladeAndroid && energy.getAmount() == 2_000
                            && station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 1
                            && station.slots().getItem(OwnedAndroidStation.MEMORY).getCount() == 1,
                    "Station did not pay exactly one kit and 40k FE while retaining design memory");
            var unit = (BladeAndroid) level.getEntity(id);
            h.assertTrue(unit.isGuard() && owner.getUUID().equals(unit.owner()) && home.equals(unit.home()) && !unit.printed(),
                    "Owned blade was not bonded to its original owner/home or skipped print time");
            h.assertTrue(station.payForCharge(unit) && energy.getAmount() == 1_900, "Linked station dock did not charge at original cost");
            unit.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            station.loadWithComponents(station.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            station.tick(level);
            h.assertTrue(id.equals(station.linkedAndroid()) && energy.getAmount() == 1_900
                            && station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 1
                            && menu.stillValid(owner) && !guestMenu.stillValid(other),
                    "Station reload lost charge, ownership, inventory, or identity of its unloaded unit");
            h.succeed();
        });
    }

    private static net.minecraft.server.level.ServerPlayer stationPlayer(GameTestHelper h, String name, BlockPos home) {
        var level = h.getLevel();
        var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), name);
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
        var player = new net.minecraft.server.level.ServerPlayer(level.getServer(), level, profile, cookie.clientInformation());
        player.setPos(home.getX() + 2, home.getY(), home.getZ());
        return player;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalFabricatorResolvesAllThreeKindsAndFacilityLoot(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, variants.fabricator());
        AndroidFabricatorBlockEntity real = h.getBlockEntity(pos);
        h.assertTrue(real.variantsAvailable() && real.getBlockState().getLightEmission() == 7,
                "A genuine registry ID, memory or fabricator property was missing");
        var tally = new java.util.HashSet<Class<?>>();
        for (RuinAndroidKind kind : RuinAndroidKind.values()) {
            var android = real.createAndroid(level, kind);
            h.assertTrue(android != null && android.kind() == kind && tally.add(android.getClass())
                            && BuiltInRegistries.ENTITY_TYPE.getKey(android.getType()).equals(kind.entityId)
                            && !android.getDefaultLootTable().equals(RuinAndroid.FACILITY_LOOT),
                    "Wrong original variant, reused class or premature facility loot");
            android.startFacilityPrint(real.getBlockPos());
            var saved = android.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var restored = real.createAndroid(level, kind);
            restored.load(saved);
            h.assertTrue(restored.kind() == kind && restored.facilitySpawned() && restored.originStage() == 1
                            && restored.getDefaultLootTable().equals(RuinAndroid.FACILITY_LOOT)
                            && real.getBlockPos().equals(restored.home()),
                    "Original facility loot or origin did not survive save for " + kind);
        }
        var loot = level.getServer().reloadableRegistries().getLootTable(RuinAndroid.FACILITY_LOOT);
        h.assertTrue(loot != net.minecraft.world.level.storage.loot.LootTable.EMPTY, "Original facility Android reward resource was not loaded");
        h.setBlock(pos, Blocks.AIR);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stationPermitRestrictsTeamAndRevokesStaleMenu(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, stationBlock);
        FixtureStation station = h.getBlockEntity(pos);
        station.sharing = true;
        var home = station.getBlockPos();
        var owner = stationPlayer(h, "permit-owner", home);
        var ownerConnection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(ownerConnection);
        level.getServer().getPlayerList().placeNewPlayer(ownerConnection, owner,
                net.minecraft.server.network.CommonListenerCookie.createInitial(owner.getGameProfile(), false));
        owner.setPos(home.getX() + 2, home.getY(), home.getZ());
        var member = stationPlayer(h, "permit-member", home);
        var teammate = stationPlayer(h, "permit-team", home);
        var outsider = stationPlayer(h, "permit-guest", home);
        h.assertTrue(station.claim(owner) && station.mayOperate(outsider), "Original unconfigured station sharing changed");
        var permit = new net.minecraft.world.item.ItemStack(permitItem);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, owner);
        io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, member);
        owner.getInventory().setItem(0, permit);
        var ownerMenu = (OwnedAndroidStationMenu) station.createMenu(0, owner.getInventory(), owner);
        h.assertTrue(ownerMenu != null && !ownerMenu.quickMoveStack(owner, OwnedAndroidStationMenu.INPUTS + 27).isEmpty()
                        && station.slots().getItem(OwnedAndroidStation.PERMIT).is(permitItem)
                        && !station.mayOperate(outsider) && station.createMenu(1, outsider.getInventory(), outsider) == null,
                "Owner-installed permit did not deny an unlisted outsider");
        var memberMenu = (OwnedAndroidStationMenu) station.createMenu(0, member.getInventory(), member);
        h.assertTrue(memberMenu != null && memberMenu.stillValid(member) && !memberMenu.mayEditPermit()
                        && memberMenu.quickMoveStack(member, 2).isEmpty(), "Permit member must not edit or extract the permit");
        var board = level.getScoreboard();
        var team = board.addPlayerTeam("station-auth");
        board.addPlayerToTeam(owner.getScoreboardName(), team);
        board.addPlayerToTeam(teammate.getScoreboardName(), team);
        try {
            h.assertTrue(station.mayOperate(teammate) && !station.mayEditPermit(teammate), "Owner team could not operate");
            h.assertTrue(!ownerMenu.quickMoveStack(owner, 2).isEmpty(), "Owner could not remove old permit");
            var ownerOnly = new net.minecraft.world.item.ItemStack(permitItem);
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(ownerOnly, owner);
            owner.getInventory().setItem(0, ownerOnly);
            h.assertTrue(!ownerMenu.quickMoveStack(owner, OwnedAndroidStationMenu.INPUTS + 27).isEmpty(),
                    "Owner could not install replacement permit");
            h.assertTrue(!memberMenu.stillValid(member) && memberMenu.quickMoveStack(member, 0).isEmpty(),
                    "Revoked member retained a usable stale menu");
            h.setBlock(pos, Blocks.AIR);
            h.assertTrue(!ownerMenu.stillValid(owner), "Replaced station accepted a stale container");
        } finally {
            board.removePlayerTeam(team);
            level.getServer().getPlayerList().remove(owner);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stationCrouchUseLoadsSuppliesWithoutOpeningMenu(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, realStation);
        OwnedAndroidStation station = h.getBlockEntity(pos);
        var home = station.getBlockPos();
        var player = stationPlayer(h, "quick-owner", home);
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player,
                net.minecraft.server.network.CommonListenerCookie.createInitial(player.getGameProfile(), false));
        try {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            player.teleportTo(home.getX() + 2, home.getY(), home.getZ());
            realStation.setPlacedBy(level, home, station.getBlockState(), player, ItemStack.EMPTY);
            var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(home), net.minecraft.core.Direction.EAST, home, false);
            var use = UseBlockCallback.EVENT.invoker();
            var main = InteractionHand.MAIN_HAND;
            var off = InteractionHand.OFF_HAND;
            var memory = new ItemStack(BuiltInRegistries.ITEM.get(RuinAndroidKind.SABER.memoryId));
            player.setItemInHand(main, memory.copy());
            h.assertTrue(use.interact(player, level, main, hit) == InteractionResult.PASS, "Normal menu use intercepted");
            player.setShiftKeyDown(true);
            h.assertTrue(use.interact(player, level, main, hit).consumesAction() && player.getMainHandItem().isEmpty()
                    && ItemStack.matches(memory, station.slots().getItem(OwnedAndroidStation.MEMORY)), "Memory insertion");
            player.setItemInHand(main, new ItemStack(permitItem));
            h.assertTrue(use.interact(player, level, main, hit) == InteractionResult.PASS
                    && station.slots().getItem(OwnedAndroidStation.PERMIT).isEmpty(), "Quick permit bypass");
            var kit = BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT));
            player.setItemInHand(off, new ItemStack(kit, 63));
            h.assertTrue(use.interact(player, level, off, hit).consumesAction() && player.getOffhandItem().isEmpty(),
                    "Offhand insertion");
            player.setItemInHand(off, new ItemStack(kit, 3));
            use.interact(player, level, off, hit);
            use.interact(player, level, off, hit);
            h.assertTrue(station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 64
                    && player.getOffhandItem().getCount() == 2 && player.containerMenu == player.inventoryMenu,
                    "Full station lost or duplicated kits or opened a menu");
            station.loadWithComponents(station.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            h.assertTrue(station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 64
                    && ItemStack.matches(memory, station.slots().getItem(OwnedAndroidStation.MEMORY)), "Reload lost supplies");
            station.slots().removeItem(OwnedAndroidStation.KIT, 2);
            var restricted = pos.north();
            h.setBlock(restricted, realStation);
            OwnedAndroidStation locked = h.getBlockEntity(restricted);
            var other = stationPlayer(h, "quick-other", locked.getBlockPos());
            realStation.setPlacedBy(level, locked.getBlockPos(), locked.getBlockState(), other, ItemStack.EMPTY);
            var permit = new ItemStack(permitItem);
            io.github.genichimaruo.singulo.item.ShieldPermitItem.add(permit, other);
            locked.slots().setItem(OwnedAndroidStation.PERMIT, permit);
            var denied = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(locked.getBlockPos()),
                    net.minecraft.core.Direction.EAST, locked.getBlockPos(), false);
            h.assertTrue(!locked.mayOperate(player) && use.interact(player, level, off, denied).consumesAction()
                    && locked.slots().getItem(OwnedAndroidStation.KIT).isEmpty() && player.getOffhandItem().getCount() == 2,
                    "Restricted station accepted a quick supply");
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            player.setShiftKeyDown(true);
            use.interact(player, level, off, hit);
            h.assertTrue(player.getOffhandItem().getCount() == 2
                    && station.slots().getItem(OwnedAndroidStation.KIT).getCount() == 64, "Creative supply changed hand");
        } finally {
            level.getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void originalStationBlockControlsAndUnlinksActualVariant(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, realStation);
        OwnedAndroidStation station = h.getBlockEntity(pos);
        var home = station.getBlockPos();
        var owner = stationPlayer(h, "binding-owner", home);
        realStation.setPlacedBy(level, home, station.getBlockState(), owner, net.minecraft.world.item.ItemStack.EMPTY);
        h.assertTrue(station.mayOperate(owner), "Placement did not set original station ownership");
        var input = team.reborn.energy.api.EnergyStorage.SIDED.find(level, home, net.minecraft.core.Direction.WEST);
        h.assertTrue(input == station.powerInput() && !input.supportsExtraction(), "Original block was not wired as FE input only");
        var menu = (OwnedAndroidStationMenu) station.createMenu(1, owner.getInventory(), owner);
        owner.containerMenu = menu;
        h.assertTrue(menu.clickMenuButton(owner, 1) && menu.mode() == RuinAndroid.MODE_WANDER && !menu.clickMenuButton(owner, 18),
                "Original mode button did not apply or accepted unported action");
        var registry = BuiltInRegistries.ITEM;
        station.slots().setItem(OwnedAndroidStation.MEMORY, new net.minecraft.world.item.ItemStack(registry.get(RuinAndroidKind.SABER.memoryId)));
        station.slots().setItem(OwnedAndroidStation.KIT, new net.minecraft.world.item.ItemStack(registry.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT))));
        var saved = station.saveWithoutMetadata(level.registryAccess());
        saved.putInt("energy", 45_000);
        station.loadWithComponents(saved, level.registryAccess());
        h.runAfterDelay(10 - Math.floorMod(level.getGameTime(), 10), () -> {
            station.tick(level);
            h.assertTrue(level.getEntity(station.linkedAndroid()) instanceof SaberAndroid,
                    "Real station did not choose the registered Saber from its exact original memory");
            var saber = (SaberAndroid) level.getEntity(station.linkedAndroid());
            h.assertTrue(saber.ownedMode() == RuinAndroid.MODE_WANDER && saber.getRestrictCenter().equals(home)
                            && saber.getRestrictRadius() == 16 && input.getAmount() == 5_000 && station.comparatorSignal() == 15,
                    "Actual station spawn dropped the original Wander radius, energy cost or health signal");
            var enemy = EntityType.ZOMBIE.create(level);
            enemy.setPos(saber.position().add(1, 0, 0));
            h.assertTrue(menu.clickMenuButton(owner, 2) && menu.clickMenuButton(owner, 7) && saber.ownedMode() == RuinAndroid.MODE_FOLLOW && !saber.armedEscort()
                            && !saber.hasRestriction() && !saber.targetPolicy(enemy),
                    "Original Just Follow mode did not prevent combat or clear home radius");
            h.assertTrue(menu.clickMenuButton(owner, 8) && saber.armedEscort() && saber.targetPolicy(enemy)
                            && menu.clickMenuButton(owner, 0) && saber.getRestrictRadius() == 4,
                    "Escort and Guard did not restore their original behavior");
            for (int i = 0; i < RuinAndroid.PRINT_TICKS; i++) level.tickNonPassenger(saber);
            h.assertTrue(menu.clickMenuButton(owner, 5) && saber.state() == RuinAndroid.STATE_RETREAT, "Recall did not enter original retreat state");
            for (int charging : new int[]{RuinAndroid.STATE_CHARGING, RuinAndroid.STATE_SOLAR,
                    RuinAndroid.STATE_RESTING, RuinAndroid.STATE_FLOAT_REST, RuinAndroid.STATE_SEABED_REST}) {
                saber.setState(charging);
                h.assertTrue(menu.clickMenuButton(owner, 5) && saber.state() == charging,
                        "Recall interrupted charging state " + charging);
            }
            saber.setState(RuinAndroid.STATE_SOLAR_FOLD);
            h.assertTrue(menu.clickMenuButton(owner, 5) && saber.state() == RuinAndroid.STATE_RETREAT,
                    "Recall was ignored while folding solar panels");
            saber.setState(RuinAndroid.STATE_IDLE);
            saber.spend(saber.charge());
            h.assertTrue(saber.state() == RuinAndroid.STATE_LOW_POWER, "Charge depletion did not enter low power");
            saber.jam(enemy.getUUID());
            h.assertTrue(menu.clickMenuButton(owner, 5) && saber.state() == RuinAndroid.STATE_LOW_POWER,
                    "Recall bypassed jamming during power loss");
            saber.unjam();
            h.assertTrue(menu.clickMenuButton(owner, 5) && saber.state() == RuinAndroid.STATE_RETREAT && saber.charge() == 0,
                    "Recall did not start a return on an empty battery");
            h.setBlock(pos, Blocks.AIR);
            h.assertTrue(saber.home() == null && saber.isGuard() && saber.owner().equals(owner.getUUID()) && !menu.stillValid(owner),
                    "Station removal did not disconnect home while preserving ownership");
            saber.discard();
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void idleMaintenanceObservesGuardDutiesAndRange(GameTestHelper h) {
        var level = h.getLevel();
        var home = h.absolutePos(new BlockPos(2, 1, 2));
        var dock = Vec3.atBottomCenterOf(home.above());
        // Evaluate exact distances without loading chunks or placing units beyond the test area.
        var unit = variants.whip().create(level);
        unit.setPos(dock);
        unit.setCharge(unit.maxCharge() - 1);
        unit.tickCount = 113;
        h.assertTrue(!unit.needsIdleService(), "Non-guard requested station service");
        unit.assignOwner(java.util.UUID.randomUUID(), net.minecraft.core.GlobalPos.of(level.dimension(), home));
        unit.configureOwnedMode(RuinAndroid.MODE_WANDER, 30, true);
        unit.setPos(dock.add(24, 0, 0));
        h.assertTrue(!unit.needsIdleService(), "Top-up range must exclude exactly 24 blocks");
        unit.setPos(dock.add(23.99, 0, 0));
        h.assertTrue(unit.needsIdleService(), "Nearby wanderer did not request a top-up");
        unit.configureOwnedMode(RuinAndroid.MODE_FOLLOW, 30, true);
        h.assertTrue(!unit.needsIdleService(), "Idle service interrupted Follow");
        unit.configureOwnedMode(RuinAndroid.MODE_GUARD, 30, true);
        var enemy = EntityType.ZOMBIE.create(level);
        enemy.setPos(unit.position());
        unit.setTarget(enemy);
        h.assertTrue(!unit.needsIdleService(), "Service interrupted combat");
        unit.setTarget(null);
        unit.setLastHurtByMob(enemy);
        unit.tickCount = 213;
        h.assertTrue(!unit.needsIdleService(), "Top-up started within 100 ticks of a hit");
        unit.tickCount = 233;
        h.assertTrue(unit.needsIdleService(), "Top-up did not resume after combat");
        unit.setCharge(unit.maxCharge());
        h.assertTrue(!unit.needsIdleService(), "Full battery triggered top-up");
        unit.setHealth(unit.getMaxHealth() - 1);
        unit.setPos(dock.add(25, 0, 0));
        unit.tickCount = 247;
        h.assertTrue(unit.needsIdleService(), "Minor repair was restricted to top-up range");
        var busy = unit.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        busy.put("work_console", net.minecraft.nbt.NbtUtils.writeBlockPos(home));
        unit.load(busy);
        unit.tickCount = 267;
        h.assertTrue(!unit.needsIdleService(), "Saved work was interrupted for idle repair");
        System.out.println("SINGULO_IDLE_RULES_OK range=strict24 follow=skip combat=skip grace=100 work=skip");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void idleMaintenanceUsesLinkedStationPower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 1, 2);
        h.setBlock(pos, realStation);
        OwnedAndroidStation station = h.getBlockEntity(pos);
        var home = station.getBlockPos();
        // Keep enemies in neighboring tests out of sight while this unit is off duty.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (x == 0 && z == 0) continue;
            h.setBlock(pos.offset(x, 1, z), Blocks.STONE);
            h.setBlock(pos.offset(x, 2, z), Blocks.STONE);
        }
        var owner = stationPlayer(h, "service-owner", home);
        realStation.setPlacedBy(level, home, station.getBlockState(), owner, net.minecraft.world.item.ItemStack.EMPTY);
        var registry = BuiltInRegistries.ITEM;
        station.slots().setItem(OwnedAndroidStation.MEMORY, new net.minecraft.world.item.ItemStack(registry.get(RuinAndroidKind.BLADE.memoryId)));
        station.slots().setItem(OwnedAndroidStation.KIT, new net.minecraft.world.item.ItemStack(registry.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT))));
        var initial = station.saveWithoutMetadata(level.registryAccess());
        initial.putInt("energy", OwnedAndroidStation.PRINT_FE + 99);
        station.loadWithComponents(initial, level.registryAccess());
        h.runAfterDelay(10 - Math.floorMod(level.getGameTime(), 10), () -> {
            station.tick(level);
            var unit = (BladeAndroid) level.getEntity(station.linkedAndroid());
            h.assertTrue(unit != null && station.serves(unit), "No linked Blade from the original station");
            for (int i = 0; i < 70; i++) level.tickNonPassenger(unit);
            int full = unit.maxCharge();
            unit.setCharge(full - 56);
            unit.tickCount = 112;
            level.tickNonPassenger(unit);
            h.assertTrue(unit.state() == RuinAndroid.STATE_RETREAT, "Partial battery did not trigger idle return");
            for (int i = 0; i < 12; i++) level.tickNonPassenger(unit);
            h.assertTrue(unit.state() == RuinAndroid.STATE_CHARGING && unit.charge() == full - 56
                    && station.powerInput().getAmount() == 99, "Underpowered station granted charge or spent partial FE");

            var savedUnit = unit.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            var savedStation = station.saveWithoutMetadata(level.registryAccess());
            unit.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            station.loadWithComponents(savedStation, level.registryAccess());
            var restored = variants.blade().create(level);
            restored.load(savedUnit);
            h.assertTrue(level.addFreshEntity(restored) && station.serves(restored) && restored.charge() == full - 56,
                    "Reload lost the station link or changed charge");
            try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
                h.assertTrue(station.powerInput().insert(600, tx) == 600, "Could not power maintenance");
                tx.commit();
            }
            restored.tickCount = 112;
            for (int i = 0; i < 12; i++) level.tickNonPassenger(restored);
            h.assertTrue(restored.charge() == full && restored.state() == RuinAndroid.STATE_IDLE
                    && station.powerInput().getAmount() == 499, "Expected two paid 28-unit charge ticks after reload");
            restored.setHealth(restored.getMaxHealth() - 1);
            restored.tickCount = 126;
            level.tickNonPassenger(restored);
            h.assertTrue(restored.state() == RuinAndroid.STATE_RETREAT, "Above-threshold damage did not trigger idle repair");
            for (int i = 0; i < 24; i++) level.tickNonPassenger(restored);
            h.assertTrue(restored.getHealth() == restored.getMaxHealth() && restored.charge() == full
                    && restored.state() == RuinAndroid.STATE_IDLE && station.powerInput().getAmount() == 99
                    && station.serves(restored) && station.slots().getItem(OwnedAndroidStation.KIT).isEmpty(),
                    "Expected four paid repair ticks, then no further maintenance cost or reprint");
            System.out.println("SINGULO_IDLE_DOCK_OK blocked=99 reload=linked topup=56/200FE repair=1/400FE remaining=99");
            restored.discard();
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 1600)
    public void recallWaitsForAnOpenRouteAroundCornerAndOverSlab(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(0, 1, 1);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        // Solid partition initially. Opening only its far end forces a turn on each side.
        for (int z = 0; z < 5; z++) for (int y = 2; y <= 4; y++) {
            h.setBlock(new BlockPos(2, y, z), Blocks.STONE);
        }
        h.setBlock(pos, realStation);
        OwnedAndroidStation station = h.getBlockEntity(pos);
        var home = station.getBlockPos();
        var owner = stationPlayer(h, "route-owner", home);
        realStation.setPlacedBy(level, home, station.getBlockState(), owner, net.minecraft.world.item.ItemStack.EMPTY);
        var menu = (OwnedAndroidStationMenu) station.createMenu(1, owner.getInventory(), owner);
        owner.containerMenu = menu;
        var registry = BuiltInRegistries.ITEM;
        station.slots().setItem(OwnedAndroidStation.MEMORY, new net.minecraft.world.item.ItemStack(registry.get(RuinAndroidKind.SABER.memoryId)));
        station.slots().setItem(OwnedAndroidStation.KIT, new net.minecraft.world.item.ItemStack(registry.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT))));
        var saved = station.saveWithoutMetadata(level.registryAccess());
        saved.putInt("energy", OwnedAndroidStation.PRINT_FE + 500);
        station.loadWithComponents(saved, level.registryAccess());
        h.runAfterDelay(10 - Math.floorMod(level.getGameTime(), 10), () -> {
            station.tick(level);
            var unit = (SaberAndroid) level.getEntity(station.linkedAndroid());
            h.assertTrue(unit != null && station.serves(unit), "Missing linked Saber");
            for (int i = 0; i < RuinAndroid.PRINT_TICKS; i++) level.tickNonPassenger(unit);
            unit.setPos(Vec3.atBottomCenterOf(home.above().east(4)));
            unit.spend(unit.charge());
            h.assertTrue(menu.clickMenuButton(owner, 5) && unit.state() == RuinAndroid.STATE_RETREAT,
                    "Station did not recall the depleted Saber");
            h.runAfterDelay(1, new Runnable() {
                int elapsed, blockedPaths;
                boolean crossedSlab;
                net.minecraft.world.level.pathfinder.Path last;

                @Override public void run() {
                    elapsed++;
                    var path = unit.getNavigation().getPath();
                    if (elapsed <= 80) {
                        if (path != null && path != last) blockedPaths++;
                        last = path;
                        h.assertTrue(unit.getX() > home.getX() + 3 && unit.state() == RuinAndroid.STATE_RETREAT
                                && unit.charge() == 0 && station.powerInput().getAmount() == 500,
                                "Blocked recall crossed the wall or consumed power");
                        if (elapsed == 80) {
                            h.assertTrue(blockedPaths > 0 && blockedPaths <= 8, "Unexpected blocked path count " + blockedPaths);
                            for (int z = 3; z <= 4; z++) {
                                h.setBlock(new BlockPos(2, 2, z), Blocks.STONE_SLAB);
                                for (int y = 3; y <= 4; y++) h.setBlock(new BlockPos(2, y, z), Blocks.AIR);
                            }
                        }
                    } else {
                        h.assertTrue(elapsed < 290, "Did not reach the reopened dock");
                        if (unit.blockPosition().getX() == home.getX() + 2 && unit.getZ() >= home.getZ() + 2
                                && unit.getY() >= home.getY() + 1.49) crossedSlab = true;
                        if (unit.charge() > 0) {
                            h.assertTrue(crossedSlab && station.serves(unit) && unit.blockPosition().equals(home.above())
                                    && unit.state() == RuinAndroid.STATE_CHARGING && station.powerInput().getAmount() == 400,
                                    "Recall missed the slab route or did not begin paid charging on its own dock");
                            System.out.println("SINGULO_RECALL_ROUTE_OK blockedTicks=80 observedPaths=" + blockedPaths
                                    + " openTicks=" + (elapsed - 80) + " slab=true paidFE=100");
                            // Repeat from the same start, this time with the partition closed throughout.
                            for (int z = 3; z <= 4; z++) for (int y = 2; y <= 4; y++) {
                                h.setBlock(new BlockPos(2, y, z), Blocks.STONE);
                            }
                            unit.getNavigation().stop();
                            unit.setDeltaMovement(Vec3.ZERO);
                            unit.setPos(Vec3.atBottomCenterOf(home.above().east(4)));
                            unit.spend(unit.charge());
                            h.assertTrue(menu.clickMenuButton(owner, 5) && unit.state() == RuinAndroid.STATE_RETREAT,
                                    "Second recall did not start");
                            h.runAfterDelay(1, this::checkTimeout);
                            return;
                        }
                    }
                    // GameTest removes the currently running Runnable by identity after it returns.
                    h.runAfterDelay(1, this::run);
                }

                int closedTicks;

                private void checkTimeout() {
                    closedTicks++;
                    h.assertTrue(unit.getX() > home.getX() + 3 && unit.charge() == 0 && station.serves(unit)
                            && station.powerInput().getAmount() == 400, "Inaccessible dock granted charge or lost its link");
                    if (unit.state() == RuinAndroid.STATE_RETREAT) {
                        h.assertTrue(closedTicks <= 1202, "Inaccessible return exceeded the guard timeout");
                        h.runAfterDelay(1, this::checkTimeout);
                        return;
                    }
                    h.assertTrue(closedTicks >= 1200 && (unit.state() == RuinAndroid.STATE_SOLAR
                                    || unit.state() == RuinAndroid.STATE_RESTING) && unit.getNavigation().isDone(),
                            "Blocked guard did not stop navigating and fall back to local charging at the timeout");
                    System.out.println("SINGULO_RECALL_TIMEOUT_OK ticks=" + closedTicks + " state=" + unit.state());
                    unit.discard();
                    h.succeed();
                }
            });
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void stationHoppersSupplyButCannotDrainOrChangePermit(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, realStation);
        OwnedAndroidStation station = h.getBlockEntity(pos);
        var home = station.getBlockPos();
        var owner = stationPlayer(h, "hopper-owner", home);
        realStation.setPlacedBy(level, home, station.getBlockState(), owner, net.minecraft.world.item.ItemStack.EMPTY);
        var memory = ItemVariant.of(BuiltInRegistries.ITEM.get(RuinAndroidKind.BLADE.memoryId));
        var kit = ItemVariant.of(BuiltInRegistries.ITEM.get(io.github.genichimaruo.singulo.fabric.SinguloFabric.id(AndroidUpgrades.KIT)));
        var permit = ItemVariant.of(permitItem);
        for (var side : net.minecraft.core.Direction.values()) {
            var port = ItemStorage.SIDED.find(level, home, side);
            h.assertTrue(port != null && !port.supportsExtraction(), "Missing input-only station face " + side);
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.insert(permit, 1, tx) == 0 && port.insert(ItemVariant.of(net.minecraft.world.item.Items.STONE), 1, tx) == 0,
                        "Station accepted a permit or unrelated material");
                h.assertTrue(port.insert(memory, 3, tx) == 1 && port.insert(memory, 1, tx) == 0
                                && port.insert(kit, 2, tx) == 2, "Station supply limits failed");
            }
            h.assertTrue(station.slots().isEmpty(), "Aborted automation changed station contents");
        }
        h.setBlock(pos.above(), Blocks.HOPPER);
        h.setBlock(pos.below(), Blocks.HOPPER);
        net.minecraft.world.level.block.entity.HopperBlockEntity feed = h.getBlockEntity(pos.above());
        net.minecraft.world.level.block.entity.HopperBlockEntity drain = h.getBlockEntity(pos.below());
        feed.setItem(0, memory.toStack(2));
        feed.setItem(1, kit.toStack(2));
        feed.setItem(2, permit.toStack());
        h.runAfterDelay(40, () -> {
            h.assertTrue(feed.getItem(0).getCount() == 1 && feed.getItem(1).isEmpty()
                            && feed.getItem(2).is(permitItem) && drain.isEmpty(), "Hopper supply or extraction mismatch");
            var saved = station.saveWithoutMetadata(level.registryAccess());
            station.loadWithComponents(saved, level.registryAccess());
            var port = ItemStorage.SIDED.find(level, home, null);
            h.assertTrue(port != null && station.mayOperate(owner) && station.slots().getItem(OwnedAndroidStation.PERMIT).isEmpty(),
                    "Reload lost ownership or accepted an automated permit");
            try (var tx = Transaction.openOuter()) {
                h.assertTrue(port.extract(memory, 1, tx) == 0 && port.extract(kit, 2, tx) == 0, "Unsided extraction succeeded");
                int seen = 0;
                for (var view : port) {
                    h.assertTrue(!view.isResourceBlank() && view.extract(view.getResource(), 1, tx) == 0, "Supply view allowed extraction");
                    seen++;
                }
                h.assertTrue(seen == 2, "Expected only the two supply views");
                tx.commit();
            }
            var design = station.slots().getItem(OwnedAndroidStation.MEMORY);
            var stock = station.slots().getItem(OwnedAndroidStation.KIT);
            h.assertTrue(design.getCount() == 1 && memory.equals(ItemVariant.of(design))
                            && stock.getCount() == 2 && kit.equals(ItemVariant.of(stock)), "Reload changed delivered supplies");
            h.succeed();
        });
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidPanelFlightRechecksSavedGravity(GameTestHelper h) {
        var level = h.getLevel();
        var unit = blade(h);
        var floor = unit.blockPosition().below();
        unit.setNoAi(true);
        var ground = unit.getNavigation();
        ZeroGravity.put(level, floor, 3);
        try {
            level.tickNonPassenger(unit);
            h.assertTrue(unit.isNoGravity() && unit.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.FlyingPathNavigation
                    && unit.flyable(floor.getX(), floor.getY() + 3, floor.getZ())
                    && !unit.flyable(floor.getX(), floor.getY() + 4, floor.getZ()), "Panel column or flight ceiling changed");
            var saved = unit.saveWithoutId(new net.minecraft.nbt.CompoundTag());
            unit.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
            unit = fixture.create(level);
            unit.load(saved);
            h.assertTrue(level.addFreshEntity(unit), "Could not restore flyer");
            level.tickNonPassenger(unit);
            h.assertTrue(unit.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.FlyingPathNavigation,
                    "Saved NoGravity prevented flight navigation on reload");
            ZeroGravity.remove(level, floor);
            level.tickNonPassenger(unit);
            h.assertTrue(!unit.isNoGravity() && unit.getNavigation().getClass() == ground.getClass(), "Power loss retained flight");
            unit.load(saved);
            level.tickNonPassenger(unit);
            h.assertTrue(!unit.isNoGravity() && unit.getNavigation().getClass() == ground.getClass(), "Unpowered reload retained flight");
        } finally {
            ZeroGravity.remove(level, floor);
            unit.discard();
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidRouteChoosesNearestCrossingAndExpires(GameTestHelper h) {
        var level = h.getLevel();
        var unit = blade(h);
        unit.setOnGround(true);
        var start = unit.blockPosition();
        var end = start.east(2);
        var via = start.south(2);
        var blocked = start.south();
        var scope = BoundingBox.fromCorners(end, end);
        var zone = BoundingBox.fromCorners(blocked.below(), blocked.below());
        var near = new PathRule(via.below(), scope, java.util.List.of(zone, BoundingBox.fromCorners(start, start)));
        var far = new PathRule(end.north(2).below(), scope, java.util.List.of(scope));
        var goal = Vec3.atBottomCenterOf(end);
        unit.setWorkRules(java.util.List.of(far, near));
        h.assertTrue(!unit.moveVia(goal, 1, unit.workRules(), true) && unit.getNavigation().getPath() != null
                && via.equals(unit.getNavigation().getPath().getTarget()), "Did not route through nearest crossing");
        var path = unit.getNavigation().getPath();
        h.assertTrue(path.canReach(), "The open detour must be reachable");
        for (int i = 0; i < path.getNodeCount(); ++i)
            h.assertTrue(!path.getNodePos(i).equals(blocked), "Ground path entered forbidden cell");
        h.assertTrue(!unit.forbidden(start.getX(), start.getY(), start.getZ())
                && unit.forbidden(blocked.getX(), blocked.getY() + 1, blocked.getZ())
                && !unit.forbidden(blocked.getX(), blocked.getY() + 2, blocked.getZ()), "Exemption or height boundary failed");
        unit.setPos(Vec3.atBottomCenterOf(via));
        h.assertTrue(unit.moveVia(goal, 1, unit.workRules(), false) && !unit.moveVia(goal, 1, unit.workRules(), false),
                "Waypoint transition must occur exactly once");
        unit.setNoAi(true);
        for (int i = 0; i < 42; ++i) level.tickNonPassenger(unit);
        h.assertTrue(!unit.forbidden(blocked.getX(), blocked.getY(), blocked.getZ()), "Expired work rule kept blocking other tasks");
        unit.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void androidMovingAllyDoesNotPushWaitingPeer(GameTestHelper h) {
        var unit = blade(h);
        var peer = whipFixture.create(h.getLevel());
        peer.setPos(unit.position().add(0.35, 0, 0));
        h.assertTrue(h.getLevel().addFreshEntity(peer), "Could not place peer");
        unit.getMoveControl().setWantedPosition(unit.getX() + 1, unit.getY(), unit.getZ(), 1);
        unit.push(peer);
        peer.push(unit);
        h.assertTrue(unit.getDeltaMovement().equals(Vec3.ZERO) && peer.getDeltaMovement().equals(Vec3.ZERO),
                "Walking allies shoved one another off the walkway");
        unit.setTarget(peer);
        unit.push(peer);
        h.assertTrue(peer.getDeltaMovement().horizontalDistance() > 0, "Combat collision was suppressed");
        unit.discard();
        peer.discard();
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
