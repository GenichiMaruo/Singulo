package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.Singulo;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class ExplorerCompassGameTests {
    private ExplorerCompassGameTests() {}

    @GameTest(template = "empty")
    public static void compassDistinguishesRotatedLegacyAndExpandedRuinStarts(GameTestHelper helper) {
        var level = helper.getLevel();
        var manager = level.getServer().getStructureManager();
        var serialization = StructurePieceSerializationContext.fromLevel(level);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        BlockPos found = origin.above(5);
        var chunk = ChunkPos.containing(origin);

        for (String ruin : List.of("final_lab", "sunken_reactor")) {
            boolean lab = ruin.equals("final_lab");
            var structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, Singulo.id(ruin))).value();
            for (boolean expanded : new boolean[] {false, true}) {
                var templateId = Singulo.id("ruins/" + ruin + (expanded ? "_antechamber" : ""));
                Vec3i size = expanded ? (lab ? new Vec3i(104, 26, 92) : new Vec3i(68, 36, 112))
                        : (lab ? new Vec3i(35, 21, 35) : new Vec3i(47, 36, 56));
                helper.assertTrue(manager.get(templateId).orElseThrow().getSize().equals(size),
                        "Incorrect persisted template dimensions for " + templateId);
                var element = StructurePoolElement.single(templateId.toString()).apply(StructureTemplatePool.Projection.RIGID);
                var rotation = Rotation.CLOCKWISE_90;
                var piece = new PoolElementStructurePiece(manager, element, origin, 0, rotation,
                        element.getBoundingBox(manager, origin, rotation), LiquidSettings.APPLY_WATERLOGGING);
                var start = new StructureStart(structure, chunk, 0, new PiecesContainer(List.of(piece)));
                var restored = StructureStart.loadStaticStart(serialization, start.createTag(serialization, chunk), 0);
                helper.assertTrue(restored != null && restored.isValid(), "Cannot reload " + templateId);
                var savedPiece = (PoolElementStructurePiece) restored.getPieces().getFirst();
                Optional<BlockPos> entrance = ExplorerCompassItem.antechamberEntrance(level, savedPiece, found, ruin);
                BlockPos expected = (lab ? origin.offset(-65, 0, 0) : origin.offset(-82, 0, 48)).atY(found.getY());
                helper.assertTrue(entrance.equals(expanded ? Optional.of(expected) : Optional.empty()),
                        "Wrong compass entrance for " + templateId + ": " + entrance);
            }
        }
        helper.succeed();
    }

    /** 機体格納庫: 型紙は前室つきの大きさで、探索コンパスは崩れた搬入昇降機の立坑の上の端（回したときも）を指す。 */
    @GameTest(template = "empty")
    public static void compassPointsAboveTheHangarFreightShaft(GameTestHelper helper) {
        var level = helper.getLevel();
        var manager = level.getServer().getStructureManager();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        BlockPos found = origin.above(5);
        var templateId = Singulo.id("ruins/hangar_antechamber");
        helper.assertTrue(manager.get(templateId).orElseThrow().getSize().equals(new Vec3i(58, 36, 88)), "機体格納庫の型紙の大きさが違う");
        var element = StructurePoolElement.single(templateId.toString()).apply(StructureTemplatePool.Projection.RIGID);
        var rotation = Rotation.CLOCKWISE_90;
        var piece = new PoolElementStructurePiece(manager, element, origin, 0, rotation,
                element.getBoundingBox(manager, origin, rotation), LiquidSettings.APPLY_WATERLOGGING);
        Optional<BlockPos> entrance = ExplorerCompassItem.antechamberEntrance(level, piece, found, "hangar");
        helper.assertTrue(entrance.equals(Optional.of(origin.offset(-78, 0, 29).atY(found.getY()))), "機体格納庫の入口が違う: " + entrance);
        helper.succeed();
    }

    /**
     * 地下アンドロイド研究所の保管庫でコンパスを調整すると、機体格納庫も探せる（研究所を攻略していなければ調整できず、
     * 2回目は調整済みと出る）。
     */
    @GameTest(template = "empty")
    public static void androidLabCacheTunesTheCompassToTheHangar(GameTestHelper helper) {
        ItemStack compass = new ItemStack(io.github.genichimaruo.singulo.registry.SinguloItems.EXPLORER_COMPASS.get());
        ExplorerCompassItem.upgrade(compass);
        ExplorerCompassItem.upgrade(compass);
        helper.assertFalse(ExplorerCompassItem.targets(compass).contains("hangar"), "調整する前に機体格納庫を探せる");
        BlockPos at = new BlockPos(2, 1, 2);
        helper.setBlock(at, io.github.genichimaruo.singulo.registry.SinguloBlocks.RUIN_CACHE.get());
        var cache = helper.getBlockEntity(at, io.github.genichimaruo.singulo.ruin.RuinCacheBlockEntity.class);
        cache.setRuin("android_lab");
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setShiftKeyDown(true);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, compass);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(at)),
                net.minecraft.core.Direction.UP, helper.absolutePos(at), false);
        var use = new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        var item = (ExplorerCompassItem) compass.getItem();
        helper.assertTrue(item.useOn(use) == net.minecraft.world.InteractionResult.FAIL && !ExplorerCompassItem.targets(compass).contains("hangar"),
                "研究所を攻略する前に調整できた");
        io.github.genichimaruo.singulo.ruin.RuinDiscovery.record(player, "android_lab", helper.absolutePos(at));
        helper.assertTrue(item.useOn(use) == net.minecraft.world.InteractionResult.SUCCESS, "攻略したのに調整できない");
        List<String> targets = ExplorerCompassItem.targets(compass);
        helper.assertTrue(targets.contains("hangar") && targets.contains("culture_facility") && targets.contains("android_lab"),
                "調整しても機体格納庫を探せない: " + targets);
        helper.assertTrue(ExplorerCompassItem.targetId(compass).equals("hangar"), "調整したら機体格納庫を探す向きにならない");
        helper.assertTrue(item.useOn(use) == net.minecraft.world.InteractionResult.FAIL, "2回目も調整できた");
        helper.succeed();
    }
}

