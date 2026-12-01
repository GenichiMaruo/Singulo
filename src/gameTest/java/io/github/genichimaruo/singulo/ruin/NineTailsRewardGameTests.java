package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.item.PortableJammerItem;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 九尾の報酬（0.24.0）: 携帯ジャマー・覚醒の融合核・落とす物。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NineTailsRewardGameTests {
    private static final String EMPTY = "empty";

    private NineTailsRewardGameTests() {}

    private static RuinAndroid android(GameTestHelper h, BlockPos at) {
        RuinAndroid a = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        a.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)), 0, 0);
        h.getLevel().addFreshEntity(a);
        a.skipPrinting(RuinAndroid.PRINT_TICKS);
        return a;
    }

    private static ItemStack chargedJammer() {
        ItemStack stack = new ItemStack(SinguloItems.PORTABLE_JAMMER.get());
        PortableJammerItem.energy(stack).receiveEnergy(PortableJammerItem.CAPACITY, false);
        return stack;
    }

    @GameTest(template = EMPTY)
    public static void portableJammerScalesWithDefendersHomeRuin(GameTestHelper h) {
        var level = h.getLevel();
        var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        var at = new BlockPos(2, 1, 2);
        var home = h.absolutePos(at).above(48);
        var chunk = level.getChunkAt(home);
        var starts = new HashMap<>(chunk.getAllStarts());
        var references = new HashMap<>(chunk.getAllReferences());
        var element = StructurePoolElement.single("singulo:empty").apply(StructureTemplatePool.Projection.RIGID);
        var piece = new PoolElementStructurePiece(level.getStructureManager(), element, home, 0, Rotation.NONE,
                BoundingBox.fromCorners(home, home.above()), LiquidSettings.APPLY_WATERLOGGING);
        var seconds = Map.of("observation_post", 10, "research_building", 8, "culture_facility", 6,
                "android_lab", 6, "final_lab", 4, "hangar", 4, "sunken_reactor", 2);
        try {
            for (var entry : seconds.entrySet()) {
                var structure = registry.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Singulo.id(entry.getKey()))).value();
                var start = new StructureStart(structure, chunk.getPos(), 0, new PiecesContainer(List.of(piece)));
                chunk.setStartForStructure(structure, start);
                chunk.setAllReferences(Map.of(structure, new LongOpenHashSet(new long[]{chunk.getPos().pack()})));

                var original = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                AndroidJam.recordOrigin(level, original, home);
                var android = SinguloEntities.BLADE_ANDROID.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                io.github.genichimaruo.singulo.test.harness.TestNbt.load(android, io.github.genichimaruo.singulo.test.harness.TestNbt.save(original));
                android.snapTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
                level.addFreshEntity(android);
                var drone = h.spawn(SinguloEntities.SECURITY_DRONE.get(), at);
                drone.setHomeTo(home, 16); // Legacy defender with a saved home but no cached stage.
                var factoryUnit = android(h, at);
                factoryUnit.makeFactoryMade(false);
                AndroidJam.jamFor(level, android.position(), 1.5, PortableJammerItem.JAM_TICKS);
                int expected = 20 * entry.getValue();
                h.assertTrue(io.github.genichimaruo.singulo.test.harness.TestNbt.save(android).getIntOr("jam_ticks", 0) == expected, entry.getKey() + " android");
                h.assertTrue(io.github.genichimaruo.singulo.test.harness.TestNbt.save(drone).getIntOr("jam_ticks", 0) == expected, entry.getKey() + " drone");
                h.assertTrue(io.github.genichimaruo.singulo.test.harness.TestNbt.save(factoryUnit).getIntOr("jam_ticks", 0) == 120, "factory unit");
                android.discard();
                drone.discard();
                factoryUnit.discard();
            }
        } finally {
            chunk.setAllReferences(references);
            chunk.setAllStarts(starts);
        }
        h.succeed();
    }

    /**
     * 携帯ジャマー: 遺構のアンドロイドと警備ドローンを10秒止め（ドローンは床へ落ちる）、護衛は止めない。止まっている間も傷つき、
     * 敵として狙える。1回で3分の1の電力を使い、止めるものがいなければ電力を使わない。
     */
    @GameTest(template = EMPTY, timeoutTicks = 320)
    public static void portableJammerStopsRuinEnemiesForTenSeconds(GameTestHelper h) {
        RuinAndroid hostile = android(h, new BlockPos(1, 1, 1));
        RuinAndroid guard = android(h, new BlockPos(6, 1, 6));
        guard.makeGuard(UUID.randomUUID(), h.absolutePos(new BlockPos(7, 1, 7)), RuinAndroid.MODE_FOLLOW, 0);
        guard.setNoAi(true);                               // 止まった敵を護衛が倒してしまわないように（止めるかどうかだけを見る）
        SecurityDrone drone = h.spawn(SinguloEntities.SECURITY_DRONE.get(), new BlockPos(1, 3, 6));
        var player = h.makeMockServerPlayerInLevel();
        player.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 4))));
        player.getAbilities().instabuild = false;
        ItemStack jammer = chargedJammer();
        player.setItemInHand(InteractionHand.MAIN_HAND, jammer);
        double[] droneY = new double[1];
        h.runAfterDelay(5, () -> {
            droneY[0] = drone.getY();
            jammer.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            h.assertTrue(hostile.jammed(), "遺構のアンドロイドが止まらない");
            h.assertTrue(drone.jammed(), "警備ドローンが止まらない");
            h.assertFalse(guard.jammed(), "護衛まで止めた");
            h.assertTrue(PortableJammerItem.usesLeft(jammer) == PortableJammerItem.USES - 1, "1回ぶんの電力を使っていない");
            h.assertTrue(hostile.canBeSeenAsEnemy(), "止まった敵を狙えない");
            float before = hostile.getHealth();
            hostile.hurt(h.getLevel().damageSources().playerAttack(player), 3);
            h.assertTrue(hostile.getHealth() < before, "止まった敵に攻撃が通らない");
        });
        Vec3[] at = new Vec3[1];
        h.runAfterDelay(10, () -> at[0] = hostile.position());
        h.runAfterDelay(60, () -> {
            h.assertTrue(hostile.jammed() && hostile.position().distanceTo(at[0]) < 0.05, "止まっている間に動いた");
            h.assertTrue(hostile.getTarget() == null && drone.getTarget() == null, "止まっている間に狙いを付けた");
            h.assertTrue(drone.getY() < droneY[0] - 0.5, "止まったドローンが落ちない");
        });
        h.runAfterDelay(5 + PortableJammerItem.JAM_TICKS + 5, () -> {
            h.assertFalse(hostile.jammed(), "10秒たっても止まったまま");
            h.assertFalse(drone.jammed(), "10秒たってもドローンが止まったまま");
            hostile.discard();
            drone.discard();
            int left = PortableJammerItem.energy(jammer).getEnergyStored();
            jammer.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            h.assertTrue(PortableJammerItem.energy(jammer).getEnergyStored() == left, "止めるものがいないのに電力を使った");
            guard.discard();
            h.succeed();
        });
    }

    /** 届く範囲は半径の中だけ。携帯ジャマーで止まった時間は、保存して読み込み直しても残る。 */
    @GameTest(template = EMPTY)
    public static void portableJammerReachAndSavedTime(GameTestHelper h) {
        RuinAndroid near = android(h, new BlockPos(1, 1, 1));
        RuinAndroid far = android(h, new BlockPos(6, 1, 6));
        int n = AndroidJam.jamFor(h.getLevel(), Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1))), 3, 100);
        h.assertTrue(n == 1 && near.jammed() && !far.jammed(), "半径の外まで止めた、または中を止めない");
        CompoundTag tag = new CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(near, tag);
        RuinAndroid copy = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(copy, tag);
        h.assertTrue(copy.jammed() && copy.jammedBy() == null, "読み込み直すと携帯ジャマーの妨害が外れた");
        SecurityDrone drone = SinguloEntities.SECURITY_DRONE.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        drone.jamFor(100);
        CompoundTag droneTag = new CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(drone, droneTag);
        SecurityDrone droneCopy = SinguloEntities.SECURITY_DRONE.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(droneCopy, droneTag);
        h.assertTrue(droneCopy.jammed(), "読み込み直すとドローンの妨害が外れた");
        near.discard();
        far.discard();
        h.succeed();
    }

    /** 携帯ジャマーは電力ストレージの充電の枠で充電できる（アイテムの電力の能力を持つ）。 */
    @GameTest(template = EMPTY)
    public static void portableJammerTakesCharge(GameTestHelper h) {
        ItemStack stack = new ItemStack(SinguloItems.PORTABLE_JAMMER.get());
        var energy = io.github.genichimaruo.singulo.energy.EnergyResourceView.of(
                net.neoforged.neoforge.transfer.access.ItemAccess.forStack(stack).getCapability(Capabilities.Energy.ITEM));
        h.assertTrue(energy != null && energy.canReceive(), "電力を受け取れない");
        h.assertTrue(energy.getMaxEnergyStored() == PortableJammerItem.USES * PortableJammerItem.FE_PER_USE, "満タンが3回ぶんでない");
        energy.receiveEnergy(Integer.MAX_VALUE, false);
        h.assertTrue(PortableJammerItem.usesLeft(stack) == PortableJammerItem.USES, "満タンで3回使えない");
        h.succeed();
    }

    /** 機体格納庫の覚醒核は覚醒の融合核。覚醒した九尾は、光砲を早く出す。九尾の落とす物の表がある。 */
    @GameTest(template = EMPTY)
    public static void awakenedNineTailsUsesTheFusionCore(GameTestHelper h) {
        h.assertTrue("awakening_fusion_core".equals(GuardianCoreBlockEntity.awakeningCoreId("hangar")), "格納庫の覚醒核が違う");
        var core = GuardianCoreBlockEntity.awakeningCoreFor(SinguloEntities.NINE_TAILS.get());
        h.assertTrue(core != null && core != Items.AIR, "九尾の覚醒核がない");
        h.assertTrue(GuardianCoreBlockEntity.isAwakeningCore(new ItemStack(core)), "覚醒の融合核を覚醒核と認めない");
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boss.makeAwakened();
        h.assertTrue(boss.awakened() && boss.raysIn() <= Math.round(NineTails.RAY_FIRST * NineTails.RAY_AWAKENED),
                "覚醒しても光砲が早まらない");
        LootTable loot = h.getLevel().getServer().reloadableRegistries().getLootTable(
                ResourceKey.create(Registries.LOOT_TABLE, Singulo.id("entities/nine_tails")));
        h.assertTrue(loot != LootTable.EMPTY, "九尾の落とす物の表がない");
        h.succeed();
    }
}
