package io.github.genichimaruo.singulo.android;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.construction.BlueprintTableBlock;
import io.github.genichimaruo.singulo.construction.ConstructionPlan;
import io.github.genichimaruo.singulo.construction.ConstructionScannerBlock;
import io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlock;
import io.github.genichimaruo.singulo.construction.ConstructionStationBlockEntity;
import io.github.genichimaruo.singulo.construction.ConstructionSettings;
import io.github.genichimaruo.singulo.construction.RecordedStructure;
import io.github.genichimaruo.singulo.drone.DroneStationBlockEntity;
import io.github.genichimaruo.singulo.monitor.HoloSignBlock;
import io.github.genichimaruo.singulo.monitor.HoloSignBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import io.github.genichimaruo.singulo.registry.SinguloItems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** 0.29.0 の展示。0.28.0 の建設に露天採掘を足した。設計・スキャン・着工はプレイヤーが選ぶ。 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class ShowcaseHarness {
    private static final String WORLD = System.getProperty("singulo.showcase.world");
    private static final boolean BUILD_ONLY = Boolean.getBoolean("singulo.showcase.build");
    private static final String MARKER = "singulo_showcase_0_29_0.txt";
    private static final String WELCOMED = "singulo_showcase_0_29_0_player.txt";
    private static final String CONSTRUCTION = "singulo_showcase_0_29_0_construction.txt";
    private static final String RECORDING = "singulo_showcase_0_29_0_recording.txt";
    private static final String SCANNER = "singulo_showcase_0_29_0_scanner.txt";
    private static final String EXCAVATION = "singulo_showcase_0_29_0_excavation.txt";
    private static final String BLUEPRINT_TABLE = "singulo_showcase_0_29_0_blueprint_table.txt";
    private static final String WATER = "singulo_showcase_0_29_0_water.txt";
    private static final String LARGE = "singulo_showcase_0_29_0_large.txt";
    private static final String OPEN_PIT = "singulo_showcase_0_29_0_open_pit.txt";
    private static final String WIDE_PIT = "singulo_showcase_0_29_0_wide_pit.txt";
    private static final String MOUND = "singulo_showcase_0_29_0_mound.txt";
    private static final String ORES = "singulo_showcase_0_29_0_ores.txt";
    private static final String PELLETS = "singulo_showcase_0_29_0_pellets.txt";
    private static final TicketType PRINT = new TicketType(240L,
            TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);

    @SubscribeEvent
    public static void registerTicket(RegisterEvent event) {
        event.register(Registries.TICKET_TYPE, helper -> helper.register(Singulo.id("showcase_print"), PRINT));
    }
    // 護衛の組立位置を隣のステーションの募集範囲から外す。
    private static final int WEST = -16, EAST = 16;
    private static int ground;
    private static int haltIn;
    private static ServerPlayer pending;

    private ShowcaseHarness() {}

    /** 同じクライアントで別のセーブを開いても、そちらには何も生成しない。 */
    private static boolean showcase(MinecraftServer server) {
        return WORLD != null && server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .equals(Path.of(WORLD).toAbsolutePath().normalize());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && showcase(player.level().getServer())) pending = player;
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        pending = null;
        haltIn = 0;
        if (!BUILD_ONLY) return;
        MinecraftServer server = event.getServer();
        if (!showcase(server)) throw new IllegalStateException("Unexpected showcase directory");
        build(server, UUIDUtil.createOfflinePlayerUUID("Dev"));
        haltIn = 200;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (pending == null && haltIn == 0) return;
        var server = event.getServer();
        if (pending != null && pending.level().getServer() == server && pending.isAlive()) {
            var player = pending;
            pending = null;
            build(server, player.getUUID());
            if (!Files.exists(marker(server, WELCOMED))) {
                player.setGameMode(GameType.CREATIVE);
                player.teleportTo(server.overworld(), 0.5, ground, -0.5, java.util.Set.of(), 0, 12, true);
                mark(server, WELCOMED);
            }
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

    static void set(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }

    static void set(ServerLevel level, BlockPos pos, Block block) {
        set(level, pos, block.defaultBlockState());
    }

    private static void build(MinecraftServer server, UUID owner) {
        var level = server.overworld();
        boolean path = !Files.exists(marker(server, MARKER));
        boolean west = !Files.exists(marker(server, CONSTRUCTION));
        boolean east = !Files.exists(marker(server, RECORDING));
        boolean scan = !Files.exists(marker(server, SCANNER));
        boolean dig = !Files.exists(marker(server, EXCAVATION));
        boolean design = !Files.exists(marker(server, BLUEPRINT_TABLE));
        boolean pool = !Files.exists(marker(server, WATER));
        boolean large = !Files.exists(marker(server, LARGE));
        boolean pit = !Files.exists(marker(server, OPEN_PIT));
        boolean wide = !Files.exists(marker(server, WIDE_PIT));
        boolean mound = !Files.exists(marker(server, MOUND));
        boolean ores = !Files.exists(marker(server, ORES));
        boolean pellets = !Files.exists(marker(server, PELLETS));
        ground = path ? surface(level) : level.getRespawnData().pos().getY();
        // 通常のワールド一覧から初めて入っても、案内板の正面で建設を試せるようにする。
        if (!Files.exists(marker(server, WELCOMED))) {
            server.setDefaultGameType(GameType.CREATIVE);
            level.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, server);
        }
        if (!path && !west && !east && !scan && !dig && !design && !pool && !large && !pit && !wide && !mound && !ores && !pellets) {
            Singulo.LOGGER.info("SINGULO_SHOWCASE_ALREADY_BUILT");
            return;
        }

        // 展示を追加する時にも、既存の建物やプレイヤーが加工した土地は上書きしない。
        if (path && freePlot(level, WEST - 7, EAST + 7, -1, 1) && freePlot(level, -4, 4, 2, 4)) {
            var rules = level.getGameRules();
            rules.set(GameRules.SPAWN_MOBS, false, server);
            rules.set(GameRules.ADVANCE_WEATHER, false, server);
            rules.set(GameRules.ADVANCE_TIME, true, server);
            server.setDifficulty(Difficulty.NORMAL, true);
            server.setWeatherParameters(120000, 0, false, false);
            level.dimensionType().defaultClock().ifPresent(clock -> server.clockManager().setTotalTicks(clock, 5000));
            level.setRespawnData(net.minecraft.world.level.storage.LevelData.RespawnData.of(level.dimension(), at(0, 0, -1), 0, 0));
            for (var p : BlockPos.betweenClosed(at(WEST - 7, -1, -1), at(EAST + 7, -1, 1))) {
                set(level, p, Blocks.SMOOTH_STONE);
            }
            label(level, -2, 4, Direction.NORTH, "設計図台・装置・32×32　西 →");
            label(level, 2, 4, Direction.NORTH, "← 東　東屋の記録と再建");
            mark(server, MARKER);
        }
        if (west && freePlot(level, WEST - 7, WEST + 7, 2, 19)) {
            construction(level, WEST, owner);
            mark(server, CONSTRUCTION);
        }
        if (east && freePlot(level, EAST - 7, EAST + 7, -14, -2) && freePlot(level, EAST - 7, EAST + 7, 2, 19)) {
            recording(level, EAST, owner);
            mark(server, RECORDING);
        }
        if (scan && Files.exists(marker(server, RECORDING)) && scanner(level)) mark(server, SCANNER);
        if (dig && freePlot(level, -7, 7, -25, -10) && freePlot(level, -1, 1, -9, -2)) {
            excavation(level, owner);
            mark(server, EXCAVATION);
        }
        if (design && freePlot(level, WEST - 7, WEST + 7, -7, -2)) {
            blueprintTable(level);
            mark(server, BLUEPRINT_TABLE);
        }
        if (pool && freePlot(level, -1, 1, 2, 19) && freePlot(level, 2, 8, 9, 18)
                && freePlot(level, -7, 7, 20, 36)) {
            waterSite(level, owner);
            mark(server, WATER);
        }
        if (large && freePlot(level, -68, -28, 2, 46) && freePlot(level, -55, WEST - 8, -1, 1)) {
            for (var p : BlockPos.betweenClosed(at(-55, -1, -1), at(WEST - 8, -1, 1))) {
                set(level, p, Blocks.SMOOTH_STONE);
            }
            LargeConstructionShowcase.build(level, ground, owner);
            mark(server, LARGE);
        }
        if (pit && freePlot(level, EAST + 8, OpenPitShowcase.X0 - 1, -1, 3)
                && freePlot(level, OpenPitShowcase.X0, OpenPitShowcase.X1, OpenPitShowcase.Z0, OpenPitShowcase.Z1)) {
            for (var p : BlockPos.betweenClosed(at(EAST + 8, -1, -1), at(OpenPitShowcase.X0 - 1, -1, 1))) {
                set(level, p, Blocks.SMOOTH_STONE);
            }
            OpenPitShowcase.hill(level, ground, owner);
            mark(server, OPEN_PIT);
        }
        if (wide && freePlot(level, OpenPitShowcase.WIDE_X0, OpenPitShowcase.WIDE_X1, OpenPitShowcase.WIDE_Z0, OpenPitShowcase.WIDE_Z1)) {
            OpenPitShowcase.wide(level, ground, owner);
            mark(server, WIDE_PIT);
        }
        if (mound && freePlot(level, OpenPitShowcase.MOUND_X0, OpenPitShowcase.MOUND_X1, OpenPitShowcase.MOUND_Z0, OpenPitShowcase.MOUND_Z1)) {
            OpenPitShowcase.mound(level, ground, owner);
            mark(server, MOUND);
        }
        if (ores && freePlot(level, OpenPitShowcase.ORES_X0, OpenPitShowcase.ORES_X1, OpenPitShowcase.ORES_Z0, OpenPitShowcase.ORES_Z1)) {
            OpenPitShowcase.ores(level, ground, owner);
            mark(server, ORES);
        }
        if (pellets && freePlot(level, OpenPitShowcase.PELLETS_X0, OpenPitShowcase.PELLETS_X1, OpenPitShowcase.PELLETS_Z0, OpenPitShowcase.PELLETS_Z1)) {
            OpenPitShowcase.pellets(level, ground, owner);
            mark(server, PELLETS);
        }
        Singulo.LOGGER.info("SINGULO_SHOWCASE_BUILT");
    }

    private static boolean freePlot(ServerLevel level, int x0, int x1, int z0, int z1) {
        for (var p : BlockPos.betweenClosed(at(x0, -1, z0), at(x1, 7, z1))) {
            if (p.getY() == ground - 1 ? !untouchedGround(level, p) : !level.isEmptyBlock(p)) {
                Singulo.LOGGER.warn("Showcase plot occupied at {}, skipping", p);
                return false;
            }
        }
        return true;
    }

    private static boolean untouchedGround(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.GRASS_BLOCK) && level.getBlockState(pos.below()).is(Blocks.DIRT);
    }

    private static void booth(ServerLevel level, int bx, int z0, int z1) {
        for (int x = bx - 1; x <= bx + 1; x++) set(level, at(x, -1, z0 > 0 ? 2 : -2), Blocks.SMOOTH_STONE);
        for (int x = bx - 7; x <= bx + 7; x++) {
            for (int z = z0; z <= z1; z++) set(level, at(x, -1, z), Blocks.LIGHT_GRAY_CONCRETE);
        }
    }

    /** 区画の前の、名前の看板（通路を向く）。 */
    static void label(ServerLevel level, int x, int z, Direction facing, String text) {
        label(level, at(x, 0, z), facing, text);
    }

    static void label(ServerLevel level, BlockPos post, Direction facing, String text) {
        set(level, post, Blocks.POLISHED_DEEPSLATE);
        BlockPos sign = post.relative(facing);
        set(level, sign, SinguloBlocks.HOLO_SIGN.get().defaultBlockState().setValue(HoloSignBlock.FACING, facing));
        if (level.getBlockEntity(sign) instanceof HoloSignBlockEntity be) {
            be.setText(text);
            be.setMode(HoloSignBlockEntity.MODE_LABEL);
        }
    }

    static void energy(ServerLevel level, BlockPos pos) {
        set(level, pos, SinguloBlocks.CREATIVE_ENERGY_SOURCE.get());
    }

    private static void construction(ServerLevel level, int x, UUID owner) {
        booth(level, x, 3, 19);
        label(level, x - 3, 3, Direction.NORTH, "手前の箱の登録済み設計図を建設ステーションへ");
        label(level, x + 3, 3, Direction.NORTH, "投影を確認してアンドロイドを選び「建設開始」");
        BlockPos station = constructionSite(level, x, owner);
        if (level.getBlockEntity(station.east()) instanceof ChestBlockEntity materials) {
            materials.setItem(0, new ItemStack(SinguloBlocks.GENESIS_CORE.get()));
            materials.setItem(1, new ItemStack(SinguloBlocks.SIMPLE.get("genesis_frame").get(), 8));
            materials.setItem(2, new ItemStack(SinguloBlocks.SIMPLE.get("genesis_pylon").get(), 12));
        }
        if (level.getBlockEntity(station.east(2).north(2)) instanceof ChestBlockEntity chest) {
            var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
            card.set(SinguloComponents.CONSTRUCTION_KIND.get(), Blueprints.Kind.GENESIS_ENGINE.id());
            chest.setItem(0, card);
            chest.setItem(9, stack("wireless_power_module"));
            for (int i = 10; i <= 12; i++) chest.setItem(i, stack("mining_speed_module"));
        }
        BlockPos drone = at(x + 5, 0, 8);
        set(level, drone, SinguloBlocks.DRONE_STATION.get());
        energy(level, drone.below());
        if (level.getBlockEntity(drone) instanceof DroneStationBlockEntity be) {
            be.setOwner(owner);
            be.energy().setEnergy(DroneStationBlockEntity.CAPACITY);
            be.items().setStackInSlot(DroneStationBlockEntity.SLOT_MEMORY, stack("drone_memory"));
            be.items().setStackInSlot(DroneStationBlockEntity.SLOT_KIT, stack("drone_kit"));
        }
        Singulo.LOGGER.info("SINGULO_SHOWCASE_CONSTRUCTION {}", station);
    }

    private static void recording(ServerLevel level, int x, UUID owner) {
        booth(level, x, -14, -3);
        booth(level, x, 3, 19);
        label(level, x - 3, -3, Direction.SOUTH, "記録見本：床の角と対角の屋根をスニーク右クリック");
        label(level, x + 3, 3, Direction.NORTH, "手前の箱の設計図で撤去予定4個を確認し「建設開始」");
        var sample = pavilion(level, at(x, 0, -9));
        var station = constructionSite(level, x, owner);
        if (level.getBlockEntity(station.east(2).north(2)) instanceof ChestBlockEntity chest) {
            var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
            card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), sample);
            card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
            chest.setItem(0, card);
            chest.setItem(1, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
        }
        if (level.getBlockEntity(station.east()) instanceof ChestBlockEntity materials) {
            var counts = new java.util.LinkedHashMap<Block, Integer>();
            sample.blocks().values().forEach(state -> counts.merge(state.getBlock(), 1, Integer::sum));
            int slot = 0;
            for (var part : counts.entrySet()) materials.setItem(slot++, new ItemStack(part.getKey(), part.getValue()));
        }
        // 床と、床上の空間にかかる小さな盛り土。設計図を挿すと整地の対象になる。
        var mound = station.south(4);
        set(level, mound, Blocks.STONE);
        set(level, mound.above(), Blocks.DIRT);
        set(level, mound.west(), Blocks.DIRT);
        set(level, mound.north(), Blocks.STONE);
        Singulo.LOGGER.info("SINGULO_SHOWCASE_RECORDING {}", station);
    }

    /** 床と軒の四隅はどちらも選択できる。横梁、色ガラスの窓、四方に傾く階段の屋根と天窓。 */
    private static RecordedStructure pavilion(ServerLevel level, BlockPos center) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var floor = center.offset(x, 0, z);
            set(level, floor, Blocks.OAK_PLANKS);
            if (Math.abs(z) == 1 || Math.abs(x) == 2 && z == 0) {
                boolean post = Math.abs(x) == 2 && z != 0;
                if (post || z != 1) {
                    var wall = post ? Blocks.SPRUCE_LOG : Blocks.LIGHT_BLUE_STAINED_GLASS;
                    set(level, floor.above(), wall);
                    set(level, floor.above(2), wall);
                }
                set(level, floor.above(3), Blocks.SPRUCE_LOG.defaultBlockState()
                        .setValue(RotatedPillarBlock.AXIS, z == 0 ? Direction.Axis.Z : Direction.Axis.X));
            }
            if (Math.abs(x) == 2 || Math.abs(z) == 2) {
                Direction rise = z == -2 ? Direction.SOUTH : z == 2 ? Direction.NORTH : x < 0 ? Direction.EAST : Direction.WEST;
                set(level, floor.above(4), Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, rise));
            } else set(level, floor.above(4), x == 0 && z == 0 ? Blocks.LIGHT_BLUE_STAINED_GLASS : Blocks.DEEPSLATE_TILES);
        }
        return RecordedStructure.capture(level, center.offset(-2, 0, 2), center.offset(2, 4, -2), Direction.NORTH);
    }

    // ------------------------------------------------------------------ 起動しているあいだ

    /**
     * 防衛戦の舞台: ビーコンを防衛戦にしておき、落ちる場所の予告を着く前に書き直す（ポッドは出ない）。
     * 指揮官の所（赤）と、ふつうの部隊の所（橙）。着く時刻をずらし、柱の太さと輪の大きさが違って見えるようにする。
     */
    private static BlockPos constructionSite(ServerLevel level, int x, UUID owner) {
        return constructionSite(level, at(x, 0, 8), Direction.NORTH, owner);
    }

    private static BlockPos constructionSite(ServerLevel level, BlockPos station, Direction front, UUID owner) {
        return constructionSite(level, station, front, owner, 6, ConstructionStationBlockEntity.DEFAULT_CREW);
    }

    static BlockPos constructionSite(ServerLevel level, BlockPos station, Direction front, UUID owner,
                                     int firstHomeForward, int crewSize) {
        set(level, station, SinguloBlocks.CONSTRUCTION_STATION.get().defaultBlockState()
                .setValue(ConstructionStationBlock.FACING, front));
        energy(level, station.below());
        var builder = (ConstructionStationBlockEntity) level.getBlockEntity(station);
        builder.setOwner(owner);
        builder.energy().setEnergy(ConstructionStationBlockEntity.CAPACITY);
        int limit = Math.min(crewSize, ConstructionSettings.maxCrew());
        while (builder.crewLimit() != limit) {
            if (!builder.changeCrewLimit(Integer.compare(limit, builder.crewLimit()))) {
                throw new IllegalStateException("Cannot set showcase crew size " + limit);
            }
        }
        set(level, station.relative(front.getClockWise()), Blocks.CHEST);
        set(level, station.relative(front.getClockWise(), 2).relative(front, 2), Blocks.CHEST);
        crew(level, station, front, owner, firstHomeForward, crewSize);
        return station;
    }

    /** 組立ステーションを作業ステーションの両脇に並べ、アンドロイドを印刷する。 */
    static void crew(ServerLevel level, BlockPos station, Direction front, UUID owner, int firstHomeForward, int crewSize) {
        // 受取口の前は空け、片側4台ずつ配置。大区画でも奥の足場に組立ステーションを置かない。
        var kinds = List.of(AndroidKind.BLADE, AndroidKind.WHIP, AndroidKind.SABER, AndroidKind.AXE);
        for (int i = 0; i < crewSize; i++) {
            int row = i % kinds.size();
            var side = i < kinds.size() ? front.getCounterClockWise() : front.getClockWise();
            BlockPos home = station.relative(side, 6).relative(front, firstHomeForward - row * 2);
            // 出発点から離れた区画も保存前に印刷を済ませる。常時読み込みは残さない。
            if (BUILD_ONLY) {
                var chunk = ChunkPos.containing(home);
                level.getChunkSource().addTicketWithRadius(PRINT, chunk, 3);
            }
            set(level, home, SinguloBlocks.ANDROID_STATION.get());
            energy(level, home.below());
            if (level.getBlockEntity(home) instanceof AndroidStationBlockEntity be) {
                be.setOwner(owner);
                be.energy().setEnergy(AndroidStationBlockEntity.CAPACITY);
                // 大区画は同じ型が2体ずつ。作業員一覧で左右の列と番号を区別する。
                if (crewSize > kinds.size()) be.rename((i < kinds.size() ? "A-" : "B-") + (row + 1));
                be.items().setStackInSlot(AndroidStationBlockEntity.SLOT_MEMORY, stack(kinds.get(row).memoryId()));
                be.items().setStackInSlot(AndroidStationBlockEntity.SLOT_KIT, stack("android_kit"));
            }
        }
    }

    /** 東屋の手前に読み込み機と予備の設計図を追加。使用済みの区画の持ち物や建物は置き換えない。 */
    private static boolean scanner(ServerLevel level) {
        var machine = at(EAST, 0, -5);
        for (var p : List.of(machine, machine.east(2), at(EAST + 3, 0, -3), at(EAST + 3, 0, -2))) {
            if (!level.isEmptyBlock(p) || !level.isEmptyBlock(p.above())) return false;
        }
        if (!level.getBlockState(machine.below()).is(Blocks.LIGHT_GRAY_CONCRETE)) return false;
        set(level, machine, SinguloBlocks.CONSTRUCTION_SCANNER.get().defaultBlockState()
                .setValue(ConstructionScannerBlock.FACING, Direction.SOUTH));
        energy(level, machine.below());
        if (level.getBlockEntity(machine) instanceof io.github.genichimaruo.singulo.construction.ConstructionScannerBlockEntity scanner) {
            scanner.energy().setEnergy(scanner.energy().getMaxEnergyStored());
        }
        set(level, machine.east(2), Blocks.CHEST);
        if (level.getBlockEntity(machine.east(2)) instanceof ChestBlockEntity chest) {
            for (int i = 0; i < 4; i++) chest.setItem(i, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
        }
        label(level, EAST + 3, -3, Direction.SOUTH, "スキャナーに設計図を入れて「スキャン開始」");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_SCANNER {}", machine);
        return true;
    }

    /** 西の建設現場の向かい。建設用の資材とは別に、設計の見本となるコントローラーを並べる。 */
    private static void blueprintTable(ServerLevel level) {
        booth(level, WEST, -7, -3);
        var table = at(WEST, 0, -5);
        set(level, table, SinguloBlocks.BLUEPRINT_TABLE.get().defaultBlockState()
                .setValue(BlueprintTableBlock.FACING, Direction.SOUTH));
        var supplies = table.east(2);
        set(level, supplies, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH));
        if (level.getBlockEntity(supplies) instanceof ChestBlockEntity chest) {
            for (int i = 0; i < 9; i++) chest.setItem(i, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
            int slot = 9;
            for (var kind : Blueprints.Kind.values()) {
                if (slot >= chest.getContainerSize()) break;
                chest.setItem(slot++, new ItemStack(Blueprints.controllerBlock(kind)));
            }
        }
        label(level, WEST - 3, -3, Direction.SOUTH, "箱から空の設計図とコントローラーを取り出す");
        label(level, WEST + 3, -3, Direction.SOUTH, "設計図台に設計図を入れ、サイズを選び「設計図を作成」");
        Singulo.LOGGER.info("SINGULO_SHOWCASE_BLUEPRINT_TABLE {}", table);
    }

    /** 記録前の原本を装着して、あとはスキャン開始だけで試せるようにする。 */
    static void scanSite(ServerLevel level, BlockPos pos, Direction facing, BlockPos min, BlockPos max, Direction back) {
        set(level, pos, SinguloBlocks.CONSTRUCTION_SCANNER.get().defaultBlockState()
                .setValue(ConstructionScannerBlock.FACING, facing));
        energy(level, pos.below());
        var machine = (ConstructionScannerBlockEntity) level.getBlockEntity(pos);
        machine.energy().setEnergy(machine.energy().getMaxEnergyStored());
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_CORNER.get(), GlobalPos.of(level.dimension(), min));
        card.set(SinguloComponents.CONSTRUCTION_END.get(), GlobalPos.of(level.dimension(), max));
        card.set(SinguloComponents.CONSTRUCTION_BACK.get(), back);
        machine.inventory().setStackInSlot(0, card);
    }

    /** 南の見本と空き現場。壁・底・乾いた建材の施工から注水と空バケツ返却まで試せる。 */
    private static void waterSite(ServerLevel level, UUID owner) {
        for (var p : BlockPos.betweenClosed(at(-1, -1, 2), at(1, -1, 19))) {
            set(level, p, p.getX() == 0 && p.getZ() % 4 == 0 ? Blocks.CYAN_CONCRETE : Blocks.SMOOTH_STONE);
        }
        for (var p : BlockPos.betweenClosed(at(2, -1, 11), at(8, -1, 17))) set(level, p, Blocks.LIGHT_GRAY_CONCRETE);
        label(level, 4, 10, Direction.NORTH, "水槽の見本　手前のスキャナーで再記録");
        var corner = at(4, 0, 12);
        var opposite = corner.offset(4, 1, 4);
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            var floor = corner.offset(x, 0, z);
            set(level, floor, Blocks.WHITE_CONCRETE);
            boolean endX = x == 0 || x == 4, endZ = z == 0 || z == 4;
            if (endX || endZ) set(level, floor.above(), endX && endZ ? Blocks.CYAN_CONCRETE : Blocks.LIGHT_BLUE_STAINED_GLASS);
        }
        for (int x = 1; x <= 3; x++) for (int z = 1; z <= 3; z++) {
            var state = z != 3 ? Blocks.WATER.defaultBlockState() : switch (x) {
                case 1 -> Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
                case 2 -> Blocks.OAK_SLAB.defaultBlockState();
                default -> Blocks.OAK_FENCE.defaultBlockState();
            };
            if (z == 3) state = state.setValue(BlockStateProperties.WATERLOGGED, true);
            var pos = corner.offset(x, 1, z);
            set(level, pos, state.is(Blocks.OAK_FENCE) ? Block.updateFromNeighbourShapes(state, level, pos) : state);
        }
        scanSite(level, at(2, 0, 14), Direction.WEST, corner, opposite, Direction.SOUTH);
        var sample = RecordedStructure.capture(level, corner, opposite, Direction.SOUTH);
        var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
        card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), sample);
        card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");

        for (var p : BlockPos.betweenClosed(at(-7, -1, 20), at(7, -1, 36))) set(level, p, Blocks.LIGHT_GRAY_CONCRETE);
        label(level, -3, 20, Direction.NORTH, "水槽の建設　設計図入りの台で「建設開始」");
        label(level, 3, 20, Direction.NORTH, "底と外壁 → 水没建材 → 注水　空バケツも確認");
        // 東西の展示から16マスを超えるよう、水槽の横だけは本体から奥へ並べる。
        var station = constructionSite(level, at(0, 0, 26), Direction.NORTH, owner, 0, ConstructionStationBlockEntity.DEFAULT_CREW);
        var plan = new ConstructionPlan(station, Direction.SOUTH, card);
        if (plan.drawing().keySet().stream().anyMatch(p -> plan.manual(p) || !level.isEmptyBlock(p))) {
            throw new IllegalStateException("Showcase tank must be fully buildable on an empty site");
        }
        var materials = (ChestBlockEntity) level.getBlockEntity(station.east());
        var parts = new java.util.LinkedHashMap<Block, Integer>();
        int buckets = 0;
        for (var state : sample.blocks().values()) {
            if (!state.is(Blocks.WATER)) parts.merge(state.getBlock(), 1, Integer::sum);
            if (!state.getFluidState().isEmpty()) buckets++;
        }
        int slot = 0;
        for (var part : parts.entrySet()) materials.setItem(slot++, new ItemStack(part.getKey(), part.getValue()));
        for (int i = 0; i < buckets; i++) materials.setItem(9 + i, new ItemStack(Items.WATER_BUCKET));
        var spare = (ChestBlockEntity) level.getBlockEntity(station.east(2).north(2));
        spare.setItem(0, card.copy());
        spare.setItem(1, new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get()));
        var builder = (ConstructionStationBlockEntity) level.getBlockEntity(station);
        builder.inventory().setStackInSlot(0, card);
        Singulo.LOGGER.info("SINGULO_SHOWCASE_WATER {} sample={} buckets={}", station, corner, buckets);
    }

    /** 北の掘削現場。ガラスの天井と既設の床を残し、中央の穴と四隅の柱を施工する。 */
    private static void excavation(ServerLevel level, UUID owner) {
        booth(level, 0, -25, -10);
        for (var p : BlockPos.betweenClosed(at(-1, -1, -9), at(1, -1, -2))) set(level, p, Blocks.SMOOTH_STONE);
        label(level, -3, -10, Direction.SOUTH, "地中の建設：台の「掘削」で作業通路も選択");
        label(level, 3, -10, Direction.SOUTH, "黄色の枠と撤去予定92個を確認して「建設開始」");
        var station = constructionSite(level, at(0, 0, -16), Direction.SOUTH, owner);
        var blocks = new java.util.HashMap<BlockPos, BlockState>();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            var base = station.offset(x, 0, z - 3);
            for (int y = 0; y < 4; y++) set(level, base.above(y), Blocks.STONE);
            set(level, base.above(4), Blocks.GLASS);
            if (Math.abs(x) == 2 || Math.abs(z) == 2) continue;
            var pos = new BlockPos(x + 1, 0, z + 1);
            boolean center = x == 0 && z == 0;
            if (!center) set(level, base, Blocks.STONE_BRICKS);
            blocks.put(pos, (center ? Blocks.OAK_PLANKS : Blocks.STONE_BRICKS).defaultBlockState());
            if (x != 0 && z != 0) blocks.put(pos.above(), Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
        }
        if (level.getBlockEntity(station.west(2).south(2)) instanceof ChestBlockEntity chest) {
            var card = new ItemStack(SinguloItems.CONSTRUCTION_BLUEPRINT.get());
            card.set(SinguloComponents.CONSTRUCTION_RECORD.get(), new RecordedStructure(3, 2, 3, Direction.NORTH, blocks));
            card.set(SinguloComponents.CONSTRUCTION_KIND.get(), "recorded");
            chest.setItem(0, card);
        }
        if (level.getBlockEntity(station.west()) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(Blocks.OAK_PLANKS));
            chest.setItem(1, new ItemStack(Blocks.LIGHT_BLUE_STAINED_GLASS, 4));
        }
        Singulo.LOGGER.info("SINGULO_SHOWCASE_EXCAVATION {}", station);
    }

    static ItemStack stack(String id) {
        Item item = BuiltInRegistries.ITEM.getValue(Singulo.id(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
    }
}
