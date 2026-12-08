package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 創世炉の銀河の「その後」（0.26.0）: 銀河ホロ投影台の選び方・覚え方・保存と、使えない人。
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
        return h.getLevel().getBlockState(abs).useWithoutItem(h.getLevel(), player, hit);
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
        GalaxyProjectorBlockEntity be = h.getBlockEntity(at);
        h.assertFalse(be.has() || be.large(), "A new projector already shows a galaxy or is large");

        use(h, player, at);
        h.assertTrue(be.has() && be.seed() == 11L && be.traits() == barred && be.showing(), "The first use did not pick the first galaxy");
        use(h, player, at);
        h.assertTrue(be.seed() == 22L && be.traits() == ring, "The second use did not pick the next galaxy");
        use(h, player, at);
        h.assertTrue(be.seed() == 11L, "The choice did not wrap around");

        // 夜空の並びから消えても映し続け、次に使うと今の並びの最初へ
        withGalaxies(h, List.of(33L), List.of(0));
        h.assertTrue(be.has() && be.seed() == 11L && be.traits() == barred, "The projector forgot its galaxy when the sky changed");
        use(h, player, at);
        h.assertTrue(be.seed() == 33L && be.traits() == 0, "The next use did not move to the current first galaxy");

        // スニークで止める・再び映す
        player.setShiftKeyDown(true);
        use(h, player, at);
        h.assertTrue(be.has() && !be.on() && !be.showing() && be.seed() == 33L, "Sneak-use did not switch the projection off");
        CompoundTag saved = be.saveWithFullMetadata(h.getLevel().registryAccess());
        use(h, player, at);
        h.assertTrue(be.showing(), "Sneak-use did not switch the projection back on");
        player.setShiftKeyDown(false);

        BlockEntity loaded = BlockEntity.loadStatic(h.absolutePos(at), h.getBlockState(at), saved, h.getLevel().registryAccess());
        h.assertTrue(loaded instanceof GalaxyProjectorBlockEntity p && p.has() && p.seed() == 33L && !p.on(),
                "The saved projector did not keep its galaxy and switch");

        // 大型は同じブロックエンティティで、大きいと分かる
        BlockPos big = new BlockPos(3, 1, 1);
        h.setBlock(big, SinguloBlocks.GRAND_GALAXY_PROJECTOR.get());
        GalaxyProjectorBlockEntity grand = h.getBlockEntity(big);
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
        GalaxyProjectorBlockEntity be = h.getBlockEntity(at);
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
}
