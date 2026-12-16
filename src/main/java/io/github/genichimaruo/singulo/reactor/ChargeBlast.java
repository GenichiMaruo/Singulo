package io.github.genichimaruo.singulo.reactor;

import io.github.genichimaruo.singulo.machine.ShieldTowerBlockEntity;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

/**
 * 設置型ブラックホール爆弾が地形を取り除くところ。閉じたあとの爆発は、ダメージを一度に与え、地形は衝撃波を追うように内側から崩す。
 * 崩したブロックは落とさない。中身を持つブロックと壊せないブロックは残す（飲み込むときと同じ）。
 * ペレットが多いと数十万ブロックになるので、1 tick に使う時間に上限を付け、残りは次の tick へ回す。
 */
@net.neoforged.fml.common.EventBusSubscriber(modid = "singulo")
public final class ChargeBlast {
    /** 爆発への強さがこれより大きいブロックには、届く距離が短くなる（エンドストーンが 9、黒曜石が 1200）。 */
    private static final float TOUGH = 12;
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

    interface Reach {
        boolean takes(BlockPos pos, BlockState state, double distance);
    }

    interface Taken {
        void accept(BlockPos pos, BlockState state);
    }

    /** 内側から順に取り除くブロックの列。 */
    static final class Wave {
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
            for (Direction side : Direction.values()) {
                if (!all.contains(BlockPos.offset(pos.asLong(), side)) && !level.getBlockState(pos.relative(side)).isAir()) return true;
            }
            return false;
        }

        /** count 個まで進む。deadline（System.nanoTime）を過ぎたら、そこで切り上げる。 */
        void advance(int count, long deadline, Taken taken) {
            int until = (int) Math.min(blocks.size(), (long) done + count);
            while (done < until) {
                if (done % 64 == 0 && System.nanoTime() > deadline) return;
                BlockPos pos = BlockPos.of(blocks.getLong(done++));
                if (!level.isLoaded(pos)) continue;
                BlockState state = level.getBlockState(pos);
                // A tower may have been activated since this block was added to the wave.
                if (!EventHorizonTargets.edibleBlock(level, pos, state, true)
                        || ShieldTowerBlockEntity.shielded(level, pos.getCenter(), 4)) continue;
                int flags = edge(pos) ? Block.UPDATE_ALL : Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), flags | Block.UPDATE_SUPPRESS_DROPS);
                taken.accept(pos, state);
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
        var chunk = new ChunkPos(BlockPos.containing(c));
        level.getChunkSource().addTicketWithRadius(TICKET, chunk, Mth.ceil(ChargeYield.blastRadius(pellets) / 16) + 1);
    }

    /**
     * 半径 radius の中で変えてよいブロックを、近い順に集める。シールドの中と、ほかの Mod が爆発から守る場所は含めない。
     */
    static Wave claim(ServerLevel level, Vec3 c, double radius, Reach reach) {
        List<List<BlockPos>> shells = new ArrayList<>();
        for (int i = 0; i <= radius / SHELL; i++) shells.add(new ArrayList<>());
        BlockPos lo = BlockPos.containing(c.add(-radius, -radius, -radius)), hi = BlockPos.containing(c.add(radius, radius, radius));
        int bottom = Math.max(SectionPos.blockToSectionCoord(lo.getY()), level.getMinSection());
        int top = Math.min(SectionPos.blockToSectionCoord(hi.getY()), level.getMaxSection() - 1);
        for (int cx = lo.getX() >> 4; cx <= hi.getX() >> 4; cx++) {
            for (int cz = lo.getZ() >> 4; cz <= hi.getZ() >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (int sy = bottom; sy <= top; sy++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (!section.hasOnlyAir()) scan(section, new BlockPos(cx << 4, sy << 4, cz << 4), lo, hi, c, radius, reach, shells);
                }
            }
        }
        List<BlockPos> found = new ArrayList<>();
        shells.forEach(found::addAll);
        var blast = new Explosion(level, null, c.x, c.y, c.z, (float) radius, found,
                Explosion.BlockInteraction.DESTROY, ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER, SoundEvents.GENERIC_EXPLODE);
        if (EventHooks.onExplosionStart(level, blast)) {
            return new Wave(level, List.of());
        }
        EventHooks.onExplosionDetonate(level, blast, new ArrayList<>(), 2 * radius);
        return new Wave(level, blast.getToBlow());
    }

    private static void scan(LevelChunkSection section, BlockPos corner, BlockPos lo, BlockPos hi, Vec3 c, double radius, Reach reach, List<List<BlockPos>> shells) {
        for (BlockPos p : BlockPos.betweenClosed(Math.max(lo.getX(), corner.getX()), Math.max(lo.getY(), corner.getY()), Math.max(lo.getZ(), corner.getZ()),
                Math.min(hi.getX(), corner.getX() + 15), Math.min(hi.getY(), corner.getY() + 15), Math.min(hi.getZ(), corner.getZ() + 15))) {
            BlockState state = section.getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
            if (state.isAir()) continue;
            double distance = Math.sqrt(p.distToCenterSqr(c));
            if (distance > radius) continue;
            distance *= 1 + 0.12 * (Mth.murmurHash3Mixer(p.hashCode()) & 0xFF) / 255.0;       // 縁をでこぼこにする
            if (distance <= radius && reach.takes(p, state, distance)) shells.get((int) (distance / SHELL)).add(p.immutable());
        }
    }

    static void start(ServerLevel level, Vec3 c, int pellets) {
        level.explode(null, null, HARM_ONLY, c.x, c.y, c.z, ChargeYield.blastPower(pellets), false, Level.ExplosionInteraction.NONE);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.BLOCKS, 8.0F, 0.5F);
        keepLoaded(level, c, pellets);
        double tough = ChargeYield.toughRadius(pellets);
        Wave wave = claim(level, c, ChargeYield.blastRadius(pellets), (pos, state, distance) ->
                EventHorizonTargets.edibleBlock(level, pos, state, true)
                        && (distance <= tough || state.getBlock().getExplosionResistance() <= TOUGH));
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
