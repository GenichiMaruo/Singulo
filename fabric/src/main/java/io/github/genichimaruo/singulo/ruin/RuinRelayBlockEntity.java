package io.github.genichimaruo.singulo.ruin;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 遺構の中継器（最終実験施設・沈んだ炉心区画の前室）。施設の中継器をすべて起動すると、ボス部屋の前の隔壁
 * （{@link io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock}）が開く。起動した中継器は戻らないので、攻略後はボス部屋へ直行できる。
 * <p>
 * 種類（構造物の NBT の mode）:
 * <ul>
 *   <li>plain: 近くに遺構の守り手（警備ドローン・遺構のアンドロイド）が残っていなければ、触れると起動する</li>
 *   <li>guarded: 挑戦者が近づくと中ボス（guardian: containment_hauler / hull_repairer）が中継器の上に現れる。倒すと起動できる</li>
 *   <li>extract: 上の渦の穴へ落とした物を呑み込み、重さに応じたエネルギーをためる。{@value #EXTRACT_GOAL} たまると自分で起動する</li>
 *   <li>drain: 起動すると、つながった水（浸水した冷却系統）を抜く</li>
 * </ul>
 */
public class RuinRelayBlockEntity extends BlockEntity {
    public static final String PLAIN = "plain", GUARDED = "guarded", EXTRACT = "extract", DRAIN = "drain";
    /** 抽出の中継器が起動するのに要るエネルギー（ブロック1個 = 4、ほかのアイテム1個 = 1、落とした敵 = 最大体力×2）。 */
    public static final int EXTRACT_GOAL = 512;
    /** 起動を妨げる守り手を探す距離。 */
    public static final double HOSTILE_RADIUS = 10;
    /** 中ボスを起こす距離と、中ボスがいなくなったと見なすまでの確かめ（1秒ごと）の回数。 */
    public static final double WAKE_RADIUS = 11;
    static final int LOST_CHECKS = 30;
    /** 渦の穴の広さ（中継器の上、高さ {@value #PIT_HEIGHT}、中心から {@value #PIT_RADIUS} ブロック）。 */
    public static final double PIT_RADIUS = 2.5, PIT_HEIGHT = 9;
    /** 抜く水の上限（ブロック）。 */
    static final int DRAIN_LIMIT = 24_000;
    /** 構造物の外（テストや、コマンドで建てたとき）に、同じ施設と見なす広さ。 */
    static final int FALLBACK_RADIUS = 64;
    static final List<ResourceKey<Structure>> FACILITIES = List.of(
            ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id("final_lab")),
            ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id("sunken_reactor")),
            ResourceKey.create(Registries.STRUCTURE, SinguloFabric.id("hangar")));

    public static RuinRelayBlock RELAY;
    public static BulkheadBlock BULKHEAD;
    static BlockEntityType<RuinRelayBlockEntity> TYPE;

    public static void register(List<net.minecraft.world.item.Item> creativeItems) {
        var id = SinguloFabric.id("ruin_relay");
        RELAY = Registry.register(BuiltInRegistries.BLOCK, id, new RuinRelayBlock(unbreakable()
                .lightLevel(s -> s.getValue(RuinRelayBlock.ACTIVE) ? 13 : 5)));
        BULKHEAD = Registry.register(BuiltInRegistries.BLOCK, SinguloFabric.id("bulkhead"),
                new BulkheadBlock(unbreakable().pushReaction(PushReaction.BLOCK)));
        TYPE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(RuinRelayBlockEntity::new, RELAY).build());
        registerItem("ruin_relay", RELAY, creativeItems);
        registerItem("bulkhead", BULKHEAD, creativeItems);
    }

    private static void registerItem(String name, Block block, List<net.minecraft.world.item.Item> creativeItems) {
        var item = Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id(name),
                new net.minecraft.world.item.BlockItem(block, new net.minecraft.world.item.Item.Properties()) {
                    @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                            List<net.minecraft.network.chat.Component> tooltip, net.minecraft.world.item.TooltipFlag flag) {
                        super.appendHoverText(stack, context, tooltip, flag);
                        io.github.genichimaruo.singulo.item.SinguloItem.addStageLine(tooltip, 1);
                    }
                });
        creativeItems.add(item);
    }

    private static BlockBehaviour.Properties unbreakable() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.SAND).strength(-1.0F, 3_600_000.0F)
                .noLootTable().sound(SoundType.STONE).noOcclusion();
    }

    private String mode = PLAIN;
    private String guardian = "";
    private boolean active;
    private boolean guardDefeated;
    @Nullable
    private UUID guardId;
    @Nullable private UUID relayIdentity;
    private int lostChecks;
    private int charge;
    /** 隔壁を開け終えたか（起動済みの中継器が、開け直しをやめる）。 */
    private boolean bulkheadsOpen;
    private boolean draining;
    private final List<BlockPos> stationOffsets = new ArrayList<>();
    @Nullable private BlockPos doorOffset;

    private BlockPos wiredPosition(BlockPos offset) {
        var state = getBlockState();
        Direction forward = state.getValue(RuinRelayBlock.FORWARD);
        Direction right = state.getValue(RuinRelayBlock.MIRRORED) ? forward.getClockWise() : forward.getCounterClockWise();
        return worldPosition.relative(right, offset.getX()).relative(forward, offset.getZ()).above(offset.getY());
    }

    public RuinRelayBlockEntity(BlockPos pos, BlockState state) {
        super(TYPE, pos, state);
    }

    public String mode() {
        return mode;
    }

    public boolean active() {
        return active;
    }

    public int charge() {
        return charge;
    }

    public boolean guardDefeated() {
        return guardDefeated;
    }

    @Nullable
    public UUID guardId() {
        return guardId;
    }

    /** テストや /singulo ruin 以外で置いたときの設定。 */
    public void configure(String mode, String guardian) {
        this.mode = mode;
        this.guardian = guardian == null ? "" : guardian;
        setChanged();
    }

    // ------------------------------------------------------------------ 触れる

    public void use(ServerLevel level, Player player) {
        int[] count = count(level);
        if (active) {
            if (count[0] == count[1] && !bulkheadsOpen) openBulkheads(level);
            player.displayClientMessage(Component.translatable("gui.singulo.relay.already", count[0], count[1]), true);
            return;
        }
        if (EXTRACT.equals(mode)) {
            player.displayClientMessage(Component.translatable("gui.singulo.relay.extract", charge, EXTRACT_GOAL), true);
            return;
        }
        if (GUARDED.equals(mode) && !guardDefeated) {
            if (player instanceof ServerPlayer entrant) summonRepairer(level, entrant);
            player.displayClientMessage(Component.translatable("gui.singulo.relay.boss"), true);
            return;
        }
        // An unported guardian or unknown mode cannot be bypassed by old/foreign NBT.
        if (!PLAIN.equals(mode) && !DRAIN.equals(mode) && !hasRepairer()) return;
        if (hostilesNear(level)) {
            player.displayClientMessage(Component.translatable("gui.singulo.relay.guarded"), true);
            return;
        }
        activate(level);
    }

    /** 近くに、まだ動いている遺構の守り手（警備ドローン・遺構のアンドロイド・中ボス）がいるか。 */
    public boolean hostilesNear(ServerLevel level) {
        return !level.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(HOSTILE_RADIUS),
                e -> e.isAlive() && RuinGuards.isGuard(e)).isEmpty();
    }

    /** 起動する。水を抜く中継器は水を抜き、施設の中継器がそろえば隔壁を開く。 */
    private void activate(ServerLevel level) {
        if (active || !PLAIN.equals(mode) && !EXTRACT.equals(mode) && !DRAIN.equals(mode)
                && !(hasRepairer() && guardDefeated)) {
            return;
        }
        active = true;
        setChanged();
        BlockState state = getBlockState();
        if (state.hasProperty(RuinRelayBlock.ACTIVE)) {
            level.setBlock(worldPosition, state.setValue(RuinRelayBlock.ACTIVE, true), Block.UPDATE_ALL);
        }
        Vec3 c = Vec3.atCenterOf(worldPosition);
        level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 0.6, c.z, 30, 0.3, 0.6, 0.3, 0.08);
        level.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.4F, 1.2F);
        if (DRAIN.equals(mode) && drainStep(level) > 0) {
            draining = true;                         // 残りは上の段から少しずつ抜ける（serverTick）
            level.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 2.0F, 0.6F);
            tell(level, Component.translatable("gui.singulo.relay.drained"));
        }
        int[] count = count(level);
        tell(level, Component.translatable("gui.singulo.relay.activated", count[0], count[1]));
        if (count[0] >= count[1]) {
            if (openBulkheads(level) > 0) {
                tell(level, Component.translatable("gui.singulo.relay.open"));
            }
        }
    }

    private void tell(ServerLevel level, Component message) {
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(48))) {
            p.displayClientMessage(message, false);
        }
    }

    // ------------------------------------------------------------------ 施設

    /** この中継器が属する施設の範囲（遺構の構造物。構造物の外なら中継器の周り）。 */
    public BoundingBox facility(ServerLevel level) {
        BoundingBox inStructure = structureAt(level, worldPosition);
        if (inStructure != null) {
            return inStructure;
        }
        return new BoundingBox(worldPosition.getX() - FALLBACK_RADIUS, worldPosition.getY() - 24, worldPosition.getZ() - FALLBACK_RADIUS,
                worldPosition.getX() + FALLBACK_RADIUS, worldPosition.getY() + 24, worldPosition.getZ() + FALLBACK_RADIUS);
    }

    /** pos を含む、前室のある遺構（生成された構造物）の範囲。構造物の外なら null。 */
    @Nullable
    static BoundingBox structureAt(ServerLevel level, BlockPos pos) {
        var registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (ResourceKey<Structure> key : FACILITIES) {
            Structure structure = registry.get(key);
            if (structure == null) {
                continue;
            }
            StructureStart start = level.structureManager().getStructureWithPieceAt(pos, structure);
            if (start.isValid()) {
                return start.getBoundingBox();
            }
        }
        return null;
    }

    /** 施設の中継器（読み込まれているチャンクだけ。未読み込みのチャンクは読み込まない）。 */
    public List<RuinRelayBlockEntity> relays(ServerLevel level) {
        return relaysIn(level, facility(level));
    }

    static List<RuinRelayBlockEntity> relaysIn(ServerLevel level, BoundingBox box) {
        List<RuinRelayBlockEntity> out = new ArrayList<>();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof RuinRelayBlockEntity r && box.isInside(be.getBlockPos())) {
                        out.add(r);
                    }
                }
            }
        }
        return out;
    }

    /** 起動した中継器の数と、施設の中継器の数。 */
    public int[] count(ServerLevel level) {
        if (doorOffset != null) {
            int on = 0;
            BlockPos door = wiredPosition(doorOffset);
            for (BlockPos offset : stationOffsets) {
                if (level.isLoaded(wiredPosition(offset)) && level.getBlockEntity(wiredPosition(offset)) instanceof RuinRelayBlockEntity peer && peer.active
                        && peer.doorOffset != null && peer.wiredPosition(peer.doorOffset).equals(door)) on++;
            }
            return new int[]{on, Math.max(1, stationOffsets.size())};
        }
        BoundingBox box = facility(level);
        List<RuinRelayBlockEntity> all = relaysIn(level, box);
        int on = 0;
        for (RuinRelayBlockEntity r : all) {
            if (r.active) {
                on++;
            }
        }
        boolean complete = structureAt(level, worldPosition) == null || level.hasChunksAt(box.minX(), box.minZ(), box.maxX(), box.maxZ());
        return new int[] {on, Math.max(1, all.size() + (complete ? 0 : 1))};
    }

    // v0.30.1 relaysComplete uses the core's StructureStart or, without one, the
    // loaded area within 80 horizontal / 32 vertical blocks of the core. In a placed
    // Sunken template inspect only its four authored positions inside those bounds.
    static boolean completedForGate(ServerLevel level, BlockPos core, BlockPos gate) {
        var layout = LeviathanEncounter.stations();
        if (!layout.isEmpty()) {
            var bounds = structureAt(level, core);
            if (bounds == null) bounds = BoundingBox.fromCorners(core.offset(-80, -32, -80), core.offset(80, 32, 80));
            if (!bounds.isInside(gate)) return false;
            for (Direction forward : Direction.Plane.HORIZONTAL) {
                if (core.above().relative(forward, PressureRoomSeal.Room.SPHERE.reach).equals(gate)) {
                    return completedNetwork(level, gate, bounds, forward, false)
                            || completedNetwork(level, gate, bounds, forward, true);
                }
            }
            return false;
        }
        // Keep the pre-existing small isolated chambers separate from full templates.
        var structure = structureAt(level, gate);
        if (structure == null) structure = new BoundingBox(gate.getX()-8, gate.getY()-8, gate.getZ()-8,
                gate.getX()+8, gate.getY()+1, gate.getZ()+8);
        for (var relay : relaysIn(level, structure)) {
            if (!relay.active || !relay.bulkheadsOpen || relay.doorOffset == null
                    || !gate.equals(relay.wiredPosition(relay.doorOffset))) continue;
            int[] progress = relay.count(level);
            if (progress[0] == progress[1]) return true;
        }
        return false;
    }

    private static boolean completedNetwork(ServerLevel level, BlockPos gate, BoundingBox bounds,
                                            Direction forward, boolean mirrored) {
        Direction right = mirrored ? forward.getClockWise() : forward.getCounterClockWise();
        var peers = new ArrayList<RuinRelayBlockEntity>();
        Set<BlockPos> positions = new HashSet<>();
        for (var station : LeviathanEncounter.stations().entrySet()) {
            var offset = station.getValue();
            var pos = gate.relative(right, offset.getX()).above(offset.getY()).relative(forward, offset.getZ());
            if (!bounds.isInside(pos) || !positions.add(pos) || !level.isLoaded(pos)
                    || !(level.getBlockEntity(pos) instanceof RuinRelayBlockEntity relay)
                    || relay.isRemoved() || !station.getKey().equals(relay.mode) || !relay.active
                    || !relay.getBlockState().getValue(RuinRelayBlock.ACTIVE)
                    || relay.getBlockState().getValue(RuinRelayBlock.FORWARD) != forward
                    || relay.getBlockState().getValue(RuinRelayBlock.MIRRORED) != mirrored) return false;
            if (GUARDED.equals(relay.mode) && (!relay.hasRepairer() || !relay.guardDefeated)) return false;
            if (EXTRACT.equals(relay.mode) && relay.charge != EXTRACT_GOAL) return false;
            peers.add(relay);
        }
        boolean opened = false;
        for (var relay : peers) {
            if (!relay.wiredTo(gate, positions)) return false;
            int[] progress = relay.count(level);
            if (progress[0] != positions.size() || progress[1] != positions.size()) return false;
            opened |= relay.bulkheadsOpen;
        }
        return opened;
    }

    boolean wiredTo(BlockPos gate, Set<BlockPos> stations) {
        if (doorOffset == null || !gate.equals(wiredPosition(doorOffset))
                || stationOffsets.size() != stations.size() || !stations.contains(worldPosition)) return false;
        Set<BlockPos> wired = new HashSet<>();
        for (BlockPos offset : stationOffsets) wired.add(wiredPosition(offset));
        return wired.equals(stations);
    }

    /** 施設の隔壁をすべて開く。開いた数を返す。 */
    public int openBulkheads(ServerLevel level) {
        if (doorOffset != null) {
            int[] progress = count(level);
            if (progress[0] < progress[1]) return 0;
            Direction across = getBlockState().getValue(RuinRelayBlock.FORWARD).getClockWise();
            BlockPos base = wiredPosition(doorOffset);
            int opened = 0;
            for (int x = -1; x <= 1; x++) {
                if (!level.isLoaded(base.relative(across, x))) return 0;
            }
            for (int x = -1; x <= 1; x++) {
                for (int y = 0; y < 4; y++) {
                    BlockPos p = base.relative(across, x).above(y);
                    BlockState s = level.getBlockState(p);
                    if (s.is(BULKHEAD) && s.getValue(BulkheadBlock.WIRED) && !s.getValue(BulkheadBlock.OPEN)) {
                        level.setBlock(p, s.setValue(BulkheadBlock.OPEN, true), Block.UPDATE_ALL);
                        opened++;
                    }
                }
            }
            bulkheadsOpen = true;
            setChanged();
            if (opened > 0) level.playSound(null, base, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 2, 0.5F);
            return opened;
        }
        BoundingBox box = facility(level);
        Block bulkhead = BULKHEAD;
        int opened = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection section = sections[i];
                    if (section.hasOnlyAir() || !section.maybeHas(s -> s.is(bulkhead))) {
                        continue;
                    }
                    int baseY = level.getSectionYFromSectionIndex(i) << 4;
                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                BlockState s = section.getBlockState(x, y, z);
                                if (!s.is(bulkhead) || s.getValue(BulkheadBlock.WIRED) || s.getValue(BulkheadBlock.OPEN)) {
                                    continue;
                                }
                                p.set((cx << 4) + x, baseY + y, (cz << 4) + z);
                                if (box.isInside(p)) {
                                    level.setBlock(p, s.setValue(io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock.OPEN, true), Block.UPDATE_ALL);
                                    opened++;
                                }
                            }
                        }
                    }
                }
            }
        }
        if (opened > 0) {
            level.playSound(null, worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 2.0F, 0.5F);
        }
        return opened;
    }

    /** 水を1段抜く間（tick）。 */
    public static final int DRAIN_INTERVAL = 30;

    /** 排水の途中か（上の段から {@value #DRAIN_INTERVAL} tick ごとに1段ずつ抜けていく）。 */
    public boolean draining() {
        return draining;
    }

    /**
     * つながった水（中継器のまわりから、施設の範囲の中だけ）のうち、いちばん上の段だけを抜く。抜いた数を返す（0 なら抜き終わり）。
     * はしごや中継器のような水没したブロックは、水だけ抜く。
     */
    public int drainStep(ServerLevel level) {
        BoundingBox box = facility(level);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> water = new ArrayList<>();
        queue.add(worldPosition);                   // 水没した中継器そのもの
        for (Direction d : Direction.values()) {
            queue.add(worldPosition.relative(d));
        }
        queue.add(worldPosition.above(2));
        int top = Integer.MIN_VALUE;
        while (!queue.isEmpty() && water.size() < DRAIN_LIMIT) {
            BlockPos p = queue.poll();
            if (!seen.add(p) || !box.isInside(p) || !level.isLoaded(p) || !wet(level.getBlockState(p))) {
                continue;
            }
            water.add(p);
            top = Math.max(top, p.getY());
            for (Direction d : Direction.values()) {
                queue.add(p.relative(d));
            }
        }
        int drained = 0;
        for (BlockPos p : water) {
            if (p.getY() != top) {
                continue;
            }
            BlockState s = level.getBlockState(p);
            if (s.hasProperty(BlockStateProperties.WATERLOGGED) && s.getValue(BlockStateProperties.WATERLOGGED)) {
                level.setBlock(p, s.setValue(BlockStateProperties.WATERLOGGED, false), Block.UPDATE_CLIENTS);
            } else {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            drained++;
        }
        return drained;
    }

    private static boolean wet(BlockState s) {
        if (s.hasProperty(BlockStateProperties.WATERLOGGED)) {
            return s.getValue(BlockStateProperties.WATERLOGGED);
        }
        return s.is(Blocks.WATER) || s.getFluidState().is(FluidTags.WATER) && s.canBeReplaced();
    }

    /** つながった水をすべて一度に抜く（段ごとに {@link #drainStep} をくり返す）。抜いた数を返す。 */
    public int drain(ServerLevel level) {
        int total = 0;
        for (int step; (step = drainStep(level)) > 0; ) {
            total += step;
        }
        draining = false;
        setChanged();
        return total;
    }

    // ------------------------------------------------------------------ 動き

    public static void serverTick(Level level, BlockPos pos, BlockState state, RuinRelayBlockEntity be) {
        if (be.draining && level.getGameTime() % DRAIN_INTERVAL == 0) {
            ServerLevel server = (ServerLevel) level;
            if (be.drainStep(server) > 0) {
                level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.6F, 0.5F + level.random.nextFloat() * 0.2F);
            } else {
                be.draining = false;
                level.playSound(null, pos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 1.4F, 0.5F);
            }
            be.setChanged();
        }
        if (be.active) {
            // 最後の中継器を起動したとき、隔壁のチャンクが読み込まれていなかったときのために、ときどき開け直す
            if (!be.bulkheadsOpen && level.getGameTime() % 100 == Math.floorMod(pos.asLong(), 100)) {
                ServerLevel server = (ServerLevel) level;
                int[] count = be.count(server);
                if (count[0] >= count[1]) {
                    be.openBulkheads(server);
                    if (be.doorOffset == null) {
                        be.bulkheadsOpen = true;
                        be.setChanged();
                    }
                }
            }
            return;
        }
        ServerLevel server = (ServerLevel) level;
        if (EXTRACT.equals(be.mode) && level.getGameTime() % 5 == 0) {
            be.tickExtract(server);
        }
        if (be.hasRepairer() && !be.guardDefeated && level.getGameTime() % 20 == 0) {
            be.tickRepairer(server);
        }

    }

    /** 渦の穴に落ちた物を呑み込み、エネルギーをためる。 */
    public void tickExtract(ServerLevel level) {
        AABB pit = pit();
        Vec3 c = Vec3.atCenterOf(worldPosition);
        int gained = 0;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, pit, ItemEntity::isAlive)) {
            ItemStack stack = item.getItem();
            gained += weight(stack);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, item.getX(), item.getY() + 0.2, item.getZ(), 8, 0.2, 0.2, 0.2, 0.05);
            item.discard();
        }
        AABB bottom = new AABB(worldPosition).inflate(PIT_RADIUS, 0, PIT_RADIUS).expandTowards(0, 2, 0);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, bottom, m -> m.isAlive() && swallowable(m))) {
            gained += Math.round(mob.getMaxHealth() * 2);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 0.5, mob.getZ(), 30, 0.4, 0.6, 0.4, 0.1);
            mob.kill();
        }
        if (level.getGameTime() % 10 == 0) {
            // 穴の底で回る渦
            for (int i = 0; i < 6; i++) {
                double a = level.random.nextDouble() * Math.PI * 2;
                double r = 0.6 + level.random.nextDouble() * PIT_RADIUS;
                level.sendParticles(ParticleTypes.PORTAL, c.x + Math.cos(a) * r, c.y + 0.8, c.z + Math.sin(a) * r,
                        0, -Math.sin(a), 0.2, Math.cos(a), 0.5);
            }
        }
        if (gained <= 0) {
            return;
        }
        charge = Math.min(EXTRACT_GOAL, charge + gained);
        setChanged();
        level.playSound(null, worldPosition, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 0.8F,
                0.6F + 1.0F * charge / EXTRACT_GOAL);
        Component progress = Component.translatable("gui.singulo.relay.extract", charge, EXTRACT_GOAL);
        for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(worldPosition).inflate(16))) {
            p.displayClientMessage(progress, true);
        }
        if (charge >= EXTRACT_GOAL) {
            activate(level);
        }
    }

    /** 渦の穴の範囲（中継器の上）。 */
    public AABB pit() {
        return new AABB(worldPosition).inflate(PIT_RADIUS, 0, PIT_RADIUS).expandTowards(0, PIT_HEIGHT, 0);
    }

    /** 落とした物の重さ（エネルギー）。ブロックは 4、ほかは 1（1個あたり）。 */
    public static int weight(ItemStack stack) {
        return stack.getCount() * (stack.getItem() instanceof BlockItem ? 4 : 1);
    }

    /** 渦が呑み込める敵（プレイヤー・ボス・中ボス・護衛のアンドロイドは呑み込まない）。 */
    static boolean swallowable(Mob mob) {
        if (mob instanceof RuinBoss || mob.isPersistenceRequired() && mob.hasCustomName()) {
            return false;
        }
        if (mob instanceof io.github.genichimaruo.singulo.android.RuinAndroid a) {
            return !a.isGuard();
        }
        return mob instanceof net.minecraft.world.entity.monster.Enemy;
    }

    private boolean hasRepairer() {
        return GUARDED.equals(mode) && "hull_repairer".equals(guardian) && HullRepairerEncounter.TYPE != null;
    }

    @Nullable HullRepairer activeRepairer(ServerLevel level) {
        if (guardId == null || !(level.getEntity(guardId) instanceof HullRepairer actor)
                || !actor.isAlive() || !ownsRepairer(level, actor)) return null;
        return actor;
    }

    private boolean ownsRepairer(ServerLevel level, HullRepairer actor) {
        return hasRepairer() && getLevel() == level && !isRemoved()
                && level.isLoaded(worldPosition) && level.getBlockEntity(worldPosition) == this
                && level.getBlockState(worldPosition).is(RELAY) && actor.level() == level
                && level.getEntity(actor.getUUID()) == actor && actor.boundTo(relayIdentity)
                && actor.getUUID().equals(guardId) && worldPosition.equals(actor.home());
    }

    private void tickRepairer(ServerLevel level) {
        if (guardId != null) {
            if (activeRepairer(level) != null) lostChecks = 0;
            else if (++lostChecks >= LOST_CHECKS) {
                // Keep the original 30 checks, and do not replace an actor still in its death sequence.
                if (level.getEntity(guardId) != null) return;
                guardId = null;
                lostChecks = 0;
                setChanged();
            }
            return;
        }
        var at = Vec3.atCenterOf(worldPosition);
        var player = level.getNearestPlayer(at.x, at.y, at.z, WAKE_RADIUS,
                p -> p instanceof ServerPlayer sp && RuinBoss.challenger(sp));
        if (player instanceof ServerPlayer entrant) summonRepairer(level, entrant);
    }

    private void summonRepairer(ServerLevel level, ServerPlayer entrant) {
        if (!hasRepairer() || active || guardDefeated || guardId != null || !RuinBoss.challenger(entrant)
                || entrant.level() != level || entrant.distanceToSqr(Vec3.atCenterOf(worldPosition)) > WAKE_RADIUS * WAKE_RADIUS
                || !RuinGuards.canSummon(level, entrant) || isRemoved()
                || !level.isLoaded(worldPosition) || level.getBlockEntity(worldPosition) != this
                || !level.getBlockState(worldPosition).is(RELAY)) return;
        if (relayIdentity == null) relayIdentity = UUID.randomUUID();
        // A temporarily lost loaded actor cannot create two repairers at one authored relay.
        if (!level.getEntitiesOfClass(HullRepairer.class, new AABB(worldPosition).inflate(ARENA_SEARCH),
                actor -> !actor.isRemoved() && worldPosition.equals(actor.home())).isEmpty()) return;
        var actor = HullRepairerEncounter.TYPE.create(level);
        if (actor == null) return;
        actor.moveTo(worldPosition.getX() + .5, worldPosition.getY() + 1, worldPosition.getZ() + .5,
                level.random.nextFloat() * 360, 0);
        actor.bindRelay(relayIdentity);
        actor.awaken(worldPosition);
        actor.startEmerging();
        if (!level.addFreshEntity(actor)) return;
        guardId = actor.getUUID();
        lostChecks = 0;
        setChanged();
        tell(level, Component.translatable("gui.singulo.relay.awakened." + guardian));
    }

    private static final int ARENA_SEARCH = HullRepairer.ARENA + 4;

    static void notifyRepairer(ServerLevel level, HullRepairer actor, boolean defeated) {
        var home = actor.home();
        if (home == null || !level.isLoaded(home) || !(level.getBlockEntity(home) instanceof RuinRelayBlockEntity relay)
                || !relay.ownsRepairer(level, actor) || defeated && !actor.isDeadOrDying()) return;
        if (defeated) {
            relay.guardDefeated = true;
            relay.tell(level, Component.translatable("gui.singulo.relay.defeated"));
        }
        relay.guardId = null;
        relay.lostChecks = 0;
        relay.setChanged();
    }

    // ------------------------------------------------------------------ 保存

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("mode", mode);
        if (!guardian.isEmpty()) {
            tag.putString("guardian", guardian);
        }
        tag.putBoolean("active", active);
        tag.putBoolean("guard_defeated", guardDefeated);
        if (guardId != null) {
            tag.putUUID("guard", guardId);
        }
        if (relayIdentity != null) tag.putUUID("relay_identity", relayIdentity);
        tag.putInt("charge", charge);
        tag.putBoolean("bulkheads_open", bulkheadsOpen);
        tag.putBoolean("draining", draining);
        if (doorOffset != null) {
            tag.put("door", writeOffset(doorOffset));
            ListTag peers = new ListTag();
            for (BlockPos offset : stationOffsets) peers.add(writeOffset(offset));
            tag.put("stations", peers);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        mode = tag.contains("mode") ? tag.getString("mode") : PLAIN;
        guardian = tag.getString("guardian");
        active = tag.getBoolean("active");
        guardDefeated = tag.getBoolean("guard_defeated");
        guardId = tag.hasUUID("guard") ? tag.getUUID("guard") : null;
        relayIdentity = tag.hasUUID("relay_identity") ? tag.getUUID("relay_identity") : null;
        charge = Math.max(0, Math.min(EXTRACT_GOAL, tag.getInt("charge")));
        bulkheadsOpen = tag.getBoolean("bulkheads_open");
        draining = tag.getBoolean("draining");
        ListTag door = tag.getList("door", Tag.TAG_INT);
        doorOffset = door.size() == 3 ? readOffset(door) : null;
        stationOffsets.clear();
        ListTag peers = tag.getList("stations", Tag.TAG_LIST);
        for (int i = 0; i < peers.size(); i++) {
            ListTag entry = peers.getList(i);
            if (entry.size() == 3) stationOffsets.add(readOffset(entry));
        }
    }

    private static BlockPos readOffset(ListTag v) {
        return new BlockPos(v.getInt(0), v.getInt(1), v.getInt(2));
    }

    private static ListTag writeOffset(BlockPos pos) {
        ListTag v = new ListTag();
        v.add(IntTag.valueOf(pos.getX()));
        v.add(IntTag.valueOf(pos.getY()));
        v.add(IntTag.valueOf(pos.getZ()));
        return v;
    }
}
