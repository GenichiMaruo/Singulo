package io.github.genichimaruo.singulo.construction;

import java.util.BitSet;
import java.util.UUID;
import io.github.genichimaruo.singulo.fabric.ShieldTower;
import net.fabricmc.fabric.api.transfer.v1.item.InventoryStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

public final class OpenPitStationBlockEntity extends BlockEntity {
    private OpenPitPlan.Settings settings = OpenPitPlan.Settings.DEFAULT;
    private UUID owner;
    private OpenPitJob job;
    private final StationModules modules = new StationModules(true, this::setChanged);
    private final PitOres veins = new PitOres();
    private boolean ores, prospected;
    private static final int OUTPUT_SLOTS = 18, CAPACITY = 1_000_000, DEFAULT_MINE_FE = 100;
    private final net.minecraft.core.NonNullList<net.minecraft.world.item.ItemStack> output =
            net.minecraft.core.NonNullList.withSize(OUTPUT_SLOTS, net.minecraft.world.item.ItemStack.EMPTY);
    private io.github.genichimaruo.singulo.fabric.PelletPress press =
            new io.github.genichimaruo.singulo.fabric.PelletPress();
    private long mined, discarded;
    private record WaitingOre(BlockPos pos, BlockState state, java.util.List<net.minecraft.world.item.ItemStack> drops) {}
    private WaitingOre awaitingSpace;
    private final team.reborn.energy.api.base.SimpleEnergyStorage power =
            new team.reborn.energy.api.base.SimpleEnergyStorage(CAPACITY, 64_000, 0) {
        @Override protected void onFinalCommit() { setChanged(); }
    };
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
                && server.mayInteract(actor, worldPosition)
                && !io.github.genichimaruo.singulo.fabric.ShieldTower.locked(server, worldPosition, actor)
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
            press.restart();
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

    team.reborn.energy.api.EnergyStorage power() { return power; }

    long mined() { return mined; }

    long discarded() { return discarded; }

    net.minecraft.world.item.ItemStack output(int slot) { return output.get(slot).copy(); }

    /** A removed station must not strand its installed modules or already mined output. */
    void recoverContents(ServerLevel server) {
        if (owner == null) return;
        var recovery = io.github.genichimaruo.singulo.android.PendingConstructionCargo.get(server.getServer());
        for (int slot = 0; slot < StationModules.SLOTS; slot++) recovery.keep(owner, modules.remove(slot, false));
        for (int slot = 0; slot < OUTPUT_SLOTS; slot++) {
            recovery.keep(owner, output.set(slot, net.minecraft.world.item.ItemStack.EMPTY));
        }
        // Pending rolls belong to an intact ore block, not to the station.
        awaitingSpace = null;
        crew = null;
        job = null;
        setChanged();
    }

    void routeOutput(ServerLevel server) {
        if (owner != null && server.getPlayerByUUID(owner) instanceof net.minecraft.server.level.ServerPlayer actor)
            routeOutput(server, actor);
    }

    /** Isolated profile: bounded outlet below the pit. Never open or resolve an unknown inventory. */
    boolean routeOutput(ServerLevel server, Player actor) {
        if (level != server || !allowed(actor) || !actor.mayBuild()
                || output.stream().allMatch(net.minecraft.world.item.ItemStack::isEmpty)) return false;
        var pos = worldPosition.below();
        if (server.isOutsideBuildHeight(pos) || !server.isLoaded(pos) || !server.getWorldBorder().isWithinBounds(pos)
                || !server.mayInteract(actor, pos) || ShieldTower.locked(server, pos, actor)
                || !server.getBlockState(pos).is(Blocks.BARREL)
                || !(server.getBlockEntity(pos) instanceof BarrelBlockEntity barrel) || barrel.isRemoved()) return false;
        var data = barrel.saveWithoutMetadata(server.registryAccess());
        // Do not unpack generated loot or bypass a vanilla lock with automation.
        if (data.contains("LootTable") || data.contains("Lock")) return false;
        // Direct vanilla adapter, not a mod-provided lookup that may run arbitrary callbacks.
        var storage = InventoryStorage.of(barrel, Direction.UP);
        for (int slot = 0; slot < OUTPUT_SLOTS; slot++) {
            var stack = output.get(slot);
            if (stack.isEmpty()) continue;
            try (var tx = Transaction.openOuter()) {
                long moved = storage.insert(ItemVariant.of(stack), stack.getCount(), tx);
                if (moved == 0) continue;
                if (!allowed(actor) || !server.isLoaded(pos) || barrel.isRemoved()
                        || server.getBlockEntity(pos) != barrel || !server.getBlockState(pos).is(Blocks.BARREL)
                        || !server.mayInteract(actor, pos) || ShieldTower.locked(server, pos, actor)) return false;
                // Final commit may notify neighbors. Debit first so station teardown cannot recover forwarded items.
                output.set(slot, moved == stack.getCount() ? net.minecraft.world.item.ItemStack.EMPTY
                        : stack.copyWithCount(stack.getCount() - (int) moved));
                tx.commit();
            }
            if (!isRemoved()) setChanged();
            return true;
        }
        return false;
    }

