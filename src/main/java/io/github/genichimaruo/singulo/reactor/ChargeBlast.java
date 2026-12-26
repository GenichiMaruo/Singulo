package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.construction.LostSupport;
import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import io.github.genichimaruo.singulo.ruin.lab.PressureHullBlock;
import io.github.genichimaruo.singulo.world.LoadedChunks;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * 設置型ブラックホール爆弾が地形を取り除くところ。閉じたあとの爆発は、ダメージを一度に与え、地形は衝撃波を追うように内側から崩す。
 * 飲み込むときも崩すときも、プレイヤーが壊せるブロックは収納や機械も中身ごと消す。
 * ペレットが多いと数十万ブロックになるので、1 tick に使う時間に上限を付け、残りは次の tick へ回す。
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "singulo")
public final class ChargeBlast {
    /** 崩す爆発が、1 tick に使ってよい時間（ナノ秒）。 */
    private static final long BUDGET = 18_000_000;
    /** 取り除く順を決める、中心からの距離の刻み（ブロック）。 */
    private static final double SHELL = 0.25;

    /** 範囲のチャンクを、開いてから崩し終えるまで読み込んでおく札。離れて見ていても、穴がチャンクの境目で途切れない。 */
    private static final TicketType TICKET = new TicketType(300L,
            TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_KEEP_DIMENSION_ACTIVE);
    @net.neoforged.bus.api.SubscribeEvent
    public static void registerTicket(net.neoforged.neoforge.registries.RegisterEvent event) {
        event.register(net.minecraft.core.registries.Registries.TICKET_TYPE,
                helper -> helper.register(io.github.genichimaruo.singulo.Singulo.id("charge_blast"), TICKET));
    }

    /** ブロックは {@link Wave} が崩すので、バニラの爆発には地形を調べさせない（大きな爆発では、それだけで重い）。 */
    private static final ExplosionDamageCalculator HARM_ONLY = new ExplosionDamageCalculator() {
        @Override
        public Optional<Float> getBlockExplosionResistance(Explosion explosion, BlockGetter level, BlockPos pos, BlockState state, FluidState fluid) {
            return Optional.of(3.6E6F);
        }

        @Override
        public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
            return !EventHorizonTargets.protectedLoot(entity) && super.shouldDamageEntity(explosion, entity);
        }

