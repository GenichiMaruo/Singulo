package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.LevelResource;

/** Verify a vanilla-generated start before any optional interactions on a disposable copy. */
public final class SunkenWorldgenProbe implements ModInitializer {
    private static final String PHASE = System.getProperty("singulo.fabric.sunkenProbePhase", "");
    static final boolean SAVE_ALARM = PHASE.equals("alarm-save");
    static final boolean RESUME_ALARM = PHASE.equals("alarm-resume");
    private static final ResourceLocation ID = SinguloFabric.id("sunken_reactor");
    private static final String TEMPLATE = "ruins/sunken_reactor_antechamber";
    private static final int RINGS = 2;

    @Override
    public void onInitialize() {
        check((SAVE_ALARM || RESUME_ALARM || List.of("seed", "reopen", "encounter", "alarm").contains(PHASE))
                && System.getProperty("fabric-api.gametest") == null
                && Boolean.getBoolean("singulo.fabric.sunkenAntechamber")
                && Boolean.getBoolean("singulo.fabric.tierFourLoot"), "Dedicated Sunken probe required");
        GuardianCoreBlockEntity.alarmFactory = SunkenIntrusionAlarm::new;
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                inspect(server);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static void inspect(MinecraftServer server) throws IOException {
        var root = server.getWorldPath(LevelResource.ROOT).normalize();
        var marker = root.resolve("sunken-start.txt");
        boolean reopen = !PHASE.equals("seed");
        var level = server.overworld();
        var source = level.getChunkSource();
        var registry = level.registryAccess();
        check(root.getFileName().toString().equals("sunken-probe") && Files.exists(marker) == reopen
                && level.getSeed() == 284092L && source.getGenerator() instanceof NoiseBasedChunkGenerator
                && server.getWorldData().worldGenOptions().generateStructures(), "Unexpected world");
        var holder = registry.registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, ID));
        var sets = registry.registryOrThrow(Registries.STRUCTURE_SET);
        var set = sets.getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, ID));
        check(holder.value() instanceof AvoidingStructure wrapper && wrapper.inner() instanceof JigsawStructure
                && wrapper.type() == BuiltInRegistries.STRUCTURE_TYPE.getOptional(SinguloFabric.id("avoiding")).orElseThrow()
                && wrapper.biomes().size() > 0 && wrapper.avoid().size() == 2
                && set.structures().size() == 1 && set.structures().getFirst().structure().value() == holder.value()
                && set.placement() instanceof RandomSpreadStructurePlacement spread
                && spread.spacing() == 90 && spread.separation() == 36, "Unexpected Sunken wrapper or set");
        var avoids = ((AvoidingStructure) holder.value()).avoid();
        for (int i = 0; i < 2; i++) {
            var key = ResourceLocation.withDefaultNamespace(i == 0 ? "ancient_cities" : "trial_chambers");
            var other = avoids.get(i);
            check(other.chunks() == 12 && other.set().isBound()
                    && other.set().value() == sets.getOrThrow(ResourceKey.create(Registries.STRUCTURE_SET, key))
                    && other.set().value().placement() instanceof RandomSpreadStructurePlacement, "Missing avoidance " + key);
        }
        registry.registryOrThrow(Registries.TEMPLATE_POOL).getOrThrow(
                ResourceKey.create(Registries.TEMPLATE_POOL, SinguloFabric.id("ruins/sunken_reactor")));
        SunkenAntechamberGameTests.dependencies(level);
        var expected = authoredEntities(server);
        check(LeviathanEncounter.stations().size() == 4 && level.getForcedChunks().isEmpty(), "Unexpected relay layout or tickets");
        System.out.println("SINGULO_SUNKEN_REGISTRY_OK " + PHASE + " seed=284092 rings=" + RINGS);
        // A missing disk chunk must not be made good by the locator or a new FULL request.
        if (reopen) verifyDisk(level, Files.readAllLines(marker));

        var found = source.getGenerator().findNearestMapStructure(level, HolderSet.direct(holder), BlockPos.ZERO, RINGS, false);
        check(found != null && found.getSecond().value() == holder.value(), "No Sunken candidate within two spread rings");
        var cp = new ChunkPos(found.getFirst());
        check(set.placement().isStructureChunk(source.getGeneratorState(), cp.x, cp.z), "Off-grid locate " + cp);
        var start = level.getChunk(cp.x, cp.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(holder.value());
        check(start != null && start.isValid() && start.getChunkPos().equals(cp) && start.getPieces().size() == 1
                && start.getPieces().getFirst() instanceof PoolElementStructurePiece, "Missing or unexpected start " + cp);
        var piece = (PoolElementStructurePiece) start.getPieces().getFirst();
        var element = (CompoundTag) StructurePoolElement.CODEC.encodeStart(
                RegistryOps.create(NbtOps.INSTANCE, registry), piece.getElement()).getOrThrow();
        check(SinguloFabric.id(TEMPLATE).toString().equals(element.getString("location")), "Wrong pool element " + element);
        var box = piece.getBoundingBox();
        int x0 = box.minX() >> 4, x1 = box.maxX() >> 4, z0 = box.minZ() >> 4, z1 = box.maxZ() >> 4;
        check(box.getYSpan() == 36 && Set.of(68, 112).contains(box.getXSpan()) && box.getXSpan() * box.getZSpan() == 68 * 112
                && (x1 - x0 + 1) * (z1 - z0 + 1) <= 48, "Unexpected piece bounds " + box);
        String coordinates = cp.x + " " + cp.z + " " + x0 + " " + x1 + " " + z0 + " " + z1;
        System.out.println("SINGULO_SUNKEN_LOCATED " + coordinates + " origin=" + piece.getPosition() + " rotation=" + piece.getRotation());
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) level.getChunk(x, z);
        check(level.getChunk(cp.x, cp.z).getStartForStructure(holder.value()) == start, "Start changed during generation");
        verifySite(level, start, piece, expected);
        check(level.getForcedChunks().isEmpty(), "Unexpected forced chunks");
        String evidence = coordinates + "\n" + piece.getPosition().toShortString() + " " + piece.getRotation() + "\n";
        if (reopen) check(evidence.equals(Files.readString(marker)), "Different Sunken start after restart");
        else Files.writeString(marker, evidence, StandardOpenOption.CREATE_NEW);
        System.out.println("SINGULO_SUNKEN_WORLDGEN_OK " + PHASE + " " + cp + " BE=34 relays=0/4 closed=" + !RESUME_ALARM + " pending=2 vault=sealed");
        boolean alarm = SAVE_ALARM || RESUME_ALARM || PHASE.equals("alarm");
        if (PHASE.equals("encounter") || alarm) {
            String profile = RESUME_ALARM ? "alarm-save" : PHASE;
            check(root.toAbsolutePath().getParent().getFileName().toString().equals("run-sunken-registered-" + profile),
                    "Run the encounter on a separate copy only");
            new SunkenEncounterProbe(level, start, piece, alarm);
        } else {
            server.halt(false);
        }
    }

    private static Map<BlockPos, String> authoredEntities(MinecraftServer server) throws IOException {
        var file = SinguloFabric.id("structure/" + TEMPLATE + ".nbt");
        var bytes = SunkenAntechamberGameTests.original(server.getResourceManager().getResourceOrThrow(file).open(),
                SunkenAntechamberGameTests.TEMPLATE);
        var raw = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(64L << 20));
        var palette = raw.getList("palette", Tag.TAG_COMPOUND);
        var blocks = raw.getList("blocks", Tag.TAG_COMPOUND);
        check(palette.size() == 123 && blocks.size() == 74_283, "Missing original palette or blocks");
        String[] types = new String[palette.size()];
        for (int i = 0; i < palette.size(); i++) {
            var tag = palette.getCompound(i);
            var id = ResourceLocation.parse(tag.getString("Name"));
            var block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow();
            var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
            var values = tag.getCompound("Properties");
            var decoded = NbtUtils.writeBlockState(state).getCompound("Properties");
            for (String key : values.getAllKeys()) check(values.get(key).equals(decoded.get(key)), "Invalid " + id + "." + key);
            types[i] = SunkenAntechamberGameTests.TYPES.get(id.toString());
            check(state.is(block) && state.hasBlockEntity() == (types[i] != null), "Unexpected block " + id);
            if (types[i] != null) check(BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(
                    ResourceLocation.parse(types[i])).orElseThrow().isValid(state), "Unexpected BE type for " + id);
        }
        var result = new HashMap<BlockPos, String>();
        for (int i = 0; i < blocks.size(); i++) {
            var cell = blocks.getCompound(i);
            var type = types[cell.getInt("state")];
            if (type == null) continue;
            var p = cell.getList("pos", Tag.TAG_INT);
            result.put(new BlockPos(p.getInt(0), p.getInt(1), p.getInt(2)), type);
        }
        check(result.size() == 34, "Incomplete BE manifest");
        return result;
    }

    private static void verifySite(ServerLevel level, StructureStart start, PoolElementStructurePiece piece,
                                   Map<BlockPos, String> expected) {
        var core = at(piece, new BlockPos(31, 8, 30));
        var gate = at(piece, new BlockPos(31, 9, 53));
        var vault = at(piece, new BlockPos(31, 10, 16));
        var pending = new HashSet<>(Set.of(at(piece, new BlockPos(29, 10, 16)), at(piece, new BlockPos(43, 9, 109))));
        var relays = new HashMap<BlockPos, String>();
        LeviathanEncounter.stations().forEach((mode, delta) -> relays.put(
                gate.offset(StructureTemplate.transform(delta, Mirror.NONE, piece.getRotation(), BlockPos.ZERO)), mode));
        check(relays.size() == 4, "Overlapping relay positions");
        for (var entry : expected.entrySet()) {
            var pos = at(piece, entry.getKey());
            // Query vanilla references, never the relay's fallback search area.
            sameStart(level, start, pos);
            var be = level.getBlockEntity(pos);
            check(be != null && be.getBlockPos().equals(pos) && BuiltInRegistries.BLOCK_ENTITY_TYPE
                    .getKey(be.getType()).toString().equals(entry.getValue()), "Missing " + entry.getValue() + " at " + pos);
            if (be instanceof SealedContainerBlockEntity seal) {
                check(pending.remove(pos) && seal.tier() == 4 && seal.phase() == SealedContainerBlockEntity.Phase.SEALED
                        && seal.saveWithoutMetadata(level.registryAccess()).getBoolean("Loot") && seal.isEmpty(), "Seal at " + pos);
            }
        }
        sameStart(level, start, gate);
        check(level.getBlockEntity(core) instanceof GuardianCoreBlockEntity
                && start.getBoundingBox().equals(RuinRelayBlockEntity.structureAt(level, core))
                && gate.equals(PressureRoomSeal.gate(level, core, PressureRoomSeal.Room.SPHERE))
                && PressureRoomSeal.wiredRoute(level, core) == (RESUME_ALARM
                        ? PressureRoomSeal.Route.OPEN : PressureRoomSeal.Route.CLOSED), "Wrong core or gate " + gate);
        panels(level, piece, RESUME_ALARM);
        verifyUnsolved(level, relays, gate, pending, vault);
    }

    static void panels(ServerLevel level, PoolElementStructurePiece piece, boolean open) {
        for (var panel : BlockPos.betweenClosed(30, 9, 53, 32, 12, 53)) {
            var pos = at(piece, panel);
            var state = level.getBlockState(pos);
            check(state.is(RuinRelayBlockEntity.BULKHEAD) && state.getValue(BulkheadBlock.WIRED)
                    && state.getValue(BulkheadBlock.OPEN) == open, "Incomplete bulkhead at " + pos);
        }
    }

    private static void verifyUnsolved(ServerLevel level, Map<BlockPos, String> relays, BlockPos gate,
                                       Set<BlockPos> pending, BlockPos vault) {
        for (var entry : relays.entrySet()) {
            var pos = entry.getKey();
            check(level.getBlockEntity(pos) instanceof RuinRelayBlockEntity relay && !relay.active()
                    && entry.getValue().equals(relay.mode()) && relay.wiredTo(gate, relays.keySet())
                    && Arrays.equals(relay.count(level), new int[]{0, 4}), "Wrong relay " + entry);
        }
        check(pending.isEmpty() && level.getBlockEntity(vault) instanceof RuinCacheBlockEntity cache
                && !cache.placedByPlayer() && cache.guarded() && cache.isSealed() && cache.isEmpty()
                && cache.ruin().equals(ID.getPath()) && cache.reconstructionRevision() == 1
                && !cache.saveWithoutMetadata(level.registryAccess()).getBoolean("filled"), "Bad seals or vault " + vault);
    }

    static BlockPos at(PoolElementStructurePiece piece, BlockPos local) {
        return piece.getPosition().offset(StructureTemplate.transform(local, Mirror.NONE, piece.getRotation(), BlockPos.ZERO));
    }

    static void sameStart(ServerLevel level, StructureStart start, BlockPos pos) {
        check(level.isLoaded(pos) && level.structureManager().getStructureWithPieceAt(pos, start.getStructure()) == start,
                "Missing shared Sunken start at " + pos);
    }

    private static void verifyDisk(ServerLevel level, List<String> marker) {
        check(marker.size() == 2, "Missing saved start evidence");
        int[] c = Arrays.stream(marker.getFirst().split(" ")).mapToInt(Integer::parseInt).toArray();
        check(c.length == 6 && c[2] <= c[0] && c[0] <= c[3] && c[4] <= c[1] && c[1] <= c[5]
                && Arrays.stream(c).allMatch(v -> v >= -300 && v <= 300)
                && (c[3] - c[2] + 1) * (c[5] - c[4] + 1) <= 48, "Invalid saved chunk bounds");
        var start = new ChunkPos(c[0], c[1]);
        for (int x = c[2]; x <= c[3]; x++) for (int z = c[4]; z <= c[5]; z++) {
            var cp = new ChunkPos(x, z);
            var tag = level.getChunkSource().chunkMap.read(cp).join()
                    .orElseThrow(() -> new IllegalStateException("Missing saved chunk " + cp));
            var structures = tag.getCompound("structures");
            check(tag.getInt("xPos") == x && tag.getInt("zPos") == z && "minecraft:full".equals(tag.getString("Status"))
                    && Arrays.stream(structures.getCompound("References").getLongArray(ID.toString()))
                            .anyMatch(ref -> ref == start.toLong()), "Missing saved reference at " + cp);
            if (cp.equals(start)) {
                var saved = structures.getCompound("starts").getCompound(ID.toString());
                check(ID.toString().equals(saved.getString("id")) && saved.getList("Children", Tag.TAG_COMPOUND).size() == 1,
                        "Missing saved Sunken start at " + cp);
            }
        }
    }

    static void check(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException(detail);
    }
}
