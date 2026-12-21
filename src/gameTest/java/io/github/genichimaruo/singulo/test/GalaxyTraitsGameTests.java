package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.genesis.GalaxySkyLayout;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.genesis.GenesisCoreBlockEntity;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
import io.github.genichimaruo.singulo.item.UsesData;
import io.github.genichimaruo.singulo.item.UsesHelper;
import io.github.genichimaruo.singulo.network.GalaxyPayload;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 創世炉の銀河の性質（0.21.0）: 生まれる前に素材を核に使うと形・色・大きさが決まり、完成した炉に原初の種を使うと次の銀河を生める。
 * 性質のない以前の保存は、それまでと同じ銀河（性質 0）として読む。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class GalaxyTraitsGameTests {
    private static final BlockPos CORE = new BlockPos(4, 1, 4);

    private static ItemStack singularityCore() {
        return new ItemStack(BuiltInRegistries.ITEM.get(Singulo.id("singularity_core")));
    }

    @GameTest(template = "empty")
    public static void singularityGalaxyKeepsItsFormAndSyncsAlongsideLegacyGalaxies(GameTestHelper h) {
        ItemStack core = singularityCore();
        for (int form = GalaxyTraits.SPIRAL; form <= GalaxyTraits.IRREGULAR; form++) {
            int original = GalaxyTraits.apply(GalaxyTraits.apply(form, new ItemStack(Items.BLACK_DYE)), new ItemStack(Items.NETHER_STAR));
            int special = GalaxyTraits.apply(original, core);
            h.assertTrue(!GalaxyTraits.singularity(original) && special == (original | (1 << 9))
                            && GalaxyTraits.singularity(special) && GalaxyTraits.grand(special)
                            && GalaxyTraits.form(special) == form && GalaxyTraits.dye(special) == DyeColor.BLACK,
                    "Adding a singularity must preserve all existing traits, including form " + form);
            h.assertTrue(GalaxySkyLayout.angularRadius(234L, original) == GalaxySkyLayout.angularRadius(234L, special),
                    "A singularity must not change the reserved sky radius");
        }
        int traits = GalaxyTraits.apply(0, core);
        traits = GalaxyTraits.apply(traits, new ItemStack(Items.ENDER_EYE));
        traits = GalaxyTraits.apply(traits, new ItemStack(Items.LIME_DYE));
        h.assertTrue(GalaxyTraits.singularity(traits) && GalaxyTraits.form(traits) == GalaxyTraits.RING
                        && GalaxyTraits.dye(traits) == DyeColor.LIME && GalaxyTraits.apply(traits, core) == traits,
                "Changing form or dye cleared the singularity");
        GalaxyPayload packet = new GalaxyPayload(List.of(11L, 22L), List.of(0, traits), true);
        var buffer = Unpooled.buffer();
        try {
            GalaxyPayload.STREAM_CODEC.encode(buffer, packet);
            h.assertTrue(packet.equals(GalaxyPayload.STREAM_CODEC.decode(buffer)), "The sky packet lost the singularity flag");
        } finally {
            buffer.release();
        }
        h.succeed();
    }

    @GameTest(template = "large")
    public static void singularityGalaxyRequiresOneFreshCoreBeforeBirth(GameTestHelper h) {
        h.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
        GenesisCoreBlockEntity core = h.getBlockEntity(CORE);
        ServerPlayer player = TestScope.player(h);
        player.setGameMode(GameType.SURVIVAL);
        var registries = h.getLevel().registryAccess();
        var before = core.saveWithoutMetadata(registries);
        before.putBoolean("formed", true);
        before.putInt("stage", GenesisCoreBlockEntity.STABILIZING);
        core.loadWithComponents(before, registries);
        int max = UsesHelper.baseMax(singularityCore());
        for (var life : List.of(new UsesData(1, max, 0), new UsesData(0, max / 2, 0), new UsesData(0, max, 1))) {
            ItemStack worn = singularityCore();
            worn.set(SinguloComponents.USES.get(), life);
            h.assertTrue(GalaxyTraits.apply(0, worn) == -1 && core.wouldUseItem(worn) && core.useItem(player, worn)
                            && worn.getCount() == 1 && UsesHelper.get(worn).equals(life) && core.galaxyTraits() == 0,
                    "A used or weakened core changed the galaxy or the item");
        }
        ItemStack stack = singularityCore().copyWithCount(2);
        h.assertTrue(core.wouldUseItem(stack) && core.useItem(player, stack) && stack.getCount() == 1
                        && GalaxyTraits.singularity(core.galaxyTraits()), "A fresh core was not spent exactly once");
        core.loadWithComponents(core.saveWithoutMetadata(registries), registries);
        h.assertTrue(GalaxyTraits.singularity(core.getUpdateTag(registries).getInt("galaxy_traits"))
                        && core.useItem(player, stack) && stack.getCount() == 1, "Reload lost the flag or charged a second core");
        var born = core.saveWithoutMetadata(registries);
        born.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        core.loadWithComponents(born, registries);
        var memory = core.memoryItem(new ItemStack(SinguloBlocks.GENESIS_CORE.get()));
        h.assertTrue(GalaxyTraits.singularity(memory.get(DataComponents.BLOCK_ENTITY_DATA).copyTag().getInt("galaxy_traits")),
                "Breaking a completed engine lost its singularity");
        core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed()));
        h.assertTrue(core.stage() == GenesisCoreBlockEntity.KINDLING && !GalaxyTraits.singularity(core.galaxyTraits()),
                "Reseeding copied a paid trait to the next galaxy");
        player.setGameMode(GameType.CREATIVE);
        h.assertTrue(core.useItem(player, stack) && GalaxyTraits.singularity(core.galaxyTraits()) && stack.getCount() == 1,
                "Creative mode consumed a core");
        before.putInt("stage", GenesisCoreBlockEntity.BIRTH);
        core.loadWithComponents(before, registries);
        player.setGameMode(GameType.SURVIVAL);
        h.assertFalse(core.wouldUseItem(stack) || core.useItem(player, stack) || stack.isEmpty() || GalaxyTraits.singularity(core.galaxyTraits()),
                "The singularity could still be changed during birth");
        h.succeed();
    }

    @GameTest(template = "large", timeoutTicks = 120)
    public static void materialsShapeTheGalaxyAndSeedsMakeMore(GameTestHelper h) throws ReflectiveOperationException {
        // 素材と性質
        int red = GalaxyTraits.apply(0, new ItemStack(Items.RED_DYE));
        h.assertTrue(GalaxyTraits.dye(red) == DyeColor.RED && GalaxyTraits.form(red) == GalaxyTraits.SPIRAL, "Red dye does not color the arms");
        int barred = GalaxyTraits.apply(red, new ItemStack(Items.BLAZE_ROD));
        h.assertTrue(GalaxyTraits.form(barred) == GalaxyTraits.BARRED && GalaxyTraits.dye(barred) == DyeColor.RED, "A blaze rod lost the color");
        h.assertTrue(GalaxyTraits.grand(GalaxyTraits.apply(barred, new ItemStack(Items.NETHER_STAR))), "A nether star is not grand");
        h.assertTrue(GalaxyTraits.apply(0, new ItemStack(Items.DIRT)) == -1, "Dirt changes the galaxy");
        h.assertTrue(GalaxyTraits.form(0) == GalaxyTraits.SPIRAL && GalaxyTraits.dye(0) == null && !GalaxyTraits.grand(0),
                "Traits 0 is not the old spiral");

        // 以前の保存（種だけ）は性質 0 として読む
        CompoundTag legacy = new CompoundTag();
        legacy.put("seeds", new LongArrayTag(new long[] {11L, 22L}));
        var load = GenesisGalaxies.class.getDeclaredMethod("load", CompoundTag.class, net.minecraft.core.HolderLookup.Provider.class);
        load.setAccessible(true);
        GenesisGalaxies old = (GenesisGalaxies) load.invoke(null, legacy, h.getLevel().registryAccess());
        h.assertTrue(old.seeds().equals(List.of(11L, 22L)) && old.traits().equals(List.of(0, 0)),
                "Old galaxies do not load as plain spirals: " + old.traits());
        CompoundTag saved = old.save(new CompoundTag(), h.getLevel().registryAccess());
        h.assertTrue(saved.getIntArray("traits").length == 2, "Traits are not saved");
        int ring = GalaxyTraits.apply(GalaxyTraits.RING, singularityCore());
        saved.putIntArray("traits", new int[] {0, ring});
        GenesisGalaxies mixed = (GenesisGalaxies) load.invoke(null, saved, h.getLevel().registryAccess());
        h.assertTrue(mixed.traits().equals(List.of(0, ring))
                        && mixed.save(new CompoundTag(), h.getLevel().registryAccess()).getIntArray("traits")[1] == ring,
                "World save dropped a singularity or changed a legacy galaxy");

        // 炉を組む
        h.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
        for (BlockPos p : GenesisCoreBlockEntity.FRAMES) {
            h.setBlock(CORE.offset(p), SinguloBlocks.SIMPLE.get("genesis_frame").get());
        }
        for (BlockPos p : GenesisCoreBlockEntity.PYLONS) {
            h.setBlock(CORE.offset(p), SinguloBlocks.SIMPLE.get("genesis_pylon").get());
        }
        GenesisCoreBlockEntity core = h.getBlockEntity(CORE);
        ServerPlayer player = TestScope.player(h);
        player.setGameMode(GameType.SURVIVAL);   // 仮のプレイヤーはクリエイティブで、素材が減らない
        h.runAfterDelay(60, () -> {
            h.assertTrue(core.formed() && core.stage() >= GenesisCoreBlockEntity.CRADLE, "Not formed");
            // 揺籃: 染料と形の素材を使うと性質が変わり、1個ずつ減る。同じ素材をもう一度使っても減らない
            ItemStack dye = new ItemStack(Items.BLUE_DYE, 2);
            h.assertTrue(core.useItem(player, dye) && dye.getCount() == 1, "The dye was not used");
            ItemStack rod = new ItemStack(Items.BLAZE_ROD, 2);
            h.assertTrue(core.useItem(player, rod) && rod.getCount() == 1, "The blaze rod was not used");
            h.assertTrue(core.useItem(player, rod) && rod.getCount() == 1, "The same material was used up again");
            h.assertTrue(GalaxyTraits.dye(core.galaxyTraits()) == DyeColor.BLUE && GalaxyTraits.form(core.galaxyTraits()) == GalaxyTraits.BARRED,
                    "The core did not take the traits: " + core.galaxyTraits());
            // 種火に入っても性質は残る
            h.assertTrue(core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed())), "The seed was refused");
            h.assertTrue(core.stage() == GenesisCoreBlockEntity.KINDLING && GalaxyTraits.form(core.galaxyTraits()) == GalaxyTraits.BARRED,
                    "Traits were lost when kindling");
            // 完成した炉に原初の種: 種火からやり直し、性質は新しく選ぶ
            try {
                var stage = GenesisCoreBlockEntity.class.getDeclaredField("stage");
                stage.setAccessible(true);
                stage.setInt(core, GenesisCoreBlockEntity.COMPLETE);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            ItemStack seed = new ItemStack(GenesisCoreBlockEntity.primordialSeed(), 2);
            h.assertTrue(core.useItem(player, seed) && seed.getCount() == 1, "A finished engine refuses another seed");
            h.assertTrue(core.stage() == GenesisCoreBlockEntity.KINDLING && core.galaxyTraits() == 0, "The next galaxy did not restart");
            CompoundTag tag = core.saveWithoutMetadata(h.getLevel().registryAccess());
            h.assertTrue(tag.getBoolean("reborn"), "The engine does not remember that it was reborn");
            h.succeed();
        });
    }

    /**
     * 夜空の銀河の並び（0.26.0）: どんな種の組み合わせ（最大の {@link GenesisGalaxies#MAX} 個、全部が大型でも）でも、銀河の光の縁どうしが
     * 重ならず、月（星の球の -Y）の角にもかからない。古い銀河の席は、あとから銀河が増えても変わらない。
     */
    @GameTest(template = "empty")
    public static void skyGalaxiesKeepClearOfEachOtherAndTheMoon(GameTestHelper h) {
        java.util.Random rnd = new java.util.Random(260);
        Vec3 moon = new Vec3(0, -1, 0);
        int grand = GalaxyTraits.apply(0, new ItemStack(Items.NETHER_STAR));
        for (int trial = 0; trial < 400; trial++) {
            java.util.List<Long> seeds = new java.util.ArrayList<>();
            for (int i = 0; i < GenesisGalaxies.MAX; i++) seeds.add(rnd.nextLong());
            int[] slots = GalaxySkyLayout.slots(seeds);
            Vec3[] dir = new Vec3[seeds.size()];
            double[] r = new double[seeds.size()];
            for (int i = 0; i < seeds.size(); i++) {
                dir[i] = GalaxySkyLayout.direction(seeds.get(i), slots[i]);
                r[i] = GalaxySkyLayout.angularRadius(seeds.get(i), grand);
                double toMoon = Math.toDegrees(Math.acos(Math.min(1, dir[i].dot(moon))));
                h.assertTrue(toMoon > GalaxySkyLayout.MOON_CORNER_DEG + r[i], "A galaxy covers the moon: " + toMoon);
                for (int j = 0; j < i; j++) {
                    h.assertTrue(slots[i] != slots[j], "Two galaxies share a slot");
                    double apart = Math.toDegrees(Math.acos(Math.min(1, dir[i].dot(dir[j]))));
                    h.assertTrue(apart > r[i] + r[j], "Galaxies overlap: " + apart + " < " + (r[i] + r[j]));
                }
            }
            // 1つ足しても、先の銀河の席は動かない
            int[] fewer = GalaxySkyLayout.slots(seeds.subList(0, seeds.size() - 1));
            for (int i = 0; i < fewer.length; i++) h.assertTrue(fewer[i] == slots[i], "An older galaxy moved when another was added");
        }
        h.succeed();
    }
}
