package io.github.genichimaruo.singulo.test;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.control.FactoryControllerBlock;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlock;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeBlockEntity;
import io.github.genichimaruo.singulo.reactor.BlackHoleChargeMenu;
import io.github.genichimaruo.singulo.reactor.ChargeBlackHole;
import io.github.genichimaruo.singulo.reactor.ChargeYield;
import io.github.genichimaruo.singulo.reactor.EventHorizonTargets;
import io.github.genichimaruo.singulo.reactor.MicroBlackHole;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import io.github.genichimaruo.singulo.ruin.BombDeflector;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/** 設置型ブラックホール爆弾: 威力、秒読み、中身の持ち運び、消去、ボスの打ち返し。 */
@GameTestHolder(Singulo.MODID)
@PrefixGameTestTemplate(false)
public final class BlackHoleChargeGameTests {
    private static final BlockPos AT = new BlockPos(7, 7, 7);

    private BlackHoleChargeGameTests() {}

    private static ItemStack pellets(int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Singulo.id("mass_pellet")), count);
    }

    private static BlackHoleChargeBlockEntity place(GameTestHelper helper, BlockPos at, int pellets, int seconds) {
        helper.setBlock(at, SinguloBlocks.BLACK_HOLE_CHARGE.get());
        BlackHoleChargeBlockEntity be = helper.getBlockEntity(at, BlackHoleChargeBlockEntity.class);
        if (pellets > 0) be.items().setStackInSlot(0, pellets(pellets));
        be.setSeconds(seconds);
        return be;
    }

    private static List<ChargeBlackHole> holes(GameTestHelper helper, double range) {
        Vec3 c = Vec3.atCenterOf(helper.absolutePos(AT));
        return helper.getLevel().getEntitiesOfClass(ChargeBlackHole.class, new AABB(c, c).inflate(range));
    }

    /** ほかのテストが残したボスに飛ばされないように、近くのボスを片付ける。 */
    private static void clearBosses(GameTestHelper helper) {
        helper.getLevel().getEntitiesOfClass(LivingEntity.class, helper.getBounds().inflate(48), e -> e instanceof BombDeflector)
                .forEach(Entity::discard);
    }

    /** 質量ペレットを入れるほど、飲み込む半径・消す半径・爆発の半径がすべて広がる。爆発のダメージは、消す範囲の外まで届く。 */
    @GameTest(template = "empty")
    public static void blackHoleChargeGrowsWithPellets(GameTestHelper helper) {
        for (int n = 0; n <= ChargeYield.MAX_PELLETS; n++) {
            double swallow = ChargeYield.swallowRadius(n), blast = ChargeYield.blastRadius(n), erase = ChargeYield.eraseRadius(n);
            helper.assertTrue(swallow < blast && swallow < erase && Math.max(blast, erase) < ChargeYield.harmRadius(n), n + "個: 範囲の広さの順が違う");
            helper.assertTrue(n == 0 || swallow > ChargeYield.swallowRadius(n - 1) && blast > ChargeYield.blastRadius(n - 1)
                    && erase > ChargeYield.eraseRadius(n - 1), n + "個: 1個足しても範囲が広がらない");
        }
        helper.assertValueEqual(ChargeYield.swallowRadius(64), 32.0, "64個の飲み込む半径");
        helper.assertValueEqual(ChargeYield.eraseRadius(64), 40.0, "64個の消す半径");
        helper.assertValueEqual(ChargeYield.blastRadius(64), 56.0, "64個の崩れる半径");
        helper.succeed();
    }

    /** 画面のボタンで秒数を変え、起爆と解除ができる。秒読みの間は秒数もペレットも変えられない。 */
    @GameTest(template = "empty")
    public static void blackHoleChargeButtons(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        var be = place(helper, at, 10, BlackHoleChargeBlockEntity.DEFAULT_SECONDS);
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(at.east())));
        var menu = (BlackHoleChargeMenu) be.createMenu(1, player.getInventory(), player);
        menu.clickMenuButton(player, BlackHoleChargeMenu.STEP + 3);
        menu.clickMenuButton(player, BlackHoleChargeMenu.STEP + 1);
        helper.assertValueEqual(be.seconds(), 19, "10 + 10 - 1 秒");
        for (int i = 0; i < 4; i++) menu.clickMenuButton(player, BlackHoleChargeMenu.STEP);
        helper.assertValueEqual(be.seconds(), 0, "秒数の下限");
        be.setSeconds(1000);
        helper.assertValueEqual(be.seconds(), BlackHoleChargeBlockEntity.MAX_SECONDS, "秒数の上限");

        menu.clickMenuButton(player, BlackHoleChargeMenu.ARM);
        helper.assertTrue(be.armed() && be.fuse() == 20 * BlackHoleChargeBlockEntity.MAX_SECONDS, "起爆のボタンで秒読みが始まらない");
        helper.assertBlockProperty(at, BlackHoleChargeBlock.LIT, true);
        menu.clickMenuButton(player, BlackHoleChargeMenu.STEP);
        helper.assertValueEqual(be.seconds(), BlackHoleChargeBlockEntity.MAX_SECONDS, "秒読み中の秒数");
        helper.assertTrue(be.items().extractItem(0, 64, false).isEmpty() && menu.quickMoveStack(player, 0).isEmpty(), "秒読み中にペレットを抜けた");
        helper.assertValueEqual(be.items().insertItem(0, pellets(5), false).getCount(), 5, "秒読み中に入れたペレットの残り");
        player.getInventory().setItem(9, pellets(2));
        helper.assertTrue(menu.quickMoveStack(player, 1).isEmpty() && be.pellets() == 10 && player.getInventory().getItem(9).getCount() == 2,
                "秒読み中にShiftクリックでペレットが入った");

        menu.clickMenuButton(player, BlackHoleChargeMenu.DISARM);
        helper.assertFalse(be.armed(), "解除のボタンで止まらない");
        helper.assertBlockProperty(at, BlackHoleChargeBlock.LIT, false);
        helper.assertTrue(be.items().insertItem(0, new ItemStack(Items.DIRT), false).getCount() == 1, "質量ペレットでない物が入った");
        helper.assertValueEqual(be.items().insertItem(0, pellets(60), false).getCount(), 6, "64個を超えたペレットの残り");
        helper.succeed();
    }

    /** 信号が入った瞬間に、決めた秒数の秒読みが始まる。解除したあと信号が出たままでは始まらず、入れ直すとまた始まる。 */
    @GameTest(template = "empty")
    public static void blackHoleChargeRedstone(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4), power = at.east();
        var be = place(helper, at, 0, 30);
        helper.setBlock(power, Blocks.REDSTONE_BLOCK);
        helper.assertTrue(be.armed() && be.fuse() == 600, "信号で、決めた秒数の秒読みが始まらない: " + be.fuse());
        be.disarm();
        helper.setBlock(at.west(), Blocks.REDSTONE_BLOCK);
        helper.assertFalse(be.armed(), "信号が出たままなのに、もう一度始まった");
        helper.setBlock(power, Blocks.AIR);
        helper.setBlock(at.west(), Blocks.AIR);
        helper.assertFalse(be.armed(), "信号が切れたのに始まった");
        helper.setBlock(power, Blocks.REDSTONE_BLOCK);
        helper.assertTrue(be.armed(), "信号を入れ直しても始まらない");
        be.disarm();

        // 信号の出ている所へ置いても始まらない
        BlockPos hot = power.east();
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.setBlock(hot, SinguloBlocks.BLACK_HOLE_CHARGE.get());
        SinguloBlocks.BLACK_HOLE_CHARGE.get().setPlacedBy(helper.getLevel(), helper.absolutePos(hot), helper.getBlockState(hot), player, ItemStack.EMPTY);
        helper.setBlock(hot.above(), Blocks.STONE);
        BlackHoleChargeBlockEntity second = helper.getBlockEntity(hot, BlackHoleChargeBlockEntity.class);
        helper.assertFalse(second.armed(), "信号の出ている所へ置いただけで始まった");
        helper.succeed();
    }

    /** 壊して回収すると、ペレットと秒数がアイテムに残り、置き直すと戻る。秒読みは止まり、ペレットは別に落ちない。 */
    @GameTest(template = "empty")
    public static void blackHoleChargeKeepsContents(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(at);
        var fresh = Block.getDrops(place(helper, at, 0, BlackHoleChargeBlockEntity.DEFAULT_SECONDS).getBlockState(), level, pos, level.getBlockEntity(pos));
        helper.assertTrue(fresh.size() == 1 && !fresh.getFirst().has(DataComponents.BLOCK_ENTITY_DATA), "空の爆弾が新品と重ならない");

        var be = place(helper, at, 20, 45);
        var registries = level.registryAccess();
        var plain = be.saveWithoutMetadata(registries);
        plain.remove("pelletStack");
        be.items().setStackInSlot(0, ItemStack.EMPTY);
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, plain, registries);
        helper.assertTrue(ItemStack.matches(pellets(20), be.items().getStackInSlot(0)), "個数だけの旧データが戻らない");
        var named = pellets(20);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("試料"));
        be.items().setStackInSlot(0, named.copy());
        be.arm();
        io.github.genichimaruo.singulo.test.harness.TestNbt.load(be, be.saveWithoutMetadata(registries), registries);
        helper.assertTrue(be.armed() && ItemStack.matches(named, be.items().getStackInSlot(0)), "再読込で秒読みかペレットの名前が失われた");
        var drops = Block.getDrops(be.getBlockState(), level, pos, be);
        helper.assertValueEqual(drops.size(), 1, "落ちる物の数");
        helper.setBlock(at, Blocks.AIR);
        helper.assertTrue(helper.getEntities(EntityType.ITEM).isEmpty(), "ペレットが別に落ちた");

        ItemStack stack = drops.getFirst();
        helper.setBlock(at, SinguloBlocks.BLACK_HOLE_CHARGE.get());
        BlockItem.updateCustomBlockEntityTag(level, null, pos, stack);
        BlackHoleChargeBlockEntity back = helper.getBlockEntity(at, BlackHoleChargeBlockEntity.class);
        helper.assertValueEqual(back.pellets(), 20, "置き直したときのペレット");
        helper.assertTrue(ItemStack.matches(named, back.items().getStackInSlot(0)), "置き直すとペレットの名前が失われた");
        helper.assertValueEqual(back.seconds(), 45, "置き直したときの秒数");
        helper.assertFalse(back.armed(), "置き直しても秒読みが続いている");
        helper.succeed();
    }

    private static Player visitor(GameTestHelper helper, BlockPos at) {
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setUUID(UUID.randomUUID());
        player.setPos(Vec3.atCenterOf(helper.absolutePos(at)));
        return player;
    }

    private static BlackHoleChargeBlockEntity guarded(GameTestHelper helper, BlockPos at, int pellets, Player owner) {
        var be = place(helper, at, pellets, 60);
        BlockPos pos = helper.absolutePos(at);
        SinguloBlocks.BLACK_HOLE_CHARGE.get().setPlacedBy(helper.getLevel(), pos, be.getBlockState(), owner, ItemStack.EMPTY);
        ((BlackHoleChargeMenu) be.createMenu(1, owner.getInventory(), owner)).clickMenuButton(owner, BlackHoleChargeMenu.GUARD);
        helper.assertTrue(be.guarded(), "置いた人が持ち主専用にできない");
        return be;
    }

    /** 持ち主専用の設定は置いた人だけが変えられる。設定すると、ほかの人は画面を使えず、ホッパーもペレットを抜けない。 */
    @GameTest(template = "empty")
    public static void blackHoleChargeOwnerOnly(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        Player owner = visitor(helper, at.east()), other = visitor(helper, at.west());
        var be = guarded(helper, at, 10, owner);
        var mine = (BlackHoleChargeMenu) be.createMenu(1, owner.getInventory(), owner);
        mine.clickMenuButton(owner, BlackHoleChargeMenu.GUARD);
        helper.assertFalse(be.guarded(), "持ち主が元に戻せない");

        var theirs = (BlackHoleChargeMenu) be.createMenu(2, other.getInventory(), other);
        helper.assertTrue(theirs.stillValid(other) && !theirs.flag(BlackHoleChargeMenu.GUARD_MINE), "だれでも使える間の、ほかの人の画面が違う");
        theirs.clickMenuButton(other, BlackHoleChargeMenu.GUARD);
        helper.assertFalse(be.guarded(), "ほかの人が持ち主専用にして、置いた人を締め出せた");
        mine.clickMenuButton(owner, BlackHoleChargeMenu.GUARD);
        mine.clickMenuButton(owner, BlackHoleChargeMenu.ARM);
        helper.assertFalse(be.mayUse(other) || theirs.stillValid(other), "ほかの人が画面を使い続けられる");
        theirs.clickMenuButton(other, BlackHoleChargeMenu.DISARM);
        helper.assertTrue(be.armed(), "ほかの人が解除できた");
        mine.clickMenuButton(owner, BlackHoleChargeMenu.DISARM);
        helper.assertFalse(be.armed(), "持ち主が解除できない");
        var pipe = helper.getLevel().getCapability(Capabilities.Item.BLOCK, helper.absolutePos(at), Direction.DOWN);
        var pellet = net.neoforged.neoforge.transfer.item.ItemResource.of(pellets(1));
        try (var tx = net.neoforged.neoforge.transfer.transaction.Transaction.openRoot()) {
            helper.assertTrue(pipe != null && pipe.extract(0, pellet, 64, tx) == 0 && pipe.insert(0, pellet, 1, tx) == 1,
                    "ホッパーの出し入れが違う");
            tx.commit();
        }
        helper.assertTrue(be.pellets() == 11, "ホッパーの投入数が違う: " + be.pellets());
        be.release();
        helper.succeed();
    }

    /** 持ち主が壊すと、設定ごとアイテムに戻る。コマンドで置き換えたときも、開かずに消える。 */
    @GameTest(template = "empty")
    public static void blackHoleChargeOwnerTakesItBack(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4), pos = helper.absolutePos(at);
        var level = helper.getLevel();
        Player owner = visitor(helper, at.east());
        var be = guarded(helper, at, 10, owner);
        be.arm();
        BlockState state = be.getBlockState();
        helper.assertTrue(state.onDestroyedByPlayer(level, pos, owner, ItemStack.EMPTY, true, Fluids.EMPTY.defaultFluidState()), "持ち主が壊せない");
        var drops = Block.getDrops(state, level, pos, be, owner, ItemStack.EMPTY);
        helper.assertTrue(drops.size() == 1 && drops.getFirst().get(DataComponents.BLOCK_ENTITY_DATA).copyTagWithoutId().getBooleanOr("guarded", false), "設定がアイテムに残らない");

        guarded(helper, at, 10, owner);
        if (level.getBlockEntity(pos) instanceof Clearable clearable) clearable.clearContent();
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        helper.assertTrue(level.getEntitiesOfClass(ChargeBlackHole.class, new AABB(pos).inflate(4)).isEmpty(), "取り除いただけで開いた");
        helper.succeed();
    }

    /** 持ち主専用の爆弾は、ほかの人が壊しても、人でないものに取り除かれても、秒読みなしで開く。爆弾のアイテムは手に入らない。 */
    @GameTest(template = "huge", batch = "black_hole_charge_trap", timeoutTicks = MicroBlackHole.LIFE + 80)
    public static void blackHoleChargeOpensWhenOthersBreakIt(GameTestHelper helper) {
        clearBosses(helper);
        var level = helper.getLevel();
        Player owner = visitor(helper, AT.above(2)), other = visitor(helper, AT.above(2));
        BlockPos broken = helper.absolutePos(AT), taken = broken.east(3);
        var be = guarded(helper, AT, 0, owner);
        guarded(helper, AT.east(3), 0, owner);
        helper.assertFalse(be.getBlockState().onDestroyedByPlayer(level, broken, other, ItemStack.EMPTY, true, Fluids.EMPTY.defaultFluidState()), "ほかの人が壊すとアイテムになる");
        level.destroyBlock(taken, true);
        for (BlockPos pos : List.of(broken, taken)) {
            helper.assertTrue(level.getBlockState(pos).isAir(), "ブロックが残った");
            helper.assertValueEqual(level.getEntitiesOfClass(ChargeBlackHole.class, new AABB(pos).inflate(0.1)).size(), 1, "その場で開いたブラックホールの数");
        }
        helper.assertTrue(helper.getEntities(EntityType.ITEM).isEmpty(), "爆弾のアイテムが落ちた");
        helper.runAtTickTime(MicroBlackHole.LIFE + 45, () -> {
            helper.assertTrue(holes(helper, 60).isEmpty(), "ブラックホールが閉じない");
            helper.succeed();
        });
    }

    /** 警告を隠す設定でも、秒読みの間は本体が光り、時間になると開く。 */
    @GameTest(template = "huge", batch = "black_hole_charge_silent", timeoutTicks = MicroBlackHole.LIFE + 120)
    public static void blackHoleChargeMuted(GameTestHelper helper) {
        clearBosses(helper);
        var be = place(helper, AT, 0, 1);
        Player player = visitor(helper, AT.above(2));
        var menu = (BlackHoleChargeMenu) be.createMenu(1, player.getInventory(), player);
        menu.clickMenuButton(player, BlackHoleChargeMenu.SILENT);
        menu.clickMenuButton(player, BlackHoleChargeMenu.ARM);
        helper.assertTrue(be.silent() && be.armed(), "警告を隠した秒読みが始まらない");
        helper.assertBlockProperty(AT, BlackHoleChargeBlock.LIT, true);
        menu.clickMenuButton(player, BlackHoleChargeMenu.SILENT);
        helper.assertTrue(be.silent(), "秒読み中に設定を変えられた");
        boolean[] opened = {false};
        helper.onEachTick(() -> opened[0] |= !holes(helper, 1).isEmpty());
        helper.runAtTickTime(MicroBlackHole.LIFE + 75, () -> {
            helper.assertTrue(opened[0] && holes(helper, 60).isEmpty(), "時間になっても開かない");
            helper.succeed();
        });
    }

    /**
     * 開くと、範囲のものを無敵のものや死を防ぐものまで残さず消し、地形を飲み込む。閉じたあとの爆発は、飲み込む半径の外の地形まで崩す。
     * 収納と機械も中身ごと消える。岩盤と封じられた耐圧殻は残る。
     */
    @GameTest(template = "huge", batch = "black_hole_charge_erase", timeoutTicks = MicroBlackHole.LIFE + 80)
    public static void blackHoleChargeErasesEverything(GameTestHelper helper) {
        var level = helper.getLevel();
        clearBosses(helper);
        BlockPos wall = AT.north(2), outer = AT.east(5), chest = AT.south(3);
        BlockPos outerChest = AT.north(5), machine = AT.south(5), obsidian = AT.west(5);
        BlockPos bedrock = AT.west(2), hull = AT.east(2), beacon = AT.west(3);
        helper.setBlock(wall, Blocks.OBSIDIAN);
        helper.setBlock(outer, Blocks.STONE);
        helper.setBlock(obsidian, Blocks.OBSIDIAN);
        helper.setBlock(bedrock, Blocks.BEDROCK);
        helper.setBlock(hull, SinguloBlocks.PRESSURE_HULL.get().defaultBlockState().setValue(PressureHullBlock.SEALED, true));
        helper.setBlock(beacon, SinguloBlocks.LURE_BEACON.get().defaultBlockState().setValue(AbstractMachineBlock.LIT, true));
        helper.setBlock(machine, SinguloBlocks.MACHINES.get(MachineType.PRECISION_ASSEMBLER).get());
        helper.getBlockEntity(machine, MachineBlockEntity.class).assemblyGrid().setStackInSlot(0, new ItemStack(Items.EMERALD));
        for (BlockPos pos : List.of(chest, outerChest)) {
            helper.setBlock(pos, Blocks.CHEST);
            helper.getBlockEntity(pos, ChestBlockEntity.class).setItem(0, new ItemStack(Items.EMERALD, 3));
        }
        helper.setBlock(new BlockPos(2, 1, 7), Blocks.STONE);

        var immortal = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 2, 7));
        immortal.setInvulnerable(true);
        var totem = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(7, 2, 12));
        totem.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        var stand = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(12, 8, 7));
        stand.setInvulnerable(true);
        Vec3 drop = helper.absoluteVec(new Vec3(7.5, 12, 7.5));
        var item = new ItemEntity(level, drop.x, drop.y, drop.z, new ItemStack(Items.NETHER_STAR));
        level.addFreshEntity(item);
        var reward = new ItemEntity(level, drop.x, drop.y - 2, drop.z, new ItemStack(Items.DIAMOND), 0, 0, 0);
        reward.setNoGravity(true);
        reward.getPersistentData().putBoolean(EventHorizonTargets.PROTECTED, true);
        level.addFreshEntity(reward);
        TestScope.of(helper).defer(reward::discard);
        var frame = new ItemFrame(level, helper.absolutePos(outer.above()), Direction.UP);
        level.addFreshEntity(frame);
        List<Entity> prey = List.of(immortal, totem, stand, item, frame);

        place(helper, AT, 0, 0).arm();
        // 落ちた直後に吸い込まれたり、テストの範囲より下へ落ちたりしても見逃さない。
        helper.onEachTick(() -> helper.assertTrue(helper.getEntities(EntityType.ITEM).stream().noneMatch(e -> e.getItem().is(Items.EMERALD)),
                "チェストか精密組立台の中身が落ちた"));
        helper.runAtTickTime(5, () -> {
            helper.assertBlockPresent(Blocks.AIR, AT);
            helper.assertValueEqual(holes(helper, 1).size(), 1, "開いたブラックホールの数");
        });
        helper.runAtTickTime(MicroBlackHole.LIFE - 10, () -> {
            helper.assertBlockPresent(Blocks.AIR, chest);
            helper.assertBlockPresent(Blocks.CHEST, outerChest);
            helper.assertValueEqual(((ChestBlockEntity) helper.getBlockEntity(outerChest, net.minecraft.world.level.block.entity.BlockEntity.class)).getItem(0).getCount(), 3, "外側の箱の中身");
        });
        helper.runAtTickTime(MicroBlackHole.LIFE + 45, () -> {
            for (Entity e : prey) helper.assertTrue(e.isRemoved(), "消えずに残った: " + e);
            for (BlockPos pos : List.of(wall, outer, chest, outerChest, machine, obsidian)) {
                helper.assertBlockPresent(Blocks.AIR, pos);
                helper.assertTrue(level.getBlockEntity(helper.absolutePos(pos)) == null, "ブロックエンティティが残った: " + pos);
            }
            helper.assertBlockPresent(Blocks.BEDROCK, bedrock);
            helper.assertTrue(PressureHullBlock.isSealed(helper.getBlockState(hull)), "封じられた耐圧殻が壊れた");
            helper.assertBlockPresent(SinguloBlocks.LURE_BEACON.get(), beacon);
            helper.assertTrue(helper.getEntities(EntityType.ITEM).equals(List.of(reward)), "ボスの報酬を失ったか、余分なアイテムが落ちた");
            helper.assertTrue(holes(helper, 60).isEmpty(), "ブラックホールが閉じない");
            helper.succeed();
        });
    }

    /** 爆発の外縁で隣の更新が起きても、外れた装置や中身を落とさない。保護されたカメラは支えごと残す。 */
    @GameTest(template = "huge", batch = "black_hole_charge_attached", timeoutTicks = MicroBlackHole.LIFE + 80)
    public static void blackHoleChargeKeepsProtectedAttachmentsAndErasesTheRest(GameTestHelper helper) {
        clearBosses(helper);
        // 中心から√17と√26。必ず飲み込む範囲の外、爆発の範囲内になり、近い側が先に崩れる。
        var support = AT.east(4).below();
        var guarded = AT.west(4).below();
        var camera = SinguloBlocks.SECURITY_CAMERA.get().defaultBlockState();
        helper.setBlock(support.below(), Blocks.BEDROCK);
        helper.setBlock(support, Blocks.STONE);
        helper.setBlock(support.east(), camera.setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(guarded, Blocks.STONE);
        helper.setBlock(guarded.west(), camera.setValue(BlockStateProperties.FACING, Direction.WEST));
        var protectedCamera = helper.absolutePos(guarded.west());
        var sand = AT.north(4).above();
        helper.setBlock(sand.below(), Blocks.BEDROCK);
        helper.setBlock(sand, Blocks.SAND);
        helper.setBlock(sand.above(), Blocks.CACTUS);
        Consumer<ExplosionEvent.Detonate> protect = event -> {
            if (event.getLevel() == helper.getLevel()) event.getAffectedBlocks().remove(protectedCamera);
        };
        NeoForge.EVENT_BUS.addListener(protect);
        TestScope.of(helper).defer(() -> NeoForge.EVENT_BUS.unregister(protect));

        var upper = AT.east().below(4);
        var terminal = SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState();
        helper.setBlock(upper.west(), Blocks.BEDROCK);
        helper.setBlock(upper.below(), terminal);
        helper.setBlock(upper, terminal.setValue(FactoryControllerBlock.HALF, DoubleBlockHalf.UPPER));
        FactoryControllerBlockEntity controller = helper.getBlockEntity(upper.below(), FactoryControllerBlockEntity.class);
        controller.items().setStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM, new ItemStack(SinguloItems.PROGRAM_CARD.get()));

        place(helper, AT, 0, 0).arm();
        helper.onEachTick(() -> helper.assertTrue(helper.getEntities(EntityType.ITEM).isEmpty(), "カメラ、制御ターミナルや中身、サボテンが落ちた"));
        helper.runAtTickTime(MicroBlackHole.LIFE + 45, () -> {
            for (BlockPos pos : List.of(support, support.east(), upper, upper.below(), sand, sand.above())) helper.assertBlockPresent(Blocks.AIR, pos);
            helper.assertBlockPresent(Blocks.STONE, guarded);
            helper.assertBlockPresent(SinguloBlocks.SECURITY_CAMERA.get(), guarded.west());
            helper.succeed();
        });
    }

    /** 飛ばされている間は、遅れて届く位置の通知で引き戻されない（両側が同じ動きを計算している）。開いたあとは通知に従う。 */
    @GameTest(template = "empty")
    public static void flungBlackHoleIgnoresLatePositions(GameTestHelper helper) {
        var from = helper.absolutePos(new BlockPos(2, 2, 2)).getCenter();
        var hole = new ChargeBlackHole(helper.getLevel(), from, 0);
        hole.fling(from.add(20, 0, 0));
        hole.setPos(from.add(4, 0, 0));
        hole.moveOrInterpolateTo(from, 0, 0);
        helper.assertTrue(hole.flying() && hole.position().equals(from.add(4, 0, 0)), "飛んでいる途中で引き戻された: " + hole.position().subtract(from));
        var open = new ChargeBlackHole(helper.getLevel(), from.add(4, 0, 0), 0);
        open.tickCount = 5;
        open.moveOrInterpolateTo(from, 0, 0);
        helper.assertTrue(!open.flying() && open.position().equals(from), "開いたあとの位置の通知に従わない");
        helper.succeed();
    }

    /** 爆弾を跳ね返すボスが影響範囲にいると、開く前に、爆発のダメージも届かない所まで飛ばされる。ボスは傷つかない。 */
    @GameTest(template = "huge", batch = "black_hole_charge_boss", timeoutTicks = MicroBlackHole.LIFE + 120)
    public static void blackHoleChargeIsFlungByBoss(GameTestHelper helper) {
        clearBosses(helper);
        var warden = helper.spawnWithNoFreeWill(SinguloEntities.HORIZON_WARDEN.get(), new BlockPos(7, 1, 3));
        TestScope.of(helper).defer(warden::discard);
        float health = warden.getHealth();
        place(helper, AT, 0, 2).arm();
        double[] nearest = {Double.MAX_VALUE};
        boolean[] opened = {false};
        helper.onEachTick(() -> {
            for (var hole : holes(helper, 80)) {
                if (!hole.flying()) {
                    opened[0] = true;
                    nearest[0] = Math.min(nearest[0], Math.sqrt(warden.getBoundingBox().distanceToSqr(hole.position())));
                }
            }
        });
        helper.runAtTickTime(MicroBlackHole.LIFE + 90, () -> {
            helper.assertTrue(opened[0], "ブラックホールが開かない");
            helper.assertTrue(nearest[0] >= ChargeYield.harmRadius(0), "ボスの近くで開いた: " + nearest[0]);
            helper.assertTrue(warden.isAlive() && warden.getHealth() >= health, "ボスが傷ついた: " + warden.getHealth());
            helper.assertBlockPresent(Blocks.AIR, AT);
            helper.succeed();
        });
    }
}
