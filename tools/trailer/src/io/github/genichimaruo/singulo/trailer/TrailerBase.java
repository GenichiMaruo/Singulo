package io.github.genichimaruo.singulo.trailer;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.android.AndroidAccessoryItem;
import io.github.genichimaruo.singulo.android.RuinAndroid;
import io.github.genichimaruo.singulo.android.TrailerCrew;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.machine.MachineBlockEntity;
import io.github.genichimaruo.singulo.machine.MachineType;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.machine.SmesCellBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.multiblock.MultiblockPart;
import io.github.genichimaruo.singulo.multiblock.Shapes;
import io.github.genichimaruo.singulo.multiblock.Structures;
import io.github.genichimaruo.singulo.pipe.FluidPipeBlock;
import io.github.genichimaruo.singulo.reactor.PenroseReactorBlockEntity;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * 紹介動画の「いつもの工場」。東西に一列につながった施設で、建材はこのmodのほぼすべてのパネル・ガラス・
 * ハーフブロックを使う（パネルとガラスを上下に重ねた混合ブロックも、壁の帯や窓枠にさりげなく入れる）。
 *
 * <ul>
 *   <li>動力室（基準の真ん中）: 半径 22 の円筒にドームの屋根。真ん中に Pリアクターのブラックホール。
 *       壁ぎわの高さ 7 に、机・ラック・見本の壁のある監視回廊（制御室）が一周し、ガラスの手すりからブラックホールを見下ろす。</li>
 *   <li>ちくわの廊下（東西）: 断面が丸い筒。ガラスの輪が並び、床の両わきに幹線、天井に冷却材の管。</li>
 *   <li>西の加工場: かまぼこ形の筒の建物（断面は楕円）。小さな加工機が2列、真ん中の島の箱からアンドロイドが運ぶ。
 *       西の端に中二階と階段。</li>
 *   <li>東の大型機械棟: もっと大きな筒の建物に、大型装置が2列に連なる。間の通路でアンドロイドが材料を運ぶ。</li>
 * </ul>
 *
 * <p>電線と配管は、本当に通じるようにつなぐ（{@link #power}・{@link #coolant}）。
 * <ul>
 *   <li>炉の円環の下の端の炉殻を、東西南北に1つずつ抽出ポートに替え、そこから地平線バスの幹線を出す。</li>
 *   <li>西の幹線は廊下の床の両わきを通って加工場へ入り、両側の壁ぎわの超伝導ケーブル（機械の背に触れる）へ。</li>
 *   <li>東の幹線は大型機械棟の両側の壁ぎわのトポロジカル線へ。大型装置は外装板の1つを搬入出ポートに替え、そこへ枝を引く。
 *       縮退炉（発電機）も同じ線につなぎ、送電網へ足す。</li>
 *   <li>北の幹線は回廊の下の SMES セルの列（蓄電）、南の幹線はアンドロイドの整備場（ステーションと改造台）へ。</li>
 *   <li>冷却材: 冷却塔 → 懸濁貯槽（大型機械棟）→ 東の廊下の天井 → 回廊の下を半周 → 西の廊下 → 加工場の両側の壁ぎわの
 *       ヘッダー → 液体を使う加工機の上へ1本ずつ下ろす。</li>
 * </ul>
 *
 * <p>座標は動力室の中心の床（{@link #at}）から見たブロックの座標。x は東、z は南、y は床の上の高さ（0 が床の上の空気）。
 * 加工場の中は、以前の四角い加工場と同じ「加工場の座標」（{@link #shop}。x は −27〜15、東の端が廊下）でも書ける。
 */
final class TrailerBase {
    /** 目の高さ。アンドロイド（高さ 1.65）の頭より少し上にして、すれ違っても頭の中が映らないようにする。 */
    static final double EYE = 2.05;
    /** 動力室の内側の半径・壁の高さ・ドームの高さ。 */
    static final int R = 22, WALL_H = 14, DOME = 9;
    /** 監視回廊の床（この上の空気が y 7）と、内側の縁の半径。 */
    static final int GALLERY_Y = 6;
    static final double GALLERY_IN = 15.5;
    /** 加工場の座標 + SHOP = 基準の座標。加工場は x −76〜−34。 */
    static final int SHOP = -49;
    private static final double SHOP_A = 13, SHOP_B = 12;
    /** ちくわの廊下の断面（半径と、中心の高さ）。 */
    private static final double TUBE_R = 4.6, TUBE_Y = 2.6;
    /** 大型機械棟の西の端。 */
    static final int HEAVY_X0 = 34;
    static final int COLUMNS = 13;
    private static final List<MachineType> TYPES = List.of(MachineType.KILN, MachineType.COMPRESSOR, MachineType.CATALYTIC_REACTOR,
            MachineType.LASER_COOLER, MachineType.ENTANGLEMENT_SYNTHESIZER, MachineType.ECHO_RESONATOR, MachineType.TIME_CRYSTAL_INCUBATOR,
            MachineType.SINGULARITY_ENCAPSULATOR, MachineType.PELTIER_COOLER, MachineType.ARCHIVE_TERMINAL, MachineType.ELECTROLYZER);
    /** 大型機械棟の北と南の列。 */
    private static final List<Heavy> HEAVY_NORTH = List.of(new Heavy(Blueprints.Kind.DEGENERATE_COMPACTOR, 5),
            new Heavy(Blueprints.Kind.PARTICLE_ACCELERATOR, 8), new Heavy(Blueprints.Kind.COOLING_TOWER, 11),
            new Heavy(Blueprints.Kind.SUSPENSION_RESERVOIR, 7));
    private static final List<Heavy> HEAVY_SOUTH = List.of(new Heavy(Blueprints.Kind.DEGENERATE_FURNACE, 7),
            new Heavy(Blueprints.Kind.CASIMIR_CAVITY, 5), new Heavy(Blueprints.Kind.PASTA_ACCUMULATOR, 7),
            new Heavy(Blueprints.Kind.TIDAL_SPINDLE, 7));

    private record Heavy(Blueprints.Kind kind, int size) { }

    /** 箱から材料を運び、機械に入れて、できた物を樽へ（1つのステーションの2体が、2台をかわるがわる受け持つ）。 */
    private static final String WORK_PROGRAM = """
            # 箱から材料を運び、機械に入れて、できた物を樽へ
            while True:
                if randint(0, 1) == 0:
                    s = "s1"
                    m = "m1"
                else:
                    s = "s2"
                    m = "m2"
                take(s, None, 16)
                put(m)
                wait(randint(1, 3))
                take(m)
                put("out")
            """;
    /** 監視回廊のアンドロイド: 机・コーヒー・ラック・手すりのあいだを、気ままに行き来する。 */
    private static final String GALLERY_PROGRAM = """
            spots = ["desk", "desk2", "coffee", "rack", "rail", "rail2"]
            while True:
                go(spots[randint(0, 5)])
                wait(randint(2, 6))
            """;

    private final TrailerStage s;
    private final ServerLevel level;
    private final Random random = new Random(20261206L);
    private final List<BlockPos> machines = new ArrayList<>();
    private final Map<BlockPos, List<ItemStack>> stock = new HashMap<>();
    private final List<BlockPos> outs = new ArrayList<>();
    private final List<BlockPos> stations = new ArrayList<>();
    private final List<RuinAndroid> crew = new ArrayList<>();
    private final List<TrailerStage.Built> heavy = new ArrayList<>();
    private TrailerStage.Built reactor;
    private int heavyX1 = HEAVY_X0 + 40;
    private double heavyTop = 12, heavyA = 16;
    /** 炉の抽出ポート、送電網につながった機械、大型装置ごとの搬入出ポート。 */
    private final List<BlockPos> extraction = new ArrayList<>();
    private final Set<BlockPos> onGrid = new HashSet<>();
    private final Map<BlockPos, BlockPos> machinePorts = new LinkedHashMap<>();
    private int topUps;

    private TrailerBase(TrailerStage s) {
        this.s = s;
        this.level = s.level;
    }

    // ------------------------------------------------------------------ カメラから使う座標

    /** 基準から (x, y, z) の点。ブロックと同じ座標（ブロック n は n〜n+1、真ん中は n + 0.5）。 */
    Vec3 at(double x, double y, double z) {
        return s.at(x - 0.5, y, z - 0.5);                           // s.at はブロックの真ん中から測るので戻す
    }

    /** 目の高さで (x, z) に立った目の位置。 */
    Vec3 eye(double x, double z) {
        return at(x, EYE, z);
    }

    /** 加工場の座標での点。 */
    Vec3 shop(double x, double y, double z) {
        return at(x + SHOP, y, z);
    }

    Vec3 shopEye(double x, double z) {
        return shop(x, EYE, z);
    }

    /** 動力室の中心から、角度 deg（x 軸から z 軸へ）・半径 r・高さ y の点。 */
    Vec3 polar(double deg, double r, double y) {
        double a = Math.toRadians(deg);
        return at(Math.cos(a) * r + 0.5, y, Math.sin(a) * r + 0.5);
    }

    /** ブラックホールの真ん中。 */
    Vec3 blackHole() {
        return reactor == null ? at(0.5, 7, 0.5) : reactor.center();
    }

    /** 大型機械棟の東の端と、大型装置のいちばん高い所。 */
    int heavyEnd() {
        return heavyX1;
    }

    double heavyTop() {
        return heavyTop;
    }

    /** 最後に建てた拠点（同じ場所の場面では建て直さない）。 */
    private static TrailerBase last;

    static void forget() {
        last = null;
    }

    static TrailerBase build(TrailerStage s) {
        TrailerBase prev = last;
        if (prev != null && prev.level == s.level && prev.s.origin.equals(s.origin)) {
            Singulo.LOGGER.info("Trailer base: reusing the facility at {}", s.origin);
            return prev;
        }
        last = null;
        TrailerBase b = new TrailerBase(s);
        b.rotunda();
        b.workshop();
        b.heavyHall();
        b.nature();
        b.assembly();
        b.tube(-33, -23);
        b.tube(23, HEAVY_X0 - 1);
        b.swapped(() -> {
            b.tube(NATURE_Z1 + 1, -23);
            b.tube(23, HALL_Z0 - 1);
        });
        b.gallery();
        b.galleryStairs();
        b.natureInterior();
        b.assemblyInterior();
        b.work();
        b.heavyWork();
        b.galleryCrew();
        b.natureCrew();
        b.assemblyCrew();
        b.power();
        b.coolant();
        b.checkGrid();
        last = b;
        return b;
    }

    /** 東西のいちばん遠い所（平らにする半径が足りるか確かめる）。 */
    int extent() {
        return Math.max(heavyX1 + 1, -(SHOP - 27));
    }

    /** 毎 tick（サーバー）。電力・材料・充電を足し、樽があふれないようにする。 */
    void upkeep(int tick) {
        if (tick % 10 == 0) {
            wakeBenches();
            // 送電網につながった機械は炉の電力で動く。つながっていない物と、ほとんど空になった物だけ足す（ログに出す）
            for (BlockPos p : machines) {
                if (level.getBlockEntity(p) instanceof MachineBlockEntity m) {
                    int max = m.energy().getMaxEnergyStored(), have = m.energy().getEnergyStored();
                    if (!onGrid.contains(p) || have < max / 20) {
                        m.energy().setEnergy(max);
                        if (onGrid.contains(p)) {
                            topUps++;
                        }
                    }
                }
            }
            if (tick % 400 == 0) {
                Singulo.LOGGER.info("Trailer power: tick {}, grid machines topped up {} times so far", tick, topUps);
            }
            if (tick == 200) {
                for (var e : machinePorts.entrySet()) {
                    if (!(level.getBlockEntity(e.getValue()) instanceof io.github.genichimaruo.singulo.multiblock.PortBlockEntity port)
                            || !e.getKey().equals(port.controllerPos())) {
                        Singulo.LOGGER.warn("Trailer power: port {} is not linked to {}", e.getValue(), e.getKey());
                    }
                }
            }
            if (reactor != null && level.getBlockEntity(reactor.controller()) instanceof PenroseReactorBlockEntity r
                    && r.isFormed() && r.state() != PenroseReactorBlockEntity.State.RUNNING) {
                r.forceCore(2000, 0.9);
                r.setChanged();
            }
            // 燃料（質量ペレット）を切らさない。炉はペレットを吸い込んで蓄電し、そこから送電網へ出す
            if (reactor != null && level.getBlockEntity(reactor.controller()) instanceof PenroseReactorBlockEntity r
                    && r.items().getStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL).getCount() < 32) {
                r.items().setStackInSlot(PenroseReactorBlockEntity.SLOT_FUEL,
                        new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(Singulo.MODID, "mass_pellet")), 64));
            }
        }
        if (tick % 40 == 0) {
            for (BlockPos p : machines) {
                if (level.getBlockEntity(p) instanceof MachineBlockEntity m) {
                    keepFed(m);
                }
            }
            for (var e : stock.entrySet()) {
                if (level.getBlockEntity(e.getKey()) instanceof Container c) {
                    for (int i = 0; i < Math.min(e.getValue().size(), c.getContainerSize()); i++) {
                        c.setItem(i, e.getValue().get(i).copy());
                    }
                }
            }
            for (BlockPos p : outs) {
                if (level.getBlockEntity(p) instanceof Container c && c.getItem(c.getContainerSize() / 2).getCount() > 0) {
                    c.clearContent();
                }
            }
        }
        if (tick % 100 == 0) {
            for (RuinAndroid a : crew) {
                TrailerCrew.recharge(a);
            }
            for (BlockPos p : stations) {
                TrailerCrew.refill(level, p);
            }
        }
    }

    // ------------------------------------------------------------------ 動力室

    private int roof(int x, int z) {
        double r = Math.sqrt(x * x + z * z);
        if (r >= R + 1) {
            return Integer.MIN_VALUE;
        }
        if (r >= R) {
            return WALL_H;
        }
        return WALL_H + (int) Math.round(DOME * Math.sqrt(Math.max(0, 1 - (r / R) * (r / R))));
    }

    private void rotunda() {
        for (int x = -R - 1; x <= R + 1; x++) {
            for (int z = -R - 1; z <= R + 1; z++) {
                double r = Math.sqrt(x * x + z * z);
                if (r >= R + 1) {
                    continue;
                }
                double deg = Math.toDegrees(Math.atan2(z, x));
                boolean wall = r >= R;
                int top = roof(x, z);
                // 殻は、自分の屋根から、内側の隣の屋根の高さまで（段の横から外が見えないように）
                int upTo = top;
                for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int n = roof(x + d[0], z + d[1]);
                    if (n != Integer.MIN_VALUE && Math.sqrt((x + d[0]) * (x + d[0]) + (z + d[1]) * (z + d[1])) < r) {
                        upTo = Math.max(upTo, n - 1);
                    }
                }
                set(x, -1, z, wall ? st("black_reinforced_panel") : rotundaFloor(r, deg));
                if (wall) {
                    for (int y = 0; y <= upTo; y++) {
                        put(x, y, z, rotundaWall(y, deg, r));
                    }
                } else {
                    for (int y = 0; y < top; y++) {
                        set(x, y, z, AIR);
                    }
                    for (int y = top; y <= upTo; y++) {
                        put(x, y, z, dome(r, deg));
                    }
                }
            }
        }
        try {
            reactor = s.build(Blueprints.Kind.PENROSE_REACTOR, 13, Direction.NORTH, 0, 0);
        } catch (RuntimeException ex) {
            Singulo.LOGGER.warn("Trailer base: could not build the reactor", ex);
        }
        // 回廊の床の裏の灯（幹線と支柱の間）
        for (int k = 0; k < 12; k++) {
            double a = Math.toRadians(15 + 30 * k);
            set((int) Math.round(Math.cos(a) * 18), GALLERY_Y - 1, (int) Math.round(Math.sin(a) * 18), lit(st("facility_light")));
        }
    }

    private BlockState rotundaFloor(double r, double deg) {
        if (r < 8) {
            return st("collapsar_reinforced_panel");
        }
        if (r < 9) {                                                  // 炉の台の縁: 黄色と黒
            return st(Math.floorMod((int) Math.floor(deg / 6), 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
        }
        if (r < 10) {
            return st("black_reinforced_panel");
        }
        // 回廊の下（壁ぎわの設備の前）は遺構のタイル、炉のまわりの広い床は白いタイル
        return r >= GALLERY_IN ? st("pristine_ruin_tiles") : st("lab_tiles");
    }

    private BlockState rotundaWall(int y, double deg, double r) {
        boolean pilaster = Math.abs(Math.IEEEremainder(deg, 30)) * Math.PI / 180 * r < 0.75;
        if (y == 0) {
            return st("black_reinforced_panel");
        }
        if (pilaster) {
            return y == 9 || y == 4 ? st("collapsar_reinforced_light_panel") : st("collapsar_reinforced_panel");
        }
        if (y == 1) {
            return st("mixed_panel_slab", "lower", "black", "upper", "white");
        }
        if (y == 4) {
            return st("white_light_panel");
        }
        if (y >= 10 && y <= 12) {
            return st("android_barrier_glass");
        }
        if (y == 13) {
            return st("mixed_panel_glass_slab", "panel", "white", "glass", "white", "glass_on_top", "false");
        }
        return st("white_panel");
    }

    private BlockState dome(double r, double deg) {
        if (r < 3.5) {
            return st("collapsar_reinforced_glass");                  // 真ん中の天窓
        }
        boolean rib = Math.abs(Math.IEEEremainder(deg, 45)) * Math.PI / 180 * r < 0.75;
        if (rib) {
            return st("black_reinforced_panel");
        }
        if (r < 4.5) {
            return st("mixed_collapsar_glass_slab", "collapsar_on_top", "false", "other", "white");
        }
        if (r >= 7 && r < 14) {
            return st("white_glass_panel");
        }
        if (r >= 16.5 && r < 17.5) {
            return st("white_light_panel");
        }
        return st("white_panel");
    }

    // ------------------------------------------------------------------ 電力（本当に通じる配線）

    /**
     * 炉の円環の下の端（床の高さ）の炉殻を、東西南北に1つずつ抽出ポートに替え、そこから地平線バスの幹線を出す。
     * 西は加工場の壁ぎわの線へ、東は大型機械棟の壁ぎわの線へ、北は SMES セルの列へ、南はアンドロイドの整備場へ。
     */
    private void power() {
        if (reactor == null) {
            return;
        }
        BlockPos c = BlockPos.containing(reactor.center());
        Map<BlockPos, MultiblockPart.Role> layout = Structures.reactorLayout(c);
        int bottom = Integer.MAX_VALUE;
        for (BlockPos p : layout.keySet()) {
            bottom = Math.min(bottom, p.getY());
        }
        Map<Direction, BlockPos> port = new HashMap<>();
        for (var e : layout.entrySet()) {
            BlockPos p = e.getKey();
            int dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ();
            if (e.getValue() != MultiblockPart.Role.REACTOR_SHELL || p.getY() != bottom || (dx != 0 && dz != 0)) {
                continue;
            }
            Direction d = Direction.getNearest(dx, 0, dz);
            BlockPos had = port.get(d);
            if (had == null || Math.abs(dx + dz) > Math.abs(had.getX() - c.getX() + had.getZ() - c.getZ())) {
                port.put(d, p);
            }
        }
        for (BlockPos p : port.values()) {
            level.setBlockAndUpdate(p, SinguloBlocks.EXTRACTION_PORT.get().defaultBlockState());
            extraction.add(p);
        }
        int ox = s.origin.getX(), oz = s.origin.getZ();
        BlockState bus = st("horizon_bus"), sc = st("superconducting_cable");
        BlockPos w = port.get(Direction.WEST), e = port.get(Direction.EAST), n = port.get(Direction.NORTH), so = port.get(Direction.SOUTH);
        // どの線も床（高さ −1）に埋め、カバーの枠にガラスをはめる。ポートの真下から出る
        // 西: 炉の下から西へ出て、x −9 で南北に分かれ、廊下の床の両わき（z ±3）を通って加工場の東の端へ。そこで両側の機械の列の下の線へ
        if (w != null) {
            embedLine(w.getX() - ox, 0, -9, 0, bus);
            embedLine(-9, -3, -9, 3, bus);
            for (int side : new int[]{-1, 1}) {
                embedLine(-10, 3 * side, SHOP + 14, 3 * side, bus);
                embedLine(SHOP + 14, 4 * side, SHOP + 14, 10 * side, bus);
                embedLine(SHOP + 13, 10 * side, SHOP - 26, 10 * side, sc);      // 加工機の真下を通り、底からつなぐ
            }
        }
        // 東: 同じように大型機械棟へ。入ってすぐ両側の壁ぎわへ曲がり、トポロジカル線で装置の背を通る
        if (e != null && !heavy.isEmpty()) {
            int d = wallLine();
            embedLine(e.getX() - ox, 0, 9, 0, bus);
            embedLine(9, -3, 9, 3, bus);
            for (int side : new int[]{-1, 1}) {
                embedLine(10, 3 * side, HEAVY_X0 + 1, 3 * side, bus);
                embedLine(HEAVY_X0 + 1, 4 * side, HEAVY_X0 + 1, d * side, bus);
                embedLine(HEAVY_X0 + 2, d * side, heavyX1 - 1, d * side, st("topological_wire"));
            }
            heavyPorts();
        }
        // 北: 回廊の下の SMES セルの列（廊下の口の西。正面は壁へ向け、底の線から受け取って蓄える）→ 自然の部屋のパネル受電器へ
        if (n != null) {
            embedLine(0, n.getZ() - oz, 0, NATURE_Z1 - 1, bus);
            embedLine(-10, -14, -1, -14, sc);
            for (int x = -10; x <= -4; x++) {
                link(x, 0, -14, st("smes_cell", "facing", "north"));
                if (level.getBlockEntity(pos(x, 0, -14)) instanceof SmesCellBlockEntity cell) {
                    cell.energy().setEnergy(SmesCellBlockEntity.CAPACITY / 10 * 9);   // ほぼ満たしておく（網の電力を吸い切らない）
                }
            }
            natureReceiver(sc);
        }
        // 南: アンドロイドの整備場（回廊のアンドロイドのステーション2つと、改造台）→ 組み立て室のステーションの列へ
        if (so != null) {
            embedLine(0, so.getZ() - oz, 0, HALL_Z1 - 1, bus);
            embedLine(1, 14, 9, 14, sc);
            link(7, 0, 14, lit(st("android_upgrade_bench", "facing", "north")));
            embedLine(-10, HALL_Z1 - 1, 10, HALL_Z1 - 1, sc);
        }
    }

    /** 大型機械棟の壁ぎわの線の |z|（いちばん奥の深い装置の背の外）。 */
    private int wallLine() {
        int d = 0;
        for (TrailerStage.Built b : heavy) {
            d = Math.max(d, Math.max(s.origin.getZ() - b.min().getZ(), b.max().getZ() - s.origin.getZ()));
        }
        return d + 1;
    }

    private BlockPos hallLo() {
        return pos(HEAVY_X0 + 1, 0, -(int) heavyA + 1);
    }

    private BlockPos hallHi() {
        return pos(heavyX1 - 1, 7, (int) heavyA - 1);
    }

    /**
     * 大型装置ごとに搬入出ポートを1つ決め、床に埋めた枝を壁ぎわの線から引く（ポートの真下から床の中を通す）。
     * 床から届かないポート（宇宙の部屋の制御卓の横など、高い所）は、空気の中を通す。
     */
    private void heavyPorts() {
        BlockState wire = st("topological_wire");
        BlockPos floorLo = hallLo().below(), floorHi = new BlockPos(hallHi().getX(), floorLo.getY(), hallHi().getZ());
        Predicate<BlockPos> isCable = q -> level.getBlockState(q).getBlock() instanceof CableBlock;
        for (TrailerStage.Built b : heavy) {
            for (BlockPos port : portCandidates(b, true)) {
                boolean floor = true;
                List<BlockPos> path = route(port, isCable, floorLo, floorHi, q -> 1, q -> false, this::floorCell);
                List<BlockPos> riser = path == null ? riser(b, port) : null;
                if (riser != null) {
                    // 高いポート: 装置の面に沿って、ガラスで覆った電線を床まで下ろし、そこから床の中を通す
                    path = route(riser.get(riser.size() - 1), isCable, floorLo, floorHi, q -> 1, q -> false, this::floorCell);
                    if (path != null) {
                        path = new ArrayList<>(path);
                        path.addAll(riser);
                    }
                }
                if (path == null) {
                    floor = false;
                    path = route(port, isCable, hallLo(), hallHi(), this::cableCost, q -> false, q -> level.getBlockState(q).isAir());
                }
                if (path == null) {
                    continue;
                }
                if (!level.getBlockState(port).is(SinguloBlocks.MULTIBLOCK_PORT.get())) {
                    level.setBlockAndUpdate(port, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState());
                }
                for (BlockPos p : path) {
                    if (floor) {
                        embedAt(p, wire);
                    } else {
                        level.setBlockAndUpdate(p, wire);
                    }
                }
                machinePorts.put(b.controller(), port);
                Singulo.LOGGER.info("Trailer power: {} branch {} cables ({}), {} turns", Blueprints.kindOf(level.getBlockState(b.controller()).getBlock()),
                        path.size(), floor ? "in the floor" : "in the air", turns(path));
                break;
            }
            if (!machinePorts.containsKey(b.controller()) && !(level.getBlockEntity(b.controller()) instanceof CosmicChamberBlockEntity ch
                    && ch.kind() == CosmicChamberBlockEntity.RESERVOIR)) {
                Singulo.LOGGER.warn("Trailer power: no cable route to {}", b.controller());
            }
        }
    }

    /**
     * ポートの外側の空気のマスから、真下へ床の上（高さ 0）までの列（上から順。最後が床の上のマス）。
     * どこかがふさがっていれば、ほかの外向きを試し、だめなら null。
     */
    private List<BlockPos> riser(TrailerStage.Built b, BlockPos port) {
        int y0 = hallLo().getY();
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos top = port.relative(d);
            if (inside(b, top)) {
                continue;
            }
            List<BlockPos> column = new ArrayList<>();
            for (BlockPos p = top; p.getY() >= y0; p = p.below()) {
                if (!level.getBlockState(p).isAir()) {
                    column = null;
                    break;
                }
                column.add(p);
            }
            if (column != null && !column.isEmpty()) {
                return column;
            }
        }
        return null;
    }

    /** 床の中で電線に替えてよいマス（ふつうの床の建材。ほかの電線やブロックエンティティは除く）。 */
    private boolean floorCell(BlockPos q) {
        BlockState b = level.getBlockState(q);
        return !b.isAir() && !b.hasBlockEntity() && !(b.getBlock() instanceof CableBlock) && b.getFluidState().isEmpty();
    }

    // ------------------------------------------------------------------ 床に埋めた電線

    /** 床（高さ −1）の (x0, z0) から (x1, z1) まで、軸に沿って電線を埋める。 */
    private void embedLine(int x0, int z0, int x1, int z1, BlockState cable) {
        int n = Math.max(Math.abs(x1 - x0), Math.abs(z1 - z0));
        for (int i = 0; i <= n; i++) {
            embedAt(pos(x0 + Integer.signum(x1 - x0) * i, -1, z0 + Integer.signum(z1 - z0) * i), cable);
        }
    }

    /** そのマスの床を電線に替え、カバーの枠に、まわりの床に合う色のガラスをはめる（すでに埋めた所は、そのガラスのまま）。 */
    private void embedAt(BlockPos p, BlockState conduit) {
        BlockState here = level.getBlockState(p);
        BlockState glass;
        if (level.getBlockEntity(p) instanceof io.github.genichimaruo.singulo.cable.ConduitCover.Holder h && h.coverState() != null) {
            glass = h.coverState();
        } else {
            String id = BuiltInRegistries.BLOCK.getKey(here.getBlock()).getPath();
            glass = id.contains("black") || id.contains("collapsar") ? st("black_reinforced_glass") : st("white_glass_panel");
        }
        inlay(p, conduit, glass);
    }

    /** 電線・配管をカバーの枠付きで置き、枠に inlay をはめる（ガラスなら中が見える）。 */
    private void inlay(BlockPos p, BlockState conduit, BlockState inlay) {
        BlockState state = conduit.setValue(io.github.genichimaruo.singulo.cable.ConduitCover.PROPERTY,
                io.github.genichimaruo.singulo.cable.ConduitCover.stateFor(inlay));
        level.setBlockAndUpdate(p, state);
        if (level.getBlockEntity(p) instanceof io.github.genichimaruo.singulo.cable.ConduitCover.Holder h) {
            h.setCoverState(inlay);
        }
        level.sendBlockUpdated(p, state, state, Block.UPDATE_ALL);
    }


    /**
     * 搬入出ポートにできる位置（よい順）。宇宙の部屋は制御卓の両わきのポート。粒子加速器は制御装置の両わき。
     * ほかは外装板のうち、背の面（壁の側）の下の方の、真ん中に近い物。energy なら液体だけの貯槽は除く。
     */
    private List<BlockPos> portCandidates(TrailerStage.Built b, boolean energy) {
        BlockPos ctrl = b.controller();
        if (level.getBlockEntity(ctrl) instanceof CosmicChamberBlockEntity ch) {
            return energy && ch.kind() == CosmicChamberBlockEntity.RESERVOIR ? List.of() : List.of(ch.portPos(0), ch.portPos(1));
        }
        Blueprints.Kind kind = Blueprints.kindOf(level.getBlockState(ctrl).getBlock());
        if (kind == null) {
            return List.of();
        }
        List<BlockPos> out = new ArrayList<>();
        if (kind == Blueprints.Kind.PARTICLE_ACCELERATOR) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos ring = ctrl.relative(d);
                if (!level.getBlockState(ring).isAir() && inside(b, ring)) {
                    for (Direction side : new Direction[]{d.getClockWise(), d.getCounterClockWise()}) {
                        BlockPos p = ctrl.relative(side);
                        if (level.getBlockState(p).isAir() || level.getBlockState(p).is(SinguloBlocks.MULTIBLOCK_PORT.get())) {
                            out.add(p);
                        }
                    }
                }
            }
            return out;
        }
        Shapes.Found f = Shapes.find(kind, level, ctrl);
        if (f == null) {
            return List.of();
        }
        boolean north = b.center().z < s.origin.getZ() + 0.5;
        int backZ = north ? b.min().getZ() : b.max().getZ();
        out.addAll(f.spec().panelSlots(ctrl, f.back()));
        double cx = b.center().x;
        out.sort(java.util.Comparator.comparingDouble(p -> (p.getZ() == backZ ? 0 : 1000) + (p.getY() - b.min().getY()) * 10
                + Math.abs(p.getX() + 0.5 - cx)));
        return energy ? out.subList(0, Math.min(6, out.size())) : out;
    }

    private static boolean inside(TrailerStage.Built b, BlockPos p) {
        return p.getX() >= b.min().getX() && p.getX() <= b.max().getX() && p.getY() >= b.min().getY() && p.getY() <= b.max().getY()
                && p.getZ() >= b.min().getZ() && p.getZ() <= b.max().getZ();
    }

    /** 電線の枝: 床を這わせる（高い所ほど高くつく）。通路の真ん中（アンドロイドが歩く所）は通さない。 */
    private int cableCost(BlockPos p) {
        int y = p.getY() - s.origin.getY(), z = Math.abs(p.getZ() - s.origin.getZ());
        if (z <= 1 && y <= 2) {
            return INF;
        }
        return 1 + 3 * y;
    }

    /** 配管: 頭の上を通す（低い所は高くつく）。通路の真ん中は通さない。 */
    private int pipeCost(BlockPos p) {
        int y = p.getY() - s.origin.getY(), z = Math.abs(p.getZ() - s.origin.getZ());
        if (z <= 1 && y <= 2) {
            return INF;
        }
        return y < 2 ? 3 : y > 5 ? 3 : 1;
    }

    // ------------------------------------------------------------------ 冷却材

    /** 液体を使う加工機（上へ管を下ろす）。 */
    private final List<BlockPos> fluidUsers = new ArrayList<>();
    private BlockPos coolantSource;

    /**
     * 冷却塔 → 懸濁貯槽 → 東の廊下の天井 → 回廊の下を北回りに半周 → 西の廊下 → 加工場の東の端の天井を横切り、
     * 両側の壁ぎわのヘッダー（高さ 1）→ 液体を使う加工機の上へ1本ずつ。
     */
    private void coolant() {
        BlockState pipe = st("fluid_pipe");
        for (int side : new int[]{-1, 1}) {
            line(SHOP + 14, 1, 11 * side, SHOP - 26, 1, 11 * side, pipe);
            line(SHOP + 14, 2, 11 * side, SHOP + 14, 4, 11 * side, pipe);
        }
        line(SHOP + 14, 5, -11, SHOP + 14, 5, 11, pipe);
        for (BlockPos m : fluidUsers) {
            level.setBlockAndUpdate(m.above(), pipe);
        }
        line(SHOP + 14, 5, -1, -21, 5, -1, pipe);
        arc(20, 5, -177, -3, pipe);
        line(21, 5, -1, HEAVY_X0 + 1, 5, -1, pipe);
        // 大型機械棟の中は、装置のポートからの道を探す
        TrailerStage.Built tower = null, reservoir = null;
        for (TrailerStage.Built b : heavy) {
            Blueprints.Kind kind = Blueprints.kindOf(level.getBlockState(b.controller()).getBlock());
            if (kind == Blueprints.Kind.COOLING_TOWER) {
                tower = b;
            } else if (kind == Blueprints.Kind.SUSPENSION_RESERVOIR) {
                reservoir = b;
            }
        }
        if (reservoir == null || !(level.getBlockEntity(reservoir.controller()) instanceof CosmicChamberBlockEntity chamber)) {
            Singulo.LOGGER.warn("Trailer coolant: no reservoir");
            return;
        }
        BlockPos towerAt = tower == null ? reservoir.controller() : tower.controller();
        int inIdx = chamber.portPos(0).distSqr(towerAt) <= chamber.portPos(1).distSqr(towerAt) ? 0 : 1;
        BlockPos in = chamber.portPos(inIdx), out = chamber.portPos(1 - inIdx);
        if (chamber.portMode(1 - inIdx) != CosmicChamberBlockEntity.PORT_OUTPUT) {
            chamber.cyclePort(1 - inIdx);                              // 入れる口 → 出す口
        }
        if (tower != null) {
            // 冷却塔の液体の口は、電力の口（背の面。電線がふさいでいる）とは別に、貯槽に近い外装板を1つポートにする
            BlockPos energyPort = machinePorts.get(tower.controller());
            List<BlockPos> slots = new ArrayList<>(portCandidates(tower, false));
            slots.remove(energyPort);
            int towerFloor = tower.min().getY();
            slots.sort(java.util.Comparator.comparingDouble(p -> (p.getY() - towerFloor) * 40 + Math.sqrt(p.distSqr(in))));   // 低い所の、貯槽に近い外装板
            boolean fed = false;
            for (BlockPos port : slots.subList(0, Math.min(8, slots.size()))) {
                List<BlockPos> feed = route(port, q -> q.equals(in), hallLo(), hallHi(), this::pipeCost, this::foreignFluid, q -> level.getBlockState(q).isAir());
                if (feed != null) {
                    level.setBlockAndUpdate(port, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState());
                    feed.forEach(p -> level.setBlockAndUpdate(p, pipe));
                    Singulo.LOGGER.info("Trailer coolant: tower to reservoir {} pipes, {} turns", feed.size(), turns(feed));
                    fed = true;
                    break;
                }
            }
            if (!fed) {
                Singulo.LOGGER.warn("Trailer coolant: no pipe route from the cooling tower to the reservoir");
            }
        }
        BlockPos main = pos(HEAVY_X0 + 1, 5, -1);
        List<BlockPos> supply = route(out, q -> q.equals(main), hallLo(), hallHi(), this::pipeCost, this::foreignFluid, q -> level.getBlockState(q).isAir());
        if (supply == null) {
            Singulo.LOGGER.warn("Trailer coolant: no pipe route from the reservoir to the main");
        } else {
            supply.forEach(p -> level.setBlockAndUpdate(p, pipe));
            Singulo.LOGGER.info("Trailer coolant: reservoir to main {} pipes, {} turns", supply.size(), turns(supply));
        }
        coolantSource = out;
    }

    /** 配管が隣に来てはいけない物（ほかの管と、液体の口のある物）。 */
    private boolean foreignFluid(BlockPos q) {
        return level.getBlockState(q).getBlock() instanceof FluidPipeBlock
                || level.getCapability(Capabilities.FluidHandler.BLOCK, q, null) != null;
    }

    /** 送電網と冷却材の管を、つながっているとおりにたどって確かめ、ログに出す。 */
    private void checkGrid() {
        Set<BlockPos> cables = new HashSet<>(), reached = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos x : extraction) {
            for (Direction d : Direction.values()) {
                if (level.getBlockState(x.relative(d)).getBlock() instanceof CableBlock && cables.add(x.relative(d))) {
                    queue.add(x.relative(d));
                }
            }
        }
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (level.getBlockState(q).getBlock() instanceof CableBlock) {
                    if (cables.add(q)) {
                        queue.add(q);
                    }
                } else if (!extraction.contains(q) && level.getCapability(Capabilities.EnergyStorage.BLOCK, q, d.getOpposite()) != null) {
                    reached.add(q);
                }
            }
        }
        List<BlockPos> missing = new ArrayList<>();
        for (BlockPos m : machines) {
            if (reached.contains(machinePorts.getOrDefault(m, m))) {
                onGrid.add(m);
            } else {
                missing.add(m.subtract(s.origin));
            }
        }
        Singulo.LOGGER.info("Trailer power: {} extraction ports, {} cables, {} endpoints, {}/{} machines on the grid{}",
                extraction.size(), cables.size(), reached.size(), onGrid.size(), machines.size(), missing.isEmpty() ? "" : ", missing " + missing);
        // 冷却材: 貯槽の出す口から管をたどり、液体を使う加工機に届くか
        if (coolantSource != null) {
            Set<BlockPos> pipes = new HashSet<>();
            ArrayDeque<BlockPos> q2 = new ArrayDeque<>(List.of(coolantSource));
            Set<BlockPos> ends = new HashSet<>();
            while (!q2.isEmpty()) {
                BlockPos p = q2.poll();
                for (Direction d : Direction.values()) {
                    BlockPos q = p.relative(d);
                    if (level.getBlockState(q).getBlock() instanceof FluidPipeBlock) {
                        if (pipes.add(q)) {
                            q2.add(q);
                        }
                    } else if (!p.equals(coolantSource) && level.getCapability(Capabilities.FluidHandler.BLOCK, q, d.getOpposite()) != null) {
                        ends.add(q);
                    }
                }
            }
            int fed = 0;
            for (BlockPos m : fluidUsers) {
                fed += ends.contains(m) ? 1 : 0;
            }
            Singulo.LOGGER.info("Trailer coolant: {} pipes from the reservoir, {}/{} fluid machines reached", pipes.size(), fed, fluidUsers.size());
        }
    }

    // ------------------------------------------------------------------ 配線の道を探す

    private static final int INF = Integer.MAX_VALUE / 4, TURN = 4;

    /**
     * from（ポート）の隣から、goal を満たすブロックの隣まで、passable なマスを通る道（lo〜hi の箱の中。曲がるのを嫌う）。
     * 道の途中は、foreign を満たすブロックの隣を通らない（ほかの管とつながってしまわないように）。見つからなければ null。
     */
    private List<BlockPos> route(BlockPos from, Predicate<BlockPos> goal, BlockPos lo, BlockPos hi, ToIntFunction<BlockPos> cost,
                                 Predicate<BlockPos> foreign, Predicate<BlockPos> passable) {
        for (Direction d : Direction.values()) {
            if (goal.test(from.relative(d))) {
                return List.of();
            }
        }
        int sy = hi.getY() - lo.getY() + 1, sz = hi.getZ() - lo.getZ() + 1;
        int cells = (hi.getX() - lo.getX() + 1) * sy * sz;
        int[] dist = new int[cells * 6], prev = new int[cells * 6];
        Arrays.fill(dist, INF);
        Arrays.fill(prev, -1);
        PriorityQueue<long[]> open = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        Direction[] dirs = Direction.values();
        for (Direction d : dirs) {
            BlockPos p = from.relative(d);
            int c = enter(p, from, lo, hi, goal, cost, foreign, passable);
            if (c < INF) {
                int at = cell(p, lo, sy, sz) * 6 + d.ordinal();
                dist[at] = c;
                open.add(new long[]{c, at});
            }
        }
        while (!open.isEmpty()) {
            long[] top = open.poll();
            int at = (int) top[1];
            if (top[0] > dist[at]) {
                continue;
            }
            BlockPos p = uncell(at / 6, lo, sy, sz);
            if (touches(p, from, goal)) {
                List<BlockPos> path = new ArrayList<>();
                for (int k = at; k >= 0; k = prev[k]) {
                    path.add(uncell(k / 6, lo, sy, sz));
                }
                return path;
            }
            for (Direction d : dirs) {
                BlockPos q = p.relative(d);
                int c = enter(q, from, lo, hi, goal, cost, foreign, passable);
                if (c >= INF) {
                    continue;
                }
                int nd = dist[at] + c + (d.ordinal() == at % 6 ? 0 : TURN);
                int to = cell(q, lo, sy, sz) * 6 + d.ordinal();
                if (nd < dist[to]) {
                    dist[to] = nd;
                    prev[to] = at;
                    open.add(new long[]{nd, to});
                }
            }
        }
        return null;
    }

    private int enter(BlockPos q, BlockPos from, BlockPos lo, BlockPos hi, Predicate<BlockPos> goal, ToIntFunction<BlockPos> cost,
                      Predicate<BlockPos> foreign, Predicate<BlockPos> passable) {
        if (q.getX() < lo.getX() || q.getY() < lo.getY() || q.getZ() < lo.getZ() || q.getX() > hi.getX() || q.getY() > hi.getY()
                || q.getZ() > hi.getZ() || !passable.test(q)) {
            return INF;
        }
        int c = cost.applyAsInt(q);
        if (c >= INF) {
            return INF;
        }
        if (!touches(q, from, goal)) {
            for (Direction d : Direction.values()) {
                BlockPos r = q.relative(d);
                if (!r.equals(from) && foreign.test(r)) {
                    return INF;
                }
            }
        }
        return c;
    }

    private static boolean touches(BlockPos p, BlockPos from, Predicate<BlockPos> goal) {
        for (Direction d : Direction.values()) {
            BlockPos r = p.relative(d);
            if (!r.equals(from) && goal.test(r)) {
                return true;
            }
        }
        return false;
    }

    private static int cell(BlockPos p, BlockPos lo, int sy, int sz) {
        return ((p.getX() - lo.getX()) * sy + (p.getY() - lo.getY())) * sz + (p.getZ() - lo.getZ());
    }

    /** 道の曲がる回数（きれいに引けたかをログで見る）。 */
    private static int turns(List<BlockPos> path) {
        int n = 0;
        for (int i = 2; i < path.size(); i++) {
            if (!path.get(i).subtract(path.get(i - 1)).equals(path.get(i - 1).subtract(path.get(i - 2)))) {
                n++;
            }
        }
        return n;
    }

    private static BlockPos uncell(int i, BlockPos lo, int sy, int sz) {
        int z = i % sz;
        i /= sz;
        return lo.offset(i / sy, i % sy, z);
    }

    /** (x0, y0, z0) から (x1, y1, z1) まで、軸に沿ってまっすぐ（つないで置く）。 */
    private void line(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
        int n = Math.max(Math.abs(x1 - x0), Math.max(Math.abs(y1 - y0), Math.abs(z1 - z0)));
        for (int i = 0; i <= n; i++) {
            link(x0 + Integer.signum(x1 - x0) * i, y0 + Integer.signum(y1 - y0) * i, z0 + Integer.signum(z1 - z0) * i, state);
        }
    }

    /** 半径 r・高さ y の円弧（角度 a0〜a1。x 軸から z 軸へ）を、面でつながるように置く。 */
    private void arc(double r, int y, double a0, double a1, BlockState state) {
        int px = Integer.MIN_VALUE, pz = 0;
        int steps = (int) Math.ceil(Math.abs(a1 - a0) * 4);
        for (int i = 0; i <= steps; i++) {
            double a = Math.toRadians(a0 + (a1 - a0) * i / steps);
            int x = (int) Math.round(Math.cos(a) * r), z = (int) Math.round(Math.sin(a) * r);
            if (x == px && z == pz) {
                continue;
            }
            if (px != Integer.MIN_VALUE && x != px && z != pz) {
                link(x, y, pz, state);                                // 斜めになる所は角を足す
            }
            link(x, y, z, state);
            px = x;
            pz = z;
        }
    }

    // ------------------------------------------------------------------ 北の自然の部屋（レイリー散乱パネルの空）

    /** 自然の部屋の南北の端（南の端が廊下）。天井（レイリー散乱パネル）の高さ。 */
    static final int NATURE_Z0 = -76, NATURE_Z1 = -34, CEIL = 10;
    private static final double NATURE_A = 17, NATURE_B = 21;

    /**
     * 北の自然の部屋: 南北に長い筒の建物の中に、高さ 10 で平らな「空」（レイリー散乱パネル）を張り、
     * 草地・小道・池・木・花を置く。パネルは入口の脇の電線の柱の上のパネル受電器から電力を受けて、真昼の空を映す。
     */
    private void nature() {
        swapped(() -> {
            vault(NATURE_Z0, NATURE_Z1, NATURE_A, NATURE_B, 0, 7, (y, z, h, rib, cap) -> {
                if (y == 0) {
                    return st("black_reinforced_panel");
                }
                if (cap) {
                    return roundWindow(y, z, 5.5, 3.5);
                }
                if (rib) {
                    return st("collapsar_reinforced_panel");
                }
                if (y == 1) {
                    return st("mixed_panel_slab", "lower", "black", "upper", "white");
                }
                if (y >= 3 && y <= 7) {
                    return st("white_glass_panel");                       // 横の窓: 外の夜が見える（中はパネルの昼の空）
                }
                if (y == 2 || y == 8) {
                    return st("mixed_panel_glass_slab", "panel", "white", "glass", "white", "glass_on_top", y == 2 ? "true" : "false");
                }
                return st("white_panel");
            }, st("minecraft:grass_block"));
            for (int x = NATURE_Z0 + 1; x < NATURE_Z1; x++) {
                for (int z = -(int) NATURE_A; z <= NATURE_A; z++) {
                    if (insideEllipse(z, CEIL, NATURE_A, NATURE_B)) {
                        set(x, CEIL, z, st("rayleigh_panel"));
                    }
                }
            }
        });
    }

    private static boolean insideEllipse(int z, int y, double a, double b) {
        double dy = y + 0.5;
        return (z / a) * (z / a) + (dy / b) * (dy / b) < 1;
    }

    /** 自然の部屋の中（基準の座標。x が東西、z が南北）。 */
    private void natureInterior() {
        int z0 = NATURE_Z0 + 1, z1 = NATURE_Z1 - 1;
        // 壁ぎわの生け垣（ツツジの葉）
        for (int z = z0; z <= z1; z++) {
            for (int x = -16; x <= 16; x++) {
                if (insideEllipse(x, 0, NATURE_A, NATURE_B) && !insideEllipse(Math.abs(x) + 1, 0, NATURE_A, NATURE_B)) {
                    set(x, 0, z, st("minecraft:azalea_leaves", "persistent", "true"));
                    set(x, 1, z, st("minecraft:azalea_leaves", "persistent", "true"));
                }
            }
        }
        // 入口の広場（白いタイル）と、北へまっすぐの小道
        for (int z = z1 - 3; z <= z1; z++) {
            for (int x = -5; x <= 5; x++) {
                set(x, -1, z, st("lab_tiles"));
            }
        }
        for (int z = z0 + 3; z < z1 - 3; z++) {
            for (int x = -1; x <= 1; x++) {
                set(x, -1, z, st("minecraft:dirt_path"));
            }
        }
        // 池（西）。縁は砂、水面にスイレン、縁にサトウキビ
        int pz = -55, px = -8;
        for (int z = pz - 8; z <= pz + 8; z++) {
            for (int x = px - 7; x <= px + 7; x++) {
                double d = Math.pow((x - px) / 5.0, 2) + Math.pow((z - pz) / 6.0, 2);
                if (d < 1) {
                    set(x, -1, z, st("minecraft:water"));
                    set(x, -2, z, st("minecraft:water"));
                    if (random.nextInt(9) == 0) {
                        set(x, 0, z, st("minecraft:lily_pad"));
                    }
                } else if (d < 1.45) {
                    set(x, -1, z, st("minecraft:sand"));
                    if (random.nextInt(7) == 0 && d < 1.25) {
                        set(x, 0, z, st("minecraft:sugar_cane"));
                        set(x, 1, z, st("minecraft:sugar_cane"));
                    }
                }
            }
        }
        // 池のほとりと小道の脇のベンチ（ガラスの階段）
        for (int z = -57; z <= -54; z++) {
            set(-2, 0, z, st("white_glass_panel_stairs", "facing", "east"));
        }
        for (int z = -64; z <= -62; z++) {
            set(2, 0, z, st("collapsar_reinforced_glass_stairs", "facing", "west"));
        }
        // 木（天井の空の下に収まる高さの物）
        var oak = net.minecraft.data.worldgen.features.TreeFeatures.OAK;
        var birch = net.minecraft.data.worldgen.features.TreeFeatures.BIRCH;
        var azalea = net.minecraft.data.worldgen.features.TreeFeatures.AZALEA_TREE;
        tree(8, -43, oak);
        tree(12, -51, birch);
        tree(7, -58, azalea);
        tree(11, -66, oak);
        tree(-11, -43, birch);
        tree(-12, -67, oak);
        tree(-5, -71, birch);
        tree(6, -71, azalea);
        // 草と花
        String[] flowers = {"minecraft:poppy", "minecraft:dandelion", "minecraft:cornflower", "minecraft:oxeye_daisy", "minecraft:azure_bluet",
                "minecraft:allium", "minecraft:lily_of_the_valley"};
        for (int z = z0; z <= z1; z++) {
            for (int x = -15; x <= 15; x++) {
                if (!level.getBlockState(pos(x, -1, z)).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)
                        || !level.getBlockState(pos(x, 0, z)).isAir()) {
                    continue;
                }
                int roll = random.nextInt(100);
                if (roll < 30) {
                    set(x, 0, z, st("minecraft:short_grass"));
                } else if (roll < 36) {
                    set(x, 0, z, st(flowers[random.nextInt(flowers.length)]));
                } else if (roll < 39) {
                    set(x, 0, z, st("minecraft:fern"));
                }
            }
        }
    }

    private void tree(int x, int z, net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?, ?>> key) {
        var feature = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.CONFIGURED_FEATURE).get(key);
        if (feature == null || !feature.place(level, level.getChunkSource().getGenerator(),
                net.minecraft.util.RandomSource.create(x * 341873128712L + z * 132897987541L), pos(x, 0, z))) {
            Singulo.LOGGER.warn("Trailer base: could not grow a tree at {}, {}", x, z);
        }
    }

    /** 北の幹線の先: 入口の広場の床を東へ、ガラスで覆った電線の柱を立て、天井のパネル受電器へ。 */
    private void natureReceiver(BlockState cable) {
        int z = NATURE_Z1 - 1;
        embedLine(0, z, 6, z, cable);
        for (int y = 0; y < CEIL; y++) {
            inlay(pos(6, y, z), cable, st("white_glass_panel"));
        }
        link(6, CEIL, z, st("gravity_panel_receiver"));
    }

    /** 自然の部屋を散歩するアンドロイド（ベンチ・池・木の下・奥の端のあいだ）。 */
    private static final String STROLL_PROGRAM = """
            spots = ["bench", "pond", "tree", "tree2", "end", "plaza"]
            while True:
                go(spots[randint(0, 5)])
                wait(randint(3, 8))
            """;

    private void natureCrew() {
        UUID owner = UUID.nameUUIDFromBytes("singulo-trailer".getBytes());
        List<TrailerCrew.Point> spots = List.of(new TrailerCrew.Point("bench", pos(-1, 0, -55)), new TrailerCrew.Point("pond", pos(-2, 0, -50)),
                new TrailerCrew.Point("tree", pos(6, 0, -45)), new TrailerCrew.Point("tree2", pos(9, 0, -63)),
                new TrailerCrew.Point("end", pos(0, 0, -70)), new TrailerCrew.Point("plaza", pos(3, 0, -38)));
        BlockPos station = pos(0, -2, -60);
        stations.add(station);
        crew.addAll(TrailerCrew.station(level, station, owner, STROLL_PROGRAM, spots,
                List.of(SinguloEntities.SABER_ANDROID.get(), SinguloEntities.SPARK_ANDROID.get()),
                List.of(at(0.5, 0, -48.5), at(1.5, 0, -62.5)), a -> dress(a, true)));
    }

    // ------------------------------------------------------------------ 南のアンドロイド組み立て室

    /** 組み立て室の南北の端（北の端が廊下）。 */
    static final int HALL_Z0 = 34, HALL_Z1 = 62;
    private static final double HALL_A = 12, HALL_B = 10;
    private final List<BlockPos> benches = new ArrayList<>();
    private BlockPos console;

    /**
     * 南の組み立て室: 作業指令台を奥に、アンドロイド作業台を2列、西の壁に資材口（隣に箱）、東の壁に納品口（隣に樽）。
     * 奥の壁ぎわにステーションの列（南の幹線から床の下の線で充電）。アンドロイドは実際の作業と同じ順で動く:
     * 指令台に寄る → 資材口の箱から素材を取る → 作業台で作る → 納品口の樽へ入れる。
     */
    private void assembly() {
        swapped(() -> vault(HALL_Z0, HALL_Z1, HALL_A, HALL_B, 0, 6, (y, z, h, rib, cap) -> {
            if (y == 0) {
                return st("black_reinforced_panel");
            }
            if (cap) {
                return roundWindow(y, z, 5.5, 3.5);
            }
            if (rib) {
                return h > 0.7 ? st("black_reinforced_light_panel") : st("black_reinforced_panel");
            }
            if (Math.abs(z) <= 2) {
                return st("android_gate_glass_patterned");               // 屋根の背
            }
            if (Math.abs(z) <= 4 && h > 0.75) {
                return st("android_barrier_glass_patterned");
            }
            if (y == 1) {
                return st("mixed_panel_slab", "lower", "black", "upper", "white");
            }
            if (y == 4) {
                return st("android_barrier_glass");                     // 腰の高さの窓の帯
            }
            return st("white_panel");
        }, st("lab_tiles")));
    }

    private void assemblyInterior() {
        // 通路の縁の線
        for (int z = HALL_Z0 + 1; z < HALL_Z1; z++) {
            for (int x : new int[]{-2, 2}) {
                set(x, -1, z, st(Math.floorMod(z, 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete"));
            }
        }
        // 作業台の2列（段階を順に。通路へ向ける）。いくつかは預かった物を浮かべる
        String[] tiers = {"android_workbench", "advanced_android_workbench", "quantum_android_workbench"};
        String[] shown = {"minecraft:iron_ingot", "minecraft:redstone", "minecraft:copper_ingot", "minecraft:quartz", "minecraft:gold_ingot"};
        int k = 0;
        for (int z = 38; z <= 54; z += 4) {
            for (int side : new int[]{-1, 1}) {
                BlockPos p = pos(4 * side, 0, z);
                level.setBlockAndUpdate(p, lit(st(tiers[k % 3], "facing", side < 0 ? "east" : "west")));
                if (k % 2 == 0 && level.getBlockEntity(p) instanceof io.github.genichimaruo.singulo.android.work.AndroidWorkbenchBlockEntity bench) {
                    bench.buffer().setStackInSlot(0, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(shown[k % shown.length])), 4));
                }
                benches.add(p);
                k++;
            }
        }
        // 西の壁: 資材口と箱。東の壁: 納品口と樽
        List<ItemStack> goods = List.of(new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.COPPER_INGOT, 64),
                new ItemStack(Items.REDSTONE, 64), new ItemStack(Items.QUARTZ, 64), new ItemStack(Items.GOLD_INGOT, 64));
        for (int z = 38; z <= 54; z += 8) {
            set(-10, 0, z, st("android_supply_port", "facing", "east"));
            set(-10, 0, z + 1, st("minecraft:chest", "facing", "east", "type", "single"));
            stock.put(pos(-10, 0, z + 1), goods);
            set(10, 0, z, st("android_delivery_port", "facing", "west"));
            set(10, 0, z + 1, st("minecraft:barrel", "facing", "up"));
            outs.add(pos(10, 0, z + 1));
        }
        // 奥: 作業指令台とレシピ棚、壁の計器
        console = pos(0, 0, HALL_Z1 - 4);
        level.setBlockAndUpdate(console, lit(st("android_work_console", "facing", "north")));
        for (int x : new int[]{-2, 2}) {
            set(x, 0, HALL_Z1 - 4, st("android_recipe_rack", "facing", "north"));
            set(x, 1, HALL_Z1 - 4, st("android_recipe_rack", "facing", "north"));
        }
        for (int x = -6; x <= 6; x += 3) {
            set(x, 3, HALL_Z1 - 1, st(x == 0 ? "mimic_panel" : "annunciator_panel", "facing", "north"));
        }
    }

    private static final String ASSEMBLY_PROGRAM = """
            # 指令台で注文を見て、資材口の箱から素材を取り、作業台で作って、納品口の樽へ
            while True:
                if randint(0, 1) == 0:
                    s = "s1"
                    b = "b1"
                    d = "d1"
                else:
                    s = "s2"
                    b = "b2"
                    d = "d2"
                if randint(0, 2) == 0:
                    go("console")
                    wait(1)
                take(s, None, 8)
                go(b)
                wait(randint(2, 4))
                put(d)
            """;

    private void assemblyCrew() {
        UUID owner = UUID.nameUUIDFromBytes("singulo-trailer".getBytes());
        List<EntityType<? extends RuinAndroid>> types = List.of(SinguloEntities.BIT_ANDROID.get(), SinguloEntities.SHIFT_ANDROID.get(),
                SinguloEntities.WHIP_ANDROID.get(), SinguloEntities.KATANA_ANDROID.get(), SinguloEntities.GUNNER_ANDROID.get(),
                SinguloEntities.BLADE_ANDROID.get(), SinguloEntities.AXE_ANDROID.get(), SinguloEntities.SPARK_ANDROID.get(),
                SinguloEntities.SABER_ANDROID.get());
        int[] dock = {-10, -7, -4, 4, 7, 10};
        int[] supply = {38, 46, 54};
        for (int i = 0; i < dock.length; i++) {
            BlockPos station = pos(dock[i], 0, HALL_Z1 - 1);
            stations.add(station);
            int a = supply[i % 3] + 1, b2 = supply[(i + 1) % 3] + 1;
            List<TrailerCrew.Point> points = List.of(new TrailerCrew.Point("s1", pos(-10, 0, a)), new TrailerCrew.Point("s2", pos(-10, 0, b2)),
                    new TrailerCrew.Point("b1", benches.get((2 * i) % benches.size())), new TrailerCrew.Point("b2", benches.get((2 * i + 3) % benches.size())),
                    new TrailerCrew.Point("d1", pos(10, 0, a)), new TrailerCrew.Point("d2", pos(10, 0, b2)),
                    new TrailerCrew.Point("console", console));
            crew.addAll(TrailerCrew.station(level, station, owner, ASSEMBLY_PROGRAM, points,
                    List.of(types.get((2 * i) % types.size()), types.get((2 * i + 1) % types.size())),
                    List.of(at(dock[i] * 0.6 + 0.5, 0, 44.5 + i * 2), at(-dock[i] * 0.3 + 0.5, 0, 40.5 + i * 3)), a2 -> dress(a2, false)));
        }
    }

    /** 作業台・指令台のそばにアンドロイドがいれば、台の目を開ける（使っている間と同じ）。 */
    private void wakeBenches() {
        List<BlockPos> all = new ArrayList<>(benches);
        if (console != null) {
            all.add(console);
        }
        for (BlockPos p : all) {
            Vec3 c = Vec3.atCenterOf(p);
            for (RuinAndroid a : crew) {
                if (a.isAlive() && a.position().distanceToSqr(c) < 2.6 * 2.6) {
                    io.github.genichimaruo.singulo.android.work.AndroidEyes.wake(level, p);
                    break;
                }
            }
        }
    }

    // ------------------------------------------------------------------ 動力室から回廊へのガラスの階段

    /** 炉の北東の床から、回廊へ上がるガラスの階段（2段幅）。上がりきった所の手すりをあける。 */
    private void galleryStairs() {
        for (int k = 0; k <= GALLERY_Y; k++) {
            int z = -7 - k;
            for (int x = 8; x <= 9; x++) {
                for (int y = 0; y < k; y++) {
                    set(x, y, z, st("white_glass_panel"));
                }
                set(x, k, z, st("white_glass_panel_stairs", "facing", "north"));
            }
        }
        for (int x = 7; x <= 10; x++) {
            for (int z = -16; z <= -13; z++) {
                for (int y = GALLERY_Y + 1; y <= GALLERY_Y + 2; y++) {
                    BlockState b = level.getBlockState(pos(x, y, z));
                    if (b.is(net.minecraft.world.level.block.Blocks.BARRIER) || BuiltInRegistries.BLOCK.getKey(b.getBlock()).getPath().equals("black_reinforced_glass_slab")) {
                        set(x, y, z, AIR);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 別の場面の部屋（ジェット鍛造炉・創世炉）

    /** 施設を建てずに、部屋を建てる道具だけを使う（ジェット鍛造炉の部屋・創世炉の広場）。 */
    static TrailerBase site(TrailerStage s) {
        return new TrailerBase(s);
    }

    /**
     * 降着ジェット鍛造炉の部屋（黒を基調にした筒の建物）。鍛造炉の長い向きに沿って建て、片側に見学用の通路（高さ 5）。
     * 床には、入口の壁から鍛造炉の搬入出ポートまで、黒いガラスで覆った幹線を埋める（施設の送電網から引いてくる）。
     * 建てた部屋の向き（true なら南北に長い）を返す。鍛造炉はこのあとで建てる。
     */
    private boolean jetNs;
    private int jetHalf, jetSide;

    boolean jetRoom(Vec3 forgeSize) {
        boolean ns = forgeSize.z > forgeSize.x;
        int half = (int) Math.ceil(Math.max(forgeSize.x, forgeSize.z) / 2) + 6;
        double a = Math.min(forgeSize.x, forgeSize.z) / 2 + 8, b = forgeSize.y + 9;
        jetNs = ns;
        jetHalf = half;
        jetSide = (int) Math.floor(a * Math.sqrt(1 - Math.pow(5.5 / b, 2))) - 1;
        Singulo.LOGGER.info("Trailer jet room: forge {} x {} x {}, room half length {}, walkway at {}", forgeSize.x, forgeSize.y, forgeSize.z, half, jetSide);
        Runnable build = () -> {
            vault(-half, half, a, b, 0, 5, (y, z, h, rib, cap) -> {
                if (y == 0) {
                    return st("black_reinforced_panel");
                }
                if (cap) {
                    double d = Math.sqrt(z * z + (y + 0.5 - 7) * (y + 0.5 - 7));
                    return d < 4 ? st("black_reinforced_glass") : d < 5 ? st("collapsar_reinforced_light_panel")
                            : y == 1 ? st("mixed_panel_slab", "lower", "black", "upper", "collapsar") : st("black_reinforced_panel");
                }
                if (rib) {
                    return h > 0.6 ? st("collapsar_reinforced_light_panel") : st("collapsar_reinforced_panel");
                }
                if (Math.abs(z) <= 3) {
                    return st("black_star_glass");                       // 屋根の背は星のガラス
                }
                if (Math.abs(z) <= 6 && h > 0.8) {
                    return st("collapsar_star_glass");
                }
                if (y == 1) {
                    return st("mixed_panel_slab", "lower", "black", "upper", "collapsar");
                }
                if (y == 7) {
                    return st("black_reinforced_light_panel");
                }
                return st(Math.floorMod(y, 5) == 3 ? "black_reinforced_glass" : "black_reinforced_panel");
            }, st("black_reinforced_panel"));
            // 見学用の通路（南または東の壁ぎわ、高さ 5）。手すりは低い黒いガラスのハーフブロック
            int side = jetSide;
            for (int x = -half + 1; x < half; x++) {
                for (int z = side - 2; z <= side; z++) {
                    set(x, 4, z, st("black_reinforced_panel_slab", "type", "top"));
                }
                set(x, 5, side - 3, st("black_reinforced_glass_slab", "type", "bottom"));
                set(x, 6, side - 3, st("minecraft:barrier"));
                if (Math.floorMod(x, 6) == 0) {
                    for (int y = 0; y < 4; y++) {
                        set(x, y, side - 3, st("collapsar_reinforced_panel"));   // 通路の支柱
                    }
                }
            }
            // 通路へ上がる黒いガラスの階段（入口の端）
            for (int k = 0; k < 5; k++) {
                for (int y = 0; y < k; y++) {
                    set(-half + 2 + k, y, side - 4, st("black_reinforced_glass"));
                }
                set(-half + 2 + k, k, side - 4, st("black_reinforced_glass_stairs", "facing", "east"));
            }
        };
        if (ns) {
            swapped(build);
        } else {
            build.run();
        }
        return ns;
    }

    /** 見学用の通路の上の点（along は部屋の長い向き、入口が負。lateral は通路の真ん中からのずれ、up は通路の面から）。 */
    Vec3 jetWalk(double along, double lateral, double up) {
        double l = jetSide - 1 + lateral + 0.5, y = 5 + up;
        return jetNs ? at(l, y, along + 0.5) : at(along + 0.5, y, l);
    }

    int jetHalf() {
        return jetHalf;
    }

    /** 鍛造炉の搬入出ポートを1つ決め、入口の壁から床に埋めた幹線を引く。 */
    void jetPower(TrailerStage.Built forge, boolean ns, Vec3 forgeSize) {
        Shapes.Found f = Shapes.find(Blueprints.Kind.JET_FORGE, level, forge.controller());
        if (f == null) {
            Singulo.LOGGER.warn("Trailer jet room: the forge is not formed");
            return;
        }
        int bottom = forge.min().getY();
        BlockPos port = null;
        for (BlockPos p : f.spec().panelSlots(forge.controller(), f.back())) {
            if (p.getY() == bottom && (port == null || (ns ? p.getZ() < port.getZ() : p.getX() < port.getX()))) {
                port = p;                                             // 入口（西か北）にいちばん近い、いちばん下の外装板
            }
        }
        if (port == null) {
            return;
        }
        level.setBlockAndUpdate(port, SinguloBlocks.MULTIBLOCK_PORT.get().defaultBlockState());
        int half = (int) Math.ceil(Math.max(forgeSize.x, forgeSize.z) / 2) + 6;
        int px = port.getX() - s.origin.getX(), pz = port.getZ() - s.origin.getZ();
        BlockState bus = st("horizon_bus");
        if (ns) {
            embedLine(px, -half, px, pz, bus);
        } else {
            embedLine(-half, pz, px, pz, bus);
        }
    }

    /**
     * 創世炉のまわりの広場（空は開けたまま。銀河が夜空へ昇るのが見えるように）。床の輪、炉へ向かって床に埋めた8本の幹線、
     * その先の SMES セル（炉へ向けて放電）、光る柱。外側には施設の大型装置（冷却塔・シールド塔・ティプラー円筒）を並べる。
     */
    void genesisPlaza(TrailerStage.Built engine) {
        int ex = (engine.min().getX() + engine.max().getX()) / 2 - s.origin.getX();
        int ez = (engine.min().getZ() + engine.max().getZ()) / 2 - s.origin.getZ();
        int er = (engine.max().getX() - engine.min().getX()) / 2 + 1;
        for (int x = -26; x <= 26; x++) {
            for (int z = -26; z <= 26; z++) {
                double r = Math.sqrt((x - ex) * (x - ex) + (z - ez) * (z - ez));
                BlockPos below = pos(x, -1, z);
                if (r > 25 || inside(engine, below) || inside(engine, below.above())) {
                    continue;
                }
                double deg = Math.toDegrees(Math.atan2(z - ez, x - ex));
                BlockState floor = r < er + 3 ? st("collapsar_reinforced_panel")
                        : r < er + 4 ? st(Math.floorMod((int) Math.floor(deg / 8), 2) == 0 ? "white_light_panel" : "black_reinforced_panel")
                        : r < 17 ? st("lab_tiles")
                        : r < 18 ? st("collapsar_reinforced_light_panel")
                        : st("black_reinforced_panel");
                set(x, -1, z, floor);
            }
        }
        // 8本の幹線: 外の SMES セルから炉の足もとへ。セルの正面（放電する面）の前に、ガラスで覆った電線を立ててから床へ
        for (int k = 0; k < 8; k++) {
            double ang = Math.toRadians(22.5 + 45 * k);
            int sx = ex + (int) Math.round(Math.cos(ang) * 23), sz = ez + (int) Math.round(Math.sin(ang) * 23);
            Direction in = Math.abs(Math.cos(ang)) > Math.abs(Math.sin(ang)) ? (Math.cos(ang) > 0 ? Direction.WEST : Direction.EAST)
                    : (Math.sin(ang) > 0 ? Direction.NORTH : Direction.SOUTH);
            link(sx, 0, sz, st("smes_cell", "facing", in.getSerializedName()));
            if (level.getBlockEntity(pos(sx, 0, sz)) instanceof SmesCellBlockEntity cell) {
                cell.energy().setEnergy(SmesCellBlockEntity.CAPACITY);
            }
            int cx = sx + in.getStepX(), cz = sz + in.getStepZ();
            inlay(pos(cx, 0, cz), st("horizon_bus"), st("black_reinforced_glass"));
            // 床の中を、炉の縁まで（軸に沿って2本の直線）
            int tx = ex + (int) Math.round(Math.cos(ang) * (er + 1)), tz = ez + (int) Math.round(Math.sin(ang) * (er + 1));
            embedLine(cx, cz, tx, cz, st("horizon_bus"));
            embedLine(tx, cz, tx, tz, st("horizon_bus"));
            // 光る柱（幹線の脇）
            int lx = ex + (int) Math.round(Math.cos(ang + 0.2) * 20), lz = ez + (int) Math.round(Math.sin(ang + 0.2) * 20);
            for (int y = 0; y < 4; y++) {
                set(lx, y, lz, st("pristine_ruin_pillar", "axis", "y"));
            }
            set(lx, 4, lz, lit(st("collapsar_reinforced_light_panel")));
            set(lx, 5, lz, st("glowing_bismuth_crystal"));
        }
        // 広場の縁の低い壁（パネルと、上にガラスのハーフブロック）。8本の幹線の所はあける
        for (int deg = 0; deg < 360; deg += 2) {
            double a = Math.toRadians(deg);
            if (Math.abs(Math.IEEEremainder(deg - 22.5, 45)) < 4) {
                continue;
            }
            int x = ex + (int) Math.round(Math.cos(a) * 25), z = ez + (int) Math.round(Math.sin(a) * 25);
            set(x, 0, z, st("white_panel"));
            set(x, 1, z, st("mixed_panel_glass_slab", "panel", "white", "glass", "white", "glass_on_top", "true"));
        }
        // 外の大型装置（施設の一部として、夜空の下に並ぶ）
        Object[][] outer = {{Blueprints.Kind.COOLING_TOWER, 11, -40, 12}, {Blueprints.Kind.COOLING_TOWER, 9, -36, -16},
                {Blueprints.Kind.SHIELD_TOWER, 9, 34, 22}, {Blueprints.Kind.TIPLER_CYLINDER, 9, 36, -14}, {Blueprints.Kind.DEGENERATE_COMPACTOR, 5, 8, 38},
                {Blueprints.Kind.CASIMIR_CAVITY, 5, -12, 38}, {Blueprints.Kind.DEGENERATE_FURNACE, 7, 10, -38}};
        for (Object[] o : outer) {
            try {
                s.build((Blueprints.Kind) o[0], (Integer) o[1], Direction.NORTH, ex + (Integer) o[2], ez + (Integer) o[3]);
            } catch (RuntimeException ex2) {
                Singulo.LOGGER.warn("Trailer genesis plaza: could not build {}", o[0], ex2);
            }
        }
    }

    // ------------------------------------------------------------------ 監視回廊

    private void gallery() {
        for (int x = -R; x <= R; x++) {
            for (int z = -R; z <= R; z++) {
                double r = Math.sqrt(x * x + z * z);
                if (r < GALLERY_IN || r >= R) {
                    continue;
                }
                if (r < GALLERY_IN + 1) {
                    set(x, GALLERY_Y, z, st("lab_tile_slab", "type", "top"));
                    // 手すりは低いガラスのハーフブロック（塀だと曲がり角ごとに柱が立ち、ブラックホールが隠れる）
                    put(x, GALLERY_Y + 1, z, st("black_reinforced_glass_slab", "type", "bottom"));
                    set(x, GALLERY_Y + 2, z, st("minecraft:barrier"));      // アンドロイドが乗り越えて落ちないように（見えない）
                } else {
                    set(x, GALLERY_Y, z, st("lab_tile_slab", "type", "top"));
                }
            }
        }
        // 支柱（ケーブルの束を避けて、斜めの8か所）
        for (int k = 0; k < 8; k++) {
            double a = Math.toRadians(22.5 + 45 * k);
            int x = (int) Math.round(Math.cos(a) * 16.5), z = (int) Math.round(Math.sin(a) * 16.5);
            for (int y = 0; y < GALLERY_Y; y++) {
                set(x, y, z, st("pristine_ruin_pillar", "axis", "y"));
            }
        }
        int g = GALLERY_Y + 1;
        // 北半分は制御室: 机と画面、壁ぎわのラック
        for (int deg = -165; deg <= -15; deg += 15) {
            if (deg == -90 || deg == -105 || deg == -75) {
                continue;                                             // コーヒーと見本の壁の場所
            }
            BlockPos desk = polarBlock(deg, 19);
            Direction in = toward(desk);
            set(desk.getX(), g, desk.getZ(), st("black_reinforced_panel_slab", "type", "top"));
            set(desk.getX(), g + 1, desk.getZ(), st(deg % 45 == 0 ? "lab_terminal" : "desk_monitor", "facing", in.getSerializedName()));
            BlockPos rack = polarBlock(deg, 21);
            for (int y = g; y < g + 2; y++) {
                set(rack.getX(), y, rack.getZ(), lit(st("server_rack", "facing", in.getSerializedName())));
            }
        }
        // 真北: コーヒーの台と自動販売機、上の壁は遺構の建材の見本
        for (int deg : new int[]{-100, -90, -80}) {
            BlockPos c = polarBlock(deg, 21);
            set(c.getX(), g, c.getZ(), st("collapsar_reinforced_panel_slab", "type", "top"));
        }
        BlockPos coffee = polarBlock(-90, 21);
        set(coffee.getX(), g + 1, coffee.getZ(), st("coffee_maker", "facing", "south", "cups", "3"));
        BlockPos cup = polarBlock(-100, 21);
        set(cup.getX(), g + 1, cup.getZ(), st("teacup", "facing", "south"));
        BlockPos vend = polarBlock(-112, 21);
        set(vend.getX(), g, vend.getZ(), lit(st("vending_machine", "facing", toward(vend).getSerializedName(), "half", "lower")));
        set(vend.getX(), g + 1, vend.getZ(), lit(st("vending_machine", "facing", toward(vend).getSerializedName(), "half", "upper")));
        String[] samples = {"cracked_ruin_panel", "mossy_ruin_panel", "scorched_ruin_panel", "striped_ruin_panel", "tiled_ruin_panel",
                "vented_ruin_panel", "pristine_ruin_panel", "ruin_panel", "intact_ruin_glass", "reinforced_ruin_glass",
                "broken_ruin_glass", "pristine_ruin_light", "ruin_lamp_crimson", "ruin_lamp_violet", "ruin_lamp"};
        for (int col = 0; col < 5; col++) {
            BlockPos w = polarBlock(-98 + col * 4, 22.4);
            for (int row = 0; row < 3; row++) {
                set(w.getX(), g + 2 + row, w.getZ(), st(samples[col * 3 + row]));
            }
        }
        // 素体のカプセル、展示台（結晶・閃電岩・隕鉄）、観葉植物
        for (int deg : new int[]{-170, -10}) {
            BlockPos c = polarBlock(deg, 21);
            String f = toward(c).getSerializedName();
            set(c.getX(), g, c.getZ(), st("android_capsule", "facing", f, "half", "lower"));
            set(c.getX(), g + 1, c.getZ(), st("android_capsule", "facing", f, "half", "upper"));
        }
        String[] relics = {"bismuth_crystal_block", "fulgurite_block", "meteoric_iron_chunk", "glowing_bismuth_crystal"};
        int[] relicAt = {-135, -45, 135, 45};
        for (int k = 0; k < relics.length; k++) {
            BlockPos p = polarBlock(relicAt[k], 20.5);
            set(p.getX(), g, p.getZ(), st("pristine_ruin_pillar", "axis", "y"));
            set(p.getX(), g + 1, p.getZ(), st(relics[k]));
        }
        for (int deg : new int[]{-150, -30, 150, 30}) {
            BlockPos p = polarBlock(deg, 21);
            set(p.getX(), g, p.getZ(), st("minecraft:potted_azalea_bush"));
        }
        // 南半分: 壁の操作盤と、計器の机
        String[] panels = {"annunciator_panel", "dial_panel", "mimic_panel"};
        for (int k = 0; k < 9; k++) {
            int deg = 30 + k * 15;
            if (deg == 45 || deg == 135 || deg == 90) {
                continue;
            }
            BlockPos p = polarBlock(deg, 21);
            set(p.getX(), g + 1, p.getZ(), st(panels[k % 3], "facing", toward(p).getSerializedName()));
            set(p.getX(), g, p.getZ(), st("white_panel_slab", "type", "top"));
        }
    }

    /** 筒の建物の端の壁: 丸い窓（ガラス、縁は光るコラプサーのパネル）と、パネルとガラスを重ねた帯。 */
    private BlockState roundWindow(int y, int z, double cy, double r) {
        double d = Math.sqrt(z * z + (y + 0.5 - cy) * (y + 0.5 - cy));
        if (d < r) {
            return st(d < r - 2 ? "white_glass_panel" : "android_gate_glass_patterned");
        }
        if (d < r + 1) {
            return st("collapsar_reinforced_light_panel");
        }
        if (y == 0) {
            return st("black_reinforced_panel");
        }
        if (y == 1) {
            return st("mixed_panel_slab", "lower", "black", "upper", "white");
        }
        return st(Math.floorMod(y, 6) == 4 ? "mixed_panel_glass_slab" : "white_panel");
    }

    private BlockPos polarBlock(double deg, double r) {
        double a = Math.toRadians(deg);
        return new BlockPos((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
    }

    /** (x, z) から動力室の中心を向く向き。 */
    private static Direction toward(BlockPos p) {
        int x = p.getX(), z = p.getZ();
        if (Math.abs(x) > Math.abs(z)) {
            return x > 0 ? Direction.WEST : Direction.EAST;
        }
        return z > 0 ? Direction.NORTH : Direction.SOUTH;
    }

    // ------------------------------------------------------------------ 筒の建物と廊下

    /** 建物の外側の殻の色分け（y・z・断面の上の方か・肋材か）。 */
    private interface Skin {
        BlockState at(int y, int z, double height, boolean rib, boolean cap);
    }

    /**
     * x0〜x1 に、断面が楕円（横の半径 a・縦の半径 b、中心の高さ yc）の筒の建物を建てる。床は y −1、両端はふさぐ。
     * 肋材は ribEvery ブロックごと。
     */
    private void vault(int x0, int x1, double a, double b, double yc, int ribEvery, Skin skin, BlockState floor) {
        int zr = (int) Math.ceil(a) + 1, top = (int) Math.ceil(yc + b) + 1;
        for (int x = x0; x <= x1; x++) {
            boolean cap = x == x0 || x == x1;
            boolean rib = !cap && Math.floorMod(x - x0, ribEvery) == 0;
            for (int z = -zr; z <= zr; z++) {
                for (int y = -1; y <= top; y++) {
                    double dy = y + 0.5 - yc;
                    boolean inside = (z / a) * (z / a) + (dy / b) * (dy / b) < 1;
                    boolean outer = (z / (a + 1)) * (z / (a + 1)) + (dy / (b + 1)) * (dy / (b + 1)) < 1;
                    if (!outer) {
                        continue;
                    }
                    if (y == -1) {
                        set(x, y, z, inside && !cap ? floor : st("black_reinforced_panel"));
                    } else if (inside && !cap) {
                        set(x, y, z, AIR);
                    } else if (y >= 0) {
                        put(x, y, z, skin.at(y, z, Math.max(0, dy / b), rib, cap));
                    }
                }
            }
        }
    }

    /** ちくわの廊下（x0〜x1）。中は、両側の建物の壁まで掘り抜く。ガラスの輪が並び、天井に配管。 */
    private void tube(int x0, int x1) {
        vault(x0, x1, TUBE_R, TUBE_R, TUBE_Y, 4, (y, z, h, rib, cap) -> {
            if (rib) {
                return st("black_reinforced_panel");
            }
            if (y == 0) {
                return st("collapsar_reinforced_panel");
            }
            return st("white_panel");
        }, st("pristine_ruin_tiles"));
        // 2ブロックごとに、ガラスの輪（肋材の間）
        for (int x = x0 + 2; x < x1; x += 4) {
            for (int z = -6; z <= 6; z++) {
                for (int y = 1; y <= 8; y++) {
                    double dy = y + 0.5 - TUBE_Y;
                    boolean inside = (z / TUBE_R) * (z / TUBE_R) + (dy / TUBE_R) * (dy / TUBE_R) < 1;
                    boolean outer = (z / (TUBE_R + 1)) * (z / (TUBE_R + 1)) + (dy / (TUBE_R + 1)) * (dy / (TUBE_R + 1)) < 1;
                    if (outer && !inside) {
                        put(x, y, z, st(y >= 6 ? "android_gate_glass" : "white_glass_panel"));
                    }
                }
            }
        }
        // 両端の建物の壁（1枚）を掘り抜く（中の空気だけ。床はそのまま）
        for (int x = x0 - 1; x <= x1 + 1; x++) {
            for (int z = -5; z <= 5; z++) {
                for (int y = 0; y <= 7; y++) {
                    double dy = y + 0.5 - TUBE_Y;
                    if ((z / TUBE_R) * (z / TUBE_R) + (dy / TUBE_R) * (dy / TUBE_R) < 1) {
                        set(x, y, z, AIR);
                    }
                }
            }
        }
        for (int x = x0; x <= x1; x++) {
            if (Math.floorMod(x - x0, 4) == 0) {
                set(x, 7, 0, lit(st("facility_light")));                 // 肋材の真上の天井
            }
        }
    }

    // ------------------------------------------------------------------ 西の加工場

    private void workshop() {
        vault(-27 + SHOP, 15 + SHOP, SHOP_A, SHOP_B, 0, 6, (y, z, h, rib, cap) -> {
            if (y == 0) {
                return st("black_reinforced_panel");
            }
            if (cap) {
                return roundWindow(y, z, 7.5, 4.5);
            }
            if (rib) {
                return h > 0.7 ? st("collapsar_reinforced_light_panel") : st("collapsar_reinforced_panel");
            }
            if (Math.abs(z) <= 2) {
                return st("white_glass_panel");                       // 屋根の背のガラス
            }
            if (Math.abs(z) <= 4 && h > 0.8) {
                return st("mixed_glass_slab", "black_on_top", "false");
            }
            if (y == 1) {
                return st("mixed_panel_slab", "lower", "black", "upper", "white");
            }
            if (y == 5) {
                return st("white_light_panel");
            }
            return st("white_panel");
        }, st("lab_tiles"));
        // 床: 機械の下は黒、島は遺構のタイル、機械の前は黄色と黒の線
        for (int x = -26; x <= 14; x++) {
            for (int z : new int[]{-11, -10, 10, 11}) {
                shopSet(x, -1, z, st("black_reinforced_panel"));
            }
            for (int z = -1; z <= 1; z++) {
                shopSet(x, -1, z, st("pristine_ruin_tiles"));
            }
            BlockState stripe = st(Math.floorMod(x, 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete");
            shopSet(x, -1, -8, stripe);
            shopSet(x, -1, 8, stripe);
        }
        for (int i = 0; i < COLUMNS; i++) {
            int x = -24 + 3 * i;
            for (int side : new int[]{-1, 1}) {
                Direction front = side < 0 ? Direction.SOUTH : Direction.NORTH;
                MachineType type = TYPES.get((i * 2 + (side < 0 ? 0 : 1)) % TYPES.size());
                BlockPos p = pos(x + SHOP, 0, 10 * side);
                BlockState machine = SinguloBlocks.MACHINES.get(type).get().defaultBlockState();
                if (machine.hasProperty(AbstractMachineBlock.FACING)) {
                    machine = machine.setValue(AbstractMachineBlock.FACING, front);
                }
                level.setBlockAndUpdate(p, machine);
                machines.add(p);
                if (type.fluidInputs() > 0) {
                    fluidUsers.add(p);
                }
                // 機械の間: 遺構の柱と色つきの灯、サーバーラック
                shopSet(x + 1, 0, 10 * side, st("pristine_ruin_pillar", "axis", "y"));
                shopSet(x + 1, 1, 10 * side, st("pristine_ruin_pillar", "axis", "y"));
                shopSet(x + 1, 2, 10 * side, st(side < 0 ? "ruin_lamp_amber" : "ruin_lamp_verdant"));
                if (x + 2 < 14) {                                     // 東の端は幹線が曲がる所
                    for (int y = 0; y < 2; y++) {
                        shopSet(x + 2, y, 10 * side, lit(st("server_rack", "facing", front.getSerializedName())));
                    }
                }
            }
            if (i >= COLUMNS - 1) {
                continue;                                             // 東の端は、廊下から入る通り道にあける
            }
            // 島: 北の材料・できた物の樽・南の材料
            shopSet(x, 0, -1, st("minecraft:chest", "facing", "north", "type", "single"));
            shopSet(x, 0, 0, st("minecraft:barrel", "facing", "up"));
            shopSet(x, 0, 1, st("minecraft:chest", "facing", "south", "type", "single"));
            shopSet(x, 1, 0, st("desk_monitor", "facing", i % 2 == 0 ? "north" : "south"));
            outs.add(pos(x + SHOP, 0, 0));
            shopSet(x + 1, 0, -1, st("black_reinforced_panel_slab", "type", "bottom"));
            shopSet(x + 1, 0, 1, st("black_reinforced_panel_slab", "type", "bottom"));
            shopSet(x + 1, 0, 0, st(i % 2 == 0 ? "compressed_metal_block_1" : "compressed_block_1"));
            if (i % 3 == 0) {
                shopSet(x + 1, 1, 0, st(i % 2 == 0 ? "compressed_metal_block_2" : "compressed_block_2"));
            }
            // 吊り下げの灯（1列おき。西の端は中二階の上なので吊るさない）
            if (i % 2 == 0 && i > 0) {
                for (int y = 6; y <= 11; y++) {
                    shopSet(x, y, 0, st("minecraft:chain", "axis", "y"));
                }
                shopSet(x, 5, 0, st("glowing_bismuth_crystal"));
            }
        }
        // 中二階（西の端）と階段。手すりはガラスの塀
        for (int x = -26; x <= -23; x++) {
            for (int z = -11; z <= 11; z++) {
                shopSet(x, 4, z, st("black_reinforced_panel_slab", "type", "top"));
            }
        }
        for (int z = -11; z <= 11; z++) {
            if (z != -5 && z != -4) {
                // 手すりは回廊と同じ低いガラスのハーフブロック（目の高さをふさがない）と、見えない柵
                shopSet(-23, 5, z, st("black_reinforced_glass_slab", "type", "bottom"));
                shopSet(-23, 6, z, st("minecraft:barrier"));
            }
        }
        for (int k = 0; k < 4; k++) {
            int x = -19 - k;
            for (int z = -5; z <= -4; z++) {
                for (int y = 0; y < k; y++) {
                    shopSet(x, y, z, st("black_reinforced_glass"));
                }
                shopSet(x, k, z, st("black_reinforced_glass_stairs", "facing", "west"));
            }
        }
        for (int z : new int[]{-8, 8}) {
            for (int y = 5; y <= 7; y++) {
                shopSet(-26, y, z, lit(st("server_rack", "facing", "east")));
            }
        }
        shopSet(-26, 5, -2, st("lab_terminal", "facing", "east"));
        shopSet(-26, 5, 2, st("lab_terminal", "facing", "east"));
        String[] panels = {"annunciator_panel", "dial_panel", "mimic_panel", "dial_panel", "annunciator_panel"};
        for (int k = 0; k < panels.length; k++) {
            shopSet(-26, 7, -6 + 3 * k, st(panels[k], "facing", "east"));
        }
        for (int y = 0; y <= 1; y++) {
            for (int z = -1; z <= 1; z++) {
                shopSet(-26, y, z, st(y == 0 ? "compressed_block_3" : "compressed_metal_block_2"));
            }
        }
    }

    // ------------------------------------------------------------------ 東の大型機械棟

    private void heavyHall() {
        int gap = 4;
        double maxDepth = 0;
        heavyTop = 0;
        int[] lengths = new int[2];
        List<List<Heavy>> rows = List.of(HEAVY_NORTH, HEAVY_SOUTH);
        Map<Heavy, Vec3> sizes = new LinkedHashMap<>();
        for (int r = 0; r < 2; r++) {
            int len = -gap;
            for (Heavy h : rows.get(r)) {
                Vec3 size = TrailerStage.measure(h.kind(), h.size(), r == 0 ? Direction.NORTH : Direction.SOUTH);
                sizes.put(h, size);
                len += (int) size.x + gap;
                maxDepth = Math.max(maxDepth, size.z);
                heavyTop = Math.max(heavyTop, size.y);
            }
            lengths[r] = len;
        }
        int length = Math.max(lengths[0], lengths[1]) + 10;
        heavyX1 = HEAVY_X0 + length;
        double edge = 3 + maxDepth;                                   // 機械の外側の縁（通路の真ん中から）
        double a = edge + 5;
        heavyA = a;
        double b = (heavyTop + 2) / Math.sqrt(1 - (edge / a) * (edge / a)) + 1;
        vault(HEAVY_X0, heavyX1, a, b, 0, 5, (y, z, h, rib, cap) -> {
            if (y == 0) {
                return st("collapsar_reinforced_panel");
            }
            if (cap) {
                return roundWindow(y, z, 9, 6);
            }
            if (rib) {
                return h > 0.75 ? st("black_reinforced_light_panel") : st("black_reinforced_panel");
            }
            if (Math.abs(z) <= 3) {
                return st("black_reinforced_glass");
            }
            if (Math.abs(z) <= 5 && h > 0.8) {
                return st("mixed_collapsar_glass_slab", "collapsar_on_top", "true", "other", "black");
            }
            if (y == 1) {
                return st("mixed_panel_slab", "lower", "collapsar", "upper", "white");
            }
            if (y == 6) {
                return st("collapsar_reinforced_light_panel");
            }
            return st(Math.floorMod(y, 5) == 3 ? "white_glass_panel" : "white_panel");
        }, st("lab_tiles"));
        // 通路の床は白いタイル、縁に黄色と黒
        for (int x = HEAVY_X0 + 1; x < heavyX1; x++) {
            for (int z = -2; z <= 2; z++) {
                set(x, -1, z, Math.abs(z) == 2 ? st(Math.floorMod(x, 2) == 0 ? "minecraft:yellow_concrete" : "minecraft:black_concrete")
                        : st("lab_tiles"));
            }
        }
        // 大型装置を2列に連ねる（制御盤の面を通路へ向ける）
        for (int r = 0; r < 2; r++) {
            int side = r == 0 ? -1 : 1;
            int x = HEAVY_X0 + 5 + (Math.max(lengths[0], lengths[1]) - lengths[r]) / 2;
            for (Heavy h : rows.get(r)) {
                Vec3 size = sizes.get(h);
                int cx = x + (int) size.x / 2;
                int cz = side * (3 + (int) Math.ceil(size.z / 2));
                try {
                    TrailerStage.Built built = s.build(h.kind(), h.size(), side < 0 ? Direction.NORTH : Direction.SOUTH, cx, cz);
                    heavy.add(built);
                    if (level.getBlockEntity(built.controller()) instanceof MachineBlockEntity) {
                        machines.add(built.controller());
                    }
                } catch (RuntimeException ex) {
                    Singulo.LOGGER.warn("Trailer base: could not build {}", h.kind(), ex);
                }
                x += (int) size.x + gap;
            }
        }
        // 天井から吊るした灯
        for (int x = HEAVY_X0 + 1; x < heavyX1; x++) {
            if (Math.floorMod(x - HEAVY_X0, 10) == 5) {
                int ceiling = (int) Math.floor(b - 0.5);
                for (int y = (int) heavyTop + 2; y < ceiling; y++) {
                    set(x, y, 0, st("minecraft:chain", "axis", "y"));
                }
                set(x, (int) heavyTop + 1, 0, st("glowing_bismuth_crystal"));
            }
        }
    }

    /** 大型機械棟のアンドロイド: 通路の箱から、向かい合う2台の大型装置へ運ぶ。 */
    private void heavyWork() {
        List<TrailerStage.Built> north = new ArrayList<>(), south = new ArrayList<>();
        for (TrailerStage.Built b : heavy) {
            (b.center().z < s.origin.getZ() + 0.5 ? north : south).add(b);
        }
        UUID owner = UUID.nameUUIDFromBytes("singulo-trailer".getBytes());
        List<EntityType<? extends RuinAndroid>> types = List.of(SinguloEntities.AXE_ANDROID.get(), SinguloEntities.GUNNER_ANDROID.get(),
                SinguloEntities.SHIFT_ANDROID.get(), SinguloEntities.WHIP_ANDROID.get(), SinguloEntities.BLADE_ANDROID.get(),
                SinguloEntities.SPARK_ANDROID.get(), SinguloEntities.BIT_ANDROID.get(), SinguloEntities.KATANA_ANDROID.get());
        for (int i = 0; i < Math.min(north.size(), south.size()); i++) {
            int nx = (int) Math.floor(north.get(i).center().x) - s.origin.getX();
            int sx = (int) Math.floor(south.get(i).center().x) - s.origin.getX();
            BlockPos s1 = pos(nx, 0, -2), s2 = pos(sx, 0, 2), out = pos(nx + 1, 0, -2);
            set(nx, 0, -2, st("minecraft:chest", "facing", "south", "type", "single"));
            set(sx, 0, 2, st("minecraft:chest", "facing", "north", "type", "single"));
            set(nx + 1, 0, -2, st("minecraft:barrel", "facing", "up"));
            List<ItemStack> goods = List.of(new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.COPPER_INGOT, 64),
                    new ItemStack(Items.QUARTZ, 64), new ItemStack(Items.REDSTONE, 64));
            stock.put(s1, goods);
            stock.put(s2, goods);
            outs.add(out);
            BlockPos station = pos(nx, -2, 0);
            stations.add(station);
            crew.addAll(TrailerCrew.station(level, station, owner, WORK_PROGRAM,
                    List.of(new TrailerCrew.Point("s1", s1), new TrailerCrew.Point("m1", north.get(i).controller()),
                            new TrailerCrew.Point("s2", s2), new TrailerCrew.Point("m2", south.get(i).controller()),
                            new TrailerCrew.Point("out", out)),
                    List.of(types.get((2 * i) % types.size()), types.get((2 * i + 1) % types.size())),
                    List.of(at(nx + 0.5, 0, -0.5), at(sx + 0.5, 0, 1.5)), a -> dress(a, false)));
        }
    }

    // ------------------------------------------------------------------ 加工場のアンドロイド

    private void work() {
        UUID owner = UUID.nameUUIDFromBytes("singulo-trailer".getBytes());
        List<EntityType<? extends RuinAndroid>> types = List.of(SinguloEntities.BLADE_ANDROID.get(), SinguloEntities.WHIP_ANDROID.get(),
                SinguloEntities.AXE_ANDROID.get(), SinguloEntities.BIT_ANDROID.get(), SinguloEntities.GUNNER_ANDROID.get(),
                SinguloEntities.KATANA_ANDROID.get(), SinguloEntities.SPARK_ANDROID.get(), SinguloEntities.SHIFT_ANDROID.get(),
                SinguloEntities.SABER_ANDROID.get());
        for (int i = 0; i < COLUMNS - 1; i++) {
            int x = -24 + 3 * i;
            BlockPos north = pos(x + SHOP, 0, -10), south = pos(x + SHOP, 0, 10);
            BlockPos s1 = pos(x + SHOP, 0, -1), s2 = pos(x + SHOP, 0, 1), out = pos(x + SHOP, 0, 0);
            stock.put(s1, prime(north));
            stock.put(s2, prime(south));
            BlockPos station = pos(x + SHOP, -2, 0);
            stations.add(station);
            List<Vec3> spawns = List.of(shop(x + 0.5 + random.nextInt(3) - 1, 0, -5.5 + random.nextInt(3)),
                    shop(x + 0.5 + random.nextInt(3) - 1, 0, 5.5 + random.nextInt(3) - 1));
            List<EntityType<? extends RuinAndroid>> pair = List.of(types.get((2 * i) % types.size()), types.get((2 * i + 1) % types.size()));
            crew.addAll(TrailerCrew.station(level, station, owner, WORK_PROGRAM,
                    List.of(new TrailerCrew.Point("s1", s1), new TrailerCrew.Point("m1", north), new TrailerCrew.Point("s2", s2),
                            new TrailerCrew.Point("m2", south), new TrailerCrew.Point("out", out)),
                    pair, spawns, a -> dress(a, false)));
        }
        // 東の端の2台は、島がないので材料だけ（止まらないように足し続ける）
        prime(pos(-24 + 3 * (COLUMNS - 1) + SHOP, 0, -10));
        prime(pos(-24 + 3 * (COLUMNS - 1) + SHOP, 0, 10));
    }

    private void galleryCrew() {
        UUID owner = UUID.nameUUIDFromBytes("singulo-trailer".getBytes());
        int g = GALLERY_Y + 1;
        List<TrailerCrew.Point> spots = List.of(
                new TrailerCrew.Point("desk", polarBlock(-135, 18).above(g)), new TrailerCrew.Point("desk2", polarBlock(-45, 18).above(g)),
                new TrailerCrew.Point("coffee", polarBlock(-90, 19).above(g)), new TrailerCrew.Point("rack", polarBlock(-60, 19.5).above(g)),
                new TrailerCrew.Point("rail", polarBlock(-120, 17).above(g)), new TrailerCrew.Point("rail2", polarBlock(-30, 17).above(g)));
        List<TrailerCrew.Point> world = new ArrayList<>();
        for (TrailerCrew.Point p : spots) {
            world.add(new TrailerCrew.Point(p.name(), s.origin.offset(p.pos())));
        }
        List<EntityType<? extends RuinAndroid>> types = List.of(SinguloEntities.SPARK_ANDROID.get(), SinguloEntities.KATANA_ANDROID.get(),
                SinguloEntities.SABER_ANDROID.get(), SinguloEntities.BIT_ANDROID.get());
        for (int k = 0; k < 2; k++) {
            int deg = k == 0 ? -125 : -55;
            BlockPos station = pos(k == 0 ? 5 : 9, 0, 14);                 // 南の整備場（幹線から床の下の線で電力を受ける）
            stations.add(station);
            crew.addAll(TrailerCrew.station(level, station, owner, GALLERY_PROGRAM, world,
                    List.of(types.get(2 * k), types.get(2 * k + 1)),
                    List.of(polar(deg - 4, 18, g), polar(deg + 4, 18, g)), a -> dress(a, true)));
        }
    }

    /** 装飾を着せる（頭・顔・首/背中・腰を、それぞれ確率で。監視回廊の子は手にも物を持つ）。色も少し変える。 */
    private void dress(RuinAndroid a, boolean office) {
        Map<Integer, List<AndroidAccessoryItem>> byPart = new HashMap<>();
        for (var item : BuiltInRegistries.ITEM) {
            if (item instanceof AndroidAccessoryItem acc) {
                byPart.computeIfAbsent(acc.part(), k -> new ArrayList<>()).add(acc);
            }
        }
        int[] parts = {AndroidAccessoryItem.HEAD, AndroidAccessoryItem.FACE, AndroidAccessoryItem.BACK, AndroidAccessoryItem.WAIST,
                AndroidAccessoryItem.HAND};
        double[] chance = {0.65, 0.3, 0.35, 0.45, office ? 0.9 : 0.0};
        for (int k = 0; k < parts.length; k++) {
            List<AndroidAccessoryItem> options = byPart.get(parts[k]);
            if (options == null || options.isEmpty() || random.nextDouble() >= chance[k]) {
                continue;
            }
            ItemStack stack = new ItemStack(options.get(random.nextInt(options.size())));
            if (random.nextBoolean()) {
                float hue = random.nextFloat();
                stack.set(DataComponents.DYED_COLOR, new DyedItemColor(net.minecraft.util.Mth.hsvToRgb(hue, 0.45f, 0.95f) & 0xFFFFFF, false));
            }
            a.inventory().setItem(RuinAndroid.SLOT_DECOR + parts[k], stack);
        }
    }

    // ------------------------------------------------------------------ 機械の材料

    /** 機械に作る物を決め、最初の材料を入れる。返すのは、その機械の材料の箱に入れておく物。 */
    private List<ItemStack> prime(BlockPos p) {
        if (!(level.getBlockEntity(p) instanceof MachineBlockEntity m)) {
            return List.of();
        }
        MachineRecipe r = recipe(m);
        if (r == null) {
            return List.of();
        }
        List<ItemStack> once = once(r);
        m.selectFor(r.result(), once);
        keepFed(m);
        List<ItemStack> chest = new ArrayList<>();
        for (int k = 0; k < 6; k++) {
            for (ItemStack in : once) {
                chest.add(in.copyWithCount(Math.min(in.getMaxStackSize(), in.getCount() * 16)));
            }
        }
        return chest;
    }

    /** 入力の欄が空いてきたら、1つのレシピの材料を足す（アンドロイドが運ぶ分に加えて、止まらないように）。 */
    private void keepFed(MachineBlockEntity m) {
        MachineRecipe r = recipe(m);
        if (r == null) {
            return;
        }
        List<ItemStack> once = once(r);
        for (int i = 0; i < once.size() && i < m.type().inputSlots(); i++) {
            ItemStack have = m.items().getStackInSlot(i);
            if (have.isEmpty() || ItemStack.isSameItemSameComponents(have, once.get(i)) && have.getCount() < once.get(i).getCount() * 4) {
                m.items().setStackInSlot(i, once.get(i).copyWithCount(Math.min(once.get(i).getMaxStackSize(), once.get(i).getCount() * 8)));
            }
        }
        IFluidHandler fluids = m.automationFluids();
        if (fluids != null) {
            for (MachineRecipe.FluidInput f : r.fluidIngredients()) {
                fluids.fill(new FluidStack(f.fluid(), f.amount() * 4), IFluidHandler.FluidAction.EXECUTE);
            }
        }
        int out = m.type().outputSlot();
        for (int i = 0; i < m.type().outputSlots(); i++) {
            ItemStack made = m.items().getStackInSlot(out + i);
            if (made.getCount() >= made.getMaxStackSize() / 2) {
                m.items().setStackInSlot(out + i, ItemStack.EMPTY);
            }
        }
    }

    private final Map<BlockPos, MachineRecipe> chosen = new HashMap<>();

    /** 機械ごとに、材料が物だけで足りるレシピを1つ（液体のいるレシピは、なければ使う）。大型装置は大きさの条件を問わない。 */
    private MachineRecipe recipe(MachineBlockEntity m) {
        return chosen.computeIfAbsent(m.getBlockPos(), k -> {
            MachineRecipe withFluid = null;
            for (RecipeHolder<MachineRecipe> holder : MachineBlockEntity.stationRecipes(level, m.type())) {
                MachineRecipe r = holder.value();
                if (r.mass().isPresent() || (!m.type().isMultiblock() && r.minSize() > 1) || r.ingredients().isEmpty()
                        || r.ingredients().size() > m.type().inputSlots() || r.result().isEmpty() || once(r) == null) {
                    continue;
                }
                if (r.fluidIngredients().isEmpty()) {
                    return r;
                }
                if (withFluid == null) {
                    withFluid = r;
                }
            }
            return withFluid;
        });
    }

    /** レシピ1回分の材料（選べる物のうち最初の物）。選べる物がなければ null。 */
    private static List<ItemStack> once(MachineRecipe r) {
        List<ItemStack> inputs = new ArrayList<>();
        for (MachineRecipe.ItemInput in : r.ingredients()) {
            ItemStack[] options = in.ingredient().getItems();
            if (options.length == 0) {
                return null;
            }
            inputs.add(options[0].copyWithCount(Math.max(1, in.count())));
        }
        return inputs;
    }

    // ------------------------------------------------------------------ 建てる道具

    private static final BlockState AIR = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();

    /** true の間は、x と z を入れ替えて置く（南北に伸びる建物を、東西の建物と同じ道具で建てる。x が南北、z が東西）。 */
    private boolean swap;

    private void swapped(Runnable build) {
        swap = true;
        try {
            build.run();
        } finally {
            swap = false;
        }
    }

    private BlockPos pos(int x, int y, int z) {
        return swap ? s.origin.offset(z, y, x) : s.origin.offset(x, y, z);
    }

    private void set(int x, int y, int z, BlockState state) {
        level.setBlock(pos(x, y, z), state, TrailerStage.QUIET);
    }

    /** まわりに知らせて置く（電線・配管・つながるガラスや塀が、つながった形になる）。 */
    private void link(int x, int y, int z, BlockState state) {
        level.setBlockAndUpdate(pos(x, y, z), state);
    }

    /** つながる形のあるブロック（north などの状態を持つ物）はまわりに知らせて、ほかは静かに置く。 */
    private void put(int x, int y, int z, BlockState state) {
        var def = state.getBlock().getStateDefinition();
        if (def.getProperty("north") != null || def.getProperty("up") != null) {
            link(x, y, z, state);
        } else {
            set(x, y, z, state);
        }
    }

    private void shopSet(int x, int y, int z, BlockState state) {
        set(x + SHOP, y, z, state);
    }

    private void shopLink(int x, int y, int z, BlockState state) {
        link(x + SHOP, y, z, state);
    }

    private final Map<String, BlockState> cache = new HashMap<>();

    /** 名前と状態の組から、ブロックの状態を作る（名前に名前空間がなければ singulo）。 */
    BlockState st(String id, String... properties) {
        String key = properties.length == 0 ? id : id + String.join(",", properties);
        return cache.computeIfAbsent(key, k -> {
            ResourceLocation rl = ResourceLocation.parse(id.contains(":") ? id : Singulo.MODID + ":" + id);
            if (!BuiltInRegistries.BLOCK.containsKey(rl)) {
                Singulo.LOGGER.warn("Trailer base: unknown block {}", rl);
                return AIR;
            }
            Block block = BuiltInRegistries.BLOCK.get(rl);
            BlockState state = block.defaultBlockState();
            for (int i = 0; i + 1 < properties.length; i += 2) {
                state = with(state, properties[i], properties[i + 1]);
            }
            return state;
        });
    }

    /** 灯・電源の入った状態（powered・lit・running があれば true）。 */
    static BlockState lit(BlockState state) {
        for (String name : new String[]{"powered", "lit", "running"}) {
            state = with(state, name, "true");
        }
        return state;
    }

    private static BlockState with(BlockState state, String name, String value) {
        Property<?> p = state.getBlock().getStateDefinition().getProperty(name);
        return p == null ? state : apply(state, p, value);
    }

    private static <T extends Comparable<T>> BlockState apply(BlockState state, Property<T> p, String value) {
        return p.getValue(value).map(v -> state.setValue(p, v)).orElse(state);
    }
}
