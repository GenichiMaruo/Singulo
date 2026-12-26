package io.github.genichimaruo.singulo.raid;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 高い所に置いた誘引ビーコン（1.0.0-rc2）: 降下足場、取り残された部隊の引き上げ、真下からの登り、ドローンの高度。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RaidHighGroundGameTests {
    private static final String WIDE = "crater", LARGE = "large", BATCH = "raid_high_ground";
    /** 広い試験場の、床からビーコンまでの高さ。階段で登れる12ブロックを超える。 */
    private static final BlockPos HIGH = new BlockPos(5, 15, 8);

    private RaidHighGroundGameTests() {}

    /** 床を敷き、宙に浮いたビーコンを置いて、波の来ない防衛戦を始める。 */
    private static LureBeaconBlockEntity arena(GameTestHelper h, int width, int height, BlockPos at) {
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                for (int y = 1; y < height; y++) {
                    var p = new BlockPos(x, y, z);
                    if (!h.getBlockState(p).isAir()) h.setBlock(p, Blocks.AIR);
                }
            }
        }
        h.setBlock(at, SinguloBlocks.LURE_BEACON.get());
        var be = (LureBeaconBlockEntity) io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, at);
        var level = h.getLevel();
        while (be.zoneRadius() != LureBeaconBlockEntity.ZONE_MIN) be.setZoneRadius(LureBeaconBlockEntity.ZONE_MIN);
        be.start(level, 2);
        var saved = be.saveWithoutMetadata(level.registryAccess());
        saved.putInt("wave", 1);
        saved.putLong("next_wave_at", level.getGameTime() + 1_000_000);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, level.registryAccess());
        return be;
    }

    private static <T extends RuinAndroid> T troop(GameTestHelper h, LureBeaconBlockEntity be, EntityType<T> type, Vec3 at) {
        T a = type.create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        a.snapTo(h.absoluteVec(at));
        h.getLevel().addFreshEntity(a);
        be.adoptForTest(h.getLevel(), a);
        return a;
    }

    /**
     * 地上から登れない高さのビーコンには、同じ高さの足場が区画の外に出る。予告の間に床を壊されても、部隊は落ちずに降り立ち、
     * 架橋係が橋を架けてビーコンを叩く。足場は防衛戦が終わると消える。
     */
    @GameTest(template = WIDE, skyAccess = true, batch = BATCH, timeoutTicks = 1400)
    public static void highBeaconIsStormedFromAHologramPad(GameTestHelper h) {
        var be = arena(h, 37, 20, HIGH);
        var level = h.getLevel();
        be.setDropBandForTest(22, 25);
        be.reinforce(level, -60, 3);
        int y = be.getBlockPos().getY();
        var pad = List.copyOf(be.holograms());
        h.assertTrue(pad.size() == 49 && pad.stream().allMatch(p -> p.getY() == y - 1), "ビーコンの高さに降下足場が出ない: " + pad.size());
        double reach = be.zoneRadius();
        h.assertTrue(pad.stream().allMatch(p -> p.distSqr(be.getBlockPos()) > reach * reach), "降下足場が、壊せる区画の内側に出た");
        var registries = level.registryAccess();
        var saved = be.saveWithoutMetadata(registries);
        var drops = saved.getListOrEmpty("pending");
        h.assertTrue(drops.size() == 3 && drops.getCompoundOrEmpty(0).getIntOr("role", 0) == RaidWaves.ROLE_BUILDER, "足場に架橋係が降りない: " + drops);
        // 読み込み直しても、足場へ降りる部隊のまま
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, saved, registries);
        be.setDropBandForTest(22, 25);
        be.reinforce(level, -60, 1);
        h.assertTrue(be.holograms().size() == 49, "同じ方向の足場を使い回さない: " + be.holograms().size());
        for (var p : pad) level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        h.runAfterDelay(LureBeaconBlockEntity.WARN_TICKS + 60, () -> {
            h.assertTrue(be.pendingDrops() == 0 && be.raiders().size() == 4, "部隊が降りてこない: " + be.raiders().size());
        });
        h.succeedWhen(() -> {
            h.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "高所のビーコンへ届かない（足場 " + be.holograms().size() + "）");
            var placed = List.copyOf(be.holograms());
            be.finish(level, true);
            h.assertTrue(placed.stream().allMatch(p -> level.getBlockState(p).isAir()), "防衛戦が終わっても足場が残る");
        });
    }

    /** 登れる高さのビーコンには足場を出さず、これまでどおり地上へ降りる。 */
    @GameTest(template = WIDE, skyAccess = true, batch = BATCH)
    public static void reachableBeaconKeepsGroundLandings(GameTestHelper h) {
        var be = arena(h, 37, 20, HIGH.atY(1 + RaidBridgeGoal.MAX_RAMP));
        be.setDropBandForTest(22, 25);
        be.reinforce(h.getLevel(), -60, 3);
        var drops = be.saveWithoutMetadata(h.getLevel().registryAccess()).getListOrEmpty("pending");
        double ground = h.absolutePos(new BlockPos(0, 1, 0)).getY();
        h.assertTrue(be.holograms().isEmpty() && drops.size() == 3 && drops.getCompoundOrEmpty(0).getDoubleOr("y", 0.0D) == ground
                && drops.getCompoundOrEmpty(0).getIntOr("role", 0) == RaidWaves.ROLE_NORMAL, "登れる高さなのに足場を出した: " + drops);
        be.finish(h.getLevel(), true);
        h.succeed();
    }

    /** はるか下で止まった部隊は引き上げて枠を空ける。持ち去った物は報酬の枠へ戻り、撃破には数えない。指揮官は改めて降りてくる。 */
    @GameTest(template = WIDE, skyAccess = true, batch = BATCH + "_stranded", timeoutTicks = 1100)
    public static void strandedTroopsFreeTheirSlots(GameTestHelper h) {
        var be = arena(h, 37, 20, HIGH);
        var level = h.getLevel();
        be.setDropBandForTest(22, 25);
        var grunt = troop(h, be, SinguloEntities.BLADE_ANDROID.get(), new Vec3(5.5, 1, 10.5));
        grunt.raidLoot().add(new ItemStack(Items.DIAMOND, 3));
        be.rememberSource(grunt);
        var commander = troop(h, be, SinguloEntities.SABER_ANDROID.get(), new Vec3(8.5, 1, 8.5));
        commander.joinRaid(GlobalPos.of(level.dimension(), be.getBlockPos()), be.session(), 1, true);
        // 歩いたり増援を呼んだりさせず、引き上げの決まりだけを見る
        grunt.setNoAi(true);
        commander.setNoAi(true);
        h.runAfterDelay(LureBeaconBlockEntity.STRANDED_BELOW - 100, () ->
                h.assertTrue(grunt.isAlive() && !grunt.isRemoved() && !commander.isRemoved(), "待たずに引き上げた"));
        h.succeedWhen(() -> {
            h.assertTrue(grunt.isRemoved() && commander.isRemoved(), "取り残された部隊が枠を埋めたまま");
            var drops = be.saveWithoutMetadata(level.registryAccess()).getListOrEmpty("pending");
            h.assertTrue(be.raiders().isEmpty() && drops.size() == 1 && drops.getCompoundOrEmpty(0).getIntOr("role", 0) == RaidWaves.ROLE_COMMANDER
                    && drops.getCompoundOrEmpty(0).getStringOr("kind", "").equals("saber"), "指揮官だけが降り直すはず: " + drops);
            int diamonds = 0;
            for (int i = 0; i < LureBeaconBlockEntity.REWARD_SLOTS; i++) {
                if (be.rewards().getStackInSlot(i).is(Items.DIAMOND)) diamonds += be.rewards().getStackInSlot(i).getCount();
            }
            h.assertTrue(diamonds == 3, "持ち去った物が一度だけ戻らない: " + diamonds);
            h.assertTrue(be.choices() == 0, "引き上げを指揮官の撃破に数えた");
            be.finish(level, true);
        });
    }

    /** 登れる高さの下で足止めされている部隊は、守りの成果なので引き上げない。 */
    @GameTest(template = LARGE, batch = BATCH + "_held", timeoutTicks = 1000)
    public static void heldTroopsStayInOrdinaryDefenses(GameTestHelper h) {
        var be = arena(h, 9, 10, new BlockPos(4, 7, 4));
        var grunt = troop(h, be, SinguloEntities.BLADE_ANDROID.get(), new Vec3(4.5, 1, 6.5));
        h.runAfterDelay(LureBeaconBlockEntity.STRANDED_BELOW + 250, () -> {
            h.assertTrue(!grunt.isRemoved() && be.raiders().contains(grunt.getUUID()), "ふつうの高さの防衛戦で部隊を引き上げた");
            be.finish(h.getLevel(), true);
            h.succeed();
        });
    }

    /** 架橋係は、ビーコンの真下に来ても足もとに足場を積んで登る。 */
    @GameTest(template = LARGE, batch = BATCH, timeoutTicks = 800)
    public static void builderPillarsUpBelowTheBeacon(GameTestHelper h) {
        climb(h, false);
    }

    /** 真下から登って床につかえたら、床を壊して上がる。 */
    @GameTest(template = LARGE, batch = BATCH, timeoutTicks = 1200)
    public static void builderBreaksTheFloorAboveIt(GameTestHelper h) {
        climb(h, true);
    }

    private static void climb(GameTestHelper h, boolean platform) {
        BlockPos top = new BlockPos(4, 9, 4);
        var be = arena(h, 9, 11, top);
        if (platform) {
            for (var p : BlockPos.betweenClosed(top.offset(-3, -1, -3), top.offset(3, -1, 3))) h.setBlock(p.immutable(), Blocks.STONE);
        }
        var builder = troop(h, be, SinguloEntities.BIT_ANDROID.get(), new Vec3(4.5, 1, 4.5));
        builder.setRaidBuilder(true);
        h.succeedWhen(() -> {
            h.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "真下からビーコンへ届かない: 高さ "
                    + (builder.getY() - h.absolutePos(BlockPos.ZERO).getY()) + "、足場 " + be.holograms().size());
            be.finish(h.getLevel(), true);
        });
    }

    /** 狩り手のドローンは、地上から離れた高いビーコンまで上がって撃つ。 */
    @GameTest(template = WIDE, skyAccess = true, batch = BATCH + "_drone", timeoutTicks = 700)
    public static void hunterDronesClimbToAHighBeacon(GameTestHelper h) {
        var be = arena(h, 37, 20, HIGH);
        var drone = SinguloEntities.SECURITY_DRONE.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        drone.snapTo(h.absoluteVec(new Vec3(12.5, 3, 12.5)));
        h.getLevel().addFreshEntity(drone);
        be.adoptForTest(h.getLevel(), drone);
        drone.setRaidRole(false);
        h.succeedWhen(() -> {
            h.assertTrue(be.integrity() < LureBeaconBlockEntity.MAX_INTEGRITY, "ドローンが高所のビーコンへ上がれない: "
                    + (drone.getY() - be.getBlockPos().getY()));
            be.finish(h.getLevel(), true);
        });
    }

    /** ホログラムの足場の上では、同じ部隊どうしが押し合って落ちない。地面の上ではこれまでどおり押し合う。 */
    @GameTest(template = LARGE, batch = BATCH)
    public static void raidersDoNotShoveEachOtherOffScaffolds(GameTestHelper h) {
        var be = arena(h, 9, 10, new BlockPos(4, 7, 4));
        for (int x = 5; x <= 7; x++) h.setBlock(new BlockPos(x, 0, 2), SinguloBlocks.RAID_HOLOGRAM.get());
        for (boolean hologram : new boolean[]{true, false}) {
            double x = hologram ? 6.5 : 2.5;
            var a = troop(h, be, SinguloEntities.BLADE_ANDROID.get(), new Vec3(x, 1, 2.5));
            var b = troop(h, be, SinguloEntities.BLADE_ANDROID.get(), new Vec3(x + 0.3, 1, 2.5));
            a.setOnGround(true);
            b.setOnGround(true);
            a.setDeltaMovement(Vec3.ZERO);
            a.push(b);
            h.assertTrue((a.getDeltaMovement().horizontalDistanceSqr() == 0) == hologram, "押し合いの扱いが違う: 足場=" + hologram);
        }
        be.finish(h.getLevel(), true);
        h.succeed();
    }
}
