package io.github.genichimaruo.singulo.test;
import io.github.genichimaruo.singulo.test.harness.GameTest;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import io.github.genichimaruo.singulo.test.harness.*;

@GameTestHolder("singulo_rayleigh")
@PrefixGameTestTemplate(false)
public final class RayleighSunlightGameTests {
    private static final BlockPos SAMPLE = new BlockPos(2, 1, 2);
    private static void room(GameTestHelper h, int height) {
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) for (int y = 0; y <= height; y++) {
            h.setBlock(new BlockPos(x, y, z), x == 0 || x == 4 || z == 0 || z == 4 || y == 0 || y == height ? Blocks.STONE : Blocks.AIR);
        }
        h.setBlock(new BlockPos(2, height, 2), SinguloBlocks.LAB_RAYLEIGH_PANEL.get().defaultBlockState().setValue(RayleighPanelBlock.LIT, true));
    }
    private static int sunlight(GameTestHelper h, BlockPos pos) { return RayleighSky.light(h.getLevel(), h.absolutePos(pos)); }

    @GameTest(template = "empty")
    public static void lightWorkerNotificationsNeverWaitForSunlightRebuild(GameTestHelper h) throws Exception {
        room(h, 6);
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Missing sunlight fixture");
        var fields = RayleighSky.class.getDeclaredField("FIELDS"); fields.setAccessible(true);
        var levelIndex = (java.util.Map<?, ?>) fields.get(null);
        Object rebuilding = levelIndex.get(h.getLevel());
        // Model the observed deadlock: the server owns the rebuild lock while lighting
        // must finish chunk initialization. Both worker notifications must return anyway.
        synchronized (levelIndex) { synchronized (rebuilding) {
            var block = java.util.concurrent.CompletableFuture.runAsync(() -> RayleighSky.changed(h.getLevel(), h.absolutePos(SAMPLE)));
            var chunk = java.util.concurrent.CompletableFuture.runAsync(() -> RayleighSky.chunkChanged(h.getLevel(), net.minecraft.world.level.ChunkPos.containing(h.absolutePos(SAMPLE))));
            java.util.concurrent.CompletableFuture.allOf(block, chunk).get(2, java.util.concurrent.TimeUnit.SECONDS);
        } }
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Worker notification broke rebuilt sunlight");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void distantLightQueryDoesNotRebuildDirtyPanelField(GameTestHelper h) {
        room(h, 6);
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Missing sunlight fixture");
        var level = h.getLevel();
        var previous = RayleighSky.snapshot(level);
        filterLayer(h, Blocks.STONE.defaultBlockState());
        RayleighSky.changed(level, h.absolutePos(SAMPLE));
        var far = h.absolutePos(SAMPLE).offset(1_000_000, 0, 0);
        h.assertTrue(RayleighSky.light(level, far) == 0, "Distant query sees panel light");
        h.assertTrue(RayleighSky.snapshot(level) == previous, "Distant query rebuilt the field");
        h.assertTrue(sunlight(h, SAMPLE) == 0, "Local query did not refresh the blocked sunlight");
        h.assertTrue(RayleighSky.snapshot(level) != previous, "Local change did not publish a new snapshot");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void changesFarAbovePanelDoNotInvalidateSunlight(GameTestHelper h) {
        room(h, 6);
        var level = h.getLevel();
        BlockPos near = h.absolutePos(SAMPLE);
        BlockPos high = near.atY(level.getMaxY());
        h.assertTrue(high.getY() > near.getY() + 20, "Fixture too high for vertical range check");
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Missing sunlight fixture");
        // Light workers of neighboring fixtures can dirty the shared field at any time.
        // Check the decision itself, and compare snapshots only across non-rebuilding queries.
        h.assertFalse(RayleighSky.dependsOn(level, high), "Distant vertical change invalidated sunlight");
        filterLayer(h, Blocks.STONE.defaultBlockState());
        RayleighSky.changed(level, near);
        var dirty = RayleighSky.snapshot(level);
        h.assertTrue(RayleighSky.light(level, high) == 0, "Distant vertical query sees panel light");
        h.assertTrue(RayleighSky.snapshot(level) == dirty, "Distant vertical query rebuilt dirty sunlight");
        h.assertTrue(sunlight(h, SAMPLE) == 0, "Nearby opacity change did not update sunlight");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyBlocksReadBySunlightInvalidateIt(GameTestHelper h) throws Exception {
        room(h, 6);
        var level = h.getLevel();
        BlockPos corner = new BlockPos(0, 3, 0), wall = new BlockPos(4, 3, 2);
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Missing sunlight fixture");
        // Within the panel's chunk range and height, but no sunlit cell borders the sealed corner.
        h.assertFalse(RayleighSky.dependsOn(level, h.absolutePos(corner)), "Unlit corner invalidates sunlight");
        var fields = RayleighSky.class.getDeclaredField("FIELDS"); fields.setAccessible(true);
        var field = ((java.util.Map<?, ?>) fields.get(null)).get(level);
        var building = field.getClass().getDeclaredField("building"); building.setAccessible(true);
        building.setBoolean(field, true);
        try {
            h.assertTrue(RayleighSky.dependsOn(level, h.absolutePos(corner)),
                    "In-range notification was ignored during a rebuild of newly reachable cells");
        } finally {
            building.setBoolean(field, false);
        }
        h.assertTrue(RayleighSky.dependsOn(level, h.absolutePos(wall)), "Wall beside sunlight is ignored");
        h.setBlock(wall, Blocks.AIR);
        h.assertTrue(sunlight(h, wall) > 0, "Opening the wall beside sunlight left it dark");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void actualSkyAndRawLightEqualClearNoonEvenWithNightDarkening(GameTestHelper h) {
        room(h, 6);
        h.succeedWhen(() -> {
            var level = h.getLevel(); var p = h.absolutePos(SAMPLE);
            h.assertTrue(level.getBrightness(LightLayer.SKY, p) == 15, "Panel emits block light but no actual sky light");
            h.assertTrue(level.getRawBrightness(p, 11) == 15 && level.getRawBrightness(p, 0) == 15, "Night/weather darkens artificial sunlight");
            h.assertTrue(level.canSeeSky(p), "Direct panel sunlight is not recognized as sky exposure");
            h.assertTrue(level.getLightLevelDependentMagicValue(p) == 1.0F, "Gameplay brightness differs from clear-noon outdoor brightness");
            h.assertTrue(level.getBrightness(LightLayer.BLOCK, p) == 0, "Waiting for native block-light work to settle: " + level.getBrightness(LightLayer.BLOCK, p));
        });
    }

    @GameTest(template = "empty")
    public static void skylightUsesVanillaMaterialsAndDiffusesAroundShadows(GameTestHelper h) {
        room(h, 6);
        BlockPos filter = new BlockPos(2, 3, 2);
        h.assertTrue(sunlight(h, SAMPLE.east()) == 14, "Sideways sky diffusion does not attenuate by one");
        h.setBlock(filter, Blocks.STONE);
        int shadow = sunlight(h, SAMPLE);
        h.assertTrue(shadow > 0 && shadow < 15, "Opaque block does not create a diffused shadow: " + shadow);
        filterLayer(h, Blocks.STONE.defaultBlockState());
        h.assertTrue(sunlight(h, SAMPLE) == 0, "A sealed floor leaks artificial sunlight");

        filterLayer(h, Blocks.AIR.defaultBlockState());
        h.setBlock(filter, Blocks.GLASS);
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Clear glass blocks sunlight");
        h.setBlock(filter, Blocks.WATER);
        h.assertTrue(sunlight(h, filter) == 14 && sunlight(h, filter.below()) == 13,
                "Water/downward diffusion differs from vanilla skylight");
        filterLayer(h, Blocks.TINTED_GLASS.defaultBlockState());
        h.assertTrue(sunlight(h, SAMPLE) == 0, "Sunlight passes through an opaque filter");

        // Reset to full light first: a stale zero from tinted glass cannot satisfy the slab check.
        filterLayer(h, Blocks.AIR.defaultBlockState());
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Removing opaque filters does not restore direct sunlight");
        filterLayer(h, Blocks.STONE_SLAB.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE,
                        net.minecraft.world.level.block.state.properties.SlabType.TOP));
        h.assertTrue(sunlight(h, SAMPLE) == 0, "A continuous slab ceiling leaks skylight through its full face");
        filterLayer(h, Blocks.AIR.defaultBlockState());
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Removing shaped obstruction does not restore direct sunlight");
        h.succeed();
    }

    private static void filterLayer(GameTestHelper h, net.minecraft.world.level.block.state.BlockState state) {
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) h.setBlock(new BlockPos(x, 3, z), state);
    }

    @GameTest(template = "empty")
    public static void panelPowerRemovalAndReloadDiscardOldSunlight(GameTestHelper h) {
        room(h, 6);
        BlockPos panel = new BlockPos(2, 6, 2);
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Missing source");
        BlockPos sample = h.absolutePos(SAMPLE);
        var rendered = RayleighSky.snapshot(h.getLevel());
        h.assertTrue(rendered.near(sample) && rendered.light(sample.getX(), sample.getY(), sample.getZ()) == 15,
                "Renderer did not capture the completed sunlight field");
        h.setBlock(panel, SinguloBlocks.LAB_RAYLEIGH_PANEL.get());
        h.assertTrue(sunlight(h, SAMPLE) == 0, "Power loss leaves stale sunlight");
        h.assertTrue(rendered.light(sample.getX(), sample.getY(), sample.getZ()) == 15,
                "A queued renderer snapshot was mutated after capture");
        h.assertTrue(RayleighSky.snapshot(h.getLevel()).light(sample.getX(), sample.getY(), sample.getZ()) == 0,
                "A new renderer snapshot retained disabled sunlight");
        h.setBlock(panel, SinguloBlocks.LAB_RAYLEIGH_PANEL.get().defaultBlockState().setValue(RayleighPanelBlock.LIT, true));
        var be = (RayleighPanelBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h,panel);
        be.onChunkUnloaded();
        h.assertTrue(sunlight(h, SAMPLE) == 0, "Unloaded panel retains its sunlight field");
        be.onLoad();
        h.assertTrue(sunlight(h, SAMPLE) == 15, "Loaded powered panel does not restore sunlight");
        h.setBlock(panel, Blocks.STONE);
        h.assertTrue(sunlight(h, SAMPLE) == 0, "Removed panel leaves stale sunlight");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void unobstructedSunlightIsNotLimitedToThirtyTwoBlocks(GameTestHelper h) {
        room(h, 40);
        try { h.assertTrue(sunlight(h, SAMPLE) == 15, "Artificial sunlight stops after 32 blocks"); }
        finally {
            // This fixture intentionally extends above its small template; remove those blocks too.
            for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) for (int y = 5; y <= 40; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void detectorUsesAttenuatedNoonLightAndCorrectInversion(GameTestHelper h) {
        room(h, 6);
        h.setBlock(SAMPLE.east(), Blocks.DAYLIGHT_DETECTOR);
        h.setBlock(SAMPLE.west(), Blocks.DAYLIGHT_DETECTOR.defaultBlockState().setValue(DaylightDetectorBlock.INVERTED, true));
        // Native light propagation runs asynchronously; the detector also updates only
        // every 20 world ticks. A fixed test tick is not a lighting-completion barrier,
        // especially in the small CI namespace batch. Require the same exact final
        // signals after both engines settle, with a bounded timeout and actual values.
        h.succeedWhen(() -> {
            h.assertTrue(sunlight(h, SAMPLE.east()) == 14 && sunlight(h, SAMPLE.west()) == 14,
                    "Fixture must retain attenuated artificial skylight 14 on both sides");
            h.assertTrue(h.getBlockState(SAMPLE.east()).getValue(DaylightDetectorBlock.POWER) == 14, "Shadowed detector expected14 actual=" + h.getBlockState(SAMPLE.east()).getValue(DaylightDetectorBlock.POWER) + " artificial=" + sunlight(h,SAMPLE.east()) + " native=" + h.getLevel().getEffectiveSkyBrightness(h.absolutePos(SAMPLE.east())));
            h.assertTrue(h.getBlockState(SAMPLE.west()).getValue(DaylightDetectorBlock.POWER) == 1, "Inverted detector ignores attenuated daylight: " + h.getBlockState(SAMPLE.west()).getValue(DaylightDetectorBlock.POWER));
        });
    }

    @GameTest(template = "empty")
    public static void artificialSunBurnsUndeadAtNightWithoutChangingWorldTimeOrWeather(GameTestHelper h) {
        room(h, 6);
        var level = h.getLevel();
        long time = level.getDefaultClockTime();
        boolean rain = level.getServer().getWeatherData().isRaining(), thunder = level.getServer().getWeatherData().isThundering();
        float rainStrength = level.getRainLevel(1), thunderStrength = level.getThunderLevel(1);
        var zombie = EntityType.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        try {
            level.getServer().clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), 18000); level.getServer().getWeatherData().setRaining(true); level.getServer().getWeatherData().setThundering(true);
            level.setRainLevel(1); level.setThunderLevel(1); level.updateSkyBrightness();
            var p = h.absolutePos(SAMPLE);
            zombie.snapTo(p.getX() + .5, p.getY(), p.getZ() + .5, 0, 0);
            var method = Mob.class.getDeclaredMethod("isSunBurnTick"); method.setAccessible(true);
            boolean exposed = false;
            for (int i = 0; i < 4096 && !exposed; i++) exposed = (boolean) method.invoke(zombie);
            h.assertTrue(exposed, "Undead do not recognize artificial noon during a rainy night");
            h.assertFalse(level.isRainingAt(p), "Artificial sun is treated as rain exposure");
            zombie.snapTo(p.getX() + 2.5, p.getY(), p.getZ() + .5, 0, 0); // Solid wall, no source light.
            h.assertFalse((boolean) method.invoke(zombie), "Night outside the lit area is treated as day");
            h.assertTrue(level.getDefaultClockTime() == 18000 && !level.isBrightOutside() && level.isRaining() && level.isThundering(), "Local noon changes global time/weather");
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        finally {
            zombie.discard(); level.getServer().clockManager().setTotalTicks(level.dimensionType().defaultClock().orElseThrow(), time); level.getServer().getWeatherData().setRaining(rain); level.getServer().getWeatherData().setThundering(thunder);
            level.setRainLevel(rainStrength); level.setThunderLevel(thunderStrength); level.updateSkyBrightness();
        }
        h.succeed();
    }
}
