package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.ServerConfig;
import io.github.genichimaruo.singulo.item.FacilityImprinterItem;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 施設転写機（0.27.0）: 生まれなかった遺構を一度だけ生む。テストの世界には本来の配置がないので、小さな部屋で始まりを作って確かめる。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class RuinSeedingGameTests {
    private RuinSeedingGameTests() {}

    /** テストの上の空に、小さな部屋（7×7×7）1つを始まりにした研究棟の所を作る。 */
    private static RuinSeeding.Site smallSite(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var manager = level.getStructureManager();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(Singulo.id("research_building"));
        var template = manager.get(Singulo.id("lab/annex_storage")).orElseThrow();
        var settings = new StructurePlaceSettings().setRotation(Rotation.NONE);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).above(130);
        var element = StructurePoolElement.single(Singulo.id("lab/annex_storage").toString()).apply(StructureTemplatePool.Projection.RIGID);
        var piece = new PoolElementStructurePiece(manager, element, origin, 0, Rotation.NONE,
                template.getBoundingBox(settings, origin), LiquidSettings.APPLY_WATERLOGGING);
        var start = new StructureStart(structure, new ChunkPos(origin), 0, new PiecesContainer(List.of(piece)));
        BoundingBox b = start.getBoundingBox();
        for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++)
            for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) level.getChunk(x, z);
        var site = new RuinSeeding.Site("research_building", structure, start, origin);
        RuinSeeding.get(level).forget(site.ruin(), site.chunk());
        return site;
    }

    @GameTest(template = "empty", batch = "ruin_seeding", timeoutTicks = 200)
    public static void imprinterWarnsThenCreatesTheFacilityOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var site = smallSite(helper);
        BoundingBox b = site.bounds();
        // 範囲（b）は地形の調整の分だけ部屋より広い。部屋の床に置く。
        BoundingBox room = site.start().getPieces().getFirst().getBoundingBox();
        helper.assertTrue(b.isInside(room.getCenter()) && b.getXSpan() >= room.getXSpan(), "Area does not cover the room");
        BlockPos inside = new BlockPos(room.minX() + 1, room.minY(), room.minZ() + 1);
        level.setBlock(inside, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(RuinSeeding.ready(level, site) && RuinSeeding.lacksStartLoaded(level, site), "Fixture site is not ready");

        var item = (FacilityImprinterItem) SinguloItems.FACILITY_IMPRINTERS.getFirst().get();
        var player = TestScope.loggedInPlayer(helper, "imprint-tester");
        player.setGameMode(GameType.SURVIVAL);
        var held = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        var other = TestScope.loggedInPlayer(helper, "imprint-bystander");
        var policy = ServerConfig.MULTIPLAYER_ACCESS;
        var oldPolicy = policy.get();
        try {
            policy.set("admins_only");
            item.imprint(level, player, held, site, inside);
            player.setShiftKeyDown(true);
            item.imprint(level, player, held, site, inside);
            helper.assertTrue(level.getBlockState(inside).is(Blocks.OBSIDIAN) && held.getCount() == 1,
                    "Unprivileged player created a facility");

            policy.set("everyone");
            player.setShiftKeyDown(false);
            item.imprint(level, player, held, site, inside);           // 警告
            item.imprint(level, player, held, site, inside);           // スニークしていない: もう一度警告
            helper.assertTrue(level.getBlockState(inside).is(Blocks.OBSIDIAN) && held.getCount() == 1,
                    "Unconfirmed use overwrote the area");

            other.teleportTo(b.getCenter().getX() + 0.5, b.getCenter().getY(), b.getCenter().getZ() + 0.5);
            player.setShiftKeyDown(true);
            item.imprint(level, player, held, site, inside);
            helper.assertTrue(level.getBlockState(inside).is(Blocks.OBSIDIAN) && held.getCount() == 1,
                    "Created the facility on top of another player");
            other.teleportTo(b.getCenter().getX() + 0.5, b.minY() - 40, b.getCenter().getZ() + 0.5);

            // 断られたら確認は消える: 警告から始め直す
            item.imprint(level, player, held, site, inside);
            helper.assertTrue(level.getBlockState(inside).is(Blocks.OBSIDIAN), "Refusal kept a stale confirmation");
            item.imprint(level, player, held, site, inside);
        } finally {
            policy.set(oldPolicy);
        }
        helper.assertTrue(held.isEmpty() && !level.getBlockState(inside).is(Blocks.OBSIDIAN),
                "Confirmed imprint failed: item=" + held.getCount() + ", block=" + level.getBlockState(inside));
        var chunk = level.getChunk(site.chunk().x, site.chunk().z);
        helper.assertTrue(chunk.getStartForStructure(site.structure()) == site.start(), "Start not registered at its chunk");
        helper.assertTrue(level.structureManager().getStructureWithPieceAt(inside, site.structure()).isValid(),
                "Created facility cannot be found through structure references");
        helper.assertTrue(RuinSeeding.get(level).used(site.ruin(), site.chunk()), "Site not recorded as used");

        level.setBlock(inside, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_CLIENTS);
        var again = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, again);
        helper.assertTrue(!RuinSeeding.place(level, site), "Placed twice at the same site");
        item.imprint(level, player, again, site, inside);
        item.imprint(level, player, again, site, inside);
        helper.assertTrue(again.getCount() == 1 && level.getBlockState(inside).is(Blocks.OBSIDIAN),
                "Second imprint at a used site consumed the item or overwrote the area");
        RuinSeeding.get(level).forget(site.ruin(), site.chunk());
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ruin_seeding", timeoutTicks = 100)
    public static void usedSitesSurviveSaveAndLoad(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var data = new RuinSeeding();
        ChunkPos a = new ChunkPos(-31, 77), b = new ChunkPos(12, -4);
        helper.assertTrue(data.markUsed("hangar", a) && data.markUsed("hangar", b) && data.markUsed("final_lab", a)
                && !data.markUsed("hangar", a), "Duplicate use not refused");
        var loaded = RuinSeeding.load(data.save(new CompoundTag(), registries), registries);
        helper.assertTrue(loaded.used("hangar", a) && loaded.used("hangar", b) && loaded.used("final_lab", a)
                && !loaded.used("final_lab", b) && !loaded.used("android_lab", a), "Used sites lost on reload");
        loaded.forget("hangar", a);
        helper.assertTrue(!loaded.used("hangar", a) && loaded.used("hangar", b), "Forget removed the wrong site");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ruin_seeding", timeoutTicks = 100)
    public static void onlyGeneratedChunksWithoutTheStartAreMissing(GameTestHelper helper) {
        var id = Singulo.id("hangar");
        helper.assertTrue(!RuinSeeding.lacksStart(null, id), "A chunk that was never generated counts as missing");
        var empty = new CompoundTag();
        empty.putString("Status", "minecraft:empty");
        helper.assertTrue(!RuinSeeding.lacksStart(empty, id), "A chunk before structure starts counts as missing");
        var full = new CompoundTag();
        full.putString("Status", "minecraft:full");
        helper.assertTrue(RuinSeeding.lacksStart(full, id), "A generated chunk without the start is not missing");
        var starts = new CompoundTag();
        starts.put(id.toString(), new CompoundTag());
        var structures = new CompoundTag();
        structures.put("starts", starts);
        full.put("structures", structures);
        helper.assertTrue(!RuinSeeding.lacksStart(full, id), "A chunk with the start counts as missing");
        helper.assertTrue(RuinSeeding.lacksStart(full, Singulo.id("final_lab")), "Another facility's start hid the missing one");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "ruin_seeding", timeoutTicks = 100)
    public static void eachStageCoversItsFacilitiesAndCyclesThem(GameTestHelper helper) {
        helper.assertTrue(FacilityImprinterItem.targets(2).equals(List.of("research_building"))
                && FacilityImprinterItem.targets(3).equals(List.of("research_building", "culture_facility", "android_lab"))
                && FacilityImprinterItem.targets(4).size() == 5 && FacilityImprinterItem.targets(5).size() == 6
                && FacilityImprinterItem.targets(5).getLast().equals("sunken_reactor"), "Stage coverage changed");
        for (int i = 0; i < SinguloItems.FACILITY_IMPRINTERS.size(); i++) {
            var item = (FacilityImprinterItem) SinguloItems.FACILITY_IMPRINTERS.get(i).get();
            helper.assertTrue(item.tier() == i + 2, "Imprinter " + i + " has stage " + item.tier());
        }
        var item = (FacilityImprinterItem) SinguloItems.FACILITY_IMPRINTERS.get(1).get();
        var player = TestScope.loggedInPlayer(helper, "imprint-picker");
        var held = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.setShiftKeyDown(true);
        helper.assertTrue(item.targetId(held).equals("research_building"), "Default target is not the first facility");
        item.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(item.targetId(held).equals("culture_facility"), "Sneak-use did not pick the next facility");
        item.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        item.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        helper.assertTrue(item.targetId(held).equals("research_building"), "Choice did not wrap around");

        var points = RuinSeeding.samplePoints(new BoundingBox(0, 10, 0, 20, 30, 6));
        helper.assertTrue(points.size() == 4 * 2 * 3 && points.contains(new BlockPos(20, 30, 6)) && points.contains(new BlockPos(8, 20, 0)),
                "Protection samples miss the edges: " + points);
        helper.succeed();
    }
}
