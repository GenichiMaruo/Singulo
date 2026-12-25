package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.nature.DeepSeaCollectorBlockEntity;
import io.github.genichimaruo.singulo.nature.Fulgurite;
import io.github.genichimaruo.singulo.nature.KeraunosTowerBlockEntity;
import io.github.genichimaruo.singulo.nature.MeteoriteCrustBlock;
import io.github.genichimaruo.singulo.nature.VoidCollectorBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.test.harness.PendingChunks;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.block.Blocks;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 隕石クレーターの自然物、雷ガラス、深海・虚空の収集装置。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NatureGameTests {
    private static final String EMPTY = "empty";

    private NatureGameTests() {}

    /** ケラウノス放電塔: 電力をためて撃つと、砂の上の避雷針へ雷が飛び、砂が雷ガラス塊になる。 */
    @GameTest(template = "accelerator", timeoutTicks = 120)
    public static void keraunosTowerTurnsSandIntoFulgurite(GameTestHelper helper) {
        // 探索範囲（各方向16ブロック）に隣の試験の避雷針を入れない。
        BlockPos tower = new BlockPos(20, 1, 20);
        BlockPos sand = tower.offset(4, 0, 4);
        helper.setBlock(tower, SinguloBlocks.KERAUNOS_TOWER.get());
        helper.setBlock(sand.below(), Blocks.STONE);
        helper.setBlock(sand, Blocks.SAND);
        helper.setBlock(sand.above(), Blocks.LIGHTNING_ROD);
        KeraunosTowerBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,tower);
        be.energy().setEnergy(be.energy().getMaxEnergyStored());
        helper.assertTrue(be.fire(null), "撃てない");
        helper.assertFalse(be.fire(null), "ためている間にもう一度撃てる");
        helper.runAtTickTime(KeraunosTowerBlockEntity.CHARGE_TICKS + 10, () -> {
            helper.assertBlockPresent(SinguloBlocks.FULGURITE_BLOCK.get(), sand);
            helper.assertTrue(be.energy().getEnergyStored() == be.energy().getMaxEnergyStored() - KeraunosTowerBlockEntity.COST,
                    "電力の使い方が違う");
            helper.succeed();
        });
    }

    /** 避雷針がないと撃たない（電力も使わない）。 */
    @GameTest(template = "accelerator")
    public static void keraunosTowerNeedsALightningRod(GameTestHelper helper) {
        BlockPos tower = new BlockPos(20, 1, 20);
        helper.setBlock(tower, SinguloBlocks.KERAUNOS_TOWER.get());
        KeraunosTowerBlockEntity be = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,tower);
        be.energy().setEnergy(be.energy().getMaxEnergyStored());
        helper.assertFalse(be.fire(null), "避雷針がないのに撃った");
        helper.assertTrue(be.energy().getEnergyStored() == be.energy().getMaxEnergyStored(), "撃たないのに電力を使った");
        BlockPos east = tower.east(2);
        BlockPos south = tower.south(2);
        helper.setBlock(south, Blocks.LIGHTNING_ROD);
        helper.setBlock(east, Blocks.LIGHTNING_ROD);
        helper.assertTrue(helper.absolutePos(east).equals(be.findRod()), "等距離の避雷針の優先順が変わった");
        helper.setBlock(east.above(), Blocks.LIGHTNING_ROD);
        helper.assertTrue(helper.absolutePos(south).equals(be.findRod()), "積み重ねた避雷針の下段を狙った");
        helper.setBlock(south, Blocks.AIR);
        helper.assertTrue(helper.absolutePos(east.above()).equals(be.findRod()), "避雷針の撤去が即時反映されなかった");
        helper.setBlock(east.above(), Blocks.AIR);
        helper.setBlock(east, Blocks.AIR);
        helper.succeed();
    }

    /** メモリに残っていても読めない避雷針には支払わず、充電中に範囲を外れたときは同じ放電を再開する。 */
    @GameTest(template = "accelerator", batch = "tower_target_boundary")
    public static void towerResumesOnlyAfterRodReturns(GameTestHelper helper) {
        var level = helper.getLevel();
        var center = new BlockPos(20, 1, 20);
        int x = helper.absolutePos(center).getX() & 15;
        var rod = x < 8 ? center.west(x + 1) : center.east(16 - x);
        helper.setBlock(center, SinguloBlocks.KERAUNOS_TOWER.get());
        helper.setBlock(rod, Blocks.LIGHTNING_ROD);
        KeraunosTowerBlockEntity tower = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper, center);
        tower.energy().setEnergy(KeraunosTowerBlockEntity.COST + 12);
        var target = helper.absolutePos(rod);
        helper.assertTrue(target.equals(tower.findRod()), "隣の避雷針を検出できない");
        PendingChunks.outside(helper, target, () -> {
            helper.assertFalse(tower.fire(null), "読み取り範囲外の避雷針へ放電を始めた");
            helper.assertTrue(tower.energy().getEnergyStored() == KeraunosTowerBlockEntity.COST + 12, "範囲外の避雷針に支払った");
        });
        helper.runAfterDelay(KeraunosTowerBlockEntity.CHARGE_TICKS + 1, () -> {
            helper.assertTrue(tower.fire(null), "戻った避雷針に放電できない");
            // 充電を終えた時点を再現し、自動の tick が割り込む前に境界を動かす。
            var tag = tower.saveWithoutMetadata(level.registryAccess());
            tag.putLong("charge", level.getGameTime() - KeraunosTowerBlockEntity.CHARGE_TICKS);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(tower, tag, level.registryAccess());
            var pos = tower.getBlockPos();
            var state = tower.getBlockState();
            PendingChunks.outside(helper, target, () -> {
                KeraunosTowerBlockEntity.serverTick(level, pos, state, tower);
                helper.assertTrue(target.equals(tower.target()) && tower.chargeStart() >= 0 && tower.boltAt() < 0,
                        "避雷針が読めないまま放電したか、充電済みの記録を消した");
            });
            KeraunosTowerBlockEntity.serverTick(level, pos, state, tower);
            helper.assertTrue(tower.boltAt() == level.getGameTime() && tower.energy().getEnergyStored() == 12,
                    "戻った避雷針に一度の支払いで放電できない");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY)
    public static void lightningDoesNotLoadPendingSand(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        PendingChunks.check(helper, 278_000, at -> {
            helper.assertFalse(Fulgurite.strike(level, at), "まだ読めない地形の砂を変えた");
            helper.assertFalse(LoadedChunks.at(level, at), "落雷の確認がチャンクの準備を待ってしまった");
        });
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void paidTowerWaitsForTargetChunk(GameTestHelper helper) {
        // 台はメモリ上で復元するだけで、未読込の境界には何も置かない。
        helper.runAfterDelay(KeraunosTowerBlockEntity.CHARGE_TICKS + 1, () -> {
            var level = helper.getLevel();
            BlockPos target = PendingChunks.loadedEdge(helper, 280_000).east();
            BlockPos at = target.west(4);
            var state = SinguloBlocks.KERAUNOS_TOWER.get().defaultBlockState();
            var tower = new KeraunosTowerBlockEntity(at, state);
            tower.setLevel(level);
            var tag = tower.saveWithoutMetadata(level.registryAccess());
            long start = level.getGameTime() - KeraunosTowerBlockEntity.CHARGE_TICKS;
            tag.putLong("charge", start);
            tag.putLong("target", target.asLong());
            tag.putInt("energy", 12);
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(tower, tag, level.registryAccess());
            KeraunosTowerBlockEntity.serverTick(level, at, state, tower);
            helper.assertFalse(level.isLoaded(target), "支払い済みの放電が対象のチャンクを開いた");
            io.github.genichimaruo.singulo.test.harness.TestNbt.load(tower, tower.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            helper.assertTrue(tower.chargeStart() == start && target.equals(tower.target()), "放電待ちが消えた");
            level.getChunkAt(target);
            KeraunosTowerBlockEntity.serverTick(level, at, state, tower);
            helper.assertTrue(tower.chargeStart() == -1 && tower.target() == null && tower.energy().getEnergyStored() == 12,
                    "避雷針の不在が分かっても待ち続けたか、再び電力を使った");
            helper.succeed();
        });
    }

    @GameTest(template = EMPTY)
    public static void strikeFollowsStackedRodsButStopsAtCover(GameTestHelper helper) {
        var ground = new BlockPos(3, 2, 3);
        helper.setBlock(ground.below(), Blocks.STONE);
        helper.setBlock(ground, Blocks.SAND);
        helper.setBlock(ground.above(), Blocks.LIGHTNING_ROD);
        helper.setBlock(ground.above(2), Blocks.LIGHTNING_ROD);
        helper.setBlock(ground.above(3), Blocks.STONE);
        var strike = helper.absolutePos(ground.above(4));
        helper.assertFalse(Fulgurite.strike(helper.getLevel(), strike), "石を貫いた");
        helper.assertBlockPresent(Blocks.SAND, ground);
        helper.setBlock(ground.above(3), Blocks.AIR);
        helper.assertTrue(Fulgurite.strike(helper.getLevel(), strike), "空気2段と避雷針2段の下の砂が見つからない");
        helper.assertBlockPresent(SinguloBlocks.FULGURITE_BLOCK.get(), ground);
        helper.assertFalse(Fulgurite.strike(helper.getLevel(), strike), "同じ砂を重ねて変化させた");
        helper.succeed();
    }

    /** 自然の雷でも、砂の上の避雷針に落ちれば雷ガラス塊ができる。 */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void naturalLightningOnRodMakesFulgurite(GameTestHelper helper) {
        BlockPos sand = new BlockPos(3, 1, 3);
        helper.setBlock(sand.below(), Blocks.STONE);
        helper.setBlock(sand, Blocks.SAND);
        helper.setBlock(sand.above(), Blocks.LIGHTNING_ROD);
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        BlockPos at = helper.absolutePos(sand.above(2));
        bolt.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        helper.getLevel().addFreshEntity(bolt);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockPresent(SinguloBlocks.FULGURITE_BLOCK.get(), sand);
            helper.succeed();
        });
    }

    /** クレーターに最初からある溶融殻だけが、隣に星屑の結晶を育てる。 */
    @GameTest(template = EMPTY)
    public static void naturalCrustGrowsStardust(GameTestHelper helper) {
        BlockPos natural = new BlockPos(2, 2, 2);
        BlockPos placed = new BlockPos(5, 2, 5);
        helper.setBlock(natural, SinguloBlocks.METEORITE_CRUST.get().defaultBlockState().setValue(MeteoriteCrustBlock.NATURAL, true));
        helper.setBlock(placed, SinguloBlocks.METEORITE_CRUST.get());
        RandomSource rnd = RandomSource.create(1);
        var level = helper.getLevel();
        for (int i = 0; i < 200; i++) {
            BlockPos a = helper.absolutePos(natural);
            level.getBlockState(a).randomTick(level, a, rnd);
            BlockPos b = helper.absolutePos(placed);
            if (level.getBlockState(b).isRandomlyTicking()) {
                level.getBlockState(b).randomTick(level, b, rnd);
            }
        }
        int grown = 0;
        int strays = 0;
        for (Direction d : Direction.values()) {
            if (helper.getBlockState(natural.relative(d)).is(SinguloBlocks.STARDUST_CLUSTER.get())) {
                grown++;
            }
            if (helper.getBlockState(placed.relative(d)).is(SinguloBlocks.STARDUST_CLUSTER.get())) {
                strays++;
            }
        }
        helper.assertTrue(grown > 0, "クレーターの殻に結晶が育たない");
        helper.assertTrue(strays == 0, "置き直した殻にまで結晶が育つ");
        helper.succeed();
    }

    /** 深海圧力収集器は水の深さを数え、浅い所や陸では動かない。虚空捕集器はジ・エンドの外では動かない。 */
    @GameTest(template = EMPTY)
    public static void collectorsNeedTheirPlace(GameTestHelper helper) {
        BlockPos sea = new BlockPos(2, 1, 2);
        helper.setBlock(sea, SinguloBlocks.DEEP_SEA_COLLECTOR.get());
        for (int y = 2; y <= 6; y++) {
            helper.setBlock(new BlockPos(2, y, 2), Blocks.WATER);
        }
        var level = helper.getLevel();
        helper.assertTrue(DeepSeaCollectorBlockEntity.depth(level, helper.absolutePos(sea)) == 5, "水の深さの数え方が違う");
        DeepSeaCollectorBlockEntity collector = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(helper,sea);
        helper.assertTrue(collector.rate() == 0 && DeepSeaCollectorBlockEntity.depth(level, helper.absolutePos(sea)) < DeepSeaCollectorBlockEntity.MIN_DEPTH,
                "浅いのに動く");
        BlockPos voidPos = new BlockPos(5, 3, 5);
        helper.setBlock(voidPos, SinguloBlocks.VOID_COLLECTOR.get());
        helper.assertFalse(VoidCollectorBlockEntity.overVoid(level, helper.absolutePos(voidPos)), "ジ・エンドの外で虚空とみなした");
        helper.succeed();
    }

    /** 隕石コンパスの探し方: 区画の輪の順ではなく、実際の距離でいちばん近い核を選ぶ（区画の端・負の座標・掘り出し済み・候補なし）。 */
    @GameTest(template = EMPTY)
    public static void meteorCompassPicksTheTrulyNearestCore(GameTestHelper helper) {
        int spacing = 28;
        BlockPos sameCell = new BlockPos(89, 17, 7);
        BlockPos nextCell = new BlockPos(713, 17, 103);
        BlockPos from = new BlockPos(447, 20, 103);
        java.util.Map<Long, BlockPos> cores = new java.util.HashMap<>();
        cores.put(net.minecraft.world.level.ChunkPos.pack(0, 0), sameCell);
        cores.put(net.minecraft.world.level.ChunkPos.pack(1, 0), nextCell);
        var nearest = (java.util.function.Function<java.util.Map<Long, BlockPos>, BlockPos>) m ->
                io.github.genichimaruo.singulo.item.MeteorCompassItem.nearestInCells(from, spacing, 4,
                        (cx, cz) -> m.get(net.minecraft.world.level.ChunkPos.pack(cx, cz)));
        helper.assertTrue(nextCell.equals(nearest.apply(cores)), "区画の端で、隣の区画の近い核を選ばない: " + nearest.apply(cores));
        // 近いほうが掘り出されていれば、同じ区画の核
        java.util.Map<Long, BlockPos> mined = new java.util.HashMap<>(cores);
        mined.remove(net.minecraft.world.level.ChunkPos.pack(1, 0));
        helper.assertTrue(sameCell.equals(nearest.apply(mined)), "残っている核を選ばない");
        helper.assertTrue(nearest.apply(java.util.Map.of()) == null, "候補がないのに何かを選んだ");
        // 負の座標の境目: 区画 -1 の端にいて、区画 0 の核が近い
        BlockPos west = new BlockPos(-1, 64, 0);
        BlockPos far = new BlockPos(-440, 64, 0);
        BlockPos near = new BlockPos(5, 64, 0);
        BlockPos got = io.github.genichimaruo.singulo.item.MeteorCompassItem.nearestInCells(west, spacing, 4,
                (cx, cz) -> cx == -1 && cz == 0 ? far : cx == 0 && cz == 0 ? near : null);
        helper.assertTrue(near.equals(got), "負の座標の境目で近い核を選ばない: " + got);
        helper.succeed();
    }

    /** 0.4.0 までのクレーターの型紙（保存された構造が参照する）が元の名前で残り、読み戻した構造の大きさが変わらない。 */
    @GameTest(template = EMPTY)
    public static void legacyCraterTemplatesStillLoad(GameTestHelper helper) {
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        var manager = level.getServer().getStructureManager();
        var context = net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext.fromLevel(level);
        var crater = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE,Singulo.id("meteor_crater"))).value();
        for (String v : new String[] {"a", "b", "c"}) {
            var id = Singulo.id("craters/meteor_crater_" + v);
            var template = manager.get(id);
            helper.assertTrue(template.isPresent() && template.get().getSize().equals(new net.minecraft.core.Vec3i(23, 10, 23)),
                    "古い型紙がない: " + id);
            var element = net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement.single(id.toString())
                    .apply(net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool.Projection.RIGID);
            BlockPos pos = helper.absolutePos(BlockPos.ZERO);
            var piece = new net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece(manager, element, pos, 0,
                    net.minecraft.world.level.block.Rotation.NONE, element.getBoundingBox(manager, pos, net.minecraft.world.level.block.Rotation.NONE),
                    net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings.APPLY_WATERLOGGING);
            var cp = net.minecraft.world.level.ChunkPos.containing(pos);
            var start = new net.minecraft.world.level.levelgen.structure.StructureStart(crater, cp, 0,
                    new net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer(java.util.List.of(piece)));
            var restored = net.minecraft.world.level.levelgen.structure.StructureStart.loadStaticStart(context, start.createTag(context, cp), 0);
            helper.assertTrue(restored != null && restored.isValid() && restored.getPieces().get(0).getBoundingBox().getXSpan() == 23,
                    "保存した古いクレーターを読み戻すと形が変わる: " + id);
        }
        helper.succeed();
    }

    /**
     * 隕石クレーター: 地面の高さを読んで描き込む。すり鉢は地面より低く、中心の隕石には核が1つ。描き込む範囲の外の地面は
     * 元のまま（四角く削らない）。核を掘り出すと、コンパスはもう指さない。
     */
    @GameTest(template = "crater", batch = "meteor_crater", skyAccess = true, timeoutTicks = 100)
    public static void craterIsCarvedIntoTheGround(GameTestHelper helper) {
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(18, 0, 18));
        var heightmap = net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE;
        // テストの世界は薄い平地なので、厚さ13ブロックの地面（石の上に土と草）を作る
        int ground = base.getY() + 12;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -18; x <= 18; x++) {
            for (int z = -18; z <= 18; z++) {
                for (int y = base.getY(); y <= ground; y++) {
                    level.setBlock(p.set(base.getX() + x, y, base.getZ() + z),
                            (y == ground ? Blocks.GRASS_BLOCK : y >= ground - 2 ? Blocks.DIRT : Blocks.STONE).defaultBlockState(), 2);
                }
            }
        }
        BlockPos center = new BlockPos(base.getX(), ground, base.getZ());
        int corner = level.getHeight(heightmap, center.getX() + 14, center.getZ() + 14) - 1;
        helper.assertTrue(corner == ground, "地面を作れていない: " + corner + " / " + ground);
        io.github.genichimaruo.singulo.nature.MeteorCraterPiece piece = new io.github.genichimaruo.singulo.nature.MeteorCraterPiece(center, 1234L);
        var box = piece.getBoundingBox();
        var generation = net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG;
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                var chunkBox = new net.minecraft.world.level.levelgen.structure.BoundingBox(cx * 16, level.getMinY(), cz * 16,
                        cx * 16 + 15, level.getMaxY(), cz * 16 + 15);
                var chunk = level.getChunk(cx, cz);
                boolean primed = chunk.hasPrimedHeightmap(generation);
                piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(), chunkBox,
                        new net.minecraft.world.level.ChunkPos(cx, cz), center);
                helper.assertTrue(primed == chunk.hasPrimedHeightmap(generation),
                        "既存のチャンクに隕石を置くために生成用の高さを作り直した: " + chunk.getPos());
            }
        }
        BlockPos core = piece.corePos();
        helper.assertTrue(level.getBlockState(core).is(SinguloBlocks.METEORITE_CORE.get()), "隕石の芯に核がない: " + core);
        // すり鉢（縁の内側。隕石とそのかけらの上は数えない）は元の地面より低い
        int lower = 0;
        int counted = 0;
        for (int i = 0; i < 16; i++) {
            double a = Math.PI * 2 * i / 16;
            double d = piece.radius(a) * 0.75;
            int x = (int) Math.floor(center.getX() + 0.5 + Math.cos(a) * d);
            int z = (int) Math.floor(center.getZ() + 0.5 + Math.sin(a) * d);
            int top = level.getHeight(heightmap, x, z) - 1;
            var state = level.getBlockState(new BlockPos(x, top, z));
            if (state.is(SinguloBlocks.METEORITE_CRUST.get()) || state.is(SinguloBlocks.METEORIC_IRON_CHUNK.get())
                    || state.is(SinguloBlocks.STARDUST_CLUSTER.get()) || state.is(SinguloBlocks.METEORITE_CORE.get())) {
                continue;
            }
            counted++;
            if (top < ground) {
                lower++;
            }
        }
        helper.assertTrue(counted >= 8 && lower == counted, "すり鉢が地面より低くない: " + lower + " / " + counted);
        helper.assertTrue(level.getHeight(heightmap, center.getX() + 14, center.getZ() + 14) - 1 == corner, "描き込む範囲の外の地面が変わった");
        // 掘ったあとの底の上に浮いたマグマやかけらを置かない
        int floating = 0;
        for (int x = -10; x <= 10; x++) {
            for (int z = -10; z <= 10; z++) {
                for (int y = ground - 6; y <= ground + 3; y++) {
                    BlockPos q = center.offset(x, y - ground, z);
                    var s = level.getBlockState(q);
                    boolean loose = s.is(Blocks.MAGMA_BLOCK) || s.is(SinguloBlocks.METEORIC_IRON_CHUNK.get())
                            || s.is(SinguloBlocks.METEORITE_CRUST.get()) && !s.getValue(MeteoriteCrustBlock.NATURAL);
                    if (loose && level.getBlockState(q.below()).isAir() && piece.insideMeteor(q.below()) > 1.0) {
                        floating++;
                    }
                }
            }
        }
        helper.assertTrue(floating == 0, "宙に浮いたマグマ・かけらがある: " + floating);
        helper.assertFalse(io.github.genichimaruo.singulo.nature.MeteorCores.mined(level, core), "掘る前から掘り出し済みになっている");
        level.destroyBlock(core, false);
        helper.assertTrue(io.github.genichimaruo.singulo.nature.MeteorCores.mined(level, core), "核を掘り出しても覚えていない");
        level.setBlock(core, SinguloBlocks.METEORITE_CORE.get().defaultBlockState(), 3);
        helper.assertTrue(io.github.genichimaruo.singulo.nature.MeteorCores.mined(level, core), "置き直した核をまた指す");
        helper.succeed();
    }

    @GameTest(template = EMPTY)
    public static void movedTowerDiscardsDistantBoltTarget(GameTestHelper helper) {
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, SinguloBlocks.KERAUNOS_TOWER.get());
        KeraunosTowerBlockEntity tower = helper.getBlockEntity(at, KeraunosTowerBlockEntity.class);
        var registry = helper.getLevel().registryAccess();
        var data = tower.saveWithoutMetadata(registry);
        BlockPos corner = tower.getBlockPos().offset(KeraunosTowerBlockEntity.RANGE, 0, KeraunosTowerBlockEntity.RANGE);
        data.putLong("charge", 5);
        data.putLong("target", corner.asLong());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(tower, data, registry);
        helper.assertTrue(corner.equals(tower.target()) && tower.chargeStart() == 5, "有効な射程の隅で充電を再開できなかった");
        data.putLong("target", corner.east(100_000).asLong());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(tower, data, registry);
        helper.assertTrue(tower.target() == null && tower.chargeStart() < 0 && !tower.getUpdateTag(registry).contains("target"),
                "移設前の避雷針が放電または描画の対象に残った");
        helper.succeed();
    }

}
