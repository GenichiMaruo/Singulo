package io.github.genichimaruo.singulo.ruin;

import static io.github.genichimaruo.singulo.ruin.SunkenWorldgenProbe.at;
import static io.github.genichimaruo.singulo.ruin.SunkenWorldgenProbe.check;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.storage.LevelResource;

/** Assertions on the live registered start, never a second copy of its progression logic. */
final class SunkenAlarmChecks {
    private final ServerLevel level;
    private final BlockPos core, gate, lamp, hull, glass;
    private final BlockState shellState, glassState;
    private final Path receipt;
    private UUID challenger;
    private int remaining;
    private UUID guard, previous;
    private long started;

    SunkenAlarmChecks(ServerLevel level, PoolElementStructurePiece piece) {
        this.level = level;
        core = at(piece, new BlockPos(31, 8, 30));
        gate = at(piece, new BlockPos(31, 9, 53));
        hull = at(piece, new BlockPos(9, 17, 29));
        glass = at(piece, new BlockPos(9, 9, 24));
        lamp = at(piece, new BlockPos(11, 18, 25));
        receipt = level.getServer().getWorldPath(LevelResource.ROOT).resolve("sunken-alarm.txt");
        if (SunkenWorldgenProbe.RESUME_ALARM) {
            // Test expectations only. Neither the core nor the actor is restored from this receipt.
            List<String> lines;
            try {
                lines = Files.readAllLines(receipt);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
            check(lines.size() == 9 && Long.parseLong(lines.get(8)) < jvmStarted(), "Expected a complete checkpoint from a previous JVM");
            challenger = UUID.fromString(lines.get(0));
            guard = UUID.fromString(lines.get(1));
            started = Long.parseLong(lines.get(2));
            remaining = Integer.parseInt(lines.get(3));
            shellState = original(PressurePalette.HULL, lines.get(4));
            glassState = original(PressurePalette.GLASS, lines.get(5));
            var data = level.getBlockEntity(core).saveWithoutMetadata(level.registryAccess());
            check(lines.get(6).equals(data.getUUID("fabric_core_identity").toString())
                    && Long.parseLong(lines.get(7)) == level.getGameTime()
                    && data.getBoolean("intrusion_alarm") && started == data.getLong("intrusion_started")
                    && guard.equals(data.getUUID("boss")) && light("ruin_lamp_crimson")
                    && !level.getBlockState(hull).is(PressurePalette.HULL)
                    && !level.getBlockState(glass).is(PressurePalette.GLASS), "Lost saved alarm before first tick");
            System.out.println("SINGULO_SUNKEN_ALARM_RESTORED jvm=" + jvmStarted() + " " + lines);
        } else {
            shellState = level.getBlockState(hull);
            glassState = level.getBlockState(glass);
            check(shellState.is(PressurePalette.HULL) && glassState.is(PressurePalette.GLASS)
                    && light("ruin_lamp"), "Missing authored shell or room lamp");
        }
    }

    private static long jvmStarted() {
        return java.lang.management.ManagementFactory.getRuntimeMXBean().getStartTime();
    }

    private static BlockState original(Block block, String expected) {
        return block.getStateDefinition().getPossibleStates().stream()
                .filter(state -> state.toString().equals(expected)).findFirst().orElseThrow();
    }

    UUID playerId() {
        return challenger == null ? UUID.randomUUID() : challenger;
    }

    void checkpoint(GuardianCoreBlockEntity host, UUID player) {
        var data = host.saveWithoutMetadata(level.registryAccess());
        int ticks = host.activeLeviathan(level).emergeTicks();
        check(ticks > 0 && ticks < ErgosphereLeviathan.EMERGE_TICKS && started < level.getGameTime(),
                "Expected a running alarm and emerging guardian");
        var lines = List.of(player.toString(), guard.toString(), Long.toString(started), Integer.toString(ticks),
                shellState.toString(), glassState.toString(), data.getUUID("fabric_core_identity").toString(),
                Long.toString(level.getGameTime()), Long.toString(jvmStarted()));
        try {
            Files.write(receipt, lines, StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        System.out.println("SINGULO_SUNKEN_ALARM_CHECKPOINT " + lines);
    }

    void resumed(GuardianCoreBlockEntity host, List<ErgosphereLeviathan> actors) {
        raised(host, actors);
        int left = host.activeLeviathan(level).emergeTicks();
        check(left > 0 && left <= remaining, "Lost guardian emergence on restart");
        System.out.println("SINGULO_SUNKEN_ALARM_LIVE guard=" + guard + " started=" + started
                + " savedEmerge=" + remaining + " liveEmerge=" + left);
    }

    private boolean light(String id) {
        return level.getBlockState(lamp).is(BuiltInRegistries.BLOCK.getOptional(SinguloFabric.id(id)).orElseThrow());
    }

    void breach() {
        // Same two deliberately broken materials as the v0.30.1 intrusion fixture.
        for (var p : List.of(hull, glass)) {
            check(level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL), "Could not damage " + p);
        }
    }

    void noRoll(GuardianCoreBlockEntity host, RuinCacheBlockEntity cache) {
        var tag = cache.saveWithoutMetadata(level.registryAccess());
        check(host.linkedVault() == null && cache.isSealed() && cache.isEmpty() && !tag.getBoolean("filled")
                && !tag.hasUUID("fabric_guardian_owner") && !tag.hasUUID("fabric_guardian_vault"),
                "Purge mode rolled, opened or claimed the vault");
    }

    void raised(GuardianCoreBlockEntity host, List<ErgosphereLeviathan> actors) {
        var boss = host.activeLeviathan(level);
        var data = host.saveWithFullMetadata(level.registryAccess());
        check(data.getBoolean("intrusion_alarm") && gate.equals(PressureRoomSeal.openWiredGate(level, core))
                && light("ruin_lamp_crimson") && !RuinRelayBlockEntity.completedForGate(level, core, gate),
                "Purge did not open the emergency exit independently of relays");
        double normal = BossScaling.baseHealth(ErgosphereLeviathan.HEALTH * (BossScaling.hardMode() ? 1 : 0.625));
        check(boss != null && boss.intruderGuard() && !boss.awakened() && boss.form() == 1
                && actors.equals(List.of(boss)) && core.equals(boss.home())
                && Math.abs(boss.effectiveMaxHealth() / normal - 20) < 0.01 && !boss.shouldDropLoot(),
                "Wrong purge guardian or reward policy");
        if (guard == null) {
            guard = boss.getUUID();
            started = data.getLong("intrusion_started");
            check(!guard.equals(previous) && started == level.getGameTime() && started % 10 == 0,
                    "Unexpected guard reuse or alarm cadence");
            var restored = BlockEntity.loadStatic(core, level.getBlockState(core), data, level.registryAccess());
            check(restored instanceof GuardianCoreBlockEntity, "Alarm core failed to deserialize");
            var saved = restored.saveWithoutMetadata(level.registryAccess());
            check(saved.getBoolean("intrusion_alarm") && saved.getLong("intrusion_started") == started
                    && saved.getUUID("boss").equals(guard)
                    && saved.getUUID("fabric_core_identity").equals(data.getUUID("fabric_core_identity")),
                    "Lost live alarm fields during BE round trip");
            System.out.println("SINGULO_SUNKEN_ALARM_STARTED tick=" + started + " guard=" + guard);
        }
        check(guard.equals(boss.getUUID()) && started == data.getLong("intrusion_started"), "Repeated or reset purge");
    }

    void cleared(GuardianCoreBlockEntity host, boolean solved) {
        var data = host.saveWithoutMetadata(level.registryAccess());
        check(guard != null && level.getEntity(guard) == null && host.encounterId() == null
                && !data.getBoolean("intrusion_alarm") && data.getLong("intrusion_started") == started
                && light("ruin_lamp") && level.getBlockState(hull).equals(shellState)
                && level.getBlockState(glass).equals(glassState), "Guard, light, hull or alarm survived clearance");
        previous = guard;
        guard = null;
        System.out.println("SINGULO_SUNKEN_ALARM_CLEARED completed=" + solved + " guard=" + previous);
    }
}
