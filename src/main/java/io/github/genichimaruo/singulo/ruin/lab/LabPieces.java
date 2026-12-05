package io.github.genichimaruo.singulo.ruin.lab;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloWorldgen;
import io.github.genichimaruo.singulo.ruin.GuardianCoreBlockEntity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.util.FileUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** 地下アンドロイド研究所の部品（{@link LabStructure}）。耐圧殻 → 部屋 → 廊下 → 出入口 → 搬入出の立坑 → 地表の建物 → 主立坑の順に描く。 */
public final class LabPieces {
    private LabPieces() {}

    private static final int SET = 2;

    private static BlockState hull(boolean sealed) {
        return SinguloBlocks.PRESSURE_HULL.get().defaultBlockState().setValue(PressureHullBlock.SEALED, sealed);
    }

    /** 溶接された蓋（封じられている間は壊せない。ボスを倒すとダイヤのツルハシで掘れる）。 */
    private static BlockState weld() {
        return SinguloBlocks.WELDED_HATCH.get().defaultBlockState().setValue(PressureHullBlock.SEALED, true);
    }

    /** 場所ごとに決まった 0〜1 の値（チャンクの境目をまたいでも同じ）。 */
    private static float noise(long seed, int x, int y, int z) {
        long h = seed ^ (x * 73428767L) ^ (y * 912931L) ^ (z * 438289L);
        return RandomSource.create(h).nextFloat();
    }

    private static ListTag boxes(List<BoundingBox> list) {
        ListTag out = new ListTag();
        for (BoundingBox b : list) {
            out.add(new IntArrayTag(LabPower.write(b)));
        }
        return out;
    }

    private static List<BoundingBox> boxes(ListTag in) {
        List<BoundingBox> out = new ArrayList<>();
        for (Tag t : in) {
            BoundingBox box = LabPower.read(((IntArrayTag) t).getAsIntArray());
            if (box != null) out.add(box);
        }
        return out;
    }

    // ------------------------------------------------------------------ 耐圧殻

    /**
     * 部屋と廊下を包む耐圧殻。部屋・廊下の箱から {@link LabStructure#HULL}（2）マス以内で、部屋と廊下の中でない所だけに置く
     * （部屋・廊下の壁と合わせて二重になる）。どの部屋・廊下も外側を厚さ2の殻で囲むので、外から掘って入れる穴はない。
     * 施設の範囲のそれ以外（部屋と部屋の間など）は、もとの地面のまま。ボスを倒すまで封じられている。
     */
    public static class Hull extends StructurePiece {
        private final List<BoundingBox> rooms;

        public Hull(BoundingBox box, List<BoundingBox> rooms) {
            super(SinguloWorldgen.LAB_HULL.get(), 0, box);
            this.rooms = rooms;
        }

