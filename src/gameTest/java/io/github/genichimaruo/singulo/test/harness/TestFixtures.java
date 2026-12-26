package io.github.genichimaruo.singulo.test.harness;

import net.minecraft.core.BlockPos;

/** Legacy-only fixture isolation, never included in production. */
public final class TestFixtures {
    @SuppressWarnings("unchecked")
    public static <T extends net.minecraft.world.level.block.entity.BlockEntity> T blockEntity(net.minecraft.gametest.framework.GameTestHelper helper, BlockPos pos) {
        return (T) helper.getBlockEntity(pos);
    }
    /** その場所の窓口が変わったことを知らせる。 */
    public static void invalidate(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        if (entity == null) return;
        entity.invalidateCaps();
        entity.reviveCaps();
    }

    public static net.minecraft.world.entity.player.Player survivalPlayer(net.minecraft.gametest.framework.GameTestHelper helper) {
        return new net.minecraft.world.entity.player.Player(helper.getLevel(), BlockPos.ZERO, 0,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-survival-player")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
    }

    private static final java.util.Map<net.minecraft.gametest.framework.GameTestInfo, net.minecraft.world.phys.AABB> TEST_BOUNDS =
            new java.util.IdentityHashMap<>();

    /** Call before a test can build over vanilla's structure block. */
    public static void snapshotBounds(net.minecraft.gametest.framework.GameTestHelper helper) {
        var info = TestScope.info(helper);
        if (TEST_BOUNDS.containsKey(info)) return;
        var bounds = info.getStructureBounds();
        helper.assertTrue(bounds != null, "GameTest fixture has no loaded bounds");
        TEST_BOUNDS.put(info, bounds);
        TestScope.of(helper).defer(() -> TEST_BOUNDS.remove(info));
    }

    public static net.minecraft.world.phys.AABB bounds(net.minecraft.gametest.framework.GameTestHelper helper) {
        var bounds = TEST_BOUNDS.get(TestScope.info(helper));
        helper.assertTrue(bounds != null, "GameTest bounds were not saved before setup");
        return bounds;
    }
    public static net.minecraft.world.phys.AABB fixtureBounds(net.minecraft.gametest.framework.GameTestHelper helper) {
        snapshotBounds(helper);
        return bounds(helper);
    }

    public static void assertValueEqual(net.minecraft.gametest.framework.GameTestHelper helper,
                                        Object actual, Object expected, String message) {
        helper.assertTrue(java.util.Objects.equals(actual, expected),
                message + ": expected " + expected + ", actual " + actual);
    }

    public static void moveTo(net.minecraft.world.entity.Entity entity, net.minecraft.world.phys.Vec3 pos,
                              float yaw, float pitch) {
        entity.moveTo(pos.x, pos.y, pos.z, yaw, pitch);
    }
    private static final java.util.List<FixtureScope> FIXTURES = new java.util.ArrayList<>();
    private static boolean fixtureTracking;
    private static final class FixtureScope {
        final boolean alone;
        final net.minecraft.server.level.ServerLevel level;
        final net.minecraft.world.phys.AABB bounds;
        final net.minecraft.gametest.framework.GameTestInfo info;
        final java.util.Set<net.minecraft.world.entity.Entity> entities =
                java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        FixtureScope(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.AABB bounds,
                     net.minecraft.gametest.framework.GameTestInfo info) {
            this.level = level; this.bounds = bounds; this.info = info;
            this.alone = aloneInBatch(info);
        }
    }
    private static void trackFixtureEntity(net.minecraftforge.event.entity.EntityJoinLevelEvent event) {
        var entity = event.getEntity();
        if (entity instanceof net.minecraft.world.entity.player.Player) return;
        for (var fixture : FIXTURES) {
            if (event.getLevel() == fixture.level && (fixture.bounds.contains(entity.position())
                    || entity instanceof net.minecraft.world.entity.projectile.Projectile projectile
                    && fixture.entities.contains(projectile.getOwner()))) {
                fixture.entities.add(entity);
                return;
            }
        }
        // Single-test batches can deliberately spawn helpers outside the structure.
        // There is no other live test in this disposable GameTest level to own them.
        for (var fixture : FIXTURES) if (event.getLevel() == fixture.level && fixture.alone) {
            fixture.entities.add(entity);
            return;
        }
    }
    /** 同じ組のテストは並んで動く。ほかにもいるのに外の実体まで引き受けると、よそのテストの護衛を片付けてしまう。 */
    private static boolean aloneInBatch(net.minecraft.gametest.framework.GameTestInfo info) {
        String batch = info.getTestFunction().getBatchName();
        return net.minecraft.gametest.framework.GameTestRegistry.getAllTestFunctions().stream()
                .filter(test -> test.getBatchName().equals(batch)).count() == 1;
    }
    /** The batch runner's listener starts the next batch synchronously: cleanup must run first. */
    @SuppressWarnings("unchecked")
    public static void addCleanupListener(net.minecraft.gametest.framework.GameTestInfo info,
                                           net.minecraft.gametest.framework.GameTestListener listener)
            throws ReflectiveOperationException {
        if (info.isDone()) throw new IllegalStateException("Cleanup registered after " + info.getTestName() + " finished");
        var field = java.util.Arrays.stream(net.minecraft.gametest.framework.GameTestInfo.class.getDeclaredFields())
                .filter(f -> f.getGenericType() instanceof java.lang.reflect.ParameterizedType type
                        && java.util.Arrays.asList(type.getActualTypeArguments()).contains(net.minecraft.gametest.framework.GameTestListener.class))
                .findFirst().orElseThrow();
        field.setAccessible(true);
        ((java.util.List<net.minecraft.gametest.framework.GameTestListener>) field.get(info)).add(0, listener);
    }
    /**
     * Keep natural world spawns out of a fixture with no ambient-mob input.
     * Explicit fixture mobs, spawn eggs, and the rest of the GameTest level are untouched.
     */
    public static void excludeNaturalMobs(net.minecraft.gametest.framework.GameTestHelper helper) {
        excludeNaturalMobs(helper, 1, 1);
    }

    public static void excludeNaturalMobs(net.minecraft.gametest.framework.GameTestHelper helper, int horizontal, int vertical) {
        snapshotBounds(helper);
        var level = helper.getLevel();
        var area = bounds(helper).expandTowards(1, 1, 1).inflate(horizontal, vertical, horizontal);
        var bus = net.minecraftforge.common.MinecraftForge.EVENT_BUS;
        java.util.function.Consumer<net.minecraftforge.event.entity.living.MobSpawnEvent.PositionCheck> spawn = event -> {
            if (event.getEntity().level() == level
                    && event.getSpawnType() == net.minecraft.world.entity.MobSpawnType.NATURAL
                    && area.contains(event.getX(), event.getY(), event.getZ())) {
                event.setResult(net.minecraftforge.eventbus.api.Event.Result.DENY);
            }
        };
        bus.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST, false,
                net.minecraftforge.event.entity.living.MobSpawnEvent.PositionCheck.class, spawn);
        TestScope.of(helper).defer(() -> bus.unregister(spawn));
        Runnable removeWanderers = () -> level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, area,
                mob -> mob.getSpawnType() == net.minecraft.world.entity.MobSpawnType.NATURAL)
                .forEach(net.minecraft.world.entity.Mob::discard);
        removeWanderers.run();
        helper.onEachTick(removeWanderers);
    }

    /** Completed machines and hostiles must not affect later fixtures in their search radius. */
    public static void isolateFixture(net.minecraft.gametest.framework.GameTestHelper helper) {
        isolateFixture(helper, 0);
    }
    /** Include a test arena extending beyond its structure in chunk readiness and cleanup. */
    public static void isolateFixture(net.minecraft.gametest.framework.GameTestHelper helper, int horizontalMargin) {
        isolateFixture(helper, horizontalMargin, horizontalMargin);
    }

    /** Expand entity-ticking separately from cleanup; a large arena can border another fixture. */
    public static void isolateFixture(net.minecraft.gametest.framework.GameTestHelper helper, int horizontalMargin, int tickingMargin) {
        try {
            var field = java.util.Arrays.stream(net.minecraft.gametest.framework.GameTestHelper.class.getDeclaredFields())
                    .filter(f -> f.getType() == net.minecraft.gametest.framework.GameTestInfo.class).findFirst().orElseThrow();
            field.setAccessible(true);
            var info = (net.minecraft.gametest.framework.GameTestInfo) field.get(helper);
            // Vanilla returns the last block coordinate, while AABB.contains uses
            // an exclusive upper bound. Include the final row/ceiling of blocks.
            var bounds = info.getStructureBounds().expandTowards(1, 1, 1).inflate(horizontalMargin, 0, horizontalMargin);
            // GameTestServer advances ticks without a real-time delay. A fixed setupTicks
            // does not guarantee that asynchronously promoted chunks can tick entities yet.
            // Pump chunk tasks before the fixture starts, without advancing its game clock.
            var level = helper.getLevel();
            var tickingBounds = bounds.inflate(Math.max(0, tickingMargin - horizontalMargin), 0, Math.max(0, tickingMargin - horizontalMargin));
            int minX = net.minecraft.util.Mth.floor(tickingBounds.minX) >> 4;
            int maxX = net.minecraft.util.Mth.floor(tickingBounds.maxX - 1) >> 4;
            int minZ = net.minecraft.util.Mth.floor(tickingBounds.minZ) >> 4;
            int maxZ = net.minecraft.util.Mth.floor(tickingBounds.maxZ - 1) >> 4;
            java.util.List<BlockPos> chunks = new java.util.ArrayList<>();
            for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
                level.setChunkForced(x, z, true);
                level.getChunk(x, z);
                chunks.add(new BlockPos(x << 4, 0, z << 4));
            }
            helper.assertTrue(awaitEntityTicking(level, chunks), "Fixture chunks did not become entity-ticking before setup");
            if (!fixtureTracking) {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(TestFixtures::trackFixtureEntity);
                fixtureTracking = true;
            }
            var scope = new FixtureScope(level, bounds, info);
            FIXTURES.add(scope);
            addCleanupListener(info, new net.minecraft.gametest.framework.GameTestListener() {
                public void testStructureLoaded(net.minecraft.gametest.framework.GameTestInfo test) {}
                public void testPassed(net.minecraft.gametest.framework.GameTestInfo test) { cleanup(); }
                public void testFailed(net.minecraft.gametest.framework.GameTestInfo test) { cleanup(); }
                private void cleanup() {
                    var level = helper.getLevel();
                    FIXTURES.remove(scope);
                    // Discard owned entities even after they left their original structure.
                    for (var entity : scope.entities) entity.discard();
                    // Keep forced chunks intact: another simultaneously running fixture may share one.
                    int minX = net.minecraft.util.Mth.floor(bounds.minX) >> 4;
                    int maxX = net.minecraft.util.Mth.floor(bounds.maxX - 1) >> 4;
                    int minZ = net.minecraft.util.Mth.floor(bounds.minZ) >> 4;
                    int maxZ = net.minecraft.util.Mth.floor(bounds.maxZ - 1) >> 4;
                    for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++) {
                        var chunk = level.getChunkSource().getChunkNow(x, z);
                        if (chunk == null) continue;
                        for (var blockEntity : new java.util.ArrayList<>(chunk.getBlockEntities().values())) {
                            if (bounds.contains(net.minecraft.world.phys.Vec3.atCenterOf(blockEntity.getBlockPos()))) {
                                // Remove the inventory before the block's onRemove hook can
                                // drop test cargo into a later reactor's gravity field.
                                level.removeBlockEntity(blockEntity.getBlockPos());
                                level.removeBlock(blockEntity.getBlockPos(), false);
                            }
                        }
                    }
                    for (var entity : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, bounds)) {
                        if (!(entity instanceof net.minecraft.world.entity.player.Player)) entity.discard();
                    }
                }
            });
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Cannot isolate GameTest fixture", ex);
        }
    }

    /** Wait, without advancing the game clock, until entities tick at every position. False after 30 seconds. */
    static boolean awaitEntityTicking(net.minecraft.server.level.ServerLevel level, java.util.List<BlockPos> positions) {
        java.util.function.BooleanSupplier ready = () -> positions.stream().allMatch(level::isPositionEntityTicking);
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        level.getServer().managedBlock(() -> {
            // Ticket promotion is owned by the chunk event loop, not just the
            // server queue. Pump it while waiting without advancing world ticks.
            while (level.getChunkSource().pollTask()) { if (ready.getAsBoolean()) return true; }
            return ready.getAsBoolean() || System.nanoTime() >= deadline;
        });
        return ready.getAsBoolean();
    }

    /** For sole-member batches: clear stray mobs from earlier fixtures before spawning the test actors. */
    public static void isolateQuietProgramFixture(net.minecraft.gametest.framework.GameTestHelper helper) {
        isolateFixture(helper, 2);
        var origin = helper.absolutePos(BlockPos.ZERO);
        var bounds = new net.minecraft.world.phys.AABB(origin).inflate(24, 8, 24);
        for (var mob : helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, bounds)) {
            mob.discard();
        }
    }

    /**
     * Like modern GameTest's skyAccess, but only over the fixture. Legacy puts structures
     * near the bottom of the flat world, underneath its configured 125 terrain layers.
     */
    public static void clearSky(net.minecraft.gametest.framework.GameTestHelper h, int x0, int z0, int x1, int z1, int fromY) {
        var level = h.getLevel();
        var column = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            var bottom = h.absolutePos(new BlockPos(x, fromY, z));
            int roof = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                    bottom.getX(), bottom.getZ());
            for (int y = roof - 1; y >= bottom.getY(); y--) {
                column.set(bottom.getX(), y, bottom.getZ());
                if (!level.getBlockState(column).isAir()) {
                    level.setBlock(column, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
    }

    private TestFixtures() {}
    /** Forge 1.20.1's vanilla GameTest mock lacks a channel before player login hooks run. */
    public static net.minecraft.server.level.ServerPlayer mockServerPlayer(net.minecraft.gametest.framework.GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var player = new net.minecraft.server.level.ServerPlayer(server, helper.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-mock-player"));
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player);
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        var pos = helper.absolutePos(BlockPos.ZERO);
        player.teleportTo(helper.getLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        // Keep a completed fixture's player out of later boss participant counts and inventories.
        try {
            var field = java.util.Arrays.stream(net.minecraft.gametest.framework.GameTestHelper.class.getDeclaredFields())
                    .filter(f -> f.getType() == net.minecraft.gametest.framework.GameTestInfo.class).findFirst().orElseThrow();
            field.setAccessible(true);
            var info = (net.minecraft.gametest.framework.GameTestInfo) field.get(helper);
            // Workshop floors can replace the structure block. Use the snapshot taken
            // by isolateFixture before any fixture blocks were placed.
            var fixtureBounds = FIXTURES.stream().filter(f -> f.info == info).map(f -> f.bounds)
                    .findFirst().orElseGet(info::getStructureBounds);
            java.util.Objects.requireNonNull(fixtureBounds, "GameTest fixture bounds");
            addCleanupListener(info, new net.minecraft.gametest.framework.GameTestListener() {
                public void testStructureLoaded(net.minecraft.gametest.framework.GameTestInfo test) {}
                public void testPassed(net.minecraft.gametest.framework.GameTestInfo test) { cleanup(); }
                public void testFailed(net.minecraft.gametest.framework.GameTestInfo test) { cleanup(); }
                private void cleanup() {
                    // Automatic orders search nearby workers. Stop this completed fixture before
                    // the next batch places another workshop inside that search radius.
                    var level = helper.getLevel();
                    var bounds = fixtureBounds;
                    var origin = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
                    var end = BlockPos.containing(bounds.maxX - 1, bounds.maxY - 1, bounds.maxZ - 1);
                    for (var android : level.getEntitiesOfClass(io.github.genichimaruo.singulo.android.RuinAndroid.class, bounds)) {
                        android.discard();
                    }
                    for (var pos : net.minecraft.core.BlockPos.betweenClosed(origin, end)) {
                        if (level.getBlockEntity(pos) instanceof io.github.genichimaruo.singulo.android.work.WorkConsoleBlockEntity console) {
                            console.orders().clear();
                            console.standing().clear();
                        }
                    }
                    server.getPlayerList().remove(player);
                    if (connection.channel() instanceof io.netty.channel.embedded.EmbeddedChannel channel) channel.finishAndReleaseAll();
                }
            });
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot register GameTest mock player cleanup", e);
        }
        return player;
    }
}
