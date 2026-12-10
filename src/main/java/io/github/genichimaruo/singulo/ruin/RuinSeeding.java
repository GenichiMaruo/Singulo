package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.Singulo;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

/**
 * 施設転写機（0.27.0）が、古い版で作られたチャンクのために生まれなかった遺構を、今の版の配置で本来の場所に一度だけ生む。
 * <ul>
 *   <li>候補: 今の版の {@code structure_set}（ランダムな散らばり）で、その遺構の始まりのチャンクになる所。配置の決まり（頻度・避ける範囲）と、
 *       {@link Structure#generate} が有効な始まりを返す（バイオーム・{@link AvoidingStructure} の避ける相手・高さ）ことを確かめる。</li>
 *   <li>生まれなかった所: 始まりのチャンクがすでに作られていて（構造物の始まりを決める段階を過ぎている）、その遺構の始まりを持たない。
 *       まだ作られていないチャンクは、ふつうに生まれるので対象にしない。</li>
 *   <li>目印: 探索コンパスと同じ所（前室のある遺構は入口の真上、地下アンドロイド研究所は主立坑、ほかは全体の中心）。
 *       このまわり {@link #REACH} ブロック（水平）のブロックに使う。</li>
 *   <li>生むと: 範囲のチャンクごとに置き、始まりのチャンクに始まりを、範囲のチャンクに参照を登録する（探索コンパス・{@code /locate}・
 *       遺構の守りの判定がふつうの遺構と同じに扱う）。生んだ所はこの記録（{@code singulo_ruin_seeding}）に残り、二度と使えない。</li>
 * </ul>
 * 後から地中に置くので、生成のときの「まわりを石で包む」地形の合わせ（encapsulate）は働かない。
 */
public final class RuinSeeding extends SavedData {
    /** 対象の遺構と、その段階（この段階以上の転写機で生める）。並びは画面で選ぶ順。 */
    public static final Map<String, Integer> TIERS = new LinkedHashMap<>();
    static {
        TIERS.put("research_building", 2);
        TIERS.put("culture_facility", 3);
        TIERS.put("android_lab", 3);
        TIERS.put("final_lab", 4);
        TIERS.put("hangar", 4);
        TIERS.put("sunken_reactor", 5);
    }
    /** 目印から使えるブロックまでの水平の距離。 */
    public static final int REACH = 4;
    /** 探す範囲（チャンク）。探索コンパスと同じ。 */
    public static final int SEARCH_CHUNKS = 64;
    private static final long MAX_VOLUME = 8_000_000L;

    /** 生んだ所（遺構の ID → 始まりのチャンク）。 */
    private final Map<String, LongOpenHashSet> used = new HashMap<>();

