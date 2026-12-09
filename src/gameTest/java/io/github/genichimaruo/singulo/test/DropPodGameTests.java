package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.Program;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodPiece;
import io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/**
 * 小規模地表イベント遺構（軌道落下ポッド／墜落衛星、0.26.0 Phase 6）の検証。
 * 両バリアントの配置・NBT 保存復元・保管庫の中身（構文エラーなしのサンプルプログラムカード・防衛試作品断片・記録）を確認する。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class DropPodGameTests {
    private DropPodGameTests() {}

    // 墜落跡は中心から6ブロック広がるので、8ブロックの empty ではなく 15ブロックの huge で組む（隣の試験の場所へはみ出さない）
    @GameTest(template = "huge")
    public static void dropPodBuildsBothVariantsWithCache(GameTestHelper h) {
        var level = h.getLevel();
        for (int v = 0; v < 2; v++) {
            BlockPos rel = new BlockPos(7, 3, 7);
            BlockPos abs = h.absolutePos(rel);
            // 地面を用意
            for (int dx = -6; dx <= 6; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    level.setBlock(abs.offset(dx, -1, dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    level.setBlock(abs.offset(dx, -2, dz), Blocks.DIRT.defaultBlockState(), 2);
                }
            }
            long seed = v == 0 ? 100L : 101L;
            OrbitalDropPodPiece piece = new OrbitalDropPodPiece(abs, seed);
            h.assertTrue(piece.variant() == v, "Expected variant " + v + ", got " + piece.variant());

            // NBT 保存・復元の確認
            var ctx = StructurePieceSerializationContext.fromLevel(level);
            CompoundTag saved = piece.createTag(ctx);
            OrbitalDropPodPiece loaded = new OrbitalDropPodPiece(ctx, saved);
            h.assertTrue(loaded.center().equals(abs) && loaded.variant() == v, "Drop pod piece did not round-trip NBT");

            BoundingBox box = new BoundingBox(abs.getX() - 6, abs.getY() - 3, abs.getZ() - 6,
                    abs.getX() + 6, abs.getY() + 6, abs.getZ() + 6);
            piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(),
                    RandomSource.create(seed), box, net.minecraft.world.level.ChunkPos.containing(abs), abs);

            h.assertTrue(level.getBlockState(abs).is(SinguloBlocks.RUIN_CACHE.get()),
                    "Drop pod variant " + v + " did not place ruin_cache at center");
            h.assertTrue(level.getBlockEntity(abs) instanceof RuinCacheBlockEntity cache
                    && OrbitalDropPodPiece.RUIN_ID.equals(cache.ruin())
                    && !cache.isSealed(),
                    "Drop pod cache missing ruin id or unexpectedly sealed");
            // 保管庫は横のどこか1面が開いていて、壊さずに開ける
            boolean open = false;
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                open |= level.getBlockState(abs.relative(d)).isAir();
            }
            h.assertTrue(open, "Drop pod variant " + v + " walls the cache in on every side");
            // 非常灯が上部にある
            BlockPos lampPos = v == 0 ? abs.above(3) : abs.above(2);
            h.assertTrue(level.getBlockState(lampPos).is(SinguloBlocks.RUIN_LAMP_AMBER.get()),
                    "Drop pod variant " + v + " missing amber warning lamp");
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dropPodLootContainsValidSampleProgramAndDefenseParts(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos abs = h.absolutePos(new BlockPos(2, 2, 2));
        Set<Item> defenseParts = Set.of(
                BuiltInRegistries.ITEM.getValue(Singulo.id("particle_focus_lens")),
                BuiltInRegistries.ITEM.getValue(Singulo.id("gravity_well_core")),
                BuiltInRegistries.ITEM.getValue(Singulo.id("regenerative_plating")),
                BuiltInRegistries.ITEM.getValue(Singulo.id("jamming_signal_core")),
                BuiltInRegistries.ITEM.getValue(Singulo.id("tactical_composite"))
        );
        Item crystalMemory = BuiltInRegistries.ITEM.getValue(Singulo.id("crystal_memory"));
        int cardsSeen = 0, recordsSeen = 0, defenseSeen = 0;
        for (int i = 0; i < 24; i++) {
            List<ItemStack> loot = RuinCacheBlockEntity.rollLoot(level, OrbitalDropPodPiece.RUIN_ID, abs);
            boolean hasCard = false, hasRecord = false, hasDefense = false;
            for (ItemStack stack : loot) {
                if (ProgramCardItem.isCard(stack) && !ProgramCardItem.source(stack).isBlank()) {
                    String src = ProgramCardItem.source(stack);
                    h.assertTrue(!ProgramCardItem.title(src).isEmpty(), "Sample program card missing # title");
                    h.assertTrue(Program.check(src) == null, "Sample program has syntax/check error: " + Program.check(src));
                    h.assertTrue(Program.compile(src) != null, "Sample program failed to compile");
                    hasCard = true;
                    cardsSeen++;
                } else if (stack.is(crystalMemory)) {
                    hasRecord = true;
                    recordsSeen++;
                } else if (defenseParts.contains(stack.getItem())) {
                    hasDefense = true;
                    defenseSeen++;
                }
            }
            h.assertTrue(hasCard, "Roll " + i + " missing sample program card");
            h.assertTrue(hasRecord, "Roll " + i + " missing crystal memory");
            h.assertTrue(hasDefense, "Roll " + i + " missing defense prototype material");
        }
        h.assertTrue(cardsSeen >= 24 && recordsSeen >= 24 && defenseSeen >= 24, "Unexpected loot counts");

        // RuinCacheBlockEntity 経由で初回補充され、プレイヤー設置の保管庫には補充されない
        h.setBlock(new BlockPos(2, 2, 2), SinguloBlocks.RUIN_CACHE.get());
        RuinCacheBlockEntity cache = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(2, 2, 2));
        cache.setRuin(OrbitalDropPodPiece.RUIN_ID);
        cache.refillIfDue(level, level.getGameTime());
        h.assertFalse(cache.isEmpty(), "Drop pod cache stayed empty after refill");

        h.setBlock(new BlockPos(4, 2, 2), SinguloBlocks.RUIN_CACHE.get());
        RuinCacheBlockEntity playerCache = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, new BlockPos(4, 2, 2));
        playerCache.setRuin(OrbitalDropPodPiece.RUIN_ID);
        playerCache.markPlacedByPlayer();
        playerCache.refillIfDue(level, level.getGameTime());
        h.assertTrue(playerCache.isEmpty(), "Player-placed cache should not fill");
        h.succeed();
    }
}
