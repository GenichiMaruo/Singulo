package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.CableBlock;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.model.IQuadTransformer;

/** 空中に24個ずつ仮置きし、チャンクの面、透過、液体、ブロックエンティティをまとめて実機で確認する。 */
@EventBusSubscriber(modid = "singulo", value = Dist.CLIENT)
public final class BlockStage {
    private static final int SLOTS = 24;
    private static final int[] AZ = {180, 215, 305, 0, 35, 125};
    private static final int[] EL = {0, 26, -20, 0, 26, -20};
    private static final BlockPos BASE = new BlockPos(8, 220, 8);
    // 非同期の再構築が前の配置の面を残さないよう、この撮影で置き換えた区画は描画スレッドで更新する。
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_IMMEDIATE;
    private static final List<BlockState> blocks = new ArrayList<>();
    private static final List<BlockPos> placed = new ArrayList<>();
    private static ArmorStand camera;
    private static Path output;
    private static volatile boolean loaded;
    private static int ticks, page = -6, view, hold;
    private static boolean ready, done;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END) return;
        if (!Boolean.getBoolean("singulo.worldStage")) return;
        var mc = Minecraft.getInstance();
        var server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null || mc.screen != null || mc.getOverlay() != null) return;
        if (++ticks == 1) {
            output = Path.of(System.getProperty("singulo.atlasOutput"));
            Files.createDirectories(output);
            mc.options.hideGui = true;
            mc.options.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.NEARBY);
            mc.options.fov().set(42);
            mc.options.cloudStatus().set(CloudStatus.OFF);
            var id = mc.player.getUUID();
            server.execute(() -> {
                var world = server.overworld();
                world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                world.setDayTime(6000);
                world.setWeatherParameters(60000, 0, false, false);
                var player = server.getPlayerList().getPlayer(id);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(world, 8, 220, 12, 180, 0);
                loaded = true;
            });
        }
        if (!loaded || camera != null || !mc.player.isSpectator() || mc.player.getY() < 210 || ticks < 70) return;
        var only = System.getProperty("singulo.atlasIds", "");
        var selected = only.isEmpty() ? Set.of() : Set.of(only.split(","));
        var ids = BuiltInRegistries.BLOCK.keySet().stream()
                .filter(id -> id.getNamespace().equals(Singulo.MODID) && (selected.isEmpty() || selected.contains(id.getPath())))
                .sorted(Comparator.comparing(id -> id.getPath())).toList();
        if (ids.isEmpty() || (!selected.isEmpty() && ids.size() != selected.size())) throw new IllegalStateException("Unknown stage block");
        StringBuilder index = new StringBuilder("page\trow\tcolumn\tid\tstate\n");
        for (var id : ids) {
            var block = BuiltInRegistries.BLOCK.get(id);
            var base = block.defaultBlockState();
            var states = block.getStateDefinition().getPossibleStates();
            var other = states.stream().filter(BlockStage::valid).max(Comparator.comparingInt(s -> difference(base, s))).orElse(base);
            for (var s : other == base ? List.of(base) : List.of(base, other)) {
                int n = blocks.size();
                index.append(n / SLOTS).append('\t').append(n % SLOTS / 6).append('\t').append(n % 6)
                        .append('\t').append(id.getPath()).append('\t').append(s).append('\n');
                blocks.add(s);
            }
        }
        Files.writeString(output.resolve("world.tsv"), index);
        Singulo.LOGGER.info("BLOCK_STAGE blocks={} samples={}", ids.size(), blocks.size());
        camera = new ArmorStand(mc.level, 8, 220, 12);
        mc.setCameraEntity(camera);
    }

    private static boolean valid(BlockState s) {
        if (s.hasProperty(CableBlock.STRAIGHT) && CableBlock.withStraight(s) != s) return false;
        return !s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                || s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER;
    }

    private static int difference(BlockState base, BlockState state) {
        int diff = 0;
        for (var key : state.getProperties()) {
            if (!base.getValue(key).equals(state.getValue(key))) diff++;
        }
        return diff;
    }

    private static void put(ClientLevel level, BlockPos at, BlockState state) {
        level.setBlock(at, state, FLAGS);
        if (!level.getBlockState(at).equals(state)) throw new IllegalStateException("Missing staged block " + at + " " + state);
        placed.add(at);
    }

    /** 斜め上から奥のガラス越しに見える氷の端。面の中心が近いとガラスより後に描かれ、黒い影になる。 */
    private static void checkIceTop(ClientLevel level, BlockPos pos, boolean underWall) {
        var state = level.getBlockState(pos);
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        var data = model.getModelData(level, pos, state, level.getModelData(pos));
        var top = model.getQuads(state, Direction.UP, RandomSource.create(0), data, RenderType.translucent());
        if (!underWall && top.size() != 1) throw new AssertionError("塀のない氷の上面が変わった");
        // 氷の上面を y=0 とする。奥の腕の端は x=12..16, y=0..14, z=5（単位は 1/16 ブロック）。
        var eye = new Vec3(-0.604, 1.62, 1.905);
        double glass = eye.distanceToSqr(14.0 / 16, 7.0 / 16, 5.0 / 16);
        int hits = 0;
        for (var quad : top) {
            int[] v = quad.getVertices();
            int a = IQuadTransformer.POSITION, b = a + 2 * IQuadTransformer.STRIDE;
            float x0 = Float.intBitsToFloat(v[a]), x1 = Float.intBitsToFloat(v[b]);
            float z0 = Float.intBitsToFloat(v[a + 2]), z1 = Float.intBitsToFloat(v[b + 2]);
            // 視線はガラスの下枠のすぐ上を通って、氷の (15.5, 1.5) に届く。
            if ((x0 - 15.5 / 16) * (x1 - 15.5 / 16) > 0 || (z0 - 1.5 / 16) * (z1 - 1.5 / 16) > 0) continue;
            hits++;
            if (underWall && eye.distanceToSqr((x0 + x1) / 2, 0, (z0 + z1) / 2) <= glass) {
                throw new AssertionError("奥のガラスが氷の上面を隠す " + state);
            }
        }
        if (hits != 1) throw new AssertionError("氷の上面に欠けか重複がある " + state);
    }

    private static void arrange(ClientLevel level) {
        for (BlockPos at : placed) level.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
        placed.clear();
        if (page == -6) {
            var wall = BuiltInRegistries.BLOCK.get(Singulo.id("collapsar_reinforced_glass_wall")).defaultBlockState();
            for (int x = -2; x <= 1; x++) {
                BlockPos pos = BASE.offset(x, 0, 0);
                put(level, pos, (x < 0 ? Blocks.ICE : Blocks.FROSTED_ICE).defaultBlockState());
                checkIceTop(level, pos, false);
                put(level, pos.above(), wall.setValue(WallBlock.UP, x == -2 || x == 1)
                        .setValue(WallBlock.WEST_WALL, x == -2 ? WallSide.NONE : WallSide.LOW)
                        .setValue(WallBlock.EAST_WALL, x == 1 ? WallSide.NONE : WallSide.LOW));
                if (x == -1 || x == 0) checkIceTop(level, pos, true);
            }
        } else if (page < -3) {
            // 周囲を参照して内側の枠を省くため、ガラスを実際に2×2で置く。
            var glass = BuiltInRegistries.BLOCK.get(Singulo.id(page == -5 ? "android_barrier_glass" : "android_gate_glass"));
            for (int x = 0; x < 2; x++) {
                for (int y = 0; y < 2; y++) {
                    put(level, BASE.offset(x - 1, y, 0), glass.defaultBlockState()
                            .setValue(x == 0 ? BlockStateProperties.EAST : BlockStateProperties.WEST, true)
                            .setValue(y == 0 ? BlockStateProperties.UP : BlockStateProperties.DOWN, true));
                }
            }
        } else if (page == -3) {
            // 柱のない十字塀。左右の腕だけが板ガラスの下で高くなる。
            var wall = BuiltInRegistries.BLOCK.get(Singulo.id("white_glass_panel_wall")).defaultBlockState()
                    .setValue(WallBlock.UP, false).setValue(WallBlock.EAST_WALL, WallSide.TALL)
                    .setValue(WallBlock.WEST_WALL, WallSide.TALL).setValue(WallBlock.NORTH_WALL, WallSide.LOW)
                    .setValue(WallBlock.SOUTH_WALL, WallSide.LOW);
            put(level, BASE.above(), wall);
            put(level, BASE.west().above(), wall.setValue(WallBlock.NORTH_WALL, WallSide.TALL)
                    .setValue(WallBlock.SOUTH_WALL, WallSide.TALL));
        } else if (page == -2) {
            // 直線と分岐の、東面と下面での窓と補強帯。
            var ids = List.of("fluid_pipe", "horizon_duct", "vacuum_jacketed_pipe", "superfluid_conduit");
            for (int i = 0; i < ids.size(); i++) {
                var tube = BuiltInRegistries.BLOCK.get(Singulo.id(ids.get(i))).defaultBlockState()
                        .setValue(BlockStateProperties.NORTH, true).setValue(BlockStateProperties.SOUTH, true)
                        .setValue(BlockStateProperties.EAST, i >= 2);
                put(level, BASE.offset(i % 2 - 1, i / 2, 0), CableBlock.withStraight(tube));
            }
        } else if (page == -1) {
            // 仮設床の東西の境目・レーザー冷却器の停止中と稼働中。
            var floor = BuiltInRegistries.BLOCK.get(Singulo.id("construction_scaffold")).defaultBlockState();
            var laser = BuiltInRegistries.BLOCK.get(Singulo.id("laser_cooler")).defaultBlockState();
            put(level, BASE.west(), floor.setValue(BlockStateProperties.EAST, true));
            put(level, BASE, floor.setValue(BlockStateProperties.WEST, true));
            put(level, BASE.west().above(), laser);
            put(level, BASE.above(), laser.setValue(BlockStateProperties.LIT, true));
        } else {
            for (int i = 0; i < SLOTS && page * SLOTS + i < blocks.size(); i++) {
                var state = blocks.get(page * SLOTS + i);
                BlockPos pos = BASE.offset(i % 6 * 3 - 8, 4 - i / 6 * 3, 0);
                put(level, pos, state);
                if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
                    var half = state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF);
                    boolean lower = half == DoubleBlockHalf.LOWER;
                    put(level, lower ? pos.above() : pos.below(), state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF,
                            lower ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER));
                }
            }
        }
        hold = page < 0 ? 10 : 6;
    }

    @SubscribeEvent
    public static void before(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        ready = false;
        Minecraft mc = Minecraft.getInstance();
        if (done || camera == null || mc.screen != null || mc.level == null || mc.getOverlay() != null) return;
        if (view == 0 && hold == 0) arrange(mc.level);
        double a = Math.toRadians(AZ[view]), b = Math.toRadians(EL[view]);
        double d = page < 0 ? 4.3 : 23;
        camera.moveTo(8 + d * Math.sin(a) * Math.cos(b), (page < 0 ? 221 : 220) + d * Math.sin(b) - camera.getEyeHeight(),
                8.5 + d * Math.cos(a) * Math.cos(b), 180 - AZ[view], EL[view]);
        camera.setYHeadRot(camera.getYRot());
        camera.setOldPosAndRot();
        ready = --hold <= 0;
    }

    @SubscribeEvent
    public static void after(TickEvent.RenderTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END) return;
        if (!ready || done) return;
        var mc = Minecraft.getInstance();
        String prefix = switch (page) {
            case -6 -> "ice";
            case -5 -> "barrier";
            case -4 -> "gate";
            case -3 -> "walls";
            case -2 -> "pipes";
            case -1 -> "detail";
            default -> "world-%03d".formatted(page);
        };
        try (var shot = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            shot.writeToFile(output.resolve(prefix + "-" + view + ".png"));
        }
        hold = 2;
        if (++view == AZ.length) {
            view = 0;
            hold = 0;
            Singulo.LOGGER.info("BLOCK_STAGE page={} recorded", page);
            if (++page * SLOTS >= blocks.size()) {
                done = true;
                Singulo.LOGGER.info("BLOCK_STAGE PASS samples={}", blocks.size());
                String next = System.getProperty("singulo.alsoAtlas", "");
                if (next.isBlank()) mc.stop();
                else mc.setScreen(new BlockAtlas(Path.of(next)));
            }
        }
    }
}
