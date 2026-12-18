package io.github.genichimaruo.singulo.construction;

import java.util.BitSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

final class OpenPitStationBlockEntity extends BlockEntity {
    private OpenPitPlan.Settings settings = OpenPitPlan.Settings.DEFAULT;
    private UUID owner;
    private OpenPitJob job;
    private final StationModules modules = new StationModules(true, this::setChanged);
    private final PitOres veins = new PitOres();
    private boolean ores, prospected;
    private int surveyed, surveyTop, hill;

    OpenPitStationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    void claim(Player player) {
        if (owner == null) { owner = player.getUUID(); setChanged(); }
    }

    private OpenPitPlan plan(ServerLevel level) {
        return new OpenPitPlan(worldPosition, getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite(),
                settings, level.getMinBuildHeight());
    }

    OpenPitJob job() { return job; }

    private boolean allowed(Player actor) {
        return level instanceof ServerLevel server && actor.level() == server && actor.getUUID().equals(owner)
                && actor.isAlive() && !actor.isSpectator() && actor.distanceToSqr(worldPosition.getCenter()) <= 64
                && !isRemoved() && server.isLoaded(worldPosition) && server.getBlockEntity(worldPosition) == this;
    }

    boolean install(Player actor, net.minecraft.world.item.ItemStack stack) {
        if (!allowed(actor)) return false;
        for (int slot = 0; slot < StationModules.SLOTS; slot++)
            if (modules.insert(slot, stack)) return true;
        return false;
    }

    boolean oreSurveyComplete() { return prospected; }
    int surveyedOres() { return veins.left(); }

    boolean toggle(Player actor) {
        if (!allowed(actor) || !(level instanceof ServerLevel server)) return false;
        if (job == null) {
            var plan = plan(server);
            if (plan.datum < plan.bottom) return false;
            job = new OpenPitJob(worldPosition, owner, false, 0, plan.datum, OpenPitJob.UNSURVEYED, 0,
                    new BitSet(), new BitSet());
            restartSurvey(plan);
        } else {
            job = new OpenPitJob(worldPosition, owner, !job.paused(), job.lift(), job.layer(), job.top(), job.hill(),
                    job.done(), job.left());
        }
        setChanged();
        return true;
    }

    void survey(ServerLevel level) {
        if (job == null || job.paused()) return;
        var plan = plan(level);
        // No tickets or forced chunk generation in the survey startup slice.
        for (long pos : plan.chunks()) {
            if (level.getChunkSource().getChunkNow(ChunkPos.getX(pos), ChunkPos.getZ(pos)) == null) return;
        }
        if (ores != modules.oresOnly()) {
            restartSurvey(plan);
            job = new OpenPitJob(worldPosition, owner, false, 0, plan.datum, OpenPitJob.UNSURVEYED, 0,
                    new BitSet(), new BitSet());
            setChanged();
        }
        if (job.top() != OpenPitJob.UNSURVEYED) {
            if (ores && !prospected && veins.scan(level, plan)) {
                prospected = true;
                var done = job.done();
                veins.markEmpty(done, plan.tiles(0));
                job = new OpenPitJob(worldPosition, owner, false, 0, job.layer(), job.top(), job.hill(), done, job.left());
                setChanged();
            }
            return;
        }
        int limit = Math.min(plan.datum + OpenPitPlan.RISE, level.getMaxBuildHeight() - 1);
        int width = plan.rim.width();
        int end = Math.min(plan.rim.cells(), surveyed + 512);
        for (; surveyed < end; surveyed++) {
            int x = plan.rim.x0() + surveyed % width, z = plan.rim.z0() + surveyed / width;
            int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            for (int y = limit + 1; y <= Math.min(limit + 3, surface); y++) {
                if (!passable(level, new BlockPos(x, y, z))) { stopSurvey(); return; }
            }
            int y = Math.min(surface, limit);
            while (y > plan.datum && level.getBlockState(new BlockPos(x, y, z)).isAir()) y--;
            surveyTop = Math.max(surveyTop, y);
            hill += Math.max(0, y - plan.datum);
        }
        if (surveyed < plan.rim.cells()) return;
        for (int y = plan.gate.getY(); y <= Math.min(surveyTop + 3, level.getMaxBuildHeight() - 1); y++) {
            if (!passable(level, plan.gate.atY(y))) { stopSurvey(); return; }
        }
        int lift = ores ? 0 : plan.firstLift(surveyTop);
        job = new OpenPitJob(worldPosition, owner, false, lift, plan.high(lift), surveyTop, hill, job.done(), job.left());
        setChanged();
    }

    private void restartSurvey(OpenPitPlan plan) {
        ores = modules.oresOnly();
        prospected = false;
        veins.reset();
        surveyed = hill = 0;
        surveyTop = plan.datum;
    }

    private void stopSurvey() {
        job = null;
        veins.reset();
        prospected = false;
        setChanged();
    }

    private static boolean passable(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.saveAdditional(tag, regs);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putInt("width", settings.width());
        tag.putInt("length", settings.length());
        tag.putInt("depth", settings.depth());
        tag.putInt("step", settings.step());
        tag.putInt("offset", settings.offset());
        modules.save(regs, tag);
        tag.putBoolean("ores", ores);
        if (job != null) job.write(tag);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.loadAdditional(tag, regs);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        settings = tag.contains("width") ? new OpenPitPlan.Settings(tag.getInt("width"), tag.getInt("length"), tag.getInt("depth"),
                tag.getInt("step"), tag.getInt("offset")).clamp(OpenPitPlan.SIDE_LIMIT, 4096) : OpenPitPlan.Settings.DEFAULT;
        modules.load(regs, tag);
        ores = tag.getBoolean("ores");
        veins.reset();
        prospected = false;
        var data = OpenPitJob.read(tag, worldPosition);
        // This port never resumes a saved running job until the owner explicitly reauthorizes it.
        job = data == null ? null : new OpenPitJob(worldPosition, data.owner(), true, data.lift(), data.layer(),
                data.top(), data.hill(), data.done(), data.left());
        surveyed = hill = 0;
        surveyTop = worldPosition.getY() - 1;
    }
}