        @Override
        public float getKnockbackMultiplier(Entity entity) {
            return EventHorizonTargets.protectedLoot(entity) ? 0 : super.getKnockbackMultiplier(entity);
        }
    };

    private record Blast(Wave wave, int perTick) {}

    private static final List<Blast> BLASTS = new ArrayList<>();

    private ChargeBlast() {}

    interface Taken {
        void accept(BlockPos pos, BlockState state);
    }

    private record Removal(ServerLevel level, BlockPos pos, boolean ejectsAbove, Set<BlockPos> attached) {}
    private static final ThreadLocal<Removal> REMOVING = new ThreadLocal<>();

    /** UPDATE_SUPPRESS_DROPS でも、チェストなどは onRemove で直接中身を落とす。機械の後始末は通常通り行わせる。 */
    private static boolean erase(ServerLevel level, BlockPos pos, BlockState state, int flags, Set<BlockPos> attached) {
        if (!state.hasBlockEntity() && attached.isEmpty()) return level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
        REMOVING.set(new Removal(level, pos, state.is(Blocks.LECTERN) || state.is(Blocks.JUKEBOX), attached));
        try {
            return level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags);
        } finally {
            REMOVING.remove();
        }
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (!(entity instanceof ItemEntity || entity instanceof ExperienceOrb) || event.loadedFromDisk()) return;
        Removal removal = REMOVING.get();
        if (removal == null || removal.level != event.getLevel() || EventHorizonTargets.protectedLoot(entity)) return;
        // 書見台やジュークボックスは中身を真上に出す。
        BlockPos at = entity.blockPosition();
        if (at.equals(removal.pos) || removal.ejectsAbove && at.equals(removal.pos.above()) || removal.attached.contains(at)) event.setCanceled(true);
    }

    /** 内側から順に取り除くブロックの列。 */
    static final class Wave {
        private static final Direction[] SIDES = Direction.values();
        private final ServerLevel level;
        private final LongArrayList blocks;
        private final LongOpenHashSet all;
        private int done;

        private Wave(ServerLevel level, List<BlockPos> found) {
            this.level = level;
            blocks = new LongArrayList(found.size());
            found.forEach(p -> blocks.add(p.asLong()));
            all = new LongOpenHashSet(blocks);
        }

        int size() {
            return blocks.size();
        }

        /** 残るブロックに接していて、まわりへ知らせる必要があるか。 */
        private boolean edge(BlockPos pos) {
            var next = new BlockPos.MutableBlockPos();
            for (Direction side : SIDES) {
                next.setWithOffset(pos, side);
                if (all.contains(next.asLong())) continue;
                var neighbor = LoadedChunks.state(level, next);
                if (neighbor != null && !neighbor.isAir()) return true;
            }
            return false;
        }

        private boolean canRemove(Player player, BlockPos pos, BlockState state) {
            return !state.isAir() && state.getDestroyProgress(player, level, pos) > 0
                    && !ShieldTowerBlockEntity.shielded(level, pos.getCenter(), 4);
        }

        /** count 個まで進む。deadline（System.nanoTime）を過ぎたら、そこで切り上げる。 */
        void advance(int count, long deadline, Taken taken) {
            int until = (int) Math.min(blocks.size(), (long) done + count);
            var player = FakePlayerFactory.getMinecraft(level);
            while (done < until) {
                if (done % 64 == 0 && System.nanoTime() > deadline) return;
                BlockPos pos = BlockPos.of(blocks.getLong(done++));
                BlockState state = LoadedChunks.state(level, pos);
                if (state == null) continue;
                // 調査後に変わったブロックや稼働中の設備も、取り除く直前の状態で採掘できるか確かめる。
                if (!canRemove(player, pos, state)) continue;
                int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
                Map<BlockPos, BlockState> falling = Map.of();
                if (edge(pos)) {
                    // 外縁では隣の更新でカメラや装置の片割れも外れる。爆発の対象外なら支えごと残す。
                    falling = LostSupport.of(level, pos, (at, other) -> other.getBlock() instanceof LiquidBlock,
                            (at, other) -> all.contains(at.asLong()) && canRemove(player, at, other));
                    if (falling == null) continue;
                    flags = Block.UPDATE_ALL;
                }
                if (!erase(level, pos, state, flags | Block.UPDATE_SUPPRESS_DROPS, falling.keySet())) continue;
                taken.accept(pos, state);
                // サボテンなど、支えが消えた次の tick に壊れるものも、アイテム化する前に取り除く。
                for (var entry : falling.entrySet()) {
                    var at = entry.getKey();
                    var other = entry.getValue();
                    if (LoadedChunks.state(level, at) == other && !other.canSurvive(level, at)
                            && canRemove(player, at, other)
                            && erase(level, at, other, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS, falling.keySet())) {
                        taken.accept(at, other);
                    }
                }
            }
        }

        boolean finished() {
            return done >= blocks.size();
        }

        /** もう一度、初めから見て回る（流れ込んだ液体や、崩れた砂を取り除く）。 */
        void restart() {
            done = 0;
        }
    }

    /** 崩す範囲のチャンクを、しばらく読み込ませる。 */
    static void keepLoaded(ServerLevel level, Vec3 c, int pellets) {
        var chunk = ChunkPos.containing(BlockPos.containing(c));
        level.getChunkSource().addTicketWithRadius(TICKET, chunk, Mth.ceil(ChargeYield.blastRadius(pellets) / 16) + 1);
    }

    /**
     * 半径 radius の中で変えてよいブロックを、近い順に集める。シールドの中と、ほかの Mod が爆発から守る場所は含めない。
     */
    static Wave claim(ServerLevel level, Vec3 c, double radius) {
        List<List<BlockPos>> shells = new ArrayList<>();
        for (int i = 0; i <= radius / SHELL; i++) shells.add(new ArrayList<>());
        BlockPos lo = BlockPos.containing(c.add(-radius, -radius, -radius)), hi = BlockPos.containing(c.add(radius, radius, radius));
        int bottom = Math.max(SectionPos.blockToSectionCoord(lo.getY()), level.getMinSectionY());
        int top = Math.min(SectionPos.blockToSectionCoord(hi.getY()), level.getMaxSectionY());
        for (int cx = lo.getX() >> 4; cx <= hi.getX() >> 4; cx++) {
            for (int cz = lo.getZ() >> 4; cz <= hi.getZ() >> 4; cz++) {
                LevelChunk chunk = LoadedChunks.get(level, cx, cz);
                if (chunk == null) continue;
                for (int sy = bottom; sy <= top; sy++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (!section.hasOnlyAir()) scan(level, section, new BlockPos(cx << 4, sy << 4, cz << 4), lo, hi, c, radius, shells);
                }
            }
        }
        List<BlockPos> found = new ArrayList<>();
        shells.forEach(found::addAll);
        var blast = new net.minecraft.world.level.ServerExplosion(level, null, null, null, c, (float) radius, false, Explosion.BlockInteraction.DESTROY);
        if (EventHooks.onExplosionStart(level, blast)) {
            return new Wave(level, List.of());
        }
        EventHooks.onExplosionDetonate(level, blast, new ArrayList<>(), found);
        return new Wave(level, found);
    }

    private static void scan(ServerLevel level, LevelChunkSection section, BlockPos corner, BlockPos lo, BlockPos hi, Vec3 c, double radius, List<List<BlockPos>> shells) {
        for (BlockPos p : BlockPos.betweenClosed(Math.max(lo.getX(), corner.getX()), Math.max(lo.getY(), corner.getY()), Math.max(lo.getZ(), corner.getZ()),
                Math.min(hi.getX(), corner.getX() + 15), Math.min(hi.getY(), corner.getY() + 15), Math.min(hi.getZ(), corner.getZ() + 15))) {
            BlockState state = section.getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
            if (state.isAir()) continue;
            double distance = Math.sqrt(p.distToCenterSqr(c));
            if (distance > radius) continue;
            distance *= 1 + 0.12 * (Mth.murmurHash3Mixer(p.hashCode()) & 0xFF) / 255.0;       // 縁をでこぼこにする
            if (distance <= radius && state.getDestroySpeed(level, p) >= 0 && !PressureHullBlock.isSealed(state)) {
                shells.get((int) (distance / SHELL)).add(p.immutable());
            }
        }
    }

    static void start(ServerLevel level, Vec3 c, int pellets) {
        level.explode(null, null, HARM_ONLY, c.x, c.y, c.z, ChargeYield.blastPower(pellets), false, Level.ExplosionInteraction.NONE);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.BLOCKS, 8.0F, 0.5F);
        keepLoaded(level, c, pellets);
        Wave wave = claim(level, c, ChargeYield.blastRadius(pellets));
        if (wave.size() > 0) {
            BLASTS.add(new Blast(wave, Mth.positiveCeilDiv(wave.size(), ChargeYield.blastTicks(pellets))));
        }
    }

    public static void tick() {
        if (BLASTS.isEmpty()) return;
        long deadline = System.nanoTime() + BUDGET;
        BLASTS.removeIf(b -> {
            b.wave.advance(b.perTick, deadline, (pos, state) -> {});
            return b.wave.finished();
        });
    }

    /** ワールドを閉じたとき（null ならサーバーを止めたとき）。 */
    public static void forgetLevel(@Nullable Level level) {
        BLASTS.removeIf(b -> level == null || b.wave.level == level);
    }
}
