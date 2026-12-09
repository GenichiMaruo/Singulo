package io.github.genichimaruo.singulo.android;

import com.mojang.authlib.GameProfile;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.program.ProgramCardItem;
import io.github.genichimaruo.singulo.astro.ObservatoryBlockEntity;
import io.github.genichimaruo.singulo.astro.SpaceRecords;
import io.github.genichimaruo.singulo.control.FactoryControllerBlock;
import io.github.genichimaruo.singulo.control.FactoryControllerBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyTraits;
import io.github.genichimaruo.singulo.genesis.GenesisGalaxies;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlock;
import io.github.genichimaruo.singulo.gravity.GravityLiftBlockEntity;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.monitor.StatusLampBlock;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import io.github.genichimaruo.singulo.ruin.OrbitalDropPodPiece;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 0.26.0 の追加をすべて並べた見本のワールドを作る（{@code -Dsingulo.showcase=true} のときだけ。tools/review/showcase.gradle）。
 * 平らな地面へ展示を組み立て、ワールドに印のファイルを残す（2回目からは組み立てない）。組み立てる時は2通り:
 * <ul>
 * <li>{@code -Dsingulo.showcase.build=true}（専用サーバー。画面を開かずに作る）: サーバーが起動したら、開発用のプレイヤー
 *     「Dev」（オフラインの UUID）を持ち主にして組み立て、少し動かしてから保存して止まる</li>
 * <li>そうでなければ、初めて入ったプレイヤーを持ち主にして組み立てる</li>
 * </ul>
 * どちらでも、初めて入ったプレイヤーはクリエイティブにして測量メガネを渡し、出発点へ運ぶ（印のファイルに覚える）。
 * 起動しているあいだは、支援型の展示で仲間が傷つき・戦う状態を周期的に作り、ドローン・鼓舞・障壁がいつでも見られるようにする。
 *
 * <pre>
 *            北（z が負）: 待機ドック / 銀河ホロ投影台 / 防衛（ビーコン・対空・建て直し） / 落下ポッドと墜落衛星
 *  出発点 ─→ 東へ通路（z = 0）
 *            南（z が正）: 重力リフト / 支援型メリス / 電波望遠鏡（天文観測所） / 制御ターミナル・工場モニター・状態表示灯
 * </pre>
 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class ShowcaseHarness {
    private static final boolean ENABLED = Boolean.getBoolean("singulo.showcase");
    private static final String MARKER = "singulo_showcase_0_26_0.txt", WELCOMED = "singulo_showcase_0_26_0_player.txt";
    /** 画面を開かずに作る（専用サーバー）。組み立てたら {@link #HALT_TICKS} 動かして止まる。 */
    private static final boolean BUILD_ONLY = Boolean.getBoolean("singulo.showcase.build");
    private static final int HALT_TICKS = 200;
    /** 開発用のクライアントのプレイヤー「Dev」のオフラインの UUID（展示の持ち主）。 */
    static final UUID DEV = UUIDUtil.createOfflinePlayerUUID("Dev");
    private static int haltIn = -1;
    private static final int[] BOOTH_X = {8, 26, 44, 62};
    /** 防衛戦の降下ポッド（0.27.0）。あとから足したので、目印を別にして、作ってある世界にも足す。 */
    private static final String POD_MARKER = "singulo_showcase_0_27_0_pods.txt";
    private static final int POD_X = 81;
    private static final int POD_Z = 11, POD_EVERY = 140;
    private static int podTick;
    /** 砲台の射撃場（0.27.0）: 粒子ビーム砲台と対空レーザー塔に、歩く的（ハスク）と浮かぶ的（ブレイズ）を出し続ける。 */
    private static final String RANGE_MARKER = "singulo_showcase_0_27_0_turrets.txt";
    private static final int RANGE_X = 81, RANGE_EVERY = 100;

    private static ServerPlayer pending;
    private static int ground;
    // 支援型の展示（起動しているあいだだけ動かす）
    private static final List<UUID> medicDemo = new ArrayList<>();
    private static UUID dummy;
    private static int demoTick;
    /** 支援型の展示の探し直し（-1 = まだ入っていない）。 */
    private static int demoRetry = -1;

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
        podGallery(server, level);
        turretRange(server, level);
        haltIn = HALT_TICKS;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (!ENABLED) return;
        MinecraftServer server = event.getServer();
        if (pending != null && pending.isAlive()) {
            ServerPlayer player = pending;
            pending = null;
            ServerLevel level = server.overworld();
            ground = surface(level);
            if (!Files.exists(marker(server, MARKER))) {
                build(server, level, player);
                mark(server, MARKER);
                Singulo.LOGGER.info("SINGULO_SHOWCASE_BUILT");
            } else {
                findDemo(level);
            }
            podGallery(server, level);
            turretRange(server, level);
            demoRetry = 0;
            if (!Files.exists(marker(server, WELCOMED))) {
                welcome(level, player);
                mark(server, WELCOMED);
            }
        }
        if (!medicDemo.isEmpty() && ++demoTick % 20 == 0) runMedicDemo(server.overworld());
        // 支援型の展示の個体が入った直後に読み込まれていなければ、見つかるまで2秒ごとに探し直す
        if (medicDemo.isEmpty() && demoRetry >= 0 && ++demoRetry % 40 == 0 && Files.exists(marker(server, MARKER))) {
            findDemo(server.overworld());
        }
        if (++podTick % POD_EVERY == 0 && Files.exists(marker(server, POD_MARKER))) dropGalleryPods(server.overworld());
        if (podTick % RANGE_EVERY == 0 && Files.exists(marker(server, RANGE_MARKER))) feedRange(server.overworld());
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
        player.teleportTo(level, -2.5, ground, 0.5, -90, 15);
    }

    /** 平らな地面の上の高さ（出発点で測る）。 */
    private static int surface(ServerLevel level) {
        level.getChunk(0, 0);
        for (int y = level.getMaxBuildHeight() - 1; y > level.getMinBuildHeight(); y--) {
            if (!level.getBlockState(new BlockPos(0, y, 0)).isAir()) return y + 1;
        }
        return level.getMinBuildHeight() + 4;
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
            for (int cz = -3; cz <= 3; cz++) level.getChunk(cx, cz);
        }
        var rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(true, server);
        server.setDifficulty(Difficulty.NORMAL, true);
        level.setWeatherParameters(120000, 0, false, false);
        level.setDayTime(5000);

        // 通路と、区画の床
        for (int x = -4; x <= 76; x++) {
            for (int z = -1; z <= 1; z++) set(level, at(x, -1, z), Blocks.SMOOTH_STONE);
        }
        for (int bx : BOOTH_X) {
            for (int x = bx - 7; x <= bx + 7; x++) {
                for (int z = 3; z <= 19; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
                for (int z = -19; z <= -3; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
            }
        }

        UUID owner = player.getUUID();
        lifts(level, BOOTH_X[0]);
        medic(level, BOOTH_X[1], owner);
        observatory(server, level, BOOTH_X[2], player);
        control(level, BOOTH_X[3], owner);
        dock(level, BOOTH_X[0], player);
        projectors(server, level, BOOTH_X[1]);
        defense(level, BOOTH_X[2]);
        dropPods(level, BOOTH_X[3]);
        chest(level);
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

    /** 機械の横に付ける状態表示灯（裏の machine を見張る）。 */
    private static void lamp(ServerLevel level, BlockPos machine, Direction out) {
        set(level, machine.relative(out), SinguloBlocks.STATUS_LAMP.get().defaultBlockState().setValue(StatusLampBlock.FACING, out));
    }

    /** 機械の横に付けるホログラム看板（名前と様子）。 */
    private static void sign(ServerLevel level, BlockPos machine, Direction out, String text) {
        BlockPos p = machine.relative(out);
        set(level, p, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, out));
        if (level.getBlockEntity(p) instanceof HoloSignBlockEntity be) {
            be.setText(text);
            be.setMode(HoloSignBlockEntity.MODE_DETAIL);
        }
    }

    private static void energy(ServerLevel level, BlockPos pos) {
        set(level, pos, SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
    }

    /** 重力リフト: 上向き（高さ12、ゆっくり）と、柱の横から斜めに上る道（速い）。光の見た目の3種類（光の筒・環の列・六角の導管）を並べる。 */
    private static void lifts(ServerLevel level, int bx) {
        label(level, bx, 3, Direction.NORTH, "重力リフト");
        BlockPos up = at(bx - 3, 0, 10);
        set(level, up, SinguloBlocks.GRAVITY_LIFT.get().defaultBlockState().setValue(GravityLiftBlock.FACING, Direction.UP));
        energy(level, up.east());
        if (level.getBlockEntity(up) instanceof GravityLiftBlockEntity be) {
            be.setLimit(12);
            be.setSpeed(1);
        }
        lamp(level, up, Direction.WEST);
        sign(level, up, Direction.NORTH, "光の筒（初め）");
        String[] styles = {"環の列", "六角の導管"};
        for (int style = 1; style < GravityLiftBlockEntity.STYLES; style++) {
            BlockPos lift = at(bx + (style - 1) * 3, 0, 8);
            set(level, lift, SinguloBlocks.GRAVITY_LIFT.get().defaultBlockState().setValue(GravityLiftBlock.FACING, Direction.UP));
            energy(level, lift.east());
            if (level.getBlockEntity(lift) instanceof GravityLiftBlockEntity be) {
                be.setLimit(10);
                be.setStyle(style);
            }
            sign(level, lift, Direction.NORTH, styles[style - 1]);
        }
        // 横向き・斜め（柱の横から東へ）
        for (int y = 0; y <= 2; y++) set(level, at(bx + 2, y, 14), Blocks.POLISHED_ANDESITE);
        BlockPos side = at(bx + 3, 1, 14);
        energy(level, at(bx + 2, 1, 14));
        set(level, side, SinguloBlocks.GRAVITY_LIFT.get().defaultBlockState().setValue(GravityLiftBlock.FACING, Direction.EAST)
                .setValue(GravityLiftBlock.ANGLED, true));
        if (level.getBlockEntity(side) instanceof GravityLiftBlockEntity be) {
            be.setLimit(8);
            be.setSpeed(GravityLiftBlockEntity.SPEEDS.length - 1);
        }
        set(level, at(bx + 3, 0, 14), Blocks.POLISHED_ANDESITE);
    }

    /** 待機ドック: 組立ステーションと、紐づいた護衛（ステーションから歩いてドックに立つ）。 */
    private static void dock(ServerLevel level, int bx, ServerPlayer player) {
        UUID owner = player.getUUID();
        label(level, bx, -3, Direction.SOUTH, "アンドロイド待機ドック");
        BlockPos station = at(bx - 4, 0, -12);
        set(level, station, SinguloBlocks.ANDROID_STATION.get());
        energy(level, station.below());
        BlockPos dock = at(bx + 2, 0, -10);
        set(level, dock, SinguloBlocks.STANDBY_DOCK.get().defaultBlockState().setValue(StandbyDockBlock.FACING, Direction.NORTH));
        energy(level, dock.below());
        BlockPos dock2 = at(bx + 5, 0, -10);      // 紐づいていないドック（淡く呼吸するだけ）
        set(level, dock2, SinguloBlocks.STANDBY_DOCK.get().defaultBlockState().setValue(StandbyDockBlock.FACING, Direction.NORTH));
        RuinAndroid guard = spawn(level, SinguloEntities.KATANA_ANDROID.get(), at(bx - 2, 0, -12), false);
        enlist(level, station, owner, RuinAndroid.MODE_GUARD, guard);
        // 持ち主が素手で使って紐づける（ドックの横に立って）
        player.teleportTo(level, dock.getX() + 0.5, dock.getY(), dock.getZ() + 2.5, 180, 30);
        level.getBlockState(dock).useWithoutItem(level, player,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(dock), Direction.UP, dock, false));
        lamp(level, dock2, Direction.SOUTH);
    }

    /** 支援型: 仲間2体と、ガラスの檻の中の的。傷つける・戦わせるのは毎秒の展示で。 */
    private static void medic(ServerLevel level, int bx, UUID owner) {
        label(level, bx, 3, Direction.NORTH, "支援型メリス（ドローン・鼓舞・障壁）");
        BlockPos station = at(bx + 5, 0, 16);
        set(level, station, SinguloBlocks.ANDROID_STATION.get());
        energy(level, station.below());
        MedicAndroid medic = spawn(level, SinguloEntities.MEDIC_ANDROID.get(), at(bx, 0, 8), true);
        RuinAndroid a = spawn(level, SinguloEntities.BLADE_ANDROID.get(), at(bx - 3, 0, 11), true);
        RuinAndroid b = spawn(level, SinguloEntities.WHIP_ANDROID.get(), at(bx + 3, 0, 11), true);
        enlist(level, station, owner, RuinAndroid.MODE_GUARD, medic, a, b);
        medic.setCharge(medic.maxCharge());
        // 的（燃えないハスク。檻の中で動かない）
        for (int x = bx - 1; x <= bx + 1; x++) {
            for (int z = 15; z <= 17; z++) {
                for (int y = 0; y <= 2; y++) {
                    boolean inside = x == bx && z == 16 && y < 2;
                    set(level, at(x, y, z), inside ? Blocks.AIR : Blocks.GLASS);
                }
            }
        }
        Husk husk = EntityType.HUSK.create(level);
        husk.moveTo(Vec3.atBottomCenterOf(at(bx, 0, 16)), 0, 0);
        husk.setNoAi(true);
        husk.setInvulnerable(true);
        husk.setPersistenceRequired();
        husk.setSilent(true);
        level.addFreshEntity(husk);
        dummy = husk.getUUID();
        medicDemo.clear();
        medicDemo.add(medic.getUUID());
        medicDemo.add(a.getUUID());
        medicDemo.add(b.getUUID());
    }

    /** 毎秒: 仲間に的を狙わせ（鼓舞）、周期的に傷つける（障壁と修理ドローン）。支援型の電力を満たす。 */
    private static void runMedicDemo(ServerLevel level) {
        List<RuinAndroid> list = new ArrayList<>();
        for (UUID id : medicDemo) {
            if (level.getEntity(id) instanceof RuinAndroid r && r.isAlive()) list.add(r);
        }
        if (list.size() < 3 || !(list.get(0) instanceof MedicAndroid medic)) return;
        var target = dummy == null ? null : level.getEntity(dummy);
        if (!(target instanceof Husk husk)) return;
        medic.setCharge(medic.maxCharge());
        RuinAndroid a = list.get(1), b = list.get(2);
        for (RuinAndroid r : List.of(a, b)) {
            r.setTarget(husk);
            if (r.getHealth() < r.getMaxHealth() * 0.25F) r.setHealth(r.getMaxHealth() * 0.5F);
        }
        int phase = (demoTick / 20) % 16;
        if (phase == 1) a.setHealth(a.getMaxHealth());
        if (phase == 2) a.hurt(level.damageSources().mobAttack(husk), a.getMaxHealth() * 0.6F);   // 障壁と修理ドローン
        if (phase == 9) b.setHealth(b.getMaxHealth() * 0.55F);                                       // 修理ドローン
    }

    /** 2回目からの起動: 支援型の展示の個体を探し直す。 */
    private static void findDemo(ServerLevel level) {
        medicDemo.clear();
        var box = new net.minecraft.world.phys.AABB(at(BOOTH_X[1] - 8, -1, 2).getCenter(), at(BOOTH_X[1] + 8, 4, 20).getCenter());
        MedicAndroid medic = null;
        List<RuinAndroid> allies = new ArrayList<>();
        for (RuinAndroid r : level.getEntitiesOfClass(RuinAndroid.class, box)) {
            if (r instanceof MedicAndroid m) medic = m;
            else allies.add(r);
        }
        for (Husk h : level.getEntitiesOfClass(Husk.class, box)) dummy = h.getUUID();
        if (medic == null || allies.size() < 2) return;
        medicDemo.add(medic.getUUID());
        medicDemo.add(allies.get(0).getUUID());
        medicDemo.add(allies.get(1).getUUID());
    }

    /** 銀河ホロ投影台: 夜空に銀河を3つ足し、卓上型2台と大型1台に映す。 */
    private static void projectors(MinecraftServer server, ServerLevel level, int bx) {
        label(level, bx, -3, Direction.SOUTH, "銀河ホロ投影台");
        long[] seeds = {260001L, 260002L, 260003L};
        int[] traits = {GalaxyTraits.SPIRAL | (1 << 8), GalaxyTraits.RING, GalaxyTraits.BARRED};
        for (int i = 0; i < seeds.length; i++) GenesisGalaxies.add(server, seeds[i], traits[i]);
        BlockPos small1 = at(bx - 5, 0, -8), small2 = at(bx - 5, 0, -13), grand = at(bx + 2, 0, -12);
        set(level, small1, SinguloBlocks.GALAXY_PROJECTOR.get());
        set(level, small2, SinguloBlocks.GALAXY_PROJECTOR.get());
        set(level, grand, SinguloBlocks.GRAND_GALAXY_PROJECTOR.get());
        if (level.getBlockEntity(small1) instanceof GalaxyProjectorBlockEntity be) be.choose(seeds[1], traits[1]);
        if (level.getBlockEntity(small2) instanceof GalaxyProjectorBlockEntity be) be.choose(seeds[2], traits[2]);
        if (level.getBlockEntity(grand) instanceof GalaxyProjectorBlockEntity be) be.choose(seeds[0], traits[0]);
    }

    /** 電波望遠鏡（天文観測所）: 形を組み、コアの下に電力。渦巻の記録に合わせて昼でも光るように。 */
    private static void observatory(MinecraftServer server, ServerLevel level, int bx, ServerPlayer player) {
        label(level, bx, 3, Direction.NORTH, "天文観測所（電波望遠鏡）");
        BlockPos core = at(bx, 0, 12);
        for (var e : Blueprints.layout(Blueprints.Kind.OBSERVATORY, core, Direction.SOUTH, 5).entrySet()) {
            set(level, e.getKey(), e.getValue());
        }
        energy(level, core.below());
        lamp(level, core, Direction.NORTH);
        SpaceRecords.get(server).add(GalaxyTraits.SPIRAL);
        if (level.getBlockEntity(core) instanceof ObservatoryBlockEntity be) {
            be.checkShape(level, core);
            be.button(ObservatoryBlockEntity.BUTTON_TUNE + 1 + GalaxyTraits.SPIRAL, player);   // 渦巻に合わせる（昼でも光る）
        }
    }

    /** 制御ターミナル・工場モニター・状態表示灯の並び（稼働・待機・警告・停止・なし）。 */
    private static void control(ServerLevel level, int bx, UUID owner) {
        label(level, bx, 3, Direction.NORTH, "制御ターミナル・工場モニター・状態表示灯");
        // 制御ターミナル（2ブロック）: 下の段の下から電力、左（東）のランプを点滅させるプログラム、右（西）に看板
        BlockPos terminal = at(bx - 4, 0, 9);
        BlockState lower = SinguloBlocks.FACTORY_CONTROLLER.get().defaultBlockState().setValue(FactoryControllerBlock.FACING, Direction.NORTH);
        set(level, terminal, lower);
        set(level, terminal.above(), lower.setValue(FactoryControllerBlock.HALF, DoubleBlockHalf.UPPER));
        energy(level, terminal.below());
        set(level, terminal.east(), Blocks.REDSTONE_LAMP);
        sign(level, terminal, Direction.WEST, "制御ターミナル");
        if (level.getBlockEntity(terminal) instanceof FactoryControllerBlockEntity be) {
            be.setOwner(owner);
            ItemStack card = stack("program_card");
            ProgramCardItem.setSource(card, "while True:\n    emit('left', 15)\n    say('on')\n    wait(20)\n    emit('left', 0)\n    wait(20)\n");
            be.items().setStackInSlot(FactoryControllerBlockEntity.SLOT_PROGRAM, card);
        }
        BlockPos monitor = at(bx - 1, 0, 9);
        set(level, monitor, SinguloBlocks.DESK_MONITOR.get());
        if (level.getBlockEntity(monitor) instanceof FactoryMonitorBlockEntity be) be.activate();
        // 状態表示灯の見本: 動く重力リフト（待機）、電力のない重力リフト（警告）、紐づけていない待機ドック（停止）、石（なし）
        BlockPos idle = at(bx + 2, 0, 12);
        set(level, idle, SinguloBlocks.GRAVITY_LIFT.get());
        energy(level, idle.east());
        if (level.getBlockEntity(idle) instanceof GravityLiftBlockEntity be) be.setLimit(3);
        lamp(level, idle, Direction.NORTH);
        BlockPos warn = at(bx + 4, 0, 12);
        set(level, warn, SinguloBlocks.GRAVITY_LIFT.get());
        lamp(level, warn, Direction.NORTH);
        BlockPos stop = at(bx + 6, 0, 12);
        set(level, stop, SinguloBlocks.STANDBY_DOCK.get());
        lamp(level, stop, Direction.NORTH);
        BlockPos none = at(bx + 6, 0, 15);
        set(level, none, Blocks.STONE);
        lamp(level, none, Direction.NORTH);
    }

    /** 防衛: 誘引ビーコン（防衛記録・建て直しの注文の受け先）、対空レーザー塔、作業指令台。 */
    private static void defense(ServerLevel level, int bx) {
        label(level, bx, -3, Direction.SOUTH, "防衛: 対空レーザー塔・防衛記録・建て直し");
        BlockPos beacon = at(bx, 0, -12);
        set(level, beacon, SinguloBlocks.LURE_BEACON.get());
        energy(level, beacon.below());
        sign(level, beacon, Direction.SOUTH, "誘引ビーコン");
        BlockPos tower = at(bx + 5, 0, -10);
        set(level, tower, SinguloBlocks.ANTI_AIR_LASER_TOWER.get());
        energy(level, tower.below());
        lamp(level, tower, Direction.SOUTH);
        BlockPos console = at(bx - 5, 0, -10);
        set(level, console, SinguloBlocks.ANDROID_WORK_CONSOLE.get());
        energy(level, console.below());
    }

    /** 小規模地表遺構: 軌道落下ポッド（variant 0）と墜落衛星（variant 1）。 */
    private static void dropPods(ServerLevel level, int bx) {
        label(level, bx, -3, Direction.SOUTH, "軌道落下ポッド・墜落衛星");
        long[] seeds = {100L, 101L};
        int[] xs = {bx - 4, bx + 6};
        for (int i = 0; i < 2; i++) {
            BlockPos c = at(xs[i], 0, -13);
            for (int dx = -7; dx <= 7; dx++) {
                for (int dz = -6; dz <= 6; dz++) {
                    set(level, c.offset(dx, -1, dz), Blocks.GRASS_BLOCK);
                    set(level, c.offset(dx, -2, dz), Blocks.DIRT);
                }
            }
            OrbitalDropPodPiece piece = new OrbitalDropPodPiece(c, seeds[i]);
            BoundingBox box = new BoundingBox(c.getX() - 7, c.getY() - 4, c.getZ() - 7, c.getX() + 7, c.getY() + 7, c.getZ() + 7);
            piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), RandomSource.create(seeds[i]),
                    box, new ChunkPos(c), c);
        }
    }

    /** 降下ポッド: 通路を延ばし、着地点と名前の看板を置く。 */
    private static void podGallery(MinecraftServer server, ServerLevel level) {
        if (Files.exists(marker(server, POD_MARKER))) return;
        for (int cx = 4; cx <= 6; cx++) {
            for (int cz = -1; cz <= 1; cz++) level.getChunk(cx, cz);
        }
        for (int x = 77; x <= 86; x++) {
            for (int z = -1; z <= 1; z++) set(level, at(x, -1, z), Blocks.SMOOTH_STONE);
        }
        for (int x = POD_X - 7; x <= POD_X + 7; x++) {
            for (int z = 3; z <= 19; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
        }
        label(level, POD_X, 3, Direction.NORTH, "防衛戦の降下ポッド");
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) set(level, at(POD_X + dx, -1, POD_Z + dz), Blocks.GRAY_CONCRETE);
        }
        mark(server, POD_MARKER);
        Singulo.LOGGER.info("SINGULO_SHOWCASE_POD_GALLERY_BUILT");
    }

    /** 砲台の射撃場: 通路の北側に、粒子ビーム砲台と対空レーザー塔（電力つき）を置く。 */
    private static void turretRange(MinecraftServer server, ServerLevel level) {
        if (Files.exists(marker(server, RANGE_MARKER))) return;
        for (int cx = 4; cx <= 6; cx++) {
            for (int cz = -2; cz <= 0; cz++) level.getChunk(cx, cz);
        }
        for (int x = 77; x <= 86; x++) {
            for (int z = -1; z <= 1; z++) set(level, at(x, -1, z), Blocks.SMOOTH_STONE);
        }
        for (int x = RANGE_X - 7; x <= RANGE_X + 7; x++) {
            for (int z = -19; z <= -3; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
        }
        label(level, RANGE_X, -3, Direction.SOUTH, "砲台の射撃場");
        BlockPos turret = at(RANGE_X - 4, 0, -7);
        set(level, turret, SinguloBlocks.BEAM_TURRET.get());
        energy(level, turret.below());
        sign(level, turret, Direction.SOUTH, "粒子ビーム砲台");
        BlockPos tower = at(RANGE_X + 4, 0, -7);
        set(level, tower, SinguloBlocks.ANTI_AIR_LASER_TOWER.get());
        energy(level, tower.below());
        sign(level, tower, Direction.SOUTH, "対空レーザー塔");
        mark(server, RANGE_MARKER);
        Singulo.LOGGER.info("SINGULO_SHOWCASE_TURRET_RANGE_BUILT");
    }

    /** 射撃場の的: 歩くハスクと、空に浮かぶブレイズ（動かない）を、いなければ1体ずつ出す。 */
    private static void feedRange(ServerLevel level) {
        BlockPos c = at(RANGE_X, 0, -13);
        if (!level.isLoaded(c)) return;
        var area = new net.minecraft.world.phys.AABB(c).inflate(12, 14, 9);
        var rnd = level.random;
        if (level.getEntitiesOfClass(net.minecraft.world.entity.monster.Husk.class, area, net.minecraft.world.entity.Entity::isAlive).isEmpty()) {
            var husk = net.minecraft.world.entity.EntityType.HUSK.create(level);
            if (husk != null) {
                husk.moveTo(c.getX() - 6 + rnd.nextInt(13) + 0.5, c.getY(), c.getZ() - 5 + rnd.nextInt(4) + 0.5, rnd.nextFloat() * 360, 0);
                husk.setPersistenceRequired();
                level.addFreshEntity(husk);
            }
        }
        if (level.getEntitiesOfClass(net.minecraft.world.entity.monster.Blaze.class, area, net.minecraft.world.entity.Entity::isAlive).isEmpty()) {
            var blaze = net.minecraft.world.entity.EntityType.BLAZE.create(level);
            if (blaze != null) {
                blaze.moveTo(c.getX() - 8 + rnd.nextInt(17) + 0.5, c.getY() + 5 + rnd.nextInt(6), c.getZ() - 5 + rnd.nextInt(10) + 0.5, 0, 0);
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
        var pod = new io.github.genichimaruo.singulo.raid.DropPod(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(p));
        pod.faceToward(net.minecraft.world.phys.Vec3.atBottomCenterOf(at(POD_X, 0, 0)));
        level.addFreshEntity(pod);
    }

    /** 出発点の箱: 0.26.0 で足した物を全部。 */
    private static void chest(ServerLevel level) {
        String[] ids = {"gravity_lift", "standby_dock", "status_lamp", "holo_sign", "galaxy_projector", "grand_galaxy_projector",
                "observatory_core", "observatory_deck", "interferometer_arm", "telescope_mount", "telescope_tube", "telescope_objective",
                "factory_controller", "anti_air_laser_tower", "program_card", "stellar_lure_catalyst", "android_memory_medic",
                "medic_android_spawn_egg", "survey_glasses", "desk_monitor", "lure_beacon", "android_work_console", "creative_energy_source"};
        BlockPos pos = at(-3, 0, 2);
        set(level, pos, Blocks.CHEST);
        label(level, -3, 4, Direction.NORTH, "0.26.0 の追加アイテム");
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

    private static ItemStack stack(String id) {
        Item item = BuiltInRegistries.ITEM.get(Singulo.id(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }

    private static <T extends RuinAndroid> T spawn(ServerLevel level, EntityType<T> type, BlockPos at, boolean still) {
        T a = type.create(level);
        a.moveTo(Vec3.atBottomCenterOf(at), 0, 0);
        a.setPersistenceRequired();
        if (still) a.setNoAi(true);
        level.addFreshEntity(a);
        return a;
    }

    /** ステーションの持ち主と登録を書き、護衛にする。 */
    private static void enlist(ServerLevel level, BlockPos station, UUID owner, int mode, RuinAndroid... androids) {
        if (!(level.getBlockEntity(station) instanceof AndroidStationBlockEntity be)) return;
        var registry = level.registryAccess();
        var saved = be.saveWithoutMetadata(registry);
        saved.putUUID("owner", owner);
        for (int i = 0; i < androids.length; i++) saved.putUUID("android" + i, androids[i].getUUID());
        saved.putInt("mode", mode);
        be.loadWithComponents(saved, registry);
        be.setChanged();
        for (RuinAndroid a : androids) {
            a.makeGuard(owner, station, mode, 0);
            a.setCharge(a.maxCharge());
        }
    }
}