    void openOutput(Player actor) {
        if (!allowed(actor)) return;
        actor.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, viewer) ->
                allowed(viewer) ? new OpenPitOutputMenu(id, inv, outputView(), this::allowed) : null,
                getBlockState().getBlock().getName()));
    }

    private net.minecraft.world.Container outputView() {
        return new net.minecraft.world.SimpleContainer(OUTPUT_SLOTS) {
            @Override public net.minecraft.world.item.ItemStack getItem(int slot) { return output.get(slot); }
            @Override public net.minecraft.world.item.ItemStack removeItem(int slot, int count) {
                var stack = net.minecraft.world.ContainerHelper.removeItem(output, slot, count);
                if (!stack.isEmpty()) setChanged();
                return stack;
            }
            // Output has no insertion path, even when an empty remainder clears a slot.
            @Override public void setItem(int slot, net.minecraft.world.item.ItemStack stack) {
                if (stack.isEmpty()) { output.set(slot, stack); setChanged(); }
            }
            @Override public boolean canPlaceItem(int slot, net.minecraft.world.item.ItemStack stack) { return false; }
            @Override public void setChanged() { OpenPitStationBlockEntity.this.setChanged(); }
            @Override public boolean stillValid(Player actor) { return allowed(actor); }
        };
    }

    private UUID crew;

    /** Experimental ore-only crew: one eligible nearby worker, with no chunk tickets. */
    void recruit(ServerLevel server) {
        if (!oreJobReady() || server.getGameTime() % 20 != 0) return;
        if (veins.left() == 0) { crew = null; return; }
        if (crew != null && server.getEntity(crew) instanceof io.github.genichimaruo.singulo.android.RuinAndroid worker
                && worker.hasPitAssignment(this)) return;
        crew = null;
        for (var worker : server.getEntitiesOfClass(io.github.genichimaruo.singulo.android.RuinAndroid.class,
                new net.minecraft.world.phys.AABB(worldPosition).inflate(8), a -> a.canStartPitWork(owner))) {
            crew = worker.getUUID();
            if (worker.bindPit(this, owner)) return;
        }
        crew = null;
    }

    /** Resolve the current entrance from the live owner and orientation, never from saved destination coordinates. */
    public BlockPos returnGate(io.github.genichimaruo.singulo.android.RuinAndroid worker) {
        return level instanceof ServerLevel server && worker.level() == server && owner != null && owner.equals(worker.owner())
                && !isRemoved() && server.isLoaded(worldPosition) && server.getBlockEntity(worldPosition) == this
                ? plan(server).gate : null;
    }

    public boolean employs(io.github.genichimaruo.singulo.android.RuinAndroid worker) {
        return level instanceof ServerLevel server && worker.level() == server && worker.getUUID().equals(crew)
                && owner != null && owner.equals(worker.owner()) && oreJobReady() && !isRemoved()
                && server.isLoaded(worldPosition) && server.getBlockEntity(worldPosition) == this;
    }

    public static boolean isWorkOre(BlockState state) { return PitOres.ore(state); }

    public BlockPos oreTarget(io.github.genichimaruo.singulo.android.RuinAndroid worker) {
        if (!employs(worker) || !(level instanceof ServerLevel server)) return null;
        var plan = plan(server);
        BlockPos nearest = null;
        double best = 16 * 16;
        for (int i = 0; i < plan.tiles(0); i++) {
            var positions = veins.tile(i);
            if (positions.isEmpty()) continue;
            var at = BlockPos.of(positions.getLong(positions.size() - 1));
            double d = worker.distanceToSqr(at.getCenter());
            if (d < best && server.isLoaded(at) && PitOres.ore(server.getBlockState(at))) {
                nearest = at;
                best = d;
            }
        }
        return nearest;
    }

    public boolean extractAssignedOre(io.github.genichimaruo.singulo.android.RuinAndroid worker, BlockPos at) {
        if (!canMineHere(worker, at) || !(level instanceof ServerLevel server)
                || !at.equals(oreTarget(worker))) return false;
        var player = server.getPlayerByUUID(owner);
        return player instanceof net.minecraft.server.level.ServerPlayer online && extractOre(online, at, worker);
    }

    private boolean canMineHere(io.github.genichimaruo.singulo.android.RuinAndroid worker, BlockPos at) {
        return worker.hasPitAssignment(this) && worker.distanceToSqr(at.getCenter()) <= 6.25;
    }

    /** Direct helper used by the isolated transaction test; Android work goes through crew authorization. */
    boolean extractOre(net.minecraft.server.level.ServerPlayer actor, BlockPos at) {
        return extractOre(actor, at, null);
    }

    private boolean extractOre(net.minecraft.server.level.ServerPlayer actor, BlockPos at,
                               io.github.genichimaruo.singulo.android.RuinAndroid worker) {
        if (!allowed(actor) || (worker != null && !canMineHere(worker, at)) || !(level instanceof ServerLevel server) || !oreJobReady() || !server.isLoaded(at)) return false;
        var plan = plan(server);
        int lift = plan.liftAt(at.getY());
        if (lift > plan.lastLift() || at.getY() < plan.low(plan.lastLift())
                || !plan.rim.contains(at.getX(), at.getZ()) || !plan.area(lift).contains(at.getX(), at.getZ())) return false;
        int tile = plan.tileAt(0, at.getX(), at.getZ());
        var candidates = veins.tile(tile);
        if (candidates.isEmpty() || candidates.getLong(candidates.size() - 1) != at.asLong()) return false;
        var old = server.getBlockState(at);
        if (!PitOres.ore(old) || old.hasBlockEntity() || old.getDestroySpeed(server, at) < 0
                || !server.mayInteract(actor, at) || !actor.mayUseItemAt(at, net.minecraft.core.Direction.UP,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE))
                || !net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.invoker()
                        .beforeBlockBreak(server, actor, at, old, null)) return false;
        int cost = modules.miningFe(DEFAULT_MINE_FE * StationModules.ORE_FE);
        if (power.amount < cost || !oreJobReady() || !allowed(actor) || (worker != null && !canMineHere(worker, at)) || !server.isLoaded(at) || server.getBlockState(at) != old) return false;
        var pending = output.stream().map(net.minecraft.world.item.ItemStack::copy)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        var tool = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        var claim = awaitingSpace;
        var drops = claim != null && claim.pos().equals(at) && claim.state() == old ? claim.drops()
                : net.minecraft.world.level.block.Block.getDrops(old, server, at, null, worker == null ? actor : worker, tool);
        var nextPress = modules.converts() ? press.copy() : null;
        long rejected = 0;
        for (var stack : drops) {
            if (modules.discards(stack)) {
                int routing = nextPress == null ? 0 : planConversion(server, nextPress, pending, stack);
                if (routing < 0) {
                    awaitingSpace = new WaitingOre(at.immutable(), old, drops);
                    return false;
                }
                if (routing == 0) rejected += stack.getCount();
            } else if (!planInsertion(pending, stack)) {
                awaitingSpace = new WaitingOre(at.immutable(), old, drops);
                return false;
            }
        }
        if (!oreJobReady() || !allowed(actor) || (worker != null && !canMineHere(worker, at)) || !server.isLoaded(at) || server.getBlockState(at) != old
                || power.amount < cost || !server.setBlock(at, PitOres.host(server, at, old),
                        net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE))
            return false;
        awaitingSpace = null;
        power.amount -= cost;
        if (nextPress != null) press = nextPress;
        for (int i = 0; i < OUTPUT_SLOTS; i++) output.set(i, pending.get(i));
        candidates.removeLong(candidates.size() - 1);
        var done = job.done();
        if (candidates.isEmpty()) done.set(tile);
        job = new OpenPitJob(worldPosition, owner, false, job.lift(), job.layer(), job.top(), job.hill(), done, job.left());
        mined++;
        discarded += Math.min(Long.MAX_VALUE - discarded, rejected);
        setChanged();
        return true;
    }

    private boolean oreJobReady() {
        return ores && prospected && job != null && !job.paused() && modules.oresOnly();
    }

    // Test capacity before compressing; very large datapack mass values must not
    // create unbounded stacks or consume ore, energy, or accumulated mass.
    // Return -1 when blocked, 0 for massless discard, and 1 when converted.
    static int planConversion(ServerLevel level, io.github.genichimaruo.singulo.fabric.PelletPress next,
                              java.util.List<net.minecraft.world.item.ItemStack> pending,
                              net.minecraft.world.item.ItemStack stack) {
        var item = io.github.genichimaruo.singulo.fabric.PelletPress.pellet();
        int count = next.forecast(level, java.util.List.of(stack));
        if (count > 0) {
            var pellets = new net.minecraft.world.item.ItemStack(item);
            if (count > pending.size() * pellets.getMaxStackSize()
                    || !planInsertion(pending, pellets.copyWithCount(count))) return -1;
        }
        return next.press(level, stack, ignored -> {}) ? 1 : 0;
    }

    private static boolean planInsertion(java.util.List<net.minecraft.world.item.ItemStack> slots,
                                         net.minecraft.world.item.ItemStack stack) {
        int left = stack.getCount();
        for (int i = 0; i < slots.size() && left > 0; i++) {
            var old = slots.get(i);
            if (old.isEmpty() || !net.minecraft.world.item.ItemStack.isSameItemSameComponents(old, stack)) continue;
            int n = Math.min(left, old.getMaxStackSize() - old.getCount());
            if (n > 0) { old.grow(n); left -= n; }
        }
        for (int i = 0; i < slots.size() && left > 0; i++) if (slots.get(i).isEmpty()) {
            int n = Math.min(left, stack.getMaxStackSize());
            slots.set(i, stack.copyWithCount(n));
            left -= n;
        }
        return left == 0;
    }

    private void restartSurvey(OpenPitPlan plan) {
        ores = modules.oresOnly();
        prospected = false;
        awaitingSpace = null;
        veins.reset();
        surveyed = hill = 0;
        surveyTop = plan.datum;
    }

    private void stopSurvey() {
        job = null;
        awaitingSpace = null;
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
        tag.putInt("energy", (int) power.amount);
        tag.putLong("mined", mined);
        tag.putLong("discarded", discarded);
        press.saveMass(tag);
        press.saveCounts(tag);
        var inventory = new CompoundTag();
        inventory.putInt("Size", OUTPUT_SLOTS);
        var entries = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < OUTPUT_SLOTS; i++) if (!output.get(i).isEmpty()) {
            var entry = (CompoundTag) output.get(i).save(regs);
            entry.putInt("Slot", i);
            entries.add(entry);
        }
        inventory.put("Items", entries);
        tag.put("items", inventory);
        tag.putBoolean("ores", ores);
        if (job != null) job.write(tag);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.loadAdditional(tag, regs);
        crew = null;
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
        settings = tag.contains("width") ? new OpenPitPlan.Settings(tag.getInt("width"), tag.getInt("length"), tag.getInt("depth"),
                tag.getInt("step"), tag.getInt("offset")).clamp(OpenPitPlan.SIDE_LIMIT, 4096) : OpenPitPlan.Settings.DEFAULT;
        modules.load(regs, tag);
        power.amount = Math.clamp(tag.getInt("energy"), 0, CAPACITY);
        mined = Math.max(0, tag.getLong("mined"));
        discarded = Math.max(0, tag.getLong("discarded"));
        press.load(tag);
        output.clear();
        for (var raw : tag.getCompound("items").getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            int slot = entry.getInt("Slot");
            if (slot >= 0 && slot < OUTPUT_SLOTS && output.get(slot).isEmpty())
                output.set(slot, net.minecraft.world.item.ItemStack.parse(regs, entry).orElse(net.minecraft.world.item.ItemStack.EMPTY));
        }
        ores = tag.getBoolean("ores");
        awaitingSpace = null;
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
