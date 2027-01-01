package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;

/** v0.30.1 IntrusionAlarm, scoped to the registered sphere in the dedicated profile. */
final class SunkenIntrusionAlarm implements GuardianCoreBlockEntity.Alarm {
    private static final PressureRoomSeal.Room ROOM = PressureRoomSeal.Room.SPHERE;
    private static final int REPEAT_INTERVAL = 40, MESSAGE_RADIUS = 48;
    private boolean active;
    private long startedAt;

    // The host polls at game time % 10 == 0, including while a guard is alive.
    @Override public boolean suppressWake(ServerLevel level, GuardianCoreBlockEntity host) {
        if (!active && host.encounterId() != null) return false;
        var core = host.getBlockPos();
        if (!PressureRoomSeal.pressureRoom(level, core, ROOM)) return active;
        var inside = intruders(level, core);
        if (!active && inside.isEmpty()) return false;
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(SinguloFabric.id(ROOM.ruin));
        if (structure == null) return active;
        var chunk = level.getChunkSource().getChunkNow(core.getX() >> 4, core.getZ() >> 4);
        if (chunk == null) return true;
        if (chunk.getReferencesForStructure(structure).isEmpty()) return active;
        // Do not ask StructureManager to resolve an unloaded reference on the alarm path.
        var start = FrameDragPalette.loadedStart(level, structure, core);
        var gate = PressureRoomSeal.gate(level, core, ROOM);
        if (start == null || gate == null || FrameDragPalette.loadedStart(level, structure, gate) != start
                || PressureRoomSeal.wiredRoute(level, core) == PressureRoomSeal.Route.INCOMPLETE) return true;
        Direction forward = Direction.getNearest(gate.getX() - core.getX(), 0, gate.getZ() - core.getZ());
        if (!active) {
            // Original facilityLock always returns a lock for a closed pressure gate.
            if (!PressureRoomSeal.closed(level, gate)) return false;
            var cache = host.sunkenCache(level, gate);
            if (cache != null && FrameDragPalette.loadedStart(level, structure, cache.getBlockPos()) == start
                    && roomLoaded(level, core)) start(level, core, gate, host, inside);
            return true;
        }

        var progress = progress(level, start, gate, forward);
        boolean completed = progress == Progress.COMPLETE;
        if (completed || progress == Progress.INCOMPLETE && inside.isEmpty() && !inDoorway(level, gate)) {
            if (!roomLoaded(level, core) || !entitiesLoaded(level, core)) return true;
            if (!completed && !restoreHull(level, core, forward)) return true;
            finish(level, core, gate, host, !completed);
            return !completed;
        }
        if ((level.getGameTime() - startedAt) % REPEAT_INTERVAL == 0) {
            level.playSound(null, gate, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 3.0F, 0.6F);
            level.playSound(null, core.above(4), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 3.0F, 0.5F);
            for (ServerPlayer p : inside) {
                p.displayClientMessage(Component.translatable("gui.singulo.intrusion.warning"), true);
            }
        }
        return true;
    }

    private enum Progress { UNKNOWN, INCOMPLETE, COMPLETE }

    private static Progress progress(ServerLevel level, StructureStart start, BlockPos gate, Direction forward) {
        // The registered jigsaw piece rotates without a mirror. An unavailable station
        // is not proof of failure: never reseal on a partially read completion.
        var layout = LeviathanEncounter.stations();
        if (layout.size() != ROOM.relays) return Progress.UNKNOWN;
        boolean missing = false;
        for (var station : layout.entrySet()) {
            var d = station.getValue();
            var pos = gate.relative(forward.getCounterClockWise(), d.getX()).above(d.getY()).relative(forward, d.getZ());
            if (FrameDragPalette.loadedStart(level, start.getStructure(), pos) != start
                    || !(level.getBlockEntity(pos) instanceof RuinRelayBlockEntity relay)
                    || !station.getKey().equals(relay.mode())) {
                missing = true;
            } else if (!relay.active()) return Progress.INCOMPLETE;
        }
        return !missing && RuinRelayBlockEntity.completedNetwork(level, gate, start.getBoundingBox(), forward, false)
                ? Progress.COMPLETE : Progress.UNKNOWN;
    }

    private static boolean roomLoaded(ServerLevel level, BlockPos core) {
        int radius = ROOM.lightRadius + 1; // Include the gate and the neighbour-update margin.
        return level.hasChunksAt(core.getX() - radius, core.getZ() - radius, core.getX() + radius, core.getZ() + radius);
    }

