package io.github.genichimaruo.singulo.test.android;

import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.STATION;
import static io.github.genichimaruo.singulo.test.harness.AndroidFixture.item;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.BladeAndroid;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** アンドロイド用の装飾品・家具・ガラス。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class AndroidDecorationGameTests {
    private static final String EMPTY = "empty";

    private AndroidDecorationGameTests() {}

    /** 染めたティーカップを右クリックで置くと、その色のカップのブロックになり、壊すと同じ色のティーカップが落ちる。 */
    @GameTest(template = EMPTY)
    public static void teacupPlacesAsDyedBlockAndDropsItself(GameTestHelper helper) {
        BlockPos floor = new BlockPos(2, 1, 2);
        helper.setBlock(floor, net.minecraft.world.level.block.Blocks.STONE);
        ItemStack cup = new ItemStack(item("android_teacup"));
        cup.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x3366CC, true));
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, cup);
        BlockPos abs = helper.absolutePos(floor);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs).add(0, 0.5, 0),
                net.minecraft.core.Direction.UP, abs, false);
        cup.useOn(new net.minecraft.world.item.context.UseOnContext(player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        BlockPos placed = floor.above();
        helper.assertBlockPresent(io.github.genichimaruo.singulo.registry.SinguloBlocks.TEACUP.get(), placed);
        helper.assertTrue(helper.getBlockEntity(placed) instanceof io.github.genichimaruo.singulo.android.TeacupBlockEntity be
                && be.color() == 0x3366CC, "置いたカップが染めた色にならない");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "置いたのにティーカップが減らない");
        helper.getLevel().destroyBlock(helper.absolutePos(placed), true);
        helper.succeedWhen(() -> {
            var drops = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(placed)).inflate(2));
            helper.assertTrue(drops.stream().anyMatch(e -> e.getItem().is(item("android_teacup"))
                    && (net.minecraft.world.item.component.DyedItemColor.getOrDefault(e.getItem(), 0) & 0xFFFFFF) == 0x3366CC),
                    "壊しても同じ色のティーカップが落ちない: " + drops.stream().map(e -> e.getItem() + " " + e.getItem().getComponents()).toList());
        });
    }

    /**
     * 装飾の枠は頭・首/背中・手・顔・腰・服の6つで、6つ同時に着けられ、どれもクライアントへ伝わる（描くため）。
     * どの装飾も着ける所が決まっていて、その枠にだけ入り、染められる。染めた色が描く色になる。
     * 装飾を増やしたら、ここの一覧にも足す（足し忘れると失敗する）。
     */
    @GameTest(template = EMPTY)
    public static void androidWearsSixAccessoriesAtOnce(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.makeGuard(null, helper.absolutePos(STATION), RuinAndroid.MODE_GUARD, 30);
        helper.assertTrue(RuinAndroid.DECOR_SLOTS == 6, "装飾の枠が6つでない");
        // 枠の順（AndroidAccessoryItem の HEAD, BACK, HAND, FACE, WAIST, OUTFIT）
        String[][] wear = {
                {"android_ribbon", "android_hair_flower", "android_beret", "android_headdress", "android_witch_hat", "android_cat_ears",
                        "android_straw_hat", "android_ponytail", "android_twin_tails", "android_diamond_tiara", "android_headphones",
                        "android_bunny_ears", "android_orbit_ring", "android_space_helmet", "android_mini_top_hat", "android_casquette",
                        "android_deer_antlers", "android_dog_ears", "android_bear_ears", "android_fox_ears", "android_imp_horns", "android_dragon_horns"},
                {"android_cape", "android_scarf", "android_fairy_wings", "android_necktie", "android_diamond_necklace", "android_mech_wings",
                        "android_bell_choker", "android_windup_key", "android_shoulder_chick", "android_starry_capelet", "android_ruffle_collar"},
                {"android_book", "android_bouquet", "android_teacup", "android_umbrella", "android_broom", "android_lantern", "android_teddy_bear",
                        "android_black_hole_bottle", "android_sheep_pillow"},
                {"android_glasses", "android_monocle", "android_diamond_earrings", "android_visor", "android_heart_glasses", "android_fox_mask",
                        "android_lollipop"},
                {"android_waist_ribbon", "android_apron", "android_diamond_brooch", "android_cat_tail", "android_tool_pouch", "android_bunny_tail",
                        "android_test_tube_belt", "android_strawberry_pochette", "android_fox_tail", "android_dog_tail", "android_imp_tail",
                        "android_dragon_tail"},
                {"android_long_skirt", "android_maid_dress", "android_sailor_uniform", "android_hakama", "android_lab_coat",
                        "android_mechanic_overalls", "android_hoodie_outfit", "android_starry_dress", "android_stage_outfit",
                        "android_harlequin_dress", "android_winter_coat", "android_fluffy_loungewear",
                        "android_down_jacket", "android_plaid_miniskirt", "android_slouchy_sweater"}};
        long listed = java.util.Arrays.stream(wear).mapToLong(p -> p.length).sum();
        long registered = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                .filter(i -> i instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem).count();
        helper.assertTrue(listed == registered, "装飾の一覧が登録と合わない: " + listed + " / " + registered);
        var player = io.github.genichimaruo.singulo.test.harness.TestScope.player(helper);
        var menu = new io.github.genichimaruo.singulo.android.AndroidMenu(1, player.getInventory(), a);
        for (int part = 0; part < wear.length; part++) {
            for (String id : wear[part]) {
                ItemStack stack = new ItemStack(item(id));
                helper.assertTrue(stack.getItem() instanceof io.github.genichimaruo.singulo.android.AndroidAccessoryItem acc && acc.part() == part,
                        id + " の着ける所が違う");
                helper.assertTrue(stack.is(net.minecraft.tags.ItemTags.DYEABLE), id + " が染められない");
                for (int other = 0; other < wear.length; other++) {
                    helper.assertTrue(menu.getSlot(RuinAndroid.decorSlot(other)).mayPlace(stack) == (other == part),
                            id + " が枠 " + other + " に入るかどうかが違う");
                }
            }
            ItemStack worn = new ItemStack(item(wear[part][0]));
            worn.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x123450 + part, true));
            a.inventory().setItem(RuinAndroid.decorSlot(part), worn);
        }
        for (int part = 0; part < wear.length; part++) {
            ItemStack worn = a.decor(part);
            helper.assertTrue(worn.is(item(wear[part][0])), "枠 " + part + " の装飾が伝わらない");
            helper.assertTrue(((io.github.genichimaruo.singulo.android.AndroidAccessoryItem) worn.getItem()).color(worn) == 0x123450 + part,
                    "枠 " + part + " で染めた色が使われない");
        }
        a.discard();
        helper.succeed();
    }

    /** 0.17 までの保存で頭の枠にあったメガネ・背中の枠にあった腰リボンは、読み込むと顔・腰の枠へ移る（枠が空いていれば）。 */
    @GameTest(template = EMPTY)
    public static void oldDecorMovesToTheFaceAndWaistSlots(GameTestHelper helper) {
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.inventory().setItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD, new ItemStack(item("android_glasses")));
        a.inventory().setItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK, new ItemStack(item("android_waist_ribbon")));
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        a.saveWithoutId(tag);
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        b.load(tag);
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.FACE).is(item("android_glasses")),
                "メガネが顔の枠へ移らない");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST).is(item("android_waist_ribbon")),
                "腰リボンが腰の枠へ移らない");
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.HEAD).isEmpty()
                && b.inventory().getItem(RuinAndroid.SLOT_DECOR + io.github.genichimaruo.singulo.android.AndroidAccessoryItem.BACK).isEmpty(),
                "移したあとに元の枠に残る");
        a.discard();
        b.discard();
        helper.succeed();
    }

    /**
     * 服の枠を足しても、前からある枠の番号は変わらない（1.0.0-rc3 までの保存では、最後の枠が武装モジュールだった）。
     * 服の枠を知らない保存を読むと服は空になり、ほかの物はそのまま残る。服を着て保存すると、読み込んでも着ている。
     */
    @GameTest(template = EMPTY)
    public static void theOutfitSlotKeepsOldInventories(GameTestHelper helper) {
        helper.assertTrue(RuinAndroid.SLOT_WEAPON == RuinAndroid.SLOT_DECOR + 5 && RuinAndroid.SLOT_OUTFIT == RuinAndroid.SLOT_WEAPON + 1
                && RuinAndroid.INVENTORY_SIZE == RuinAndroid.SLOT_OUTFIT + 1, "前からある枠の番号がずれた");
        BladeAndroid a = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        a.inventory().setItem(RuinAndroid.SLOT_WEAPON, new ItemStack(item("android_weapon_module")));
        a.inventory().setItem(RuinAndroid.decorSlot(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST), new ItemStack(item("android_apron")));
        net.minecraft.nbt.CompoundTag old = new net.minecraft.nbt.CompoundTag();
        a.saveWithoutId(old);
        BladeAndroid b = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        b.load(old);
        helper.assertTrue(b.inventory().getItem(RuinAndroid.SLOT_WEAPON).is(item("android_weapon_module"))
                && b.decor(io.github.genichimaruo.singulo.android.AndroidAccessoryItem.WAIST).is(item("android_apron"))
                && b.inventory().getItem(RuinAndroid.SLOT_OUTFIT).isEmpty(), "服の枠のない保存を読むと、持ち物が変わる");
        ItemStack dress = new ItemStack(item("android_starry_dress"));
        dress.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(0x884422, true));
        b.inventory().setItem(RuinAndroid.SLOT_OUTFIT, dress.copy());
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        b.saveWithoutId(tag);
        BladeAndroid c = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        c.load(tag);
        helper.assertTrue(ItemStack.matches(c.inventory().getItem(RuinAndroid.SLOT_OUTFIT), dress)
                && c.inventory().getItem(RuinAndroid.SLOT_WEAPON).is(item("android_weapon_module")), "着ている服が保存されない");
        a.discard();
        b.discard();
        c.discard();
        helper.succeed();
    }

    /** 遮断ガラスはアンドロイドだけを止め、透過ガラスはアンドロイドだけを通す。 */
    @GameTest(template = EMPTY)
    public static void androidGlassFiltersAndroids(GameTestHelper helper) {
        BladeAndroid android = SinguloEntities.BLADE_ANDROID.get().create(helper.getLevel());
        var pig = EntityType.PIG.create(helper.getLevel());
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        var barrier = SinguloBlocks.ANDROID_BARRIER_GLASS.get().defaultBlockState();
        var gate = SinguloBlocks.ANDROID_GATE_GLASS_PATTERNED.get().defaultBlockState();
        var level = helper.getLevel();
        helper.assertFalse(barrier.getCollisionShape(level, at, CollisionContext.of(android)).isEmpty(), "遮断ガラスをアンドロイドが通れる");
        helper.assertTrue(barrier.getCollisionShape(level, at, CollisionContext.of(pig)).isEmpty(), "遮断ガラスをほかの生き物が通れない");
        helper.assertTrue(gate.getCollisionShape(level, at, CollisionContext.of(android)).isEmpty(), "透過ガラスをアンドロイドが通れない");
        helper.assertFalse(gate.getCollisionShape(level, at, CollisionContext.of(pig)).isEmpty(), "透過ガラスをほかの生き物が通れる");
        android.discard();
        pig.discard();
        helper.succeed();
    }

    /** 測量メガネの掛ける高さは範囲に収まり、絵の切り替えの値になる（装飾のメガネは androidWearsSixAccessoriesAtOnce）。 */
    @GameTest(template = EMPTY)
    public static void surveyGlassesKeepTheirHeight(GameTestHelper helper) {
        ItemStack survey = new ItemStack(item("survey_glasses"));
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey) == 0, "新しいメガネの高さが0でない");
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setHeight(survey, 3);
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey) == 3, "高さが残らない");
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setHeight(survey, 99);
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.height(survey)
                == io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.MAX_HEIGHT, "高さが上限に収まらない");
        helper.assertTrue(io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.heightPredicate(survey) == 1F, "上限の絵の値が1でない");
        io.github.genichimaruo.singulo.android.work.SurveyGlassesItem.setHeight(survey, 0);
        helper.assertTrue(survey.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA) == null
                || !survey.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag().contains("glasses_height"),
                "高さ0のメガネに値が残り、高さ0の新品と重ならない");
        helper.succeed();
    }

    /**
     * 組立ステーションは電力がある間、作業台や資材口などはアンドロイドが使っている間だけ、正面の顔が目を開ける（LIT）。
     * 作業台などは電力を使わない（電源を隣に置いても目を開けない）。使われなくなると、しばらくして目を閉じる。
     */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void androidBlocksOpenEyesWhenUsed(GameTestHelper helper) {
        var lit = io.github.genichimaruo.singulo.machine.AbstractMachineBlock.LIT;
        var used = java.util.List.of(SinguloBlocks.ANDROID_SUPPLY_PORT.get(), SinguloBlocks.ANDROID_WORKBENCH.get(),
                SinguloBlocks.ANDROID_WORK_CONSOLE.get(), SinguloBlocks.ANDROID_DELIVERY_PORT.get(), SinguloBlocks.ANDROID_RECIPE_RACK.get());
        for (int i = 0; i < used.size(); i++) {
            helper.setBlock(new BlockPos(1 + i, 1, 1), used.get(i));
            helper.setBlock(new BlockPos(1 + i, 1, 2), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        }
        BlockPos station = new BlockPos(1, 1, 4), plain = new BlockPos(3, 1, 4);
        helper.setBlock(station, SinguloBlocks.ANDROID_STATION.get());
        helper.setBlock(station.south(), SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
        helper.setBlock(plain, SinguloBlocks.ANDROID_STATION.get());
        helper.runAtTickTime(20, () -> {
            for (int i = 0; i < used.size(); i++) {
                helper.assertFalse(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit), "使われていないのに目を開けている: " + used.get(i));
                helper.assertTrue(helper.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                        helper.absolutePos(new BlockPos(1 + i, 1, 1)), null) == null, "電力を受け取る: " + used.get(i));
                io.github.genichimaruo.singulo.android.work.AndroidEyes.wake(helper.getLevel(), helper.absolutePos(new BlockPos(1 + i, 1, 1)));
            }
            helper.assertTrue(helper.getBlockState(station).getValue(lit), "電力があるのにステーションが目を閉じている");
            helper.assertFalse(helper.getBlockState(plain).getValue(lit), "電力がないのにステーションが目を開けている");
        });
        helper.runAtTickTime(30, () -> {
            for (int i = 0; i < used.size(); i++) {
                helper.assertTrue(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit), "使われたのに目を開けない: " + used.get(i));
            }
        });
        helper.runAtTickTime(20 + io.github.genichimaruo.singulo.android.work.AndroidEyes.AWAKE + 10, () -> {
            for (int i = 0; i < used.size(); i++) {
                helper.assertFalse(helper.getBlockState(new BlockPos(1 + i, 1, 1)).getValue(lit), "使われなくなっても目を開けている: " + used.get(i));
            }
            helper.succeed();
        });
    }
}
