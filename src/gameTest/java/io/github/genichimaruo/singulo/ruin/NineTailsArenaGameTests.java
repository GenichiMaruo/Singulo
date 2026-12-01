package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 九尾の力場（円筒）と妨害（0.24.0）。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class NineTailsArenaGameTests {
    private static final String EMPTY = "empty";

    private NineTailsArenaGameTests() {}

    /** 円筒の力場: 壁を越える移動（横・上下）だけを止め、床と壁のブロックを守る。下ろせば守らない。 */
    @GameTest(template = EMPTY)
    public static void cylinderFieldBlocksCrossingAndGuardsWalls(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        Vec3 base = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 4)));
        try {
            ArenaShield.raiseCylinder(owner, h.getLevel(), base, 3, 4);
            Vec3 mid = base.add(0, 1, 0);
            h.assertTrue(ArenaShield.crosses(h.getLevel(), mid, mid.add(4, 0, 0)), "中から横へ出る移動を止めない");
            h.assertTrue(ArenaShield.crosses(h.getLevel(), mid.add(0, 0, -5), mid), "外から入る移動を止めない");
            h.assertTrue(ArenaShield.crosses(h.getLevel(), mid, mid.add(0, 6, 0)), "天井の上へ抜ける移動を止めない");
            h.assertFalse(ArenaShield.crosses(h.getLevel(), mid, mid.add(1.5, 0, 1)), "中での移動まで止める");
            BlockPos floor = BlockPos.containing(base).below();
            BlockPos wall = BlockPos.containing(base.add(3, 2, 0));
            BlockPos room = BlockPos.containing(base.add(1, 1, 0));
            BlockPos far = BlockPos.containing(base.add(7, 1, 0));
            h.assertTrue(ArenaShield.protectedFloor(h.getLevel(), floor), "床が守られていない");
            h.assertTrue(ArenaShield.protectedFloor(h.getLevel(), wall), "壁が守られていない");
            h.assertFalse(ArenaShield.protectedFloor(h.getLevel(), room), "部屋の中のブロックまで守っている");
            h.assertFalse(ArenaShield.protectedFloor(h.getLevel(), far), "壁の外の遠くまで守っている");
            ArenaShield.lower(owner);
            h.assertFalse(ArenaShield.protectedFloor(h.getLevel(), wall), "下ろしても壁が守られたまま");
        } finally {
            ArenaShield.lower(owner);
        }
        h.succeed();
    }

    /**
     * 円筒の力場の床: 張ると床の欠け（空気・水）をホログラムの床で埋め、張っている間に欠けてもすぐ埋め直す。
     * 床の下へ降りた中の人は床の上へ戻す。解くと（読み込み直したあとでも）もとあったものに戻す。
     */
    @GameTest(template = EMPTY)
    public static void cylinderFieldPatchesTheFloorAndLiftsDiggers(GameTestHelper h) {
        var level = h.getLevel();
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boss.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1))), 0, 0);
        for (int x = 2; x <= 6; x++) {
            for (int z = 2; z <= 6; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        BlockPos hole = new BlockPos(5, 1, 4), pool = new BlockPos(3, 1, 4), dug = new BlockPos(4, 1, 5);
        h.setBlock(hole, Blocks.AIR);
        h.setBlock(pool, Blocks.WATER);
        Vec3 base = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4)));
        ServerPlayer player = NineTailsGameTests.rayPlayer(h, base.add(1, 0, 0), GameType.SURVIVAL);
        ArenaHold hold = new ArenaHold(boss);
        try {
            hold.raise(level, base, 2.5, 4);
            h.assertBlockPresent(SinguloBlocks.ARENA_HOLOGRAM.get(), hole);
            h.assertBlockPresent(SinguloBlocks.ARENA_HOLOGRAM.get(), pool);
            h.assertBlockPresent(Blocks.STONE, new BlockPos(4, 1, 3));

            h.setBlock(dug, Blocks.AIR);                         // 床が欠けた（爆弾の穴など）
            player.teleportTo(base.x + 1, base.y - 1.2, base.z); // 床の下へ降りた
            hold.hold(level);
            h.assertBlockPresent(SinguloBlocks.ARENA_HOLOGRAM.get(), dug);
            h.assertTrue(player.getY() >= base.y - 0.01, "床の下から戻さない: " + (player.getY() - base.y));

            CompoundTag tag = new CompoundTag();
            hold.save(tag);
            tag.getCompoundOrEmpty("arena").getListOrEmpty("insiders").add(new IntArrayTag(new int[]{1, 2}));
            ArenaHold reloaded = new ArenaHold(boss);
            reloaded.load(tag);
            reloaded.lower();
            h.assertBlockPresent(Blocks.AIR, hole);
            h.assertBlockPresent(Blocks.AIR, dug);
            h.assertTrue(h.getBlockState(pool).is(Blocks.WATER), "水に戻らない");
        } finally {
            hold.lower();
            ArenaShield.lower(boss.getUUID());
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void arenaReloadRejectsInvalidGeometry(GameTestHelper h) {
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        BlockPos room = h.absolutePos(new BlockPos(4, 2, 4));
        boss.snapTo(Vec3.atBottomCenterOf(room), 0, 0);
        ArenaHold arena = new ArenaHold(boss);
        CompoundTag tag = new CompoundTag(), field = new CompoundTag();
        field.putDouble("x", boss.getX());
        field.putDouble("y", boss.getY());
        field.putDouble("z", boss.getZ());
        field.putDouble("height", 4);
        field.putDouble("radius", NineTails.FIELD_RADIUS + 1);
        tag.put("arena", field);
        arena.load(tag);
        h.assertFalse(arena.up(), "部屋より広い力場を復元した");
        field.putDouble("radius", 3);
        field.putDouble("height", -1);
        arena.load(tag);
        h.assertFalse(arena.up(), "高さが負の力場を復元した");
        field.putDouble("height", 4);
        field.remove("z");
        arena.load(tag);
        h.assertFalse(arena.up(), "座標が欠けた力場を復元した");

        tag.put("home", io.github.genichimaruo.singulo.compat.NbtCompat.writeBlockPos(room.east(80)));
        tag.putDouble("anchor_x", boss.getX() + 80);
        tag.putDouble("anchor_y", boss.getY());
        tag.putDouble("anchor_z", boss.getZ());
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(boss, tag);
        h.assertTrue(boss.home() == null && boss.center().equals(boss.position()), "部屋の外の保存座標を使った");
        h.succeed();
    }

    /**
     * 妨害: 止まった護衛は動かず、傷つかず、ほかのモブの敵にならない（狙っていたモブは狙いを外す）。
     * 止めたボスがいなくなると、自分で動き出す。
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void jammedGuardIsFrozenSafeAndResumesWithoutTheBoss(GameTestHelper h) {
        NineTails boss = SinguloEntities.NINE_TAILS.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        boss.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 1, 1))), 0, 0);
        h.getLevel().addFreshEntity(boss);
        boss.skipEmerging();
        boss.setNoAi(true);
        RuinAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        guard.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5))), 0, 0);
        h.getLevel().addFreshEntity(guard);
        guard.makeGuard(UUID.randomUUID(), h.absolutePos(new BlockPos(7, 1, 7)), RuinAndroid.MODE_FOLLOW, 0);
        guard.skipPrinting(RuinAndroid.PRINT_TICKS);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 6));
        h.runAfterDelay(5, () -> {
            zombie.setTarget(guard);
            AndroidJam.jam(h.getLevel(), guard, boss);
            h.assertTrue(guard.jammed(), "止まらない");
            h.assertTrue(zombie.getTarget() == null, "止めたアンドロイドを狙ったまま");
            h.assertFalse(TargetingConditions.forCombat().test(h.getLevel(), zombie, guard), "止まったアンドロイドが敵として狙える");
            float before = guard.getHealth();
            guard.hurt(h.getLevel().damageSources().mobAttack(zombie), 6);
            h.assertTrue(guard.getHealth() == before, "止まっている間に傷ついた");
        });
        Vec3[] at = new Vec3[1];
        h.runAfterDelay(10, () -> at[0] = guard.position());
        h.runAfterDelay(40, () -> {
            h.assertTrue(guard.jammed() && guard.position().distanceTo(at[0]) < 0.05, "止まっている間に動いた");
            h.assertTrue(guard.getTarget() == null, "止まっている間に狙いを付けた");
            boss.discard();                                // ボスがいなくなった（戻った・倒された）
        });
        h.runAfterDelay(140, () -> {
            h.assertFalse(guard.jammed(), "ボスがいなくなっても止まったまま");
            h.assertTrue(TargetingConditions.forCombat().test(h.getLevel(), zombie, guard), "動き出しても敵として狙えない");
            guard.discard();
            zombie.discard();
            h.succeed();
        });
    }

    /** 止めたまま保存しても、読み込み直したときに止めたボスの UUID ごと戻る。 */
    @GameTest(template = EMPTY)
    public static void jammedGuardSavesItsJammer(GameTestHelper h) {
        RuinAndroid guard = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        guard.snapTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 3))), 0, 0);
        UUID source = UUID.randomUUID();
        guard.jam(source);
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        io.github.genichimaruo.singulo.test.harness.TestNbt.save(guard, tag);
        RuinAndroid copy = SinguloEntities.BLADE_ANDROID.get().create(h.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(copy, tag);
        h.assertTrue(copy.jammed() && source.equals(copy.jammedBy()), "読み込み直すと妨害が外れた");
        h.succeed();
    }
}
