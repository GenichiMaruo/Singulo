package io.github.genichimaruo.singulo.android;

import static io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity;

import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** アンドロイド待機ドック（0.26.0 Phase 5）: 紐づけ・戻って待つ・充電・外し方。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class StandbyDockGameTests {
    private StandbyDockGameTests() {}

    static InteractionResult use(GameTestHelper h, ServerPlayer player, BlockPos at) {
        BlockPos abs = h.absolutePos(at);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        return h.getLevel().getBlockState(abs).use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
    }


    /** 床を敷き、持ち主のステーションに登録した、持ち場で待つ護衛を1体置く（充電は半分）。 */
    static RuinAndroid guard(GameTestHelper h, UUID owner, BlockPos station) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                // The legacy flat GameTest world can put the fixture underground.
                // Give the guard a clear route across the entire pad, including
                // the steps onto the station and onto the low dock.
                for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            }
        }
        var level = h.getLevel();
        h.setBlock(station, SinguloBlocks.ANDROID_STATION.get());
        AndroidStationBlockEntity st = blockEntity(h, station);
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(level);
        var saved = st.saveWithoutMetadata();
        saved.putUUID("android0", a.getUUID());
        st.load(saved);
        st.setOwner(owner);
        a.moveTo(Vec3.atBottomCenterOf(h.absolutePos(station.above())));
        a.makeGuard(owner, st.getBlockPos(), RuinAndroid.MODE_GUARD, 30);
        a.setCharge(a.maxCharge() / 2);
        level.addFreshEntity(a);
        TestScope.of(h).defer(a::discard);
        return a;
    }

    private static void prepareClearDay(GameTestHelper h) {
        var level = h.getLevel();
        var weather = (ServerLevelData) level.getLevelData();
        long previousTime = level.getDayTime();
        int clearTime = weather.getClearWeatherTime(), rainTime = weather.getRainTime(), thunderTime = weather.getThunderTime();
        boolean raining = weather.isRaining(), thundering = weather.isThundering();
        float rain = level.getRainLevel(1), thunder = level.getThunderLevel(1);
        TestScope.of(h).defer(() -> {
            level.setDayTime(previousTime);
            weather.setClearWeatherTime(clearTime);
            weather.setRainTime(rainTime);
            weather.setThunderTime(thunderTime);
            weather.setRaining(raining);
            weather.setThundering(thundering);
            level.setRainLevel(rain);
            level.setThunderLevel(thunder);
            level.updateSkyBrightness();
        });
        level.setDayTime(6000L);
        level.setWeatherParameters(600, 0, false, false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        level.updateSkyBrightness();
    }

    /** 素手で使うと自分の護衛と紐づき、護衛はドックへ戻って、台の上の中心でドックの向きを向いて立ち、ドックの電力で充電する。保存して読める。 */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "standby_dock_charge")
    public static void dockLinksAGuardThatWaitsAndCharges(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateQuietProgramFixture(h);
        // Guards nap at their home station at night instead of starting the dock goal.
        prepareClearDay(h);
        UUID owner = UUID.randomUUID();
        ServerPlayer player = TestScope.loggedInPlayer(h, owner, "dock_owner");
        RuinAndroid a = guard(h, owner, new BlockPos(1, 1, 1));
        BlockPos dockAt = new BlockPos(5, 1, 5);
        h.setBlock(dockAt, SinguloBlocks.STANDBY_DOCK.get().defaultBlockState().setValue(StandbyDockBlock.FACING, Direction.SOUTH));
        StandbyDockBlockEntity dock = blockEntity(h, dockAt);
        BlockPos abs = h.absolutePos(dockAt);
        player.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 2.5);
        use(h, player, dockAt);
        h.assertTrue(a.getUUID().equals(dock.linked()) && abs.equals(a.standbyDock()), "The dock did not link the owner's guard");
        for (int i = 0; i < 50; i++) dock.energy().receiveEnergy(StandbyDockBlockEntity.MAX_INTAKE, false);
        int startCharge = a.charge();
        player.moveTo(abs.getX() + 2.5, abs.getY() + 1, abs.getZ() + 2.5);

        CompoundTag saved = dock.saveWithFullMetadata();
        BlockEntity loaded = BlockEntity.loadStatic(abs, h.getBlockState(dockAt), saved);
        h.assertTrue(loaded instanceof StandbyDockBlockEntity d && a.getUUID().equals(d.linked()) && d.energy().getEnergyStored() > 0,
                "The saved dock lost its link or power");
        CompoundTag android = new CompoundTag();
        a.addAdditionalSaveData(android);
        h.assertTrue(android.getLong("standby_dock") == abs.asLong(), "The android did not save its dock");

        h.succeedWhen(() -> {
            Vec3 c = dock.stand();
            h.assertTrue(Math.abs(a.getX() - c.x) < 0.3 && Math.abs(a.getZ() - c.z) < 0.3 && Math.abs(a.getY() - c.y) < 0.3,
                    "The guard is not on the dock: " + a.position() + " expected " + c
                            + " state=" + a.state() + " tick=" + a.tickCount
                            + " path=" + a.getNavigation().getPath() + " free=" + a.standbyFree()
                            + " night=" + h.getLevel().isNight() + " napping=" + a.napping()
                            + " mode=" + a.mode() + " target=" + a.getTarget());
            h.assertTrue(dock.occupied(), "The dock does not know the guard is on it");
            h.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(a.getYRot() - Direction.SOUTH.toYRot())) < 1,
                    "The guard does not face the dock's way: " + a.getYRot());
            h.assertTrue(a.charge() > startCharge, "The dock did not charge the guard");
        });
    }

    /** 夜の持ち場では立ったまま眠るが、有効な待機ドックに紐づいたら夜明けを待たずに起きて充電する。 */
    @GameTest(template = "empty", batch = "standby_dock_night", timeoutTicks = 400)
    public static void sleepingGuardWakesForLinkedStandbyDock(GameTestHelper h) {
        var level = h.getLevel();
        long previous = level.getDayTime();
        TestScope.of(h).defer(() -> {
            level.setDayTime(previous);
            level.updateSkyBrightness();
        });
        level.setDayTime(18_600);
        level.updateSkyBrightness();
        BlockPos at = new BlockPos(5, 1, 5);
        UUID owner = new UUID(0xD0C, h.absolutePos(at).asLong());
        RuinAndroid a = guard(h, owner, new BlockPos(1, 1, 1));
        int initial = a.charge();
        h.setBlock(at, SinguloBlocks.STANDBY_DOCK.get());
        StandbyDockBlockEntity dock = io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity(h, at);
        dock.energy().receiveEnergy(StandbyDockBlockEntity.MAX_INTAKE, false);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.isNight() && a.napping(), "The unlinked guard did not nap at night"))
                .thenExecute(() -> {
                    dock.link(a.getUUID());
                    a.setStandbyDock(dock.getBlockPos());
                })
                .thenWaitUntil(() -> h.assertTrue(level.isNight() && !a.napping() && dock.occupied() && a.charge() > initial,
                        "The linked guard did not wake and charge at night: " + a.position() + ", napping=" + a.napping()))
                .thenSucceed();
    }

    /** ほかの人の護衛とは紐づかない。観戦者は使えない。スニークで外れ、ドックを壊しても外れ、ほかの体と紐づけ直されたドックはアンドロイドが手放す。 */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "standby_dock_authority")
    public static void dockRefusesStrangersAndUnlinks(GameTestHelper h) {
        io.github.genichimaruo.singulo.test.harness.TestFixtures.isolateQuietProgramFixture(h);
        prepareClearDay(h);
        UUID owner = UUID.randomUUID();
        RuinAndroid a = guard(h, owner, new BlockPos(1, 1, 1));
        ServerPlayer stranger = TestScope.loggedInPlayer(h, "dock_stranger");
        BlockPos dockAt = new BlockPos(5, 1, 5);
        h.setBlock(dockAt, SinguloBlocks.STANDBY_DOCK.get());
        StandbyDockBlockEntity dock = blockEntity(h, dockAt);
        BlockPos abs = h.absolutePos(dockAt);
        stranger.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 2.5);
        use(h, stranger, dockAt);
        h.assertTrue(dock.linked() == null && a.standbyDock() == null, "A stranger linked someone else's guard");

        ServerPlayer player = TestScope.loggedInPlayer(h, owner, "dock_keeper");
        player.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 2.5);
        player.setGameMode(GameType.SPECTATOR);
        h.assertTrue(use(h, player, dockAt) == InteractionResult.PASS && dock.linked() == null, "A spectator linked the guard");
        player.setGameMode(GameType.SURVIVAL);
        use(h, player, dockAt);
        h.assertTrue(a.getUUID().equals(dock.linked()), "The owner could not link the guard");
        // もう紐づいた体は、2つ目のドックと紐づかない
        BlockPos second = new BlockPos(7, 1, 5);
        h.setBlock(second, SinguloBlocks.STANDBY_DOCK.get());
        use(h, player, second);
        h.assertTrue(((StandbyDockBlockEntity) blockEntity(h, second)).linked() == null, "A linked guard was linked again");
        player.setShiftKeyDown(true);
        use(h, player, dockAt);
        player.setShiftKeyDown(false);
        h.assertTrue(dock.linked() == null && a.standbyDock() == null, "Sneak-use did not unlink");

        use(h, player, dockAt);
        h.getLevel().destroyBlock(abs, false);
        h.assertTrue(a.standbyDock() == null, "Breaking the dock did not unlink the guard");

        // ドックがほかの体と紐づけ直されたら、アンドロイドは紐づけを手放す
        h.setBlock(second, SinguloBlocks.STANDBY_DOCK.get());
        StandbyDockBlockEntity other = blockEntity(h, second);
        use(h, player, second);
        h.assertTrue(a.getUUID().equals(other.linked()), "The guard did not link with the second dock");
        other.link(UUID.randomUUID());
        h.succeedWhen(() -> h.assertTrue(a.standbyDock() == null, "The guard kept a dock linked to someone else"));
    }
}