    // A missing UUID may still be arriving from entity storage after a restart.
    // Do not forget the guard or treat a not-yet-loaded doorway as empty.
    private static boolean entitiesLoaded(ServerLevel level, BlockPos core) {
        int r = ErgosphereLeviathan.ARENA;
        for (int x = (core.getX() - r) >> 4; x <= (core.getX() + r) >> 4; x++) {
            for (int z = (core.getZ() - r) >> 4; z <= (core.getZ() + r) >> 4; z++) {
                if (!level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
            }
        }
        return true;
    }

    private void start(ServerLevel level, BlockPos core, BlockPos gate, GuardianCoreBlockEntity host, List<ServerPlayer> inside) {
        active = true;
        startedAt = level.getGameTime();
        host.setChanged();
        setLights(level, core, true);
        if (setGate(level, gate, true) > 0) {
            level.playSound(null, gate, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 2.0F, 0.5F);
        }
        host.spawnIntruderGuard(level);
        level.playSound(null, core.above(4), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 2.0F, 0.6F);
        for (ServerPlayer p : inside) {
            p.displayClientMessage(Component.translatable("gui.singulo.intrusion.alarm"), false);
            p.displayClientMessage(Component.translatable("gui.singulo.intrusion.warning"), true);
        }
    }

    private void finish(ServerLevel level, BlockPos core, BlockPos gate, GuardianCoreBlockEntity host, boolean close) {
        active = false;
        host.setChanged();
        setLights(level, core, false);
        host.dismissIntruderGuard(level);
        if (close && setGate(level, gate, false) > 0) {
            level.playSound(null, gate, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 2.0F, 0.5F);
            for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, new AABB(gate).inflate(MESSAGE_RADIUS))) {
                p.displayClientMessage(Component.translatable("gui.singulo.intrusion.cleared"), false);
            }
        }
    }

    private static int setGate(ServerLevel level, BlockPos gate, boolean open) {
        int changed = 0;
        for (BlockPos p : BlockPos.betweenClosed(gate.offset(-1, 0, -1), gate.offset(1, 3, 1))) {
            var state = level.getBlockState(p);
            if (state.is(RuinRelayBlockEntity.BULKHEAD) && state.getValue(BulkheadBlock.WIRED)
                    && state.getValue(BulkheadBlock.OPEN) != open) {
                level.setBlock(p, state.setValue(BulkheadBlock.OPEN, open), Block.UPDATE_ALL);
                changed++;
            }
        }
        return changed;
    }

    // Resolve the actual template on retreat, never from a generated substitute or stale world cache.
    private static boolean restoreHull(ServerLevel level, BlockPos core, Direction forward) {
        var template = level.getStructureManager().get(SinguloFabric.id("ruins/sunken_reactor_antechamber"));
        if (template.isEmpty()) return false;
        var settings = new StructurePlaceSettings();
        var cores = template.get().filterBlocks(BlockPos.ZERO, settings, GuardianCoreBlockEntity.BLOCK);
        if (cores.size() != 1) return false;
        var origin = cores.getFirst().pos();
        var rotation = Rotation.NONE;
        for (var r : Rotation.values()) if (r.rotate(Direction.SOUTH) == forward) rotation = r;
        var hull = template.get().filterBlocks(BlockPos.ZERO, settings, PressurePalette.HULL);
        var glass = template.get().filterBlocks(BlockPos.ZERO, settings, PressurePalette.GLASS);
        if (hull.isEmpty() || glass.isEmpty()) return false;
        for (var part : List.of(hull, glass)) for (var info : part) {
            if (!level.isLoaded(core.offset(info.pos().subtract(origin).rotate(rotation)))) return false;
        }
        for (var part : List.of(hull, glass)) for (var info : part) {
            var pos = core.offset(info.pos().subtract(origin).rotate(rotation));
            var state = info.state().rotate(rotation);
            if (!level.getBlockState(pos).equals(state)) level.setBlock(pos, state, Block.UPDATE_ALL);
        }
        return true;
    }

    /** 閉じた隔壁の内側にいる挑戦者（生きていて、創造・観戦モードでない）。 */
    private static List<ServerPlayer> intruders(ServerLevel level, BlockPos core) {
        PressureRoomSeal.Room room = ROOM;
        int r = PressureRoomSeal.reach(room) + 2;
        return level.getEntitiesOfClass(ServerPlayer.class, new AABB(core).inflate(r, 30, r),
                p -> RuinBoss.challenger(p) && PressureRoomSeal.inside(core, room, p.position()));
    }

    /** 隔壁のマスに誰か立っているか（閉じると挟まるので待つ）。 */
    private static boolean inDoorway(ServerLevel level, BlockPos gate) {
        return !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new AABB(gate.offset(-1, 0, -1).getCenter(), gate.offset(1, 3, 1).getCenter()).inflate(0.5)).isEmpty();
    }

    /** 部屋の灯（遺構のランプ）を赤い警告灯に替える・戻す。 */
    private static void setLights(ServerLevel level, BlockPos core, boolean alarm) {
        PressureRoomSeal.Room room = ROOM;
        var lamp = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("ruin_lamp")).orElseThrow();
        var crimson = BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id("ruin_lamp_crimson")).orElseThrow();
        Block from = alarm ? lamp : crimson;
        var to = (alarm ? crimson : lamp).defaultBlockState();
        int r = room.lightRadius;
        int floor = PressureRoomSeal.floor(core, room);
        for (BlockPos p : BlockPos.betweenClosed(core.getX() - r, floor - 1, core.getZ() - r, core.getX() + r, floor + room.lightTop,
                core.getZ() + r)) {
            if (level.getBlockState(p).is(from) && PressureRoomSeal.shell(core, room, p)) {
                level.setBlock(p, to, Block.UPDATE_ALL);
            }
        }
    }

    @Override public void save(CompoundTag tag) {
        if (!active && startedAt == 0) return;
        tag.putBoolean("intrusion_alarm", active);
        tag.putLong("intrusion_started", startedAt);
    }

    @Override public void load(CompoundTag tag) {
        active = tag.getBoolean("intrusion_alarm");
        startedAt = tag.getLong("intrusion_started");
    }
}
