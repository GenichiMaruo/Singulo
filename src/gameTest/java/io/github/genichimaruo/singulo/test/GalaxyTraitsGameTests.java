package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.client.LensOrder;
import io.github.genichimaruo.singulo.genesis.AccretionShape;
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
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 創世炉の銀河の性質（0.21.0）: 生まれる前に素材を核に使うと形・色・大きさが決まり、完成した炉に原初の種を使うと次の銀河を生める。
 * 性質のない以前の保存は、それまでと同じ銀河（性質 0）として読む。
 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class GalaxyTraitsGameTests {
    private static final BlockPos CORE = new BlockPos(4, 1, 4);

    private static ItemStack singularityCore() {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("singularity_core")));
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
        GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, CORE);
        ServerPlayer player = TestScope.player(h);
        player.setGameMode(GameType.SURVIVAL);
        var registries = h.getLevel().registryAccess();
        var before = core.saveWithoutMetadata(registries);
        before.putBoolean("formed", true);
        before.putInt("stage", GenesisCoreBlockEntity.STABILIZING);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(core, before, registries);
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
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(core, core.saveWithoutMetadata(registries), registries);
        h.assertTrue(GalaxyTraits.singularity(core.getUpdateTag(registries).getIntOr("galaxy_traits", 0))
                        && core.useItem(player, stack) && stack.getCount() == 1, "Reload lost the flag or charged a second core");
        var born = core.saveWithoutMetadata(registries);
        born.putInt("stage", GenesisCoreBlockEntity.COMPLETE);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(core, born, registries);
        var memory = core.memoryItem(new ItemStack(SinguloBlocks.GENESIS_CORE.get()));
        h.assertTrue(GalaxyTraits.singularity(memory.get(DataComponents.BLOCK_ENTITY_DATA).copyTagWithoutId().getIntOr("galaxy_traits", 0)),
                "Breaking a completed engine lost its singularity");
        core.useItem(player, new ItemStack(GenesisCoreBlockEntity.primordialSeed()));
        h.assertTrue(core.stage() == GenesisCoreBlockEntity.KINDLING && !GalaxyTraits.singularity(core.galaxyTraits()),
                "Reseeding copied a paid trait to the next galaxy");
        player.setGameMode(GameType.CREATIVE);
        h.assertTrue(core.useItem(player, stack) && GalaxyTraits.singularity(core.galaxyTraits()) && stack.getCount() == 1,
                "Creative mode consumed a core");
        before.putInt("stage", GenesisCoreBlockEntity.BIRTH);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(core, before, registries);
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
        h.assertTrue(saved.getIntArray("traits").orElseThrow().length == 2, "Traits are not saved");
        int ring = GalaxyTraits.apply(GalaxyTraits.RING, singularityCore());
        saved.putIntArray("traits", new int[] {0, ring});
        GenesisGalaxies mixed = (GenesisGalaxies) load.invoke(null, saved, h.getLevel().registryAccess());
        h.assertTrue(mixed.traits().equals(List.of(0, ring))
                        && mixed.save(new CompoundTag(), h.getLevel().registryAccess()).getIntArray("traits").orElseThrow()[1] == ring,
                "World save dropped a singularity or changed a legacy galaxy");

        // 炉を組む
        h.setBlock(CORE, SinguloBlocks.GENESIS_CORE.get());
        for (BlockPos p : GenesisCoreBlockEntity.FRAMES) {
            h.setBlock(CORE.offset(p), SinguloBlocks.SIMPLE.get("genesis_frame").get());
        }
        for (BlockPos p : GenesisCoreBlockEntity.PYLONS) {
            h.setBlock(CORE.offset(p), SinguloBlocks.SIMPLE.get("genesis_pylon").get());
        }
        GenesisCoreBlockEntity core = io.github.genichimaruo.singulo.test.harness.TestBlocks.get(h, CORE);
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
            h.assertTrue(tag.getBooleanOr("reborn", false), "The engine does not remember that it was reborn");
            h.succeed();
        });
    }

    /** 銀河の中心のブラックホール: 手前へ浮かせて描いても、画面のどこに映っても、どの向きへ見回しても、円盤の中心に重なる。 */
    @GameTest(template = "empty")
    public static void galaxyCoreStaysCenteredFromEveryViewAngle(GameTestHelper h) {
        java.util.Random rnd = new java.util.Random(93);
        double worst = 0, untreated = 0;
        for (int trial = 0; trial < 300; trial++) {
            Matrix4f projection = new Matrix4f().setPerspective(70 * Mth.DEG_TO_RAD, 16 / 9F, 0.05F, 1024);
            Quaternionf camera = new Quaternionf().rotateY(rnd.nextFloat() * Mth.TWO_PI).rotateX(rnd.nextFloat() * 3 - 1.5F);
            float dist = 3 + rnd.nextFloat() * 9, radius = dist * 0.36F;
            Vector3f center = camera.transform(new Vector3f(2 * rnd.nextFloat() - 1, rnd.nextFloat() - 0.5F, -1).normalize(dist));
            Matrix4f pose = new Matrix4f().rotation(camera.conjugate(new Quaternionf())).translate(center);
            Vector3f right = camera.transform(new Vector3f(1, 0, 0)), up = camera.transform(new Vector3f(0, 1, 0));
            Matrix4f all = new Matrix4f(projection).mul(pose);
            Vector3f middle = all.transformProject(new Vector3f());
            Vector3f plain = all.transformProject(right.cross(up, new Vector3f()).mul(0.3F * radius));
            // カメラを原点とする行列と、ブロックの角を原点とする行列（目は corner だけ離れた所）で、同じ向きになる
            Vector3f corner = new Vector3f(rnd.nextFloat() * 20 - 10, rnd.nextFloat() * 20 - 10, rnd.nextFloat() * 20 - 10);
            Vector3f localRight = new Vector3f(right), localUp = new Vector3f(up);
            GalaxySkyLayout.faceEye(new Matrix4f().translate(new Vector3f(center).sub(corner)), corner.negate(new Vector3f()), localRight, localUp);
            GalaxySkyLayout.faceEye(pose, new Vector3f(), right, up);
            h.assertTrue(localRight.distance(right) < 1e-3F && localUp.distance(up) < 1e-3F,
                    "A galaxy recorded relative to its block does not face the eye");
            Vector3f toward = right.cross(up, new Vector3f());
            Vector3f core = all.transformProject(new Vector3f(toward).mul(0.3F * radius));
            h.assertTrue(Math.abs(right.length() - 1) < 1e-4F && Math.abs(up.length() - 1) < 1e-4F && Math.abs(right.dot(up)) < 1e-4F
                    && toward.dot(center) < 0, "The galaxy axes are not an upright frame facing the eye");
            h.assertTrue(up.dot(camera.transform(new Vector3f(0, 1, 0))) > 0, "The galaxy is drawn upside down");
            worst = Math.max(worst, Math.hypot(core.x - middle.x, core.y - middle.y));
            untreated = Math.max(untreated, Math.hypot(plain.x - middle.x, plain.y - middle.y));
        }
        h.assertTrue(untreated > 0.05, "The test views do not move the core off center: " + untreated);
        h.assertTrue(worst < 0.0005, "The core leaves the center of its galaxy: " + worst);
        h.succeed();
    }

    /** 展示の銀河を回り込んでも、ブラックホールの円盤は同じ立体に見える（真上で円、真横で線と弧、その間は途切れない）。 */
    @GameTest(template = "empty")
    public static void accretionDiscLooksLikeOneSolidFromEveryAngle(GameTestHelper h) {
        for (float r : new float[] {0.225F, 0.36F, 0.61F}) {
            for (int from : new int[] {1, -1}) {
                h.assertTrue(Math.abs(AccretionShape.near(r, from) - r) < 1E-4F, "the near half is a circle from straight above or below");
                h.assertTrue(Math.abs(AccretionShape.far(r, from, from) - r) < r * 0.02F, "the far half closes the same circle");
            }
            h.assertTrue(AccretionShape.near(r, 0) == 0, "the disc is flat from the side");
            h.assertTrue(AccretionShape.far(r, 1, 0) > 0.193F * 0.9F, "bent light still rises around the shadow from the side");
            for (int degree = 0; degree < 180; degree++) {
                float now = (float) Math.cos(Math.toRadians(degree)), next = (float) Math.cos(Math.toRadians(degree + 1));
                for (int sign = -1; sign <= 1; sign += 2) {
                    h.assertTrue(Math.abs(AccretionShape.far(r, sign, now) - AccretionShape.far(r, -sign, -now)) < 1E-4F,
                            "above and below mirror each other at " + degree);
                    // 真上の近くでは回り込みの項が平方根で動くので、1度あたり半径の1割まで
                    h.assertTrue(Math.abs(AccretionShape.far(r, sign, now) - AccretionShape.far(r, sign, next)) < 0.1F * r,
                            "the disc jumps between " + degree + " and " + (degree + 1) + " degrees");
                }
            }
        }
        h.succeed();
    }

    /** 展示の銀河の奥にある重力レンズだけを先に掛ける（手前・真横・後ろのレンズは、これまでどおり像を歪めてよい）。 */
    @GameTest(template = "empty")
    public static void lensBehindADisplayedGalaxyIsAppliedBeforeIt(GameTestHelper h) {
        Vec3 eye = new Vec3(0, 1.6, 0), image = new Vec3(0, 1.3, 3);
        h.assertTrue(LensOrder.behind(eye, new Vec3(0, 4, 12), 2.4, image, 0.8), "a lens behind the image");
        h.assertTrue(LensOrder.behind(eye, new Vec3(5, 1.6, 12), 2.4, image, 0.8), "a lens whose edge touches the image");
        h.assertFalse(LensOrder.behind(eye, new Vec3(0, 1.4, 2), 0.5, image, 0.8), "a lens in front of the image");
        h.assertFalse(LensOrder.behind(eye, new Vec3(12, 1.6, 3), 2.4, image, 0.8), "a lens far to the side");
        h.assertFalse(LensOrder.behind(eye, new Vec3(0, 1.6, -12), 2.4, image, 0.8), "a lens behind the viewer");
        h.assertTrue(LensOrder.behind(eye, new Vec3(0, 1.6, 12), 13, image, 0.8), "a viewer inside a large lens");
        h.succeed();
    }

    /**
     * 歩行の揺れ: 近くに縮めて描く銀河が、距離100の星や月と画面の同じ場所に見え続ける。
     * 揺れが投影の行列に入る場合（通常）と、視点変換の行列に入る場合（シェーダーパック）の両方で確かめる。
     */
    @GameTest(template = "empty")
    public static void walkingSwaysSkyGalaxiesTogetherWithTheStars(GameTestHelper h) {
        java.util.Random rnd = new java.util.Random(141);
        float dist = 12;
        double worst = 0, untreated = 0;
        for (int trial = 0; trial < 200; trial++) {
            float phase = rnd.nextFloat() * Mth.TWO_PI;
            // GameRenderer.bobView と同じ形の揺れ（いちばん大きいとき）
            Matrix4f bob = new Matrix4f().translate(Mth.sin(phase) * 0.05F, -Math.abs(Mth.cos(phase)) * 0.1F, 0)
                    .rotateZ(Mth.sin(phase) * 0.3F * Mth.DEG_TO_RAD).rotateX(Math.abs(Mth.cos(phase - 0.2F)) * 0.5F * Mth.DEG_TO_RAD);
            Matrix4f projection = new Matrix4f().setPerspective(70 * Mth.DEG_TO_RAD, 16 / 9F, 0.05F, 1024);
            Matrix4f view = new Matrix4f().rotateX(rnd.nextFloat() * 3 - 1.5F).rotateY(rnd.nextFloat() * Mth.TWO_PI);
            // 画面の中に見えている向き
            Vector3f dir = view.invert(new Matrix4f()).transformDirection(
                    new Vector3f(rnd.nextFloat() - 0.5F, rnd.nextFloat() - 0.5F, -1).normalize());
            boolean shaderPack = trial % 2 == 1;
            Matrix4f p = shaderPack ? projection : new Matrix4f(projection).mul(bob);
            Matrix4f v = shaderPack ? new Matrix4f(bob).mul(view) : view;
            Matrix4f all = new Matrix4f(p).mul(v);
            Vector3f star = all.transformProject(new Vector3f(dir).mul(GalaxySkyLayout.STAR_DISTANCE));
            Vector3f galaxy = all.transformProject(new Vector3f(dir).mul(dist).add(GalaxySkyLayout.followStars(p, v, dist)));
            Vector3f plain = all.transformProject(new Vector3f(dir).mul(dist));
            worst = Math.max(worst, Math.hypot(star.x - galaxy.x, star.y - galaxy.y));
            untreated = Math.max(untreated, Math.hypot(star.x - plain.x, star.y - plain.y));
        }
        h.assertTrue(untreated > 0.008, "The test bob does not separate the galaxies from the stars: " + untreated);
        h.assertTrue(worst < 0.0005, "Galaxies sway apart from the stars: " + worst);
        Vector3f still = GalaxySkyLayout.followStars(new Matrix4f().setPerspective(1.2F, 1.5F, 0.05F, 1024), new Matrix4f().rotateY(1), dist);
        h.assertTrue(still.length() < 1e-6F, "Galaxies move although the view does not bob: " + still);
        h.succeed();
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