    public static RuinSeeding get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(RuinSeeding::new, RuinSeeding::load, null), "singulo_ruin_seeding");
    }

    static RuinSeeding load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new RuinSeeding();
        var sites = tag.getCompound("used");
        for (String ruin : sites.getAllKeys()) {
            var set = new LongOpenHashSet();
            for (long l : sites.getLongArray(ruin)) set.add(l);
            data.used.put(ruin, set);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var sites = new CompoundTag();
        used.forEach((ruin, set) -> sites.putLongArray(ruin, set.toLongArray()));
        tag.put("used", sites);
        return tag;
    }

    /** その所でもう生んだか。 */
    public boolean used(String ruin, ChunkPos start) {
        var set = used.get(ruin);
        return set != null && set.contains(start.toLong());
    }

    /** 記録を消す（GameTest の世界は走るたびに残るので、テストが自分の所を戻すため）。 */
    void forget(String ruin, ChunkPos start) {
        var set = used.get(ruin);
        if (set != null && set.remove(start.toLong())) setDirty();
    }

    /** 生んだ所として記録する。もう記録されていれば false。 */
    boolean markUsed(String ruin, ChunkPos start) {
        boolean added = used.computeIfAbsent(ruin, k -> new LongOpenHashSet()).add(start.toLong());
        if (added) setDirty();
        return added;
    }

    /** 本来の遺構の所。start は今の版の配置で計算した始まり（まだ置いていない）、marker は目印。 */
    public record Site(String ruin, Structure structure, StructureStart start, BlockPos marker) {
        public ChunkPos chunk() {
            return start.getChunkPos();
        }

        public BoundingBox bounds() {
            return start.getBoundingBox();
        }

        public AABB area() {
            var b = bounds();
            return AABB.encapsulatingFullBlocks(new BlockPos(b.minX(), b.minY(), b.minZ()), new BlockPos(b.maxX(), b.maxY(), b.maxZ()));
        }
    }

    @Nullable
    private static Structure structure(ServerLevel level, String ruin) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(Singulo.id(ruin));
    }

    @Nullable
    private static StructureSet set(ServerLevel level, String ruin) {
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).get(Singulo.id(ruin));
    }

    /** from のまわり radius チャンクの、配置の決まりを満たす始まりのチャンクの候補（近い順）。 */
    static List<ChunkPos> candidates(ServerLevel level, String ruin, BlockPos from, int radius) {
        StructureSet set = set(level, ruin);
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement spread)) return List.of();
        var state = level.getChunkSource().getGeneratorState();
        long seed = state.getLevelSeed();
        int spacing = spread.spacing();
        ChunkPos center = new ChunkPos(from);
        List<ChunkPos> out = new ArrayList<>();
        int rx0 = Math.floorDiv(center.x - radius, spacing), rx1 = Math.floorDiv(center.x + radius, spacing);
        int rz0 = Math.floorDiv(center.z - radius, spacing), rz1 = Math.floorDiv(center.z + radius, spacing);
        for (int rx = rx0; rx <= rx1; rx++) {
            for (int rz = rz0; rz <= rz1; rz++) {
                ChunkPos c = spread.getPotentialStructureChunk(seed, rx * spacing, rz * spacing);
                if (Math.abs(c.x - center.x) > radius || Math.abs(c.z - center.z) > radius) continue;
                if (!spread.isStructureChunk(state, c.x, c.z)) continue;
                out.add(c);
            }
        }
        out.sort(Comparator.comparingLong(c -> {
            long dx = c.x - center.x, dz = c.z - center.z;
            return dx * dx + dz * dz;
        }));
        return out;
    }

    /** 今の版の配置で、その始まりのチャンクに生まれるはずの遺構（生まれないなら null）。ブロックは置かない。 */
    @Nullable
    public static Site compute(ServerLevel level, String ruin, ChunkPos chunk) {
        Structure structure = structure(level, ruin);
        if (structure == null) return null;
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        StructureStart start = structure.generate(level.registryAccess(), generator, generator.getBiomeSource(), source.randomState(),
                level.getStructureManager(), source.getGeneratorState().getLevelSeed(), chunk, 0, level, structure.biomes()::contains);
        if (!start.isValid()) return null;
        return new Site(ruin, structure, start, marker(level, ruin, start));
    }

    /** 目印（探索コンパスと同じ所。高さは読み込まれていれば地表、なければ始まりの高さ）。 */
    static BlockPos marker(ServerLevel level, String ruin, StructureStart start) {
        BlockPos at;
        BoundingBox b = start.getBoundingBox();
        if (ruin.equals("android_lab")) {
            ChunkPos c = start.getChunkPos();
            at = new BlockPos(c.getMiddleBlockX(), b.maxY(), c.getMiddleBlockZ());
        } else if (!start.getPieces().isEmpty() && start.getPieces().getFirst() instanceof PoolElementStructurePiece piece) {
            BlockPos center = b.getCenter();
            at = io.github.genichimaruo.singulo.item.ExplorerCompassItem.entranceOf(level, piece, center, ruin).orElse(center);
        } else {
            at = b.getCenter();
        }
        if (level.isLoaded(at)) {
            return new BlockPos(at.getX(), level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()), at.getZ());
        }
        return at;
    }

    /** 作られたチャンクの保存（NBT）が、その遺構の始まりを持たずに始まりを決める段階を過ぎているか。 */
    public static boolean lacksStart(@Nullable CompoundTag chunk, ResourceLocation structureId) {
        if (chunk == null || !chunk.contains("Status", Tag.TAG_STRING)) return false;
        ChunkStatus status = ChunkStatus.byName(chunk.getString("Status"));
        if (!status.isOrAfter(ChunkStatus.STRUCTURE_STARTS)) return false;
        return !chunk.getCompound("structures").getCompound("starts").contains(structureId.toString());
    }

    /** 読み込まれているチャンクで、始まりを持たない（作られて始まりを決めたあと）か。 */
    static boolean lacksStartLoaded(ServerLevel level, Site site) {
        var chunk = level.getChunkSource().getChunkNow(site.chunk().x, site.chunk().z);
        return chunk != null && chunk.getStartForStructure(site.structure()) == null;
    }

    /**
     * from のまわりで、生まれなかった遺構のうち一番近いもの。保存を読むのは別のスレッドで、結果はサーバーのスレッドで返す。
     * 読み込まれているチャンクはそのまま見る。まだ作られていないチャンク・もう生んだ所・ふつうに生まれている所は除く。
     */
    public static CompletableFuture<Optional<Site>> findMissing(ServerLevel level, String ruin, BlockPos from) {
        var data = get(level);
        ResourceLocation id = Singulo.id(ruin);
        List<Site> sites = new ArrayList<>();
        for (ChunkPos c : candidates(level, ruin, from, SEARCH_CHUNKS)) {
            if (data.used(ruin, c)) continue;
            Site s = compute(level, ruin, c);
            if (s != null) sites.add(s);
        }
        List<CompletableFuture<Boolean>> checks = new ArrayList<>();
        for (Site s : sites) {
            var loaded = level.getChunkSource().getChunkNow(s.chunk().x, s.chunk().z);
            if (loaded != null) {
                checks.add(CompletableFuture.completedFuture(loaded.getStartForStructure(s.structure()) == null));
            } else {
                checks.add(level.getChunkSource().chunkMap.read(s.chunk())
                        .thenApply(tag -> lacksStart(tag.orElse(null), id))
                        .exceptionally(e -> false));
            }
        }
        return CompletableFuture.allOf(checks.toArray(CompletableFuture[]::new)).thenApplyAsync(v -> {
            for (int i = 0; i < sites.size(); i++) {
                if (checks.get(i).join() && !get(level).used(ruin, sites.get(i).chunk())) return Optional.of(sites.get(i));
            }
            return Optional.<Site>empty();
        }, level.getServer());
    }

    /** 使ったブロックの近くの目印の、生まれなかった遺構（なければ null）。始まりのチャンクは読み込まれていなければならない。 */
    @Nullable
    public static Site siteAt(ServerLevel level, String ruin, BlockPos clicked) {
        for (ChunkPos c : candidates(level, ruin, clicked, 12)) {
            if (get(level).used(ruin, c)) continue;
            Site s = compute(level, ruin, c);
            if (s == null) continue;
            long dx = s.marker().getX() - clicked.getX(), dz = s.marker().getZ() - clicked.getZ();
            if (dx * dx + dz * dz <= (long) REACH * REACH && lacksStartLoaded(level, s)) return s;
        }
        return null;
    }

    /** 範囲が置ける大きさ・高さ・世界の境界の中で、範囲のチャンクがすべて読み込まれているか。 */
    public static boolean ready(ServerLevel level, Site site) {
        var b = site.bounds();
        if ((long) b.getXSpan() * b.getYSpan() * b.getZSpan() > MAX_VOLUME
                || b.minY() < level.getMinBuildHeight() || b.maxY() >= level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(new BlockPos(b.minX(), b.minY(), b.minZ()))
                || !level.getWorldBorder().isWithinBounds(new BlockPos(b.maxX(), b.maxY(), b.maxZ()))) return false;
        for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) {
            for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) {
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
            }
        }
        return level.getChunkSource().getChunkNow(site.chunk().x, site.chunk().z) != null;
    }

    /** 範囲を見本にした点（水平 8 ブロックごと、下・まん中・上の高さ）。守りを確かめるのに使う。 */
    public static List<BlockPos> samplePoints(BoundingBox b) {
        List<BlockPos> out = new ArrayList<>();
        int[] ys = {b.minY(), (b.minY() + b.maxY()) / 2, b.maxY()};
        for (int x = b.minX(); ; x = Math.min(b.maxX(), x + 8)) {
            for (int z = b.minZ(); ; z = Math.min(b.maxZ(), z + 8)) {
                for (int y : ys) out.add(new BlockPos(x, y, z));
                if (z == b.maxZ()) break;
            }
            if (x == b.maxX()) break;
        }
        return out;
    }

    /**
     * 遺構を生む。先に記録してから置く（途中で失敗しても、同じ所でやり直さない）。置いたら始まりと参照を登録する。
     * 範囲が読み込まれていない・もう記録されている・始まりがあるときは何もせず false。
     */
    public static boolean place(ServerLevel level, Site site) {
        if (!ready(level, site) || !lacksStartLoaded(level, site)) return false;
        if (!get(level).markUsed(site.ruin(), site.chunk())) return false;
        var b = site.bounds();
        var generator = level.getChunkSource().getGenerator();
        long seed = level.getSeed();
        try {
            for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) {
                for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) {
                    ChunkPos cp = new ChunkPos(x, z);
                    var random = new WorldgenRandom(new LegacyRandomSource(0L));
                    random.setDecorationSeed(seed, cp.getMinBlockX(), cp.getMinBlockZ());
                    var clip = new BoundingBox(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                            cp.getMaxBlockX(), level.getMaxBuildHeight() - 1, cp.getMaxBlockZ());
                    site.start().placeInChunk(level, level.structureManager(), generator, random, clip, cp);
                }
            }
        } catch (RuntimeException failure) {
            Singulo.LOGGER.error("Partial ruin seeding of {} at {}; one-time reservation retained", site.ruin(), site.chunk(), failure);
            register(level, site);
            return false;
        }
        register(level, site);
        return true;
    }

    /** 始まりのチャンクに始まりを、範囲のチャンクに参照を登録し、構造物の有無の写し（StructureCheck）にも知らせる。 */
    static void register(ServerLevel level, Site site) {
        var start = site.start();
        var origin = level.getChunkSource().getChunkNow(site.chunk().x, site.chunk().z);
        if (origin == null) return;
        origin.setStartForStructure(site.structure(), start);
        origin.setUnsaved(true);
        var b = site.bounds();
        for (int x = b.minX() >> 4; x <= b.maxX() >> 4; x++) {
            for (int z = b.minZ() >> 4; z <= b.maxZ() >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.addReferenceForStructure(site.structure(), site.chunk().toLong());
                chunk.setUnsaved(true);
            }
        }
        level.structureManager().addReference(start);
    }

    /** 範囲の大きさ（ブロック）。知らせに出す。 */
    public static Vec3i size(Site site) {
        var b = site.bounds();
        return new Vec3i(b.getXSpan(), b.getYSpan(), b.getZSpan());
    }
}