        public Hull(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_HULL.get(), tag);
            this.rooms = boxes(tag.getListOrEmpty("rooms"));
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.put("rooms", boxes(rooms));
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            BlockState sealed = hull(true);
            // このチャンクにかかる殻の範囲（部屋・廊下の箱を殻の厚さだけ広げたもの）
            List<BoundingBox> shells = new ArrayList<>();
            for (BoundingBox b : rooms) {
                BoundingBox s = b.inflatedBy(LabStructure.HULL);
                if (s.intersects(chunk)) {
                    shells.add(s);
                }
            }
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = Math.max(chunk.minX(), boundingBox.minX()); x <= Math.min(chunk.maxX(), boundingBox.maxX()); x++) {
                for (int z = Math.max(chunk.minZ(), boundingBox.minZ()); z <= Math.min(chunk.maxZ(), boundingBox.maxZ()); z++) {
                    for (int y = Math.max(chunk.minY(), boundingBox.minY()); y <= Math.min(chunk.maxY(), boundingBox.maxY()); y++) {
                        p.set(x, y, z);
                        if (inAny(shells, p) && !inRoom(p)) {
                            level.setBlock(p, sealed, SET);
                        }
                    }
                }
            }
        }

        private static boolean inAny(List<BoundingBox> boxes, BlockPos p) {
            for (BoundingBox b : boxes) {
                if (b.isInside(p)) {
                    return true;
                }
            }
            return false;
        }

        private boolean inRoom(BlockPos p) {
            for (BoundingBox b : rooms) {
                if (b.isInside(p)) {
                    return true;
                }
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ 部屋

    /** 部屋の型紙を、向きを変えて置く（向きを変えた型紙の角が min に来る）。動力炉の制御盤とボス部屋の封印核には、施設の範囲を書き込む。 */
    public static class Room extends StructurePiece {
        private final String name;
        private final BlockPos pos;
        private final Rotation rotation;
        @javax.annotation.Nullable
        private final BoundingBox facility;
        /** 搬入出の立坑の範囲（ボスを倒すと、ここの溶接も解く）。なければ null。 */
        @org.jspecify.annotations.Nullable
        private final BoundingBox access;

        public Room(StructureTemplateManager templates, String name, BlockPos min, Rotation rotation, BoundingBox facility) {
            this(templates, name, min, rotation, facility, null);
        }

        public Room(StructureTemplateManager templates, String name, BlockPos min, Rotation rotation, BoundingBox facility,
                    @org.jspecify.annotations.Nullable BoundingBox access) {
            super(SinguloWorldgen.LAB_ROOM.get(), 0, place(templates, name, min, rotation));
            this.name = name;
            this.rotation = rotation;
            this.facility = facility;
            this.access = access;
            this.pos = origin(templates, name, min, rotation);
        }

        public Room(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_ROOM.get(), tag);
            this.name = tag.getStringOr("name", "");
            this.pos = new BlockPos(tag.getIntOr("px", 0), tag.getIntOr("py", 0), tag.getIntOr("pz", 0));
            this.rotation = Rotation.values()[tag.getIntOr("rot", 0) & 3];
            this.facility = LabPower.read(tag.getIntArray("facility").orElseGet(() -> new int[0]));
            int[] a = tag.getIntArray("access").orElseGet(() -> new int[0]);
            this.access = a.length == 6 ? LabPower.read(a) : null;
        }

        public static Identifier id(String name) {
            return Singulo.id("lab/" + name);
        }

        private Optional<StructureTemplate> template(StructureTemplateManager templates) {
            if (FileUtil.decomposePath(name).result().isEmpty()) return Optional.empty();
            return templates.get(id(name));
        }

        /** 向きを変えた型紙の角が、区画の角に来る置き場所。 */
        private static BlockPos origin(StructureTemplateManager templates, String name, BlockPos cellMin, Rotation rotation) {
            StructureTemplate t = templates.getOrCreate(id(name));
            BoundingBox b = t.getBoundingBox(new StructurePlaceSettings().setRotation(rotation), BlockPos.ZERO);
            return cellMin.offset(-b.minX(), -b.minY(), -b.minZ());
        }

        private static BoundingBox place(StructureTemplateManager templates, String name, BlockPos min, Rotation r) {
            return templates.getOrCreate(id(name)).getBoundingBox(new StructurePlaceSettings().setRotation(r), origin(templates, name, min, r));
        }

        public boolean isBossAnchor(net.minecraft.server.level.ServerLevel level, BlockPos anchor) {
            return name.equals(LabLayout.BOSS) && singleBossBlock(level, SinguloBlocks.GUARDIAN_CORE.get()).filter(anchor::equals).isPresent();
        }

        public BlockPos bossCache(net.minecraft.server.level.ServerLevel level) {
            return singleBossBlock(level, SinguloBlocks.RUIN_CACHE.get()).orElse(null);
        }

        private java.util.Optional<BlockPos> singleBossBlock(net.minecraft.server.level.ServerLevel level, Block block) {
            return template(level.getStructureManager()).flatMap(template -> {
                var markers = template.filterBlocks(pos, new StructurePlaceSettings().setRotation(rotation), block);
                return markers.size() == 1 ? java.util.Optional.of(markers.getFirst().pos()) : java.util.Optional.empty();
            });
        }
        public String name() {
            return name;
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putString("name", name);
            tag.putInt("px", pos.getX());
            tag.putInt("py", pos.getY());
            tag.putInt("pz", pos.getZ());
            tag.putInt("rot", rotation.ordinal());
            if (facility != null) tag.putIntArray("facility", LabPower.write(facility));
            if (access != null) {
                tag.putIntArray("access", LabPower.write(access));
            }
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            var template = template(level.getLevel().getStructureManager());
            if (template.isEmpty() || !boundingBox.intersects(chunk)) return;
            StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setBoundingBox(chunk)
                    .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK);
            template.get().placeInWorld(level, pos, pos, settings, random, SET);
            if (!name.equals(LabLayout.REACTOR) && !name.equals(LabLayout.BOSS)) {
                return;
            }
            for (BlockPos p : BlockPos.betweenClosed(Math.max(chunk.minX(), boundingBox.minX()), Math.max(chunk.minY(), boundingBox.minY()),
                    Math.max(chunk.minZ(), boundingBox.minZ()), Math.min(chunk.maxX(), boundingBox.maxX()), Math.min(chunk.maxY(), boundingBox.maxY()),
                    Math.min(chunk.maxZ(), boundingBox.maxZ()))) {
                // ボス部屋の溶岩の滝: 型紙で置いただけでは流れ出さないので、流れを始めさせる
                if (p.getY() > boundingBox.minY() + 4 && level.getFluidState(p).isSource()
                        && level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) {
                    level.scheduleTick(p.immutable(), net.minecraft.world.level.material.Fluids.LAVA, 1);
                }
                var be = level.getBlockEntity(p);
                if (be instanceof ReactorConsoleBlockEntity console && facility != null) {
                    console.setFacility(facility);
                } else if (be instanceof GuardianCoreBlockEntity core) {
                    if (facility != null) core.setFacility(facility);
                    core.setAccess(access);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 廊下

    /**
     * 廊下（中は幅3・高さ3）。床はタイル、壁は帯入りのパネル、天井に施設灯（4マスおき）、壁に非常灯（8マスおき、左右交互）。
     * 折れ点ごとの線分を、まず全部の壁を描いてから中をくり抜く（曲がり角もつながる）。両端は部屋の壁（出入口は Doors が開ける）。
     */
    public static class Corridor extends StructurePiece {
        private final List<BlockPos> points;
        private final int floor;

        public Corridor(List<BlockPos> points, int floor) {
            super(SinguloWorldgen.LAB_CORRIDOR.get(), 0, bounds(points, floor));
            this.points = points;
            this.floor = floor;
        }

        public Corridor(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_CORRIDOR.get(), tag);
            this.floor = tag.getIntOr("floor", 0);
            this.points = new ArrayList<>();
            for (Tag t : tag.getListOrEmpty("points")) {
                int[] p = ((IntArrayTag) t).getAsIntArray();
                if (p.length != 3 || p[1] != floor) {
                    points.clear();
                    break;
                }
                BlockPos point = new BlockPos(p[0], p[1], p[2]);
                if (!boundingBox.isInside(point) || (!points.isEmpty() && !validSegment(points.getLast(), point))) {
                    points.clear();
                    break;
                }
                points.add(point);
            }
        }

        private static boolean validSegment(BlockPos a, BlockPos b) {
            long dx = Math.abs((long) a.getX() - b.getX()), dz = Math.abs((long) a.getZ() - b.getZ());
            return (dx == 0) != (dz == 0) && dx + dz <= 2 * LabLayout.REACH;
        }

        private static BoundingBox bounds(List<BlockPos> points, int floor) {
            BoundingBox b = LabLayout.segmentBox(points.get(0), points.get(1), floor);
            for (int i = 1; i + 1 < points.size(); i++) {
                BoundingBox s = LabLayout.segmentBox(points.get(i), points.get(i + 1), floor);
                b = new BoundingBox(Math.min(b.minX(), s.minX()), b.minY(), Math.min(b.minZ(), s.minZ()), Math.max(b.maxX(), s.maxX()),
                        b.maxY(), Math.max(b.maxZ(), s.maxZ()));
            }
            return b;
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putInt("floor", floor);
            ListTag list = new ListTag();
            for (BlockPos p : points) {
                list.add(new IntArrayTag(new int[] {p.getX(), p.getY(), p.getZ()}));
            }
            tag.put("points", list);
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            BlockState tiles = SinguloBlocks.LAB_TILES.get().defaultBlockState();
            BlockState panel = SinguloBlocks.LAB_PANEL.get().defaultBlockState();
            BlockState lined = SinguloBlocks.LAB_PANEL_LINED.get().defaultBlockState();
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState light = SinguloBlocks.FACILITY_LIGHT.get().defaultBlockState();
            BlockState alarm = SinguloBlocks.EMERGENCY_LIGHT.get().defaultBlockState();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int pass = 0; pass < 3; pass++) {
                int step = 0;
                for (int i = 0; i + 1 < points.size(); i++) {
                    BlockPos a = points.get(i), b = points.get(i + 1);
                    Direction along = Direction.getApproximateNearest(Integer.signum(b.getX() - a.getX()), 0, Integer.signum(b.getZ() - a.getZ()));
                    Direction side = along.getClockWise();
                    int len = a.distManhattan(b);
                    for (int t = 0; t <= len; t++, step++) {
                        BlockPos c = a.relative(along, t);
                        for (int l = -2; l <= 2; l++) {
                            for (int dy = 0; dy <= 4; dy++) {
                                p.set(c.getX() + side.getStepX() * l, floor + dy, c.getZ() + side.getStepZ() * l);
                                if (!chunk.isInside(p)) {
                                    continue;
                                }
                                boolean inside = Math.abs(l) <= 1 && dy >= 1 && dy <= 3;
                                if (pass == 0 && !inside) {
                                    level.setBlock(p, dy == 0 ? tiles : dy == 4 ? panel : dy == 1 ? lined : panel, SET);
                                } else if (pass == 1 && inside) {
                                    level.setBlock(p, air, SET);
                                } else if (pass == 2) {
                                    if (dy == 4 && l == 0 && step % 4 == 2) {
                                        level.setBlock(p, light, SET);
                                    } else if (dy == 3 && l == (step / 8 % 2 == 0 ? 2 : -2) && step % 8 == 5 && t > 0 && t < len) {
                                        level.setBlock(p, alarm, SET);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 出入口

    /**
     * 出入口。部屋の壁に幅3・高さ3の口を開け、まわりを構造材の枠にし、上に非常灯を付ける。
     * ボス部屋への口は隔壁でふさぐ（ボス部屋の壁は耐圧殻のまま。壊せる枠や灯を付けない）。
     */
    public static class Doors extends StructurePiece {
        /** 壁1枚ぶん: {x, z, 口の伸びる向き（0: x、1: z）, 隔壁か, ボス部屋の壁か}。 */
        private final List<int[]> walls;
        private final int floor;

        public Doors(List<int[]> walls, int floor) {
            super(SinguloWorldgen.LAB_DOOR.get(), 0, bounds(walls, floor));
            this.walls = walls;
            this.floor = floor;
        }

        public Doors(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_DOOR.get(), tag);
            this.floor = tag.getIntOr("floor", 0);
            this.walls = new ArrayList<>();
            for (Tag t : tag.getListOrEmpty("walls")) {
                if (t instanceof IntArrayTag entry) {
                    int[] wall = entry.getAsIntArray();
                    if (wall.length >= 4 && (wall[2] == 0 || wall[2] == 1)) {
                        walls.add(wall.length == 4 ? java.util.Arrays.copyOf(wall, 5) : wall);
                    }
                }
            }
        }

        private static BoundingBox bounds(List<int[]> walls, int floor) {
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            for (int[] w : walls) {
                minX = Math.min(minX, w[0] - 2);
                maxX = Math.max(maxX, w[0] + 2);
                minZ = Math.min(minZ, w[1] - 2);
                maxZ = Math.max(maxZ, w[1] + 2);
            }
            return new BoundingBox(minX, floor, minZ, maxX, floor + 5, maxZ);
        }

        /** 部屋の並びから、出入口の壁を求める（廊下の両端は1枚ずつ、小部屋の直付けは2枚）。 */
        public static List<int[]> walls(LabLayout layout) {
            List<int[]> out = new ArrayList<>();
            for (LabLayout.Door d : layout.doors) {
                int axis = d.out().getAxis() == Direction.Axis.Z ? 0 : 1;
                out.add(new int[] {d.wall().getX(), d.wall().getZ(), axis, d.bulkhead() ? 1 : 0, d.hullWall() ? 1 : 0});
            }
            return out;
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putInt("floor", floor);
            ListTag list = new ListTag();
            for (int[] w : walls) {
                list.add(new IntArrayTag(w));
            }
            tag.put("walls", list);
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState frame = SinguloBlocks.LAB_FRAME.get().defaultBlockState();
            BlockState light = SinguloBlocks.EMERGENCY_LIGHT.get().defaultBlockState();
            BlockState bulkhead = SinguloBlocks.BULKHEAD.get().defaultBlockState();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int[] w : walls) {
                boolean bulk = w[3] == 1, bossWall = w[4] == 1;
                for (int t = -2; t <= 2; t++) {
                    for (int dy = 1; dy <= 4; dy++) {
                        int x = w[0] + (w[2] == 0 ? t : 0);
                        int z = w[1] + (w[2] == 1 ? t : 0);
                        p.set(x, floor + dy, z);
                        if (!chunk.isInside(p)) {
                            continue;
                        }
                        if (Math.abs(t) <= 1 && dy <= 3) {
                            level.setBlock(p, bulk ? bulkhead : air, SET);
                        } else if (!bossWall) {
                            level.setBlock(p, dy == 4 && t == 0 ? light : frame, SET);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 搬入出の立坑

    /**
     * 搬入出の立坑（内のり3×3、壁は厚さ1）。部屋の天井から地表まで。荒れていない（壁は研究所のパネルで、はしごを掛けられる）。
     * 部屋の天井の3×3と、地表の1段下の3×3は溶接された蓋でふさがれ、その間は空洞。地表の口のまわりは構造材の縁。
     * 耐圧殻の高さでは、壁は封じられた耐圧殻。蓋はボスを倒すと封じが解け、ダイヤのツルハシで掘れる。
     */
    public static class AccessShaft extends StructurePiece {
        /** 部屋の天井から地表までの、いちばん浅い深さ（耐圧殻の厚さを除く）。 */
        public static final int MIN_DEPTH = 6;

        public AccessShaft(BoundingBox box) {
            super(SinguloWorldgen.LAB_ACCESS.get(), 0, box);
        }

        public AccessShaft(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_ACCESS.get(), tag);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState wall = SinguloBlocks.LAB_PANEL.get().defaultBlockState();
            BlockState rim = SinguloBlocks.LAB_FRAME.get().defaultBlockState();
            int cx = boundingBox.getCenter().getX(), cz = boundingBox.getCenter().getZ();
            int top = boundingBox.minY(), mouth = boundingBox.maxY();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = Math.max(cx - 2, chunk.minX()); x <= Math.min(cx + 2, chunk.maxX()); x++) {
                for (int z = Math.max(cz - 2, chunk.minZ()); z <= Math.min(cz + 2, chunk.maxZ()); z++) {
                    int r = Math.max(Math.abs(x - cx), Math.abs(z - cz));
                    for (int y = Math.max(top, chunk.minY()); y <= Math.min(mouth, chunk.maxY()); y++) {
                        p.set(x, y, z);
                        if (!chunk.isInside(p)) {
                            continue;
                        }
                        if (r <= 1) {
                            // 中: 部屋の天井と地表の1段下は溶接された蓋、間は空洞、地表の口は開いている
                            level.setBlock(p, y == top || y == mouth - 1 ? weld() : air, SET);
                        } else if (y > top) {
                            // 壁: 耐圧殻の高さは封じられた耐圧殻、その上は研究所のパネル、地表の口は構造材の縁
                            level.setBlock(p, y <= top + LabStructure.HULL ? hull(true) : y == mouth ? rim : wall, SET);
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ 地表の建物

    /**
     * 地表に残る研究所の入口（白い小さな建物）。主立坑（もとのエレベーターの昇降路）を北側に抱え、南へ
     * エレベーターホール → 入場ゲート（改札の柱）→ 受付（西）と出入口（南）が並ぶ。アンドロイドが手入れしていないので、
     * 窓の割れ・ゲートの柱の欠け・苔・クモの巣が少しだけある。昇降路には、天井からエレベーターの吊り鎖が垂れている。
     * 床は地表の高さ（主立坑の口）。建物の下の地面のくぼみは石で埋める。
     */
    public static class Entrance extends StructurePiece {
        /** 主立坑の中心から見た建物の範囲（x は ±4、z は −4〜+9）と、壁の高さ。 */
        static final int HALF_X = 4, NORTH = -4, SOUTH = 9, WALL_H = 4;
        private final int sx, sz, floorY;
        private final long seed;

        public Entrance(int sx, int sz, int floorY, long seed) {
            super(SinguloWorldgen.LAB_ENTRANCE.get(), 0, new BoundingBox(sx - HALF_X, floorY - 4, sz + NORTH, sx + HALF_X, floorY + WALL_H + 2, sz + SOUTH));
            this.sx = sx;
            this.sz = sz;
            this.floorY = floorY;
            this.seed = seed;
        }

        public Entrance(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_ENTRANCE.get(), tag);
            this.sx = tag.getIntOr("sx", 0);
            this.sz = tag.getIntOr("sz", 0);
            this.floorY = tag.getIntOr("floor", 0);
            this.seed = tag.getLongOr("seed", 0L);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putInt("sx", sx);
            tag.putInt("sz", sz);
            tag.putInt("floor", floorY);
            tag.putLong("seed", seed);
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState panel = SinguloBlocks.LAB_PANEL.get().defaultBlockState();
            BlockState lined = SinguloBlocks.LAB_PANEL_LINED.get().defaultBlockState();
            BlockState tiles = SinguloBlocks.LAB_TILES.get().defaultBlockState();
            BlockState frame = SinguloBlocks.LAB_FRAME.get().defaultBlockState();
            BlockState glass = SinguloBlocks.LAB_GLASS.get().defaultBlockState();
            BlockState light = SinguloBlocks.FACILITY_LIGHT.get().defaultBlockState();
            BlockState monitor = SinguloBlocks.DESK_MONITOR.get().defaultBlockState();
            BlockState chain = Blocks.IRON_CHAIN.defaultBlockState();
            BlockState stone = Blocks.STONE.defaultBlockState();
            int f = floorY, roof = floorY + WALL_H + 1;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = Math.max(sx - HALF_X, chunk.minX()); x <= Math.min(sx + HALF_X, chunk.maxX()); x++) {
                for (int z = Math.max(sz + NORTH, chunk.minZ()); z <= Math.min(sz + SOUTH, chunk.maxZ()); z++) {
                    int dx = x - sx, dz = z - sz;
                    boolean outer = Math.abs(dx) == HALF_X || dz == NORTH || dz == SOUTH;
                    boolean well = Math.abs(dx) <= 3 && dz >= -3 && dz <= 3;       // 昇降路（主立坑）とその壁
                    int wr = Math.max(Math.abs(dx), Math.abs(dz));
                    for (int y = Math.max(chunk.minY(), boundingBox.minY()); y <= Math.min(chunk.maxY(), boundingBox.maxY()); y++) {
                        p.set(x, y, z);
                        if (!chunk.isInside(p)) {
                            continue;
                        }
                        float n = noise(seed, x, y, z);
                        BlockState s = null;
                        if (y < f) {
                            // 基礎: 建物の下のくぼみを石で埋める（昇降路の中は主立坑）
                            if (!(well && wr <= 2) && level.getBlockState(p).canBeReplaced()) {
                                s = stone;
                            }
                        } else if (y == f) {
                            s = well && wr <= 2 ? null : outer || (well && wr == 3) ? panel : tiles;
                        } else if (y < roof) {
                            s = wallOrInside(dx, dz, y - f, n, outer, well, wr, air, panel, lined, frame, glass, light, monitor, chain);
                        } else if (y == roof) {
                            s = n < 0.06F ? lined : panel;                       // 屋根（ところどころ帯入りの継ぎ板）
                        } else if (y == roof + 1 && n < 0.10F && !outer) {
                            s = Blocks.MOSS_CARPET.defaultBlockState();          // 屋根に少し苔
                        }
                        if (s != null) {
                            level.setBlock(p, s, SET);
                        }
                    }
                }
            }
        }

        /** 壁の高さ（h = 床から 1〜4）での、外壁・昇降路の壁・中のもの。 */
        private static BlockState wallOrInside(int dx, int dz, int h, float n, boolean outer, boolean well, int wr, BlockState air,
                                               BlockState panel, BlockState lined, BlockState frame, BlockState glass, BlockState light,
                                               BlockState monitor, BlockState chain) {
            if (outer) {
                if (dz == SOUTH && Math.abs(dx) <= 1 && h <= 3) {
                    return air;                                                  // 出入口
                }
                boolean window = h >= 2 && h <= 3 && (Math.abs(dx) == HALF_X && dz >= 5 && dz <= 7
                        || dz == SOUTH && Math.abs(dx) == 3);
                if (window) {
                    return n < 0.22F ? air : glass;                              // 窓（ところどころ割れている）
                }
                return h == 1 ? lined : panel;                                   // 外壁（腰の高さに帯）
            }
            if (well && wr == 3) {
                // 昇降路の壁。南（ホールの側）にエレベーターの扉の枠
                if (dz == 3 && Math.abs(dx) <= 1) {
                    return h <= 3 ? air : frame;
                }
                if (dz == 3 && Math.abs(dx) == 2) {
                    return frame;
                }
                return panel;
            }
            if (well) {
                // 昇降路の中: 天井からエレベーターの吊り鎖
                return dx == 0 && dz == 0 && h >= 2 ? chain : air;
            }
            if (h == 1 && dz == 6 && (dx == -3 || dx == -1 || dx == 1 || dx == 3)) {
                return dx == 3 && n < 0.5F ? air : frame;                       // 入場ゲートの柱（1本欠けていることも）
            }
            if (dx <= -2 && dz >= 7 && dz <= 8) {
                if (h == 1) {
                    return lined;                                                // 受付のカウンター
                }
                if (h == 2 && dx == -3 && dz == 7) {
                    return monitor;                                              // カウンターのモニター
                }
            }
            if (h == WALL_H && dx == 0 && dz == 6) {
                return light;                                                    // 天井の施設灯（消えている）
            }
            if (h == WALL_H && (Math.abs(dx) == 3) && (dz == 4 || dz == 8) && n < 0.45F) {
                return Blocks.COBWEB.defaultBlockState();                        // 隅のクモの巣
            }
            if (h == 1 && dz >= 7 && n < 0.10F) {
                return Blocks.MOSS_CARPET.defaultBlockState();                   // 出入口の近くの苔
            }
            return air;
        }
    }

    // ------------------------------------------------------------------ 主立坑

    /**
     * 崩れた主立坑（もとはエレベーターの昇降路）。エントランスの天井から地表まで、5×5 の縦穴。壁は耐圧殻（施設の殻の高さでは
     * 封じられたまま）と、崩れた構造材・岩。南の壁に、ところどころ途切れたはしご（登りきると、地表の建物のエレベーターの扉からホールへ出る）。
     * エントランスの床には瓦礫の山と、天井まで届く足場（はしごの下）。地表の口は、地表の建物（{@link Entrance}）が覆う。
     */
    public static class Shaft extends StructurePiece {
        private final int sx, sz, floor, surface;
        private final long seed;

        public Shaft(int sx, int sz, int floor, int surface, long seed) {
            super(SinguloWorldgen.LAB_SHAFT.get(), 0, new BoundingBox(sx - 4, floor + 1, sz - 4, sx + 4, surface + 3, sz + 4));
            this.sx = sx;
            this.sz = sz;
            this.floor = floor;
            this.surface = surface;
            this.seed = seed;
        }

        public Shaft(StructurePieceSerializationContext context, CompoundTag tag) {
            super(SinguloWorldgen.LAB_SHAFT.get(), tag);
            this.sx = tag.getIntOr("sx", 0);
            this.sz = tag.getIntOr("sz", 0);
            this.floor = tag.getIntOr("floor", 0);
            this.surface = tag.getIntOr("surface", 0);
            this.seed = tag.getLongOr("seed", 0L);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putInt("sx", sx);
            tag.putInt("sz", sz);
            tag.putInt("floor", floor);
            tag.putInt("surface", surface);
            tag.putLong("seed", seed);
        }

        /** 場所ごとに決まった 0〜1 の値（チャンクの境目をまたいでも同じ）。 */
        private float noise(int x, int y, int z) {
            long h = seed ^ (x * 73428767L) ^ (y * 912931L) ^ (z * 438289L);
            return RandomSource.create(h).nextFloat();
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                                BoundingBox chunk, ChunkPos chunkPos, BlockPos pivot) {
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
            BlockState scaffold = Blocks.SCAFFOLDING.defaultBlockState();
            BlockState frame = SinguloBlocks.LAB_FRAME.get().defaultBlockState();
            BlockState[] rubble = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
                    SinguloBlocks.LAB_PANEL.get().defaultBlockState(), frame};
            BlockState[] lining = {hull(false), hull(false), frame, Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState()};
            int ceiling = floor + LabStructure.ENTRANCE_H - 1;
            int hullTop = floor + LabStructure.HULL_TOP;
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int x = Math.max(sx - 4, chunk.minX()); x <= Math.min(sx + 4, chunk.maxX()); x++) {
                for (int z = Math.max(sz - 4, chunk.minZ()); z <= Math.min(sz + 4, chunk.maxZ()); z++) {
                    int dx = x - sx, dz = z - sz;
                    int r = Math.max(Math.abs(dx), Math.abs(dz));
                    boolean ladderColumn = dx == 0 && dz == 2;
                    for (int y = Math.max(floor + 1, chunk.minY()); y <= Math.min(surface + 3, chunk.maxY()); y++) {
                        p.set(x, y, z);
                        if (!chunk.isInside(p)) {
                            continue;
                        }
                        float n = noise(x, y, z);
                        if (y < ceiling) {
                            // エントランスの中: 瓦礫の山と、はしごの下の足場
                            if (r > 2) {
                                continue;
                            }
                            if (ladderColumn) {
                                level.setBlock(p, scaffold, SET);
                            } else if (y == floor + 1 && n < 0.55F || y == floor + 2 && n < 0.18F && r <= 1) {
                                level.setBlock(p, rubble[(int) (n * 97) % rubble.length], SET);
                            }
                            continue;
                        }
                        if (r <= 2) {
                            if (y > surface) {
                                continue;                                       // 地表より上は、地表の建物のエレベーターの昇降路
                            }
                            if (ladderColumn) {
                                boolean gap = y > ceiling + 3 && y < surface - 3 && n < 0.07F;
                                level.setBlock(p, y == ceiling ? scaffold : gap ? air : ladder, SET);
                            } else if (r == 2 && y > ceiling + 2 && y < surface - 2 && n < 0.04F && Math.abs(dx) + Math.abs(dz) > 2
                                    && !(dz == 2 && Math.abs(dx) <= 1)) {
                                level.setBlock(p, rubble[0], SET);              // 壁から突き出た崩れた岩
                            } else {
                                level.setBlock(p, air, SET);
                            }
                        } else if (r == 3 && y <= surface) {
                            // 立坑の壁（施設の殻の高さは封じられた耐圧殻、上は崩れた内張り）
                            boolean anchor = dx == 0 && dz == 3;
                            level.setBlock(p, y <= hullTop ? hull(true) : anchor ? hull(false) : lining[(int) (n * 131) % lining.length], SET);
                        }
                    }
                }
            }
        }
    }
}
