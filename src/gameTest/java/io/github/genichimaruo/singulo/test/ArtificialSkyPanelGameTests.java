package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock;
import io.github.genichimaruo.singulo.gravity.ArtificialSkyPanelBlock.Sky;
import io.github.genichimaruo.singulo.gravity.GravityReceiverBlockEntity;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.lab.RayleighPanelBlock;
import io.github.genichimaruo.singulo.ruin.lab.RayleighSky;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DaylightDetectorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ArtificialSkyPanelGameTests {
    private ArtificialSkyPanelGameTests() {}

    private static void change(GameTestHelper helper, BlockPos pos, Player player) {
        BlockPos abs = helper.absolutePos(pos);
        var level = helper.getLevel();
        var old = helper.getBlockState(pos);
        var result = old.useWithoutItem(level, player,
                new BlockHitResult(abs.getCenter(), old.getValue(ArtificialSkyPanelBlock.FACING), abs, false));
        helper.assertTrue(result.consumesAction(), "Sky switch rejected: mayBuild=" + player.mayBuild()
                + ", mayInteract=" + level.mayInteract(player, abs) + ", emptyHand=" + player.getMainHandItem().isEmpty()
                + ", loaded=" + level.isLoaded(abs) + ", shielded=" + io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity.locked(level, abs, player));
        helper.assertTrue(helper.getBlockState(pos).getValue(ArtificialSkyPanelBlock.SKY) == old.cycle(ArtificialSkyPanelBlock.SKY).getValue(ArtificialSkyPanelBlock.SKY),
                "The clicked sky panel did not change: " + old.getValue(ArtificialSkyPanelBlock.SKY) + ", loaded=" + level.isLoaded(abs));
    }

    private static BlockState placeAgainst(GameTestHelper helper, Player player, BlockPos at, Direction side) {
        BlockPos support = helper.absolutePos(at);
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get();
        var hit = new BlockHitResult(support.getCenter().relative(side, 0.5), side, support, false);
        return panel.getStateForPlacement(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, new ItemStack(panel), hit));
    }

    @GameTest(template = "empty")
    public static void skyProjectsOutOfAllSixFaces(GameTestHelper helper) {
        BlockPos support = new BlockPos(3, 3, 3);
        helper.setBlock(support, Blocks.STONE);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (Direction direction : Direction.values()) {
            BlockState state = placeAgainst(helper, player, support, direction);
            helper.assertValueEqual(state.getValue(ArtificialSkyPanelBlock.FACING), direction, "クリックした面");
            helper.assertValueEqual(state.rotate(Rotation.CLOCKWISE_90).getValue(ArtificialSkyPanelBlock.FACING),
                    Rotation.CLOCKWISE_90.rotate(direction), "回転した投影面");
            helper.assertValueEqual(state.mirror(Mirror.FRONT_BACK).getValue(ArtificialSkyPanelBlock.FACING),
                    Mirror.FRONT_BACK.mirror(direction), "反転した投影面");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void skyExtendsAndSwitchesOnlyOnOneSurface(GameTestHelper helper) {
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos wall = new BlockPos(3, 3, 3), floor = wall.below();
        helper.setBlock(wall, panel.defaultBlockState().setValue(ArtificialSkyPanelBlock.FACING, Direction.NORTH)
                .setValue(ArtificialSkyPanelBlock.SKY, Sky.NIGHT));
        BlockState extended = placeAgainst(helper, player, wall, Direction.UP);
        helper.assertValueEqual(extended, helper.getBlockState(wall), "壁を上に継ぎ足したときの向きと空");
        helper.setBlock(wall.above(), extended);
        helper.setBlock(wall.east(), placeAgainst(helper, player, wall, Direction.EAST));
        player.setShiftKeyDown(true);
        BlockState turned = placeAgainst(helper, player, wall, Direction.WEST);
        helper.assertValueEqual(turned.getValue(ArtificialSkyPanelBlock.FACING), Direction.WEST, "角を曲がって設置");
        helper.setBlock(wall.west(), turned);
        player.setShiftKeyDown(false);
        helper.setBlock(floor, panel.defaultBlockState().setValue(ArtificialSkyPanelBlock.FACING, Direction.UP));
        helper.setBlock(floor.south(), placeAgainst(helper, player, floor, Direction.SOUTH));
        change(helper, wall, player);
        helper.assertValueEqual(helper.getBlockState(wall.above()).getValue(ArtificialSkyPanelBlock.SKY), Sky.SPACE, "壁の上端");
        helper.assertValueEqual(helper.getBlockState(wall.east()).getValue(ArtificialSkyPanelBlock.SKY), Sky.SPACE, "壁の横端");
        helper.assertValueEqual(helper.getBlockState(wall.west()), turned, "隣の壁まで切り替わった");
        helper.assertValueEqual(helper.getBlockState(floor).getValue(ArtificialSkyPanelBlock.SKY), Sky.DAWN, "床まで切り替わった");
        change(helper, floor, player);
        helper.assertValueEqual(helper.getBlockState(floor.south()).getValue(ArtificialSkyPanelBlock.SKY), Sky.SUNSET, "床の空");
        helper.assertValueEqual(helper.getBlockState(wall).getValue(ArtificialSkyPanelBlock.SKY), Sky.SPACE, "壁まで切り替わった");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void skyCornersMeetOnlyAlongInwardEdges(GameTestHelper helper) {
        var level = helper.getLevel();
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState();
        BlockPos inside = new BlockPos(3, 3, 3);
        for (Direction side : Direction.values()) {
            helper.setBlock(inside.relative(side), panel.setValue(ArtificialSkyPanelBlock.FACING, side.getOpposite()));
        }
        for (Direction normal : Direction.values()) {
            BlockPos pos = helper.absolutePos(inside.relative(normal.getOpposite()));
            for (Direction side : Direction.values()) {
                if (normal.getAxis() == side.getAxis()) continue;
                BlockPos adjacent = helper.absolutePos(inside.relative(side));
                helper.assertValueEqual(ArtificialSkyPanelBlock.cornerNeighbor(level, pos, normal, side), adjacent, "部屋の内側の辺");
                helper.assertValueEqual(ArtificialSkyPanelBlock.cornerNeighbor(level, adjacent, side.getOpposite(), normal.getOpposite()),
                        pos, "角を逆にたどる");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void skyAndPowerWrapFromCeilingAcrossWallsToFloor(GameTestHelper helper) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState();
        BlockPos ceiling = new BlockPos(3, 4, 3), receiver = ceiling.east();
        BlockPos upper = ceiling.below().west(), lower = upper.below();
        BlockPos wall = lower.east().north(), floor = lower.east().below(), outside = lower.east().south();
        helper.setBlock(receiver, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        helper.setBlock(ceiling, panel.setValue(ArtificialSkyPanelBlock.SKY, Sky.SUNSET));
        helper.setBlock(upper.west(), Blocks.STONE);
        helper.setBlock(upper, placeAgainst(helper, player, upper.west(), Direction.EAST));
        helper.assertValueEqual(helper.getBlockState(upper).getValue(ArtificialSkyPanelBlock.SKY), Sky.SUNSET, "天井から壁へ継ぎ足した空");
        helper.setBlock(lower, placeAgainst(helper, player, upper, Direction.DOWN));
        helper.setBlock(wall, panel.setValue(ArtificialSkyPanelBlock.FACING, Direction.SOUTH));
        helper.setBlock(floor, panel.setValue(ArtificialSkyPanelBlock.FACING, Direction.UP));
        helper.setBlock(outside, panel.setValue(ArtificialSkyPanelBlock.FACING, Direction.SOUTH));
        change(helper, ceiling, player);
        GravityReceiverBlockEntity be = helper.getBlockEntity(receiver, GravityReceiverBlockEntity.class);
        helper.onEachTick(() -> be.energy().receiveLong(100, false));
        helper.runAtTickTime(25, () -> {
            helper.assertValueEqual(be.panels(), 5, "角でつながった枚数");
            helper.assertValueEqual(be.demand(), 100L, "複数の辺でつながるパネルも1枚分だけ消費");
            for (BlockPos pos : new BlockPos[]{ceiling, upper, lower, wall, floor}) {
                helper.assertTrue(helper.getBlockState(pos).getValue(ArtificialSkyPanelBlock.LIT), "角の先に給電できない");
                helper.assertValueEqual(helper.getBlockState(pos).getValue(ArtificialSkyPanelBlock.SKY), Sky.NIGHT, "角の先の空");
            }
            helper.assertFalse(helper.getBlockState(outside).getValue(ArtificialSkyPanelBlock.LIT), "外向きの壁に給電した");
            helper.assertValueEqual(helper.getBlockState(outside).getValue(ArtificialSkyPanelBlock.SKY), Sky.DAWN, "外向きの壁の空");
            change(helper, floor, player);
            helper.assertValueEqual(helper.getBlockState(ceiling).getValue(ArtificialSkyPanelBlock.SKY), Sky.SPACE, "床から天井への切り替え");
            helper.setBlock(upper, Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                helper.assertValueEqual(be.demand(), 20L, "角を外した後の消費電力");
                helper.assertFalse(helper.getBlockState(floor).getValue(ArtificialSkyPanelBlock.LIT), "切り離した床が点灯したまま");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "empty")
    public static void oldSkyPanelDrawingsStillFaceDown(GameTestHelper helper) {
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState().setValue(ArtificialSkyPanelBlock.SKY, Sky.NIGHT);
        var drawing = new RecordedStructure(1, 1, 1, Direction.SOUTH, Map.of(BlockPos.ZERO, panel));
        var tag = (CompoundTag) RecordedStructure.CODEC.encodeStart(NbtOps.INSTANCE, drawing).getOrThrow();
        var palette = tag.getListOrEmpty("palette");
        palette.set(0, StringTag.valueOf("singulo:artificial_sky_panel[lit=false,sky=night]"));
        var restored = RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        helper.assertValueEqual(restored.blocks().get(BlockPos.ZERO), panel, "旧設計図の天井");
        helper.assertValueEqual(panel.getValue(ArtificialSkyPanelBlock.FACING), Direction.DOWN, "既定の向き");
        for (var scene : Map.of("space", Sky.SPACE, "black_hole", Sky.BLACK_HOLE).entrySet()) {
            palette.set(0, StringTag.valueOf("singulo:artificial_sky_panel[facing=down,lit=false,sky=" + scene.getKey() + "]"));
            var sky = RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().blocks().get(BlockPos.ZERO);
            helper.assertValueEqual(sky.getValue(ArtificialSkyPanelBlock.SKY), scene.getValue(), "設計図の宇宙の種類");
        }
        palette.set(0, StringTag.valueOf("singulo:artificial_sky_panel[lit=false]"));
        helper.assertTrue(RecordedStructure.CODEC.parse(NbtOps.INSTANCE, tag).error().isPresent(), "不完全な状態を受理した");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void skySwitchesOnlyAcrossTheSameCeiling(GameTestHelper helper) {
        var panel = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get();
        BlockPos start = new BlockPos(2, 4, 3), corner = start.east().south();
        BlockPos separate = start.north().west();
        for (BlockPos pos : new BlockPos[]{start, start.east(), corner, separate, start.above()}) {
            helper.setBlock(pos, panel);
        }
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        for (Sky next : new Sky[]{Sky.SUNSET, Sky.NIGHT, Sky.SPACE, Sky.BLACK_HOLE, Sky.DAWN}) {
            change(helper, start, player);
            helper.assertValueEqual(helper.getBlockState(start).getValue(ArtificialSkyPanelBlock.SKY), next, "選択した空");
            helper.assertValueEqual(helper.getBlockState(corner).getValue(ArtificialSkyPanelBlock.SKY), next, "曲がった先の空");
            helper.assertValueEqual(helper.getBlockState(separate).getValue(ArtificialSkyPanelBlock.SKY), Sky.DAWN, "斜めの天井");
            helper.assertValueEqual(helper.getBlockState(start.above()).getValue(ArtificialSkyPanelBlock.SKY), Sky.DAWN, "別の階");
        }
        helper.succeed();
    }

    private static void sealedRoom(GameTestHelper helper) {
        for (int x = 0; x <= 4; x++) for (int y = 0; y <= 4; y++) for (int z = 0; z <= 4; z++) {
            helper.setBlock(new BlockPos(x, y, z), x == 0 || y == 0 || z == 0 || x == 4 || y == 4 || z == 4
                    ? Blocks.STONE : Blocks.AIR);
        }
    }

    @GameTest(template = "empty")
    public static void skyLightFollowsDirectionAndPowerEvenAcrossReload(GameTestHelper helper) {
        sealedRoom(helper);
        var level = helper.getLevel();
        BlockPos panel = new BlockPos(2, 4, 2), source = helper.absolutePos(panel), sample = source.below(3);
        var dawn = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState().setValue(ArtificialSkyPanelBlock.LIT, true);
        for (Direction face : Direction.values()) {
            helper.setBlock(panel, dawn.setValue(ArtificialSkyPanelBlock.FACING, face));
            helper.assertValueEqual(level.getLightEmission(source), 13, "どの向きでも朝焼けは発光");
            helper.assertValueEqual(RayleighSky.light(level, sample), face == Direction.DOWN ? 15 : 0, "下向きのときだけ天空光");
        }
        helper.setBlock(panel, dawn.setValue(ArtificialSkyPanelBlock.SKY, Sky.NIGHT));
        helper.assertValueEqual(RayleighSky.light(level, sample), 6, "夜空の明るさ");
        var be = level.getBlockEntity(source);
        be.onChunkUnloaded();
        helper.assertValueEqual(RayleighSky.light(level, sample), 0, "アンロード後の明るさ");
        be.onLoad();
        helper.assertValueEqual(RayleighSky.light(level, sample), 6, "再読み込み後の明るさ");
        helper.setBlock(panel.below(), Blocks.STONE);
        helper.assertValueEqual(RayleighSky.light(level, sample), 0, "不透明なブロックを通り抜けた");
        helper.setBlock(panel.below(), Blocks.GLASS);
        helper.assertValueEqual(RayleighSky.light(level, sample), 6, "ガラスを透過しない");
        helper.setBlock(panel, Blocks.AIR);
        helper.assertValueEqual(RayleighSky.light(level, sample), 0, "撤去後に光が残った");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void disconnectedSavedSkyNeedsFreshPower(GameTestHelper helper) {
        sealedRoom(helper);
        var level = helper.getLevel();
        var registry = level.registryAccess();
        BlockPos panel = new BlockPos(2, 4, 2), source = helper.absolutePos(panel);
        var sunset = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState().setValue(ArtificialSkyPanelBlock.SKY, Sky.SUNSET);
        helper.setBlock(panel, sunset.setValue(ArtificialSkyPanelBlock.LIT, true));
        var be = level.getBlockEntity(source);
        var saved = be.saveWithoutMetadata(registry);
        be.onChunkUnloaded();
        be.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registry, saved));
        be.onLoad();
        helper.assertValueEqual(helper.getBlockState(panel), sunset, "切断したパネルが保存時の電力で点灯した");
        helper.assertValueEqual(RayleighSky.light(level, source.below()), 0, "切断後も日照が残った");
        helper.setBlock(panel.east(), SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        GravityReceiverBlockEntity receiver = helper.getBlockEntity(panel.east(), GravityReceiverBlockEntity.class);
        helper.onEachTick(() -> receiver.energy().receiveLong(20, false));
        helper.succeedWhen(() -> helper.assertValueEqual(RayleighSky.light(level, source.below()), 11, "再給電で夕焼けに戻らない"));
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void projectedTimesControlSkylightAndBothDetectors(GameTestHelper helper) {
        sealedRoom(helper);
        var level = helper.getLevel();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos panel = new BlockPos(2, 4, 2), normal = panel.below(3), inverted = normal.east();
        BlockPos source = helper.absolutePos(panel), sample = source.below(2);
        var dawn = SinguloBlocks.ARTIFICIAL_SKY_PANEL.get().defaultBlockState().setValue(ArtificialSkyPanelBlock.LIT, true);
        helper.setBlock(panel, dawn);
        helper.setBlock(panel.east(), dawn);
        helper.setBlock(normal, Blocks.DAYLIGHT_DETECTOR);
        helper.setBlock(inverted, Blocks.DAYLIGHT_DETECTOR.defaultBlockState().setValue(DaylightDetectorBlock.INVERTED, true));
        record Scene(Sky sky, int emission, int brightness, int power, boolean day) {}
        var sequence = helper.startSequence();
        for (Scene scene : new Scene[]{new Scene(Sky.DAWN, 13, 15, 7, true), new Scene(Sky.SUNSET, 11, 11, 4, false),
                new Scene(Sky.NIGHT, 0, 6, 1, false), new Scene(Sky.SPACE, 0, 4, 0, false),
                new Scene(Sky.BLACK_HOLE, 0, 4, 0, false)}) {
            sequence.thenExecute(() -> {
                helper.assertValueEqual(helper.getBlockState(panel).getValue(ArtificialSkyPanelBlock.SKY), scene.sky(), "天球の切り替え");
                helper.assertValueEqual(level.getLightEmission(source), scene.emission(), "ブロック光");
                helper.assertValueEqual(RayleighSky.light(level, sample), scene.brightness(), "切り替え直後の明るさ");
                helper.assertValueEqual(RayleighSky.isDay(level, sample, !scene.day()), scene.day(), "天球の昼夜");
                helper.assertTrue(level.canSeeSky(sample), "真下の天空光が15に満たない");
            }).thenWaitUntil(() -> {
                helper.assertValueEqual(level.getBrightness(LightLayer.BLOCK, sample), Math.max(0, scene.emission() - 2), "光源から2ブロック先");
                helper.assertValueEqual(level.getRawBrightness(sample, 0), scene.brightness(), "昼の実効照度");
                helper.assertValueEqual(level.getRawBrightness(sample, 11), scene.brightness(), "夜の実効照度");
            }).thenIdle(21).thenWaitUntil(() -> {
                helper.assertValueEqual(helper.getBlockState(normal).getValue(DaylightDetectorBlock.POWER), scene.power(), "日照センサー " + scene.sky());
                helper.assertValueEqual(helper.getBlockState(inverted).getValue(DaylightDetectorBlock.POWER), 15 - scene.brightness(), "反転した日照センサー");
            }).thenExecute(() -> {
                long time = level.getOverworldClockTime();
                change(helper, panel, player);
                helper.assertTrue(level.getOverworldClockTime() == time, "天球が世界の時刻を変更した");
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void artificialSkySharesPowerAndDiffuseSunlight(GameTestHelper helper) {
        BlockPos receiver = new BlockPos(1, 4, 2), sky = receiver.east(), noon = sky.east();
        helper.setBlock(receiver, SinguloBlocks.GRAVITY_PANEL_RECEIVER.get());
        helper.setBlock(sky, SinguloBlocks.ARTIFICIAL_SKY_PANEL.get());
        helper.setBlock(noon, SinguloBlocks.RAYLEIGH_PANEL.get());
        GravityReceiverBlockEntity be = helper.getBlockEntity(receiver, GravityReceiverBlockEntity.class);
        helper.onEachTick(() -> {
            if (!be.isRemoved()) be.energy().receiveLong(40, false);
        });
        helper.runAtTickTime(25, () -> {
            helper.assertValueEqual(be.demand(), 40L, "天井2枚の消費電力");
            helper.assertTrue(helper.getBlockState(sky).getValue(ArtificialSkyPanelBlock.LIT), "人工空が点灯しない");
            helper.assertTrue(helper.getBlockState(noon).getValue(RayleighPanelBlock.LIT), "隣のレイリー散乱パネルに電力が届かない");
            BlockPos below = helper.absolutePos(sky.below());
            helper.assertValueEqual(RayleighSky.light(helper.getLevel(), below), 15, "朝焼けの天空光");
            change(helper, sky, helper.makeMockPlayer(GameType.SURVIVAL));
            helper.assertTrue(helper.getBlockState(sky).getValue(ArtificialSkyPanelBlock.LIT), "空を変えると消灯した");
            helper.assertValueEqual(RayleighSky.light(helper.getLevel(), below), 14, "隣の真昼の拡散光が消えた");
            helper.assertFalse(RayleighSky.isDay(helper.getLevel(), below, true), "横からの光が真上の夕暮れを昼に変えた");
            helper.setBlock(receiver, Blocks.AIR);
            helper.runAfterDelay(2, () -> {
                helper.assertFalse(helper.getBlockState(sky).getValue(ArtificialSkyPanelBlock.LIT), "給電を止めても消灯しない");
                helper.assertValueEqual(helper.getLevel().getLightEmission(below.above()), 0, "停電後のブロック光");
                helper.assertFalse(RayleighSky.sunlit(helper.getLevel(), below), "停電後も天空光が消えない");
                helper.assertValueEqual(helper.getBlockState(sky).getValue(ArtificialSkyPanelBlock.SKY), Sky.SUNSET, "消灯後の空");
                helper.succeed();
            });
        });
    }
}
