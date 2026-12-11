package io.github.genichimaruo.singulo.android;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.android.work.WorkLocationCardItem;
import io.github.genichimaruo.singulo.control.FactoryControllerBlock;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.monitor.StatusLampBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.network.RaidNoticePayload;
import io.github.genichimaruo.singulo.raid.DropPod;
import io.github.genichimaruo.singulo.raid.GravityWellTrapBlock;
import io.github.genichimaruo.singulo.raid.LureBeaconBlockEntity;
import io.github.genichimaruo.singulo.raid.RaidWaves;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.GlowItemFrame;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 0.27.0 の追加を並べた見本のワールドを作る（{@code -Dsingulo.showcase=true} のときだけ。tools/review/showcase.gradle）。
 * 平らな地面へ展示を組み立て、ワールドに印のファイルを残す（2回目からは組み立てない）。組み立てる時は2通り:
 * <ul>
 * <li>{@code -Dsingulo.showcase.build=true}（専用サーバー。画面を開かずに作る）: サーバーが起動したら、開発用のプレイヤー
 *     「Dev」（オフラインの UUID）を持ち主にして組み立て、少し動かしてから保存して止まる</li>
 * <li>そうでなければ、初めて入ったプレイヤーを持ち主にして組み立てる</li>
 * </ul>
 * どちらでも、初めて入ったプレイヤーはクリエイティブにして測量メガネを渡し、出発点へ運ぶ（印のファイルに覚える）。
 *
 * <pre>
 *            北（z が負）: ジャマー塔 / 重力井戸の罠と破砕型 / 防衛戦の舞台（予告の柱・指揮官の吸い取りと合図。奥にシールド） / … / 砲台の射撃場
 *  出発点 ─→ 東へ通路（z = 0）
 *            南（z が正）: 制御ターミナルの表示 / 組立ステーション / 施設転写機 / 降下ポッド
 * </pre>
 *
 * 防衛戦の舞台は、誘引ビーコンを「波の来ない防衛戦」にして、動かない部隊（AI なし）を加える。予告は着く前に書き直すので、
 * ポッドも部隊も降りてこない。展示の個体は印（エンティティのタグ）で探し、いなければ出し直す（倒しても戻る）。
 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class ShowcaseHarness {
    private static final boolean ENABLED = Boolean.getBoolean("singulo.showcase");
    private static final String MARKER = "singulo_showcase_0_27_0.txt", WELCOMED = "singulo_showcase_0_27_0_player.txt";
    /** 画面を開かずに作る（専用サーバー）。組み立てたら {@link #HALT_TICKS} 動かして止まる。 */
    private static final boolean BUILD_ONLY = Boolean.getBoolean("singulo.showcase.build");
    private static final int HALT_TICKS = 200;
    /** 開発用のクライアントのプレイヤー「Dev」のオフラインの UUID（展示の持ち主）。 */
    static final UUID DEV = UUIDUtil.createOfflinePlayerUUID("Dev");
    private static int haltIn = -1;
    private static final int[] BOOTH_X = {8, 26, 44, 62};
    /** 防衛戦の降下ポッド: 南の端の区画に、7秒ごとに落とす。 */
    private static final int POD_X = 62, POD_Z = 11, POD_EVERY = 140;
    /** 砲台の射撃場: 歩く的（ハスク）と浮かぶ的（ブレイズ）を出し続ける。展示の部隊を撃たないよう、離して置く。 */
    private static final int RANGE_X = 81, RANGE_EVERY = 100;
    /** 防衛戦の舞台（北の3つ目）。シールドの塔は奥に置き、ドームの縁のすぐ外に吸う指揮官を立たせる。 */
    private static final int STAGE_X = 44;
    private static final int SHIELD_Z = -60;
    /** 予告を書き直す間隔の余裕（ポッドは着く {@link DropPod#FALL_TICKS} tick 前に出るので、その前に書き直す）。 */
    private static final int WARN_MARGIN = DropPod.FALL_TICKS + 6;
    private static long warnRefreshAt = Long.MIN_VALUE;
    /** 重力井戸の罠を働かせる間隔（休みは 200 tick）と、破砕型の振り切りの構えを解くまで。 */
    private static final int TRAP_EVERY = 220, SHRUG_HOLD = 120;
    private static long shrugSince = -1;
    /** 指揮官の増援の合図: 合図 100 tick、休み 60 tick。 */
    private static final int CALL_CYCLE = 160;
    /** 戦況の知らせ（ボスバーの下）を順に出す間隔と、次に出す番号。 */
    private static final int NOTICE_EVERY = 100;
    private static long noticeAt = Long.MIN_VALUE;
    private static int noticeStep;

    private static final String TAG_JAM = "singulo_showcase_jam", TAG_BREAKER = "singulo_showcase_breaker",
            TAG_DRAIN = "singulo_showcase_drain", TAG_CALL = "singulo_showcase_call";

    private static ServerPlayer pending;
    private static int ground;
    private static int tick;

    private ShowcaseHarness() {}

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (ENABLED && event.getEntity() instanceof ServerPlayer sp) pending = sp;
    }

    /** 画面を開かずに作る: 起動したら Dev の代わりの FakePlayer で組み立てる。 */
    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (!ENABLED || !BUILD_ONLY) return;
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        ground = surface(level);
        if (!Files.exists(marker(server, MARKER))) {
            ServerPlayer owner = FakePlayerFactory.get(level, new GameProfile(DEV, "Dev"));
            build(server, level, owner);
            mark(server, MARKER);
            Singulo.LOGGER.info("SINGULO_SHOWCASE_BUILT");
        } else {
            Singulo.LOGGER.info("SINGULO_SHOWCASE_ALREADY_BUILT");
        }
        haltIn = HALT_TICKS;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        if (pending != null && pending.isAlive()) {
            ServerPlayer player = pending;
            pending = null;
            ground = surface(level);
            if (!Files.exists(marker(server, MARKER))) {
                build(server, level, player);
                mark(server, MARKER);
                Singulo.LOGGER.info("SINGULO_SHOWCASE_BUILT");
            }
            if (!Files.exists(marker(server, WELCOMED))) {
                welcome(level, player);
                mark(server, WELCOMED);
            }
        }
        if (ground != 0 && Files.exists(marker(server, MARKER))) {
            tick++;
            stage(level);                                         // 予告の書き直しは毎 tick 確かめる（ポッドを出させない）
            if (tick % 20 == 0) puppets(level);
            if (tick % TRAP_EVERY == 0) springTrap(level);
            if (tick % POD_EVERY == 0) dropGalleryPods(level);
            if (tick % RANGE_EVERY == 0) feedRange(level);
        } else if (ground == 0 && Files.exists(marker(server, MARKER))) {
            ground = surface(level);                              // 2回目からの起動: 展示を動かすために地面の高さを測る
        }
        if (haltIn > 0 && --haltIn == 0) {
            Singulo.LOGGER.info("SINGULO_SHOWCASE_SAVED");
            server.halt(false);
        }
    }

    private static Path marker(MinecraftServer server, String name) {
        return server.getWorldPath(LevelResource.ROOT).resolve(name);
    }

    private static void mark(MinecraftServer server, String name) {
        try {
            Files.writeString(marker(server, name), "done\n");
        } catch (java.io.IOException e) {
            Singulo.LOGGER.warn("Showcase marker not written", e);
        }
    }

    /** 初めて入ったプレイヤー: クリエイティブにして測量メガネを渡し、出発点へ。 */
    private static void welcome(ServerLevel level, ServerPlayer player) {
        player.setGameMode(GameType.CREATIVE);
        player.getInventory().add(stack("survey_glasses"));
        player.teleportTo(level, -2.5, ground, 0.5, java.util.Set.of(), -90, 15, false);
    }

    /** 平らな地面の上の高さ（出発点で測る）。 */
    private static int surface(ServerLevel level) {
        level.getChunk(0, 0);
        for (int y = level.getMaxY(); y > level.getMinY(); y--) {
            if (!level.getBlockState(new BlockPos(0, y, 0)).isAir()) return y + 1;
        }
        return level.getMinY() + 4;
    }

    private static BlockPos at(int x, int dy, int z) {
        return new BlockPos(x, ground + dy, z);
    }

    private static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    private static void set(ServerLevel level, BlockPos pos, Block block) {
        set(level, pos, block.defaultBlockState());
    }

    // ------------------------------------------------------------------ 組み立て

    private static void build(MinecraftServer server, ServerLevel level, ServerPlayer player) {
        for (int cx = -2; cx <= 6; cx++) {
            for (int cz = -5; cz <= 2; cz++) level.getChunk(cx, cz);
        }
        var rules = level.getGameRules();
        rules.set(GameRules.SPAWN_MOBS, false, server);
        rules.set(GameRules.ADVANCE_WEATHER, false, server);
        rules.set(GameRules.ADVANCE_TIME, true, server);
        server.setDifficulty(Difficulty.NORMAL, true);
        level.resetWeatherCycle();
        level.dimensionType().defaultClock().ifPresent(clock -> server.clockManager().setTotalTicks(clock, 5000));

        // 通路と、区画の床
        for (int x = -4; x <= 88; x++) {
            for (int z = -1; z <= 1; z++) set(level, at(x, -1, z), Blocks.SMOOTH_STONE);
        }
        for (int bx : BOOTH_X) booth(level, bx, 3, 19);
        for (int i = 0; i < 3; i++) booth(level, BOOTH_X[i], -19, -3);
        booth(level, RANGE_X, -19, -3);
        for (int x = STAGE_X - 7; x <= STAGE_X + 7; x++) {           // 舞台は吸う指揮官の所まで延ばす
            for (int z = -25; z <= -20; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
        }

        UUID owner = player.getUUID();
        control(level, BOOTH_X[0], owner);
        station(level, BOOTH_X[1]);
        imprinters(level, BOOTH_X[2]);
        podGallery(level);
        jammer(level, BOOTH_X[0]);
        traps(level, BOOTH_X[1]);
        defenseStage(level);
        turretRange(level);
        chest(level);
    }

    private static void booth(ServerLevel level, int bx, int z0, int z1) {
        for (int x = bx - 7; x <= bx + 7; x++) {
            for (int z = z0; z <= z1; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
        }
    }

    /** 区画の前の、名前の看板（通路を向く）。 */
    private static void label(ServerLevel level, int x, int z, Direction facing, String text) {
        BlockPos post = at(x, 0, z);
        set(level, post, Blocks.POLISHED_DEEPSLATE);
        BlockPos sign = post.relative(facing);
        set(level, sign, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, facing));
        if (level.getBlockEntity(sign) instanceof HoloSignBlockEntity be) {
            be.setText(text);
            be.setMode(HoloSignBlockEntity.MODE_LABEL);
        }
    }

    /** 機械の横に付けるホログラム看板。 */
    private static BlockPos sign(ServerLevel level, BlockPos machine, Direction out, String text, int mode) {
        BlockPos p = machine.relative(out);
        set(level, p, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, out));
        if (level.getBlockEntity(p) instanceof HoloSignBlockEntity be) {
            be.setText(text);
            be.setMode(mode);
        }
        return p;
    }

    private static void energy(ServerLevel level, BlockPos pos) {
        set(level, pos, SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
    }

    /**
     * 制御ターミナルの表示: 付けた先に装置のない状態表示灯3つと看板2枚を、プログラム（{@code set_lamp}・{@code set_sign}）で書く。
     * 看板1は「名前だけ」の表示（手動の状態と行が出るか）、看板2は詳しい表示で、色なしの行と色つきの行を交互に出す。
     */
    private static void control(ServerLevel level, int bx, UUID owner) {
        label(level, bx, 3, Direction.NORTH, "制御ターミナル: set_lamp・set_sign");
        BlockPos terminal = at(bx - 5, 0, 10);
        BlockState lower = SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState().setValue(FactoryControllerBlock.FACING, Direction.NORTH);
        set(level, terminal, lower);
        set(level, terminal.above(), lower.setValue(FactoryControllerBlock.HALF, DoubleBlockHalf.UPPER));
        energy(level, terminal.below());
        List<BlockPos> lamps = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            BlockPos post = at(bx - 2 + i * 2, 0, 10);
            set(level, post, Blocks.POLISHED_DEEPSLATE);
            BlockPos lamp = post.north();
            set(level, lamp, SinguloBlocks.STATUS_LAMP.get().defaultBlockState().setValue(StatusLampBlock.FACING, Direction.NORTH));
            lamps.add(lamp);
        }
        BlockPos post1 = at(bx + 5, 0, 10), post2 = at(bx + 5, 0, 14);
        set(level, post1, Blocks.POLISHED_DEEPSLATE);
        set(level, post2, Blocks.POLISHED_DEEPSLATE);
        BlockPos sign1 = sign(level, post1, Direction.NORTH, "Label mode", HoloSignBlockEntity.MODE_LABEL);
        BlockPos sign2 = sign(level, post2, Direction.WEST, "Detail mode", HoloSignBlockEntity.MODE_DETAIL);
        if (level.getBlockEntity(terminal) instanceof FactoryControllerBlockEntity be) {
            be.setOwner(owner);
            ItemStack card = stack("program_card");
            ProgramCardItem.setSource(card, """
                    st = ["run", "idle", "warn", "stop", "off"]
                    i = 0
                    while True:
                        s = st[i % 5]
                        set_lamp("l1", s)
                        set_lamp("l2", st[(i + 1) % 5])
                        set_lamp("l3", st[(i + 2) % 5])
                        set_sign("s1", "Furnace", s, "FE " + str(100 - (i % 5) * 20) + "%")
                        if i % 2 == 0:
                            set_sign("s2", "Line only", None, "no colour " + str(i))
                        else:
                            set_sign("s2", "Detail", "warn", "manual " + str(i))
                        i += 1
                        wait(2)
                    """);
            be.items().setStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM, card);
            String[] names = {"l1", "l2", "l3", "s1", "s2"};
            List<BlockPos> points = new ArrayList<>(lamps);
            points.add(sign1);
            points.add(sign2);
            for (int i = 0; i < names.length; i++) {
                ItemStack location = new ItemStack(SinguloItems.WORK_LOCATION_CARD.get());
                WorkLocationCardItem.record(location, level, points.get(i), level.getBlockState(points.get(i)).getBlock());
                location.set(DataComponents.CUSTOM_NAME, Component.literal(names[i]));
                be.items().setStackInSlot(1 + i, location);
            }
            be.configureForTest();
        }
    }

    /** 組立ステーション: 電力つきのステーションと、しゃがんで右クリックで入れられる物の箱。 */
    private static void station(ServerLevel level, int bx) {
        label(level, bx, 3, Direction.NORTH, "組立ステーション: しゃがんで右クリックで入れる");
        BlockPos station = at(bx, 0, 11);
        set(level, station, SinguloBlocks.ANDROID_STATION.get());
        energy(level, station.below());
        BlockPos box = at(bx + 3, 0, 9);
        set(level, box, Blocks.CHEST);
        if (level.getBlockEntity(box) instanceof ChestBlockEntity chest) {
            int slot = 0;
            for (Item item : BuiltInRegistries.ITEM) {
                if (slot >= chest.getContainerSize()) break;
                if (!BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(Singulo.MODID)) continue;
                ItemStack s = new ItemStack(item);
                if (AndroidStationBlockEntity.quickSlot(s) < 0) continue;
                s.setCount(Math.min(s.getMaxStackSize(), 8));
                chest.setItem(slot++, s);
            }
        }
    }

    /** 施設転写機: 4段階のアイコンを額縁に並べ、使う分を箱に入れる（平らなワールドには本来の遺構の所がない）。 */
    private static void imprinters(ServerLevel level, int bx) {
        label(level, bx, 3, Direction.NORTH, "施設転写機（段階2〜5）");
        for (int x = bx - 4; x <= bx + 4; x++) {
            for (int y = 0; y <= 3; y++) set(level, at(x, y, 12), Blocks.POLISHED_DEEPSLATE);
        }
        for (int i = 0; i < 4; i++) {
            BlockPos at = at(bx - 3 + i * 2, 1, 11);
            GlowItemFrame frame = new GlowItemFrame(level, at, Direction.NORTH);
            frame.setItem(stack("facility_imprinter_" + (i + 2)));
            level.addFreshEntity(frame);
        }
        BlockPos box = at(bx, 0, 9);
        set(level, box, Blocks.CHEST);
        if (level.getBlockEntity(box) instanceof ChestBlockEntity chest) {
            for (int i = 0; i < 4; i++) {
                ItemStack s = stack("facility_imprinter_" + (i + 2));
                s.setCount(Math.min(s.getMaxStackSize(), 4));
                chest.setItem(i, s);
            }
        }
    }

    /** 降下ポッド: 着地点と名前の看板。落とすのは起動しているあいだ。 */
    private static void podGallery(ServerLevel level) {
        label(level, POD_X, 3, Direction.NORTH, "防衛戦の降下ポッド");
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) set(level, at(POD_X + dx, -1, POD_Z + dz), Blocks.GRAY_CONCRETE);
        }
    }

    /** ジャマー塔: 電力つきの塔と、届く所に立つ遺構のアンドロイド（展示の個体。8秒ごとに妨害の波を出す）。 */
    private static void jammer(ServerLevel level, int bx) {
        label(level, bx, -3, Direction.SOUTH, "待ち伏せジャマー塔");
        BlockPos tower = at(bx - 2, 0, -11);
        set(level, tower, SinguloBlocks.JAMMER_TOWER.get());
        energy(level, tower.below());
    }

    /** 重力井戸の罠: 働かせる罠（破砕型が立つ）と、比べるための働かない罠。 */
    private static void traps(ServerLevel level, int bx) {
        label(level, bx, -3, Direction.SOUTH, "重力井戸の罠・破砕型");
        set(level, trapPos(bx), SinguloBlocks.GRAVITY_WELL_TRAP.get());
        set(level, at(bx - 5, 0, -8), SinguloBlocks.GRAVITY_WELL_TRAP.get());
    }

    private static BlockPos trapPos(int bx) {
        return at(bx, 0, -12);
    }

    private static BlockPos beaconPos() {
        return at(STAGE_X, 0, -10);
    }

    private static BlockPos shieldCore() {
        return at(STAGE_X, 0, SHIELD_Z);
    }

    /** 防衛戦の舞台: 誘引ビーコン（波の来ない防衛戦）と、奥のシールドの塔（電力と触媒つき）。 */
    private static void defenseStage(ServerLevel level) {
        label(level, STAGE_X, -3, Direction.SOUTH, "防衛戦: 予告の柱・指揮官");
        BlockPos beacon = beaconPos();
        set(level, beacon, SinguloBlocks.LURE_BEACON.get());
        energy(level, beacon.below());
        BlockPos core = shieldCore();
        for (var e : Blueprints.layout(Blueprints.Kind.SHIELD_TOWER, core, Direction.SOUTH, 9).entrySet()) {
            set(level, e.getKey(), e.getValue());
        }
        if (level.getBlockEntity(core) instanceof ShieldTowerBlockEntity shield) {
            shield.energy().setEnergy(shield.energy().getMaxEnergyStored());
            shield.catalystSlot().insertItem(0, stack("time_crystal_catalyst"), false);
        }
    }

    /** 砲台の射撃場: 粒子ビーム砲台と対空レーザー塔（電力つき）。 */
    private static void turretRange(ServerLevel level) {
        label(level, RANGE_X, -3, Direction.SOUTH, "砲台の射撃場");
        BlockPos turret = at(RANGE_X - 4, 0, -7);
        set(level, turret, SinguloBlocks.BEAM_TURRET.get());
        energy(level, turret.below());
        sign(level, turret, Direction.SOUTH, "粒子ビーム砲台", HoloSignBlockEntity.MODE_DETAIL);
        BlockPos tower = at(RANGE_X + 4, 0, -7);
        set(level, tower, SinguloBlocks.ANTI_AIR_LASER_TOWER.get());
        energy(level, tower.below());
        sign(level, tower, Direction.SOUTH, "対空レーザー塔", HoloSignBlockEntity.MODE_DETAIL);
    }

    /** 出発点の箱: 0.27.0 で足した物と、展示で使う物。 */
    private static void chest(ServerLevel level) {
        String[] ids = {"facility_imprinter_2", "facility_imprinter_3", "facility_imprinter_4", "facility_imprinter_5",
                "jammer_tower", "gravity_well_trap", "lure_beacon", "beam_turret", "anti_air_laser_tower",
                "factory_controller", "program_card", "work_location_card", "status_lamp", "holo_sign",
                "android_station", "creative_energy_source", "survey_glasses"};
        BlockPos pos = at(-3, 0, 2);
        set(level, pos, Blocks.CHEST);
        label(level, -3, 4, Direction.NORTH, "0.27.0 の追加アイテム");
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            int slot = 0;
            for (String id : ids) {
                ItemStack s = stack(id);
                if (!s.isEmpty() && slot < chest.getContainerSize()) {
                    s.setCount(Math.min(s.getMaxStackSize(), 16));
                    chest.setItem(slot++, s);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 起動しているあいだ

    /**
     * 防衛戦の舞台: ビーコンを防衛戦にしておき、落ちる場所の予告を着く前に書き直す（ポッドは出ない）。
     * 指揮官の所（赤）と、ふつうの部隊の所（橙）。着く時刻をずらし、柱の太さと輪の大きさが違って見えるようにする。
     */
    private static void stage(ServerLevel level) {
        BlockPos pos = beaconPos();
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof LureBeaconBlockEntity be) || !be.active()) return;
        long now = level.getGameTime();
        if (now < warnRefreshAt) return;
        int[][] spots = {{0, -9}, {-7, -6}, {7, -6}, {-4, -3}, {4, -3}};
        var registries = level.registryAccess();
        CompoundTag saved = be.saveWithoutMetadata(registries);
        ListTag drops = new ListTag();
        long first = Long.MAX_VALUE;
        for (int i = 0; i < spots.length; i++) {
            CompoundTag drop = new CompoundTag();
            drop.putDouble("x", pos.getX() + spots[i][0] + 0.5);
            drop.putDouble("y", pos.getY());
            drop.putDouble("z", pos.getZ() + spots[i][1] + 0.5);
            drop.putString("kind", "blade");
            drop.putInt("role", i == 0 ? RaidWaves.ROLE_COMMANDER : RaidWaves.ROLE_NORMAL);
            long land = now + LureBeaconBlockEntity.WARN_TICKS - i * 15L;
            drop.putLong("land", land);
            drops.add(drop);
            first = Math.min(first, land);
        }
        saved.put("pending", drops);
        saved.putLong("next_wave_at", now + 1_000_000);
        be.loadWithComponents(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, registries, saved));
        be.setChanged();
        warnRefreshAt = first - WARN_MARGIN;
    }

    /** 展示の個体: いなければ出し、防衛戦の印を付け直す（印は保存しない）。毎秒。 */
    private static void puppets(ServerLevel level) {
        // ジャマー塔の届く所の、遺構のアンドロイド
        puppet(level, TAG_JAM, SinguloEntities.WHIP_ANDROID.get(), at(BOOTH_X[0] + 3, 0, -12), 180);
        // 防衛戦: ビーコンを防衛戦にして（波は来ない）、部隊の個体を加える
        BlockPos beaconPos = beaconPos();
        if (!level.isLoaded(beaconPos) || !(level.getBlockEntity(beaconPos) instanceof LureBeaconBlockEntity beacon)) return;
        RuinAndroid breaker = puppet(level, TAG_BREAKER, SinguloEntities.BLADE_ANDROID.get(), trapPos(BOOTH_X[1]).east(2), 270);
        RuinAndroid drain = puppet(level, TAG_DRAIN, SinguloEntities.KATANA_ANDROID.get(), at(STAGE_X, 0, -23), 180);
        RuinAndroid call = puppet(level, TAG_CALL, SinguloEntities.KATANA_ANDROID.get(), at(STAGE_X - 5, 0, -14), 180);
        if (!beacon.active()) {
            beacon.start(level, 5);
            warnRefreshAt = Long.MIN_VALUE;
        }
        GlobalPos at = GlobalPos.of(level.dimension(), beaconPos);
        for (RuinAndroid r : new RuinAndroid[] {breaker, drain, call}) {
            if (r == null) continue;
            if (!r.raider()) beacon.adoptForTest(level, r);         // 波が来ないようにもする
            if (r != breaker && !r.raidCommander()) r.joinRaid(at, r.raidSession(), 1, true);
        }
        long now = level.getGameTime();
        if (breaker != null) {
            breaker.setRaidBreaker(true);
            if (breaker.raidShrugging()) {
                if (shrugSince < 0) shrugSince = now;
                if (now - shrugSince >= SHRUG_HOLD) {               // 振り切りの一撃のかわりに、構えを解く
                    breaker.endRaidShrug();
                    shrugSince = -1;
                }
            }
        }
        if (drain != null && level.getBlockEntity(shieldCore()) instanceof ShieldTowerBlockEntity shield) {
            shield.energy().setEnergy(shield.energy().getMaxEnergyStored());
            drain.setRaidDrain(shield.formed() ? shield.axis() : shieldCore().south(2));
        }
        if (call != null) call.setRaidCalling(now % CALL_CYCLE < 100);
        if (now >= noticeAt) {
            noticeAt = now + NOTICE_EVERY;
            notices(level, beacon, beaconPos, drain, call, noticeStep++);
        }
    }

    /**
     * 戦況の知らせを順に出す（波は来ないので、ここで代わりに送る）。矢印は予告の柱（{@link #stage} の場所。指揮官は
     * 赤い柱）と、吸う・合図する指揮官を指す。2行の重なりと3つの色が見えるよう、組にして出す。
     */
    private static void notices(ServerLevel level, LureBeaconBlockEntity beacon, BlockPos pos, RuinAndroid drain, RuinAndroid call, int step) {
        int t = LureBeaconBlockEntity.NOTICE_TICKS;
        switch (step % 4) {
            case 0 -> {
                beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.wave", 3, 12), RaidNoticePayload.INFO,
                        List.of(pos.offset(-7, 0, -6), pos.offset(7, 0, -6), pos.offset(-4, 0, -3)), t + 20);
                beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.next_commander"), RaidNoticePayload.DANGER,
                        List.of(pos.offset(0, 0, -9)), t + 20);
            }
            case 1 -> {
                if (call != null) beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.calling"), RaidNoticePayload.DANGER,
                        List.of(call.blockPosition()), t);
                beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.reinforce", 4), RaidNoticePayload.DANGER,
                        List.of(pos.offset(4, 0, -3)), t);
            }
            case 2 -> {
                if (drain != null) beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.draining"), RaidNoticePayload.DANGER,
                        List.of(drain.blockPosition()), t);
                beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.shield_down", 20), RaidNoticePayload.DANGER, List.of(), t);
            }
            default -> beacon.notice(level, Component.translatable("gui.singulo.lure_beacon.call_stopped"), RaidNoticePayload.GOOD, List.of(), t - 20);
        }
    }

    /** 印の付いた展示の個体（いなければ動かない個体を出す）。 */
    private static RuinAndroid puppet(ServerLevel level, String tag, EntityType<? extends RuinAndroid> type, BlockPos pos, float yaw) {
        if (!level.isLoaded(pos)) return null;
        for (RuinAndroid r : level.getEntitiesOfClass(RuinAndroid.class, new AABB(pos).inflate(16), r -> r.entityTags().contains(tag))) {
            if (r.isAlive()) return r;
        }
        RuinAndroid a = type.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (a == null) return null;
        a.snapTo(Vec3.atBottomCenterOf(pos), yaw, 0);
        a.setYHeadRot(yaw);
        a.setYBodyRot(yaw);
        a.setPersistenceRequired();
        a.setNoAi(true);
        a.setInvulnerable(true);
        a.addTag(tag);
        level.addFreshEntity(a);
        return a;
    }

    /**
     * 重力井戸の罠を働かせる。破砕型は {@code SHRUG_AFTER}（3）回受けると振り切りの構えになる。展示では毎回の働きで構えを
     * 見せたいので、働かせる前に2回ぶん数えておく。
     */
    private static void springTrap(ServerLevel level) {
        BlockPos pos = trapPos(BOOTH_X[1]);
        if (!level.isLoaded(pos)) return;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof GravityWellTrapBlock) || !state.getValue(AbstractMachineBlock.LIT)) return;
        for (RuinAndroid r : level.getEntitiesOfClass(RuinAndroid.class, new AABB(pos).inflate(GravityWellTrapBlock.RADIUS),
                r -> r.entityTags().contains(TAG_BREAKER) && r.raidBreaker() && !r.raidShrugging())) {
            r.raidResistsDisruption();
            r.raidResistsDisruption();
        }
        GravityWellTrapBlock.spring(level, pos, state);
    }

    /** 射撃場の的: 歩くハスクと、空に浮かぶブレイズ（動かない）を、いなければ1体ずつ出す。 */
    private static void feedRange(ServerLevel level) {
        BlockPos c = at(RANGE_X, 0, -13);
        if (!level.isLoaded(c)) return;
        var area = new AABB(c).inflate(12, 14, 9);
        var rnd = level.getRandom();
        if (level.getEntitiesOfClass(Husk.class, area, Entity::isAlive).isEmpty()) {
            var husk = EntityType.HUSK.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            if (husk != null) {
                husk.snapTo(c.getX() - 6 + rnd.nextInt(13) + 0.5, c.getY(), c.getZ() - 5 + rnd.nextInt(4) + 0.5, rnd.nextFloat() * 360, 0);
                husk.setPersistenceRequired();
                level.addFreshEntity(husk);
            }
        }
        if (level.getEntitiesOfClass(Blaze.class, area, Entity::isAlive).isEmpty()) {
            var blaze = EntityType.BLAZE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            if (blaze != null) {
                blaze.snapTo(c.getX() - 8 + rnd.nextInt(17) + 0.5, c.getY() + 5 + rnd.nextInt(6), c.getZ() - 5 + rnd.nextInt(10) + 0.5, 0, 0);
                blaze.setNoAi(true);
                blaze.setNoGravity(true);
                blaze.setPersistenceRequired();
                level.addFreshEntity(blaze);
            }
        }
    }

    /** 着地点へポッドを落とす（扉は通路の側へ向ける）。 */
    private static void dropGalleryPods(ServerLevel level) {
        BlockPos p = at(POD_X, 0, POD_Z);
        if (!level.isLoaded(p)) return;
        var pod = new DropPod(level, Vec3.atBottomCenterOf(p));
        pod.faceToward(Vec3.atBottomCenterOf(at(POD_X, 0, 0)));
        level.addFreshEntity(pod);
    }

    private static ItemStack stack(String id) {
        Item item = BuiltInRegistries.ITEM.getValue(Singulo.id(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}
