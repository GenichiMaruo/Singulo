package io.github.genichimaruo.singulo.test;

import static io.github.genichimaruo.singulo.test.harness.TestFixtures.blockEntity;

import io.github.genichimaruo.singulo.astro.DishPartBlock;
import io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity;
import io.github.genichimaruo.singulo.astro.ObservatoryLayout;
import io.github.genichimaruo.singulo.astro.ObservatoryMenu;
import io.github.genichimaruo.singulo.astro.SpaceRecords;
import io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * 創世炉の銀河の「その後」（0.26.0）: 銀河ホロ投影台の選び方・覚え方・保存と、使えない人。天文観測所の観測・記録・合わせる形。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class AstroGameTests {
    private AstroGameTests() {}

    /** 世界の銀河の並びを、テストのあいだだけ入れ替える。 */
    @SuppressWarnings("unchecked")
    static void withGalaxies(GameTestHelper h, List<Long> seeds, List<Integer> traits) throws ReflectiveOperationException {
        GenesisGalaxies data = GenesisGalaxies.get(h.getLevel().getServer());
        var seedField = GenesisGalaxies.class.getDeclaredField("seeds");
        var traitField = GenesisGalaxies.class.getDeclaredField("traits");
        seedField.setAccessible(true);
        traitField.setAccessible(true);
        List<Long> s = (List<Long>) seedField.get(data);
        List<Integer> t = (List<Integer>) traitField.get(data);
        List<Long> oldSeeds = new ArrayList<>(s);
        List<Integer> oldTraits = new ArrayList<>(t);
        s.clear();
        s.addAll(seeds);
        t.clear();
        t.addAll(traits);
        TestScope.of(h).defer(() -> {
            s.clear();
            s.addAll(oldSeeds);
            t.clear();
            t.addAll(oldTraits);
        });
    }

    static InteractionResult use(GameTestHelper h, ServerPlayer player, BlockPos rel) {
        BlockPos abs = h.absolutePos(rel);
        player.moveTo(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() - 1.5);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        return h.getLevel().getBlockState(abs).use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
    }

    @GameTest(setupTicks = 20, template = "empty")
    public static void galaxyBirthSkipsConnectionsWithoutGalaxyChannel(GameTestHelper h) throws ReflectiveOperationException {
        withGalaxies(h, List.of(11L), List.of(GalaxyTraits.RING));
        ServerPlayer player = TestScope.loggedInPlayer(h, "astro_offline");
        var server = h.getLevel().getServer();
        int special = GalaxyTraits.SPIRAL | (1 << 9);
        GenesisGalaxies.add(server, 22L, special);
        GenesisGalaxies.add(server, 22L, GalaxyTraits.BARRED);
        GenesisGalaxies data = GenesisGalaxies.get(server);
        h.assertTrue(data.seeds().equals(List.of(11L, 22L)) && data.traits().equals(List.of(GalaxyTraits.RING, special)),
                "A missing channel or duplicate birth corrupted the saved sky");
        h.succeed();
    }

    /** 素手で使うたびに世界の銀河を順に選び、並びから消えても覚えた銀河を映し続ける。スニークで止める・映す。保存して読める。 */
    @GameTest(template = "empty")
    public static void projectorCyclesAndRemembersGalaxies(GameTestHelper h) throws ReflectiveOperationException {
        int barred = GalaxyTraits.BARRED;
        int ring = GalaxyTraits.RING | (1 << 8);
        withGalaxies(h, List.of(11L, 22L), List.of(barred, ring));
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, SinguloBlocks.GALAXY_PROJECTOR.get());
        ServerPlayer player = TestScope.loggedInPlayer(h, "astro_owner");
        GalaxyProjectorBlockEntity be = blockEntity(h, at);
        h.assertFalse(be.has() || be.large(), "A new projector already shows a galaxy or is large");

        use(h, player, at);
        h.assertTrue(be.has() && be.seed() == 11L && be.traits() == barred && be.showing(), "The first use did not pick the first galaxy");
        use(h, player, at);
        h.assertTrue(be.seed() == 22L && be.traits() == ring, "The second use did not pick the next galaxy");
        use(h, player, at);
        h.assertTrue(be.seed() == 11L, "The choice did not wrap around");

        // 夜空の並びから消えても映し続け、次に使うと今の並びの最初へ
        int special = GalaxyTraits.IRREGULAR | (1 << 9);
        withGalaxies(h, List.of(33L), List.of(special));
        h.assertTrue(be.has() && be.seed() == 11L && be.traits() == barred, "The projector forgot its galaxy when the sky changed");
        use(h, player, at);
        h.assertTrue(be.seed() == 33L && be.traits() == special, "The next use did not move to the current first galaxy");

        // スニークで止める・再び映す
        player.setShiftKeyDown(true);
        use(h, player, at);
        h.assertTrue(be.has() && !be.on() && !be.showing() && be.seed() == 33L, "Sneak-use did not switch the projection off");
        CompoundTag saved = be.saveWithFullMetadata();
        use(h, player, at);
        h.assertTrue(be.showing(), "Sneak-use did not switch the projection back on");
        player.setShiftKeyDown(false);

        BlockEntity loaded = BlockEntity.loadStatic(h.absolutePos(at), h.getBlockState(at), saved);
        h.assertTrue(loaded instanceof GalaxyProjectorBlockEntity p && p.has() && p.seed() == 33L && p.traits() == special && !p.on(),
                "The saved projector did not keep its galaxy and switch");

        // 大型は同じブロックエンティティで、大きいと分かる
        BlockPos big = new BlockPos(3, 1, 1);
        h.setBlock(big, SinguloBlocks.GRAND_GALAXY_PROJECTOR.get());
        GalaxyProjectorBlockEntity grand = blockEntity(h, big);
        h.assertTrue(grand.large(), "The grand projector is not large");
        h.succeed();
    }

    /** 銀河がまだなければ何も選ばない。観戦者は選べない・止められない。 */
    @GameTest(template = "empty")
    public static void projectorNeedsGalaxiesAndRefusesSpectators(GameTestHelper h) throws ReflectiveOperationException {
        withGalaxies(h, List.of(), List.of());
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, SinguloBlocks.GALAXY_PROJECTOR.get());
        ServerPlayer player = TestScope.loggedInPlayer(h, "astro_viewer");
        GalaxyProjectorBlockEntity be = blockEntity(h, at);
        use(h, player, at);
        h.assertFalse(be.has(), "A projector picked a galaxy from an empty sky");
        player.setShiftKeyDown(true);
        use(h, player, at);
        h.assertTrue(!be.has() && be.on(), "Sneak-use on an empty projector changed it");
        player.setShiftKeyDown(false);

        withGalaxies(h, List.of(44L), List.of(GalaxyTraits.ELLIPTICAL));
        player.setGameMode(GameType.SPECTATOR);
        h.assertTrue(use(h, player, at) == InteractionResult.PASS && !be.has(), "A spectator picked a galaxy");
        player.setGameMode(GameType.SURVIVAL);
        use(h, player, at);
        h.assertTrue(be.has() && be.seed() == 44L, "A player could not pick the galaxy");
        player.setGameMode(GameType.SPECTATOR);
        player.setShiftKeyDown(true);
        use(h, player, at);
        h.assertTrue(be.on(), "A spectator switched the projection off");
        h.succeed();
    }

    // ------------------------------------------------------------------ 天文観測所

    /** コアは電波望遠鏡のいちばん下のまん中（形は横に2ブロック、上に4段ひろがる）。 */
    static final BlockPos CORE = new BlockPos(4, 1, 3);

    /** 宇宙の記録を、テストのあいだだけ白紙（か、指定のビット）にする。 */
    @SuppressWarnings("unchecked")
    static SpaceRecords withRecords(GameTestHelper h, int bits) throws ReflectiveOperationException {
        SpaceRecords data = SpaceRecords.get(h.getLevel().getServer());
        var bitField = SpaceRecords.class.getDeclaredField("bits");
        var catalogField = SpaceRecords.class.getDeclaredField("catalog");
        bitField.setAccessible(true);
        catalogField.setAccessible(true);
        int oldBits = bitField.getInt(data);
        List<Long> catalog = (List<Long>) catalogField.get(data);
        List<Long> oldCatalog = new ArrayList<>(catalog);
        bitField.setInt(data, bits);
        catalog.clear();
        TestScope.of(h).defer(() -> {
            try {
                bitField.setInt(data, oldBits);
            } catch (IllegalAccessException e) {
                throw new AssertionError(e);
            }
            catalog.clear();
            catalog.addAll(oldCatalog);
        });
        return data;
    }

    static ObservatoryBlockEntity buildObservatory(GameTestHelper h) {
        TestBuild.build(h, Blueprints.Kind.OBSERVATORY, CORE, Direction.SOUTH, 5);
        ObservatoryBlockEntity be = blockEntity(h, CORE);
        be.checkShape(h.getLevel(), h.absolutePos(CORE));
        return be;
    }

    /** 形の部品（PART）の位置。 */
    static List<BlockPos> dishParts(GameTestHelper h) {
        List<BlockPos> out = new ArrayList<>();
        var spec = io.github.genichimaruo.singulo.multiblock.Shapes.spec(Blueprints.Kind.OBSERVATORY, 5);
        for (int y = 0; y < 5; y++) {
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    if (spec.slot(x, y, z).kind() == io.github.genichimaruo.singulo.multiblock.ShapeSpec.Kind.PART) {
                        out.add(TestBuild.at(h, Blueprints.Kind.OBSERVATORY, CORE, Direction.SOUTH, 5, x, y, z));
                    }
                }
            }
        }
        return out;
    }

    static int formedParts(GameTestHelper h, List<BlockPos> parts) {
        int n = 0;
        for (BlockPos p : parts) {
            if (DishPartBlock.formed(h.getLevel().getBlockState(p))) n++;
        }
        return n;
    }

    /**
     * 電波望遠鏡の姿: 形ができると部品がすべて組み上がり（見えなくなり、コアの描き手がアンテナを描く）、コアは下から電力を受け取る。
     * 部品を1つ外すと、残りの部品はすぐ元に戻る。組み上がった部品は見直しのあとも組み上がったままで、コアを壊すと見直しで元に戻る。
     */
    @GameTest(template = "large", timeoutTicks = 300)
    public static void observatoryDishTakesItsFormedLook(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos core = h.absolutePos(CORE);
        ObservatoryBlockEntity be = buildObservatory(h);
        List<BlockPos> parts = dishParts(h);
        h.assertTrue(parts.size() == 28, "Unexpected number of radio telescope parts: " + parts.size());
        h.assertTrue(be.formed() && formedParts(h, parts) == parts.size(), "The formed observatory did not take its dish look: "
                + formedParts(h, parts));
        h.assertFalse(level.getBlockState(core).getBlock() instanceof DishPartBlock, "The core turned invisible");
        var below = io.github.genichimaruo.singulo.compat.Capabilities.get(level, io.github.genichimaruo.singulo.compat.Capabilities.EnergyStorage.BLOCK, core, Direction.DOWN);
        h.assertTrue(below != null && below.receiveEnergy(1000, false) == 1000, "The core did not take power from below");

        // 縁のパネルを1つ外すと、形が崩れて、残りの部品はすぐ元の姿に戻る
        BlockPos rim = TestBuild.at(h, Blueprints.Kind.OBSERVATORY, CORE, Direction.SOUTH, 5, 2, 3, 0);
        level.setBlockAndUpdate(rim, Blocks.AIR.defaultBlockState());
        be.checkShape(level, core);
        h.assertTrue(!be.formed() && formedParts(h, parts) == 0, "A broken dish kept its formed look: " + formedParts(h, parts));
        // 皿のくぼみがふさがっていても形はできない
        TestBuild.build(h, Blueprints.Kind.OBSERVATORY, CORE, Direction.SOUTH, 5);
        BlockPos hollow = TestBuild.at(h, Blueprints.Kind.OBSERVATORY, CORE, Direction.SOUTH, 5, 1, 3, 1);
        level.setBlockAndUpdate(hollow, Blocks.STONE.defaultBlockState());
        be.checkShape(level, core);
        h.assertFalse(be.formed(), "A filled dish hollow formed");
        level.setBlockAndUpdate(hollow, Blocks.AIR.defaultBlockState());
        be.checkShape(level, core);
        h.assertTrue(be.formed() && formedParts(h, parts) == parts.size(), "The rebuilt dish did not take its look again");

        h.startSequence()
                .thenExecuteAfter(DishPartBlock.RECHECK + 10, () -> h.assertTrue(formedParts(h, parts) == parts.size(),
                        "Formed parts reverted while the core still holds them: " + formedParts(h, parts)))
                .thenExecute(() -> level.setBlockAndUpdate(core, Blocks.AIR.defaultBlockState()))
                .thenWaitUntil(() -> h.assertTrue(formedParts(h, parts) == 0, "Parts kept their formed look without a core: "
                        + formedParts(h, parts)))
                .thenSucceed();
    }

    static void charge(ObservatoryBlockEntity be) {
        for (int i = 0; i < 40; i++) be.energy().receiveEnergy(ObservatoryBlockEntity.MAX_INTAKE, false);
    }

    /** 夜・晴れ・雨・昼を、この呼び出しのあいだだけ作る（終わったら元に戻す）。 */
    static void sky(GameTestHelper h, long dayTime, boolean rain, Runnable body) {
        var level = h.getLevel();
        long time = level.getDayTime();
        boolean raining = level.getLevelData().isRaining();
        float rainLevel = level.getRainLevel(1);
        try {
            level.setDayTime(dayTime);
            level.getLevelData().setRaining(rain);
            level.setRainLevel(rain ? 1 : 0);
            level.updateSkyBrightness();
            body.run();
        } finally {
            level.setDayTime(time);
            level.getLevelData().setRaining(raining);
            level.setRainLevel(rainLevel);
            level.updateSkyBrightness();
        }
    }

    /**
     * 形ができていない・電力がない・昼・雨・空が見えない・止めたときは観測しない。晴れた夜には、目録にない銀河から順に観測して、形・大きな銀河・目録を記録し、
     * 銀河がなくなればその夜の月を観測する。記録し終えると、もう観測するものはない。設定は保存して読める。
     */
    @GameTest(template = "large", batch = "astro_observatory_sky", timeoutTicks = 200)
    public static void observatoryRecordsGalaxiesAndTheMoon(GameTestHelper h) throws ReflectiveOperationException {
        // 特異点の有無によらず、元の形と大型の記録を残す。
        int grandSpiral = GalaxyTraits.SPIRAL | (1 << 8) | (1 << 9);
        withGalaxies(h, List.of(501L, 502L), List.of(grandSpiral, GalaxyTraits.RING));
        SpaceRecords records = withRecords(h, 0);
        var level = h.getLevel();

        // 形ができていなければ動かない（電力も受け取らない）
        h.setBlock(CORE, SinguloBlocks.OBSERVATORY_CORE.get());
        ObservatoryBlockEntity lone = blockEntity(h, CORE);
        lone.checkShape(level, h.absolutePos(CORE));
        sky(h, 18000, false, () -> lone.evaluate(level, records));
        h.assertTrue(!lone.formed() && lone.status() == ObservatoryBlockEntity.S_UNFORMED, "A lone core observes");
        h.assertTrue(lone.energy().receiveEnergy(1000, false) == 0, "A lone core took power");

        ObservatoryBlockEntity be = buildObservatory(h);
        h.assertTrue(be.formed() && be.lens() != null, "The built observatory did not form");
        h.assertTrue(be.lens().equals(TestBuild.at(h, Blueprints.Kind.OBSERVATORY, CORE, Direction.SOUTH, 5,
                ObservatoryLayout.LENS_X, ObservatoryLayout.LENS_Y, ObservatoryLayout.LENS_Z)), "The lens is not the radio receiver");
        // Legacy test templates are below the flat world's ground. Expose
        // the lens to the actual sky and restore the column with the fixture.
        BlockPos sky = be.lens().above();
        int surface = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                sky.getX(), sky.getZ());
        var cover = new ArrayList<net.minecraft.world.level.block.state.BlockState>();
        for (int y = sky.getY(); y < surface; y++) {
            BlockPos cell = sky.atY(y);
            cover.add(level.getBlockState(cell));
            level.setBlockAndUpdate(cell, Blocks.AIR.defaultBlockState());
        }
        TestScope.of(h).defer(() -> {
            for (int i = 0; i < cover.size(); i++) level.setBlockAndUpdate(sky.above(i), cover.get(i));
        });
        // Sky light in the legacy fixture updates on later ticks after the column opens.
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.canSeeSky(sky), "The fixture column did not clear"))
                .thenExecute(() -> testObservatory(h, be, records));
    }

    private static void testObservatory(GameTestHelper h, ObservatoryBlockEntity be, SpaceRecords records) {
        var level = h.getLevel();
        sky(h, 18000, false, () -> be.evaluate(level, records));
        h.assertTrue(be.status() == ObservatoryBlockEntity.S_NO_POWER, "An unpowered observatory did not wait for power: " + be.status());

        charge(be);
        sky(h, 6000, false, () -> be.evaluate(level, records));
        h.assertTrue(be.status() == ObservatoryBlockEntity.S_DAY, "The observatory observed by day");
        sky(h, 18000, true, () -> be.evaluate(level, records));
        h.assertTrue(be.status() == ObservatoryBlockEntity.S_WEATHER, "The observatory observed in the rain");

        sky(h, 18000, false, () -> {
            be.evaluate(level, records);
            h.assertTrue(be.status() == ObservatoryBlockEntity.S_OBSERVING && be.target() == GalaxyTraits.SPIRAL + 1,
                    "The observatory did not aim at the first uncatalogued galaxy: " + be.status() + "/" + be.target());
            be.complete(level, records);
            h.assertTrue(records.has(GalaxyTraits.SPIRAL) && records.has(SpaceRecords.GRAND) && records.catalogued(501L),
                    "The first galaxy was not recorded with its size");
            h.assertTrue(be.target() == GalaxyTraits.RING + 1, "The observatory did not move to the next galaxy: " + be.target());
            be.complete(level, records);
            h.assertTrue(records.has(GalaxyTraits.RING) && records.catalogued(502L) && records.catalogSize() == 2,
                    "The second galaxy was not recorded");
            int phase = Math.floorMod(level.getMoonPhase(), SpaceRecords.MOON_PHASES);
            h.assertTrue(be.target() == ObservatoryBlockEntity.TARGET_MOON + phase, "With every galaxy catalogued it did not watch the moon");
            be.complete(level, records);
            h.assertTrue(records.has(SpaceRecords.MOON + phase) && records.count() == 4, "The moon phase was not recorded: " + records.bits());
            h.assertTrue(be.status() == ObservatoryBlockEntity.S_DONE && be.target() == ObservatoryBlockEntity.TARGET_NONE,
                    "With nothing left to record it kept observing");
        });

        // 止めると観測しない。保存して読める
        ServerPlayer player = TestScope.loggedInPlayer(h, "astro_watcher");
        h.assertTrue(be.button(ObservatoryBlockEntity.BUTTON_TOGGLE, player) && !be.enabled(), "The switch did not stop the observatory");
        sky(h, 18000, false, () -> be.evaluate(level, records));
        h.assertTrue(be.status() == ObservatoryBlockEntity.S_OFF, "A stopped observatory observes");
        h.assertTrue(be.button(ObservatoryBlockEntity.BUTTON_TUNE + 4, player) && be.tune() == 4, "A recorded form could not be tuned");
        CompoundTag saved = be.saveWithFullMetadata();
        BlockEntity loaded = BlockEntity.loadStatic(h.absolutePos(CORE), h.getBlockState(CORE), saved);
        h.assertTrue(loaded instanceof ObservatoryBlockEntity o && !o.enabled() && o.tune() == 4
                && o.energy().getEnergyStored() == be.energy().getEnergyStored(), "The saved observatory lost its settings or power");

        // 記録の保存と読み込み（知らないビットは捨てる）
        CompoundTag recordTag = records.save(new CompoundTag());
        h.assertTrue(recordTag.getInt("bits") == records.bits() && recordTag.getLongArray("catalog").length == 2, "The records did not save");

        // 屋根でふさぐと空が見えない（空の明るさは遅れて変わるので待つ）
        be.button(ObservatoryBlockEntity.BUTTON_TOGGLE, player);
        level.setBlockAndUpdate(be.lens().above(), Blocks.STONE.defaultBlockState());
        h.succeedWhen(() -> sky(h, 18000, false, () -> {
            be.evaluate(level, records);
            h.assertTrue(be.status() == ObservatoryBlockEntity.S_NO_SKY, "The observatory observed through a roof: " + be.status());
        }));
    }

    /**
     * 記録した形にだけ合わせられ、合わせると近くの人に効果を与える。範囲外の番号・観戦者・形が崩れた観測所は効かない。
     * 宇宙の記録はワールド全体のものなので、ほかのテストと同時に動かさない。
     */
    @GameTest(template = "large", batch = "astro_observatory_tune", timeoutTicks = 200)
    public static void observatoryTunesOnlyRecordedForms(GameTestHelper h) throws ReflectiveOperationException {
        withGalaxies(h, List.of(), List.of());
        int allMoons = ((1 << SpaceRecords.MOON_PHASES) - 1) << SpaceRecords.MOON;
        withRecords(h, (1 << GalaxyTraits.SPIRAL) | allMoons);
        ObservatoryBlockEntity be = buildObservatory(h);
        charge(be);
        ServerPlayer player = TestScope.loggedInPlayer(h, "astro_tuner");
        BlockPos core = h.absolutePos(CORE);
        player.moveTo(core.getX() + 0.5, core.getY(), core.getZ() - 1.5);

        h.assertFalse(be.button(ObservatoryBlockEntity.BUTTON_TUNE + 1 + GalaxyTraits.BARRED, player), "An unrecorded form was tuned");
        h.assertFalse(be.button(ObservatoryBlockEntity.BUTTON_TUNE + SpaceRecords.FORMS + 1, player), "An unknown tune button worked");
        h.assertFalse(be.button(ObservatoryBlockEntity.BUTTON_TUNE - 1, player), "An unknown button worked");
        h.assertTrue(be.tune() == 0, "A refused button changed the tune");

        ObservatoryMenu menu = new ObservatoryMenu(1, player.getInventory(), core, new SimpleContainerData(ObservatoryBlockEntity.D_COUNT));
        player.setGameMode(GameType.SPECTATOR);
        h.assertFalse(menu.clickMenuButton(player, ObservatoryBlockEntity.BUTTON_TUNE + 1), "A spectator tuned the observatory");
        player.setGameMode(GameType.SURVIVAL);
        h.assertTrue(menu.clickMenuButton(player, ObservatoryBlockEntity.BUTTON_TUNE + 1) && be.tune() == 1, "The menu could not tune a recorded form");
        player.moveTo(core.getX() + 40.5, core.getY(), core.getZ() + 0.5);
        h.assertFalse(menu.stillValid(player), "The menu stayed open from far away");
        player.moveTo(core.getX() + 0.5, core.getY(), core.getZ() - 1.5);

        h.succeedWhen(() -> {
            h.assertTrue(be.tuned(), "The tuned observatory is not running");
            h.assertTrue(player.hasEffect(MobEffects.DIG_SPEED), "A nearby player has no haste");
            // 形が崩れると止まる
            BlockPos lens = be.lens();
            h.getLevel().setBlockAndUpdate(lens, Blocks.AIR.defaultBlockState());
            be.checkShape(h.getLevel(), core);
            h.assertTrue(!be.formed() && !be.tuned() && be.status() == ObservatoryBlockEntity.S_UNFORMED, "A broken observatory kept running");
        });
    }
}
