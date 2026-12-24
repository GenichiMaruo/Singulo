package io.github.genichimaruo.singulo.ruin;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import io.github.genichimaruo.singulo.monitor.FactoryMonitorBlockEntity;
import io.github.genichimaruo.singulo.ruin.lab.BulkheadBlock;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * runGameTest -PtierFourLoot=true -PsunkenAntechamber=true in a fresh disposable profile.
 * Repeat with -PpersistencePhase=reopen in a second server JVM to read the saved chunks only.
 * One rigid v0.30.1 pool element, with no processors or entities. This does not test site selection.
 */
public final class SunkenAntechamberGameTests implements FabricGameTest {
    private static final String TEMPLATE = "4a4e05d7d16491d446fdb4d6cf86dff2ba33a2028184e6b14e0a7babc95e0cd4";
    private static final Map<String, String> TABLES = Map.of(
            "sealed/tier_4", "944a715c93f5eabfe224172b62e8e02e0ca374e99941131a05583469fc6d1cf2",
            "ruins/sunken_reactor", "273d148f2fdb51543755bcb111f016fa71adb1f51dd27366938f1664feec0c04");
    private static final Map<String, String> TYPES = Map.of(
            "minecraft:warped_wall_sign", "minecraft:sign",
            "singulo:ruin_relay", "singulo:ruin_relay",
            "singulo:ruin_cache", "singulo:ruin_cache",
            "singulo:ruin_guard_dock", "singulo:ruin_guard_dock",
            "singulo:sealed_container_4", "singulo:sealed_container",
            "singulo:desk_monitor", "singulo:factory_monitor",
            "singulo:guardian_core", "singulo:guardian_core",
            "singulo:ruin_android_fabricator", "singulo:ruin_android_fabricator");

    // The original pool may rotate by a quarter turn. Fix one nontrivial rotation at the
    // upper end of its [-60, -54] start height, clear of the flat world's floor.
    private static final Rotation TURN = Rotation.CLOCKWISE_90;
    private static final BlockPos ORIGIN = new BlockPos(367, -54, 256);
    private static final BoundingBox BOUNDS = new BoundingBox(256, -54, 256, 367, -19, 323);
    private static final Set<BlockPos> STATIONS = Set.of(at(7, 1, 106), at(31, 9, 98), at(40, 9, 52), at(57, 2, 70));

    static BlockPos at(int x, int y, int z) {
        return ORIGIN.offset(-z, y, x);
    }

    private static BlockPos position(CompoundTag block) {
        var p = block.getList("pos", Tag.TAG_INT);
        return at(p.getInt(0), p.getInt(1), p.getInt(2));
    }

    private static byte[] original(InputStream stream, String digest) throws IOException {
        if (stream == null) throw new IOException("Missing original fixture " + digest);
        try (stream) {
            var bytes = stream.readAllBytes();
            var hash = MessageDigest.getInstance("SHA-256").digest(bytes);
            if (!HexFormat.of().formatHex(hash).equals(digest)) throw new IOException("Expected v0.30.1 SHA-256 " + digest);
            return bytes;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static Map<String, BlockPos> stationOffsets() {
        try {
            byte[] bytes = original(SunkenAntechamberGameTests.class.getResourceAsStream(
                    "/fixtures/sunken_reactor_antechamber.nbt"), TEMPLATE);
            var root = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(64L << 20));
            var blocks = root.getList("blocks", Tag.TAG_COMPOUND);
            var palette = root.getList("palette", Tag.TAG_COMPOUND);
            var offsets = new HashMap<String, BlockPos>();
            for (int i = 0; i < blocks.size(); i++) {
                var entry = blocks.getCompound(i);
                if (!"singulo:ruin_relay".equals(palette.getCompound(entry.getInt("state")).getString("Name"))) continue;
                var data = entry.getCompound("nbt");
                var door = data.getList("door", Tag.TAG_INT);
                var offset = new BlockPos(-door.getInt(0), -door.getInt(1), -door.getInt(2));
                if (door.size() != 3 || offsets.put(data.getString("mode"), offset) != null) {
                    throw new IOException("Invalid Sunken relay layout");
                }
            }
            return offsets;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static void dependencies(ServerLevel level) throws IOException {
        for (String name : List.of("singularity_key", "sealed_record", "dimensional_pocket", "ruin_lamp_crimson",
                "crystal_memory", "jet_condensate", "hawking_condensate", "exotic_matter", "overclock_chip")) {
            BuiltInRegistries.ITEM.getOptional(SinguloFabric.id(name)).orElseThrow(() -> new IOException("Missing " + name));
        }
        for (String name : List.of("hull_repairer", "ergosphere_leviathan", "security_drone",
                "blade_android", "whip_android", "saber_android")) {
            BuiltInRegistries.ENTITY_TYPE.getOptional(SinguloFabric.id(name)).orElseThrow(() -> new IOException("Missing " + name));
        }
        var server = level.getServer();
        var tables = server.reloadableRegistries().get().registryOrThrow(Registries.LOOT_TABLE);
        for (var table : TABLES.entrySet()) {
            var id = SinguloFabric.id(table.getKey());
            if (tables.getOptional(id).orElseThrow(() -> new IOException("Missing " + id)) == LootTable.EMPTY) {
                throw new IOException("Unexpected fallback for " + id);
            }
            var file = SinguloFabric.id("loot_table/" + table.getKey() + ".json");
            original(server.getResourceManager().getResourceOrThrow(file).open(), table.getValue());
        }
    }

    private static BlockState decode(GameTestHelper h, CompoundTag raw) {
        var id = ResourceLocation.parse(raw.getString("Name"));
        var block = BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(() -> new IllegalStateException("Missing " + id));
        var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), raw);
        h.assertTrue(state.is(block), "Unexpected fallback for " + id);
        // Slabs and relays can omit default properties. Reject every unknown key or dropped value.
        var expected = raw.getCompound("Properties");
        var actual = NbtUtils.writeBlockState(state).getCompound("Properties");
        for (var key : expected.getAllKeys()) {
            h.assertTrue(expected.get(key).equals(actual.get(key)), "Invalid " + id + "." + key);
        }
        h.assertTrue(state.hasBlockEntity() == TYPES.containsKey(id.toString()), "Unexpected BE contract for " + id);
        var rotated = state.rotate(TURN);
        if (state.hasProperty(HorizontalDirectionalBlock.FACING)) {
            var facing = HorizontalDirectionalBlock.FACING;
            h.assertTrue(rotated.getValue(facing) == TURN.rotate(state.getValue(facing)), "Wrong rotation for " + state);
        }
        return rotated;
    }

    private static void entity(GameTestHelper h, BlockState state, BlockPos pos, CompoundTag block, BlockEntity be) {
        var name = TYPES.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        var type = BuiltInRegistries.BLOCK_ENTITY_TYPE.getOptional(ResourceLocation.parse(name)).orElseThrow();
        h.assertTrue(be != null && be.getType() == type && type.isValid(state) && be.getBlockPos().equals(pos),
                "Incorrect " + name + " at " + pos);
        var data = block.getCompound("nbt");
        var access = h.getLevel().registryAccess();
        if (be instanceof SignBlockEntity sign) {
            var front = sign.getText(true);
            var messages = data.getCompound("front_text").getList("messages", Tag.TAG_STRING);
            h.assertTrue(name.equals(data.getString("id")) && sign.isWaxed() && front.hasGlowingText()
                    && front.getColor() == DyeColor.WHITE && messages.size() == 4, "Sign flags at " + pos);
            for (int line = 0; line < 4; line++) {
                var expected = Component.Serializer.fromJson(messages.getString(line), access);
                h.assertTrue(front.getMessage(line, false).equals(expected), "Sign text at " + pos);
            }
            return;
        }
        var saved = be.saveWithoutMetadata(access);
        for (var key : data.getAllKeys()) {
            // The original template uses TAG_Int(1). The container persists its boolean as TAG_Byte.
            if (key.equals("Loot") && name.equals("singulo:sealed_container")) {
                h.assertTrue(data.contains(key, Tag.TAG_INT) && data.getInt(key) == 1
                        && saved.contains(key, Tag.TAG_BYTE) && saved.getBoolean(key), "Pending flag at " + pos);
                continue;
            }
            h.assertTrue(data.get(key).equals(saved.get(key)), "Dropped " + name + "." + key + " at " + pos);
        }
        switch (name) {
            case "singulo:sealed_container" -> h.assertTrue(be instanceof SealedContainerBlockEntity box
                    && box.tier() == 4 && box.phase() == SealedContainerBlockEntity.Phase.SEALED
                    && saved.getBoolean("Loot") && box.isEmpty(), "Premature loot or opening at " + pos);
            case "singulo:ruin_cache" -> h.assertTrue(be instanceof RuinCacheBlockEntity cache
                    && cache.isSealed() && cache.guarded() && !cache.placedByPlayer() && cache.isEmpty()
                    && !saved.getBoolean("filled") && cache.ruin().equals("sunken_reactor") && cache.reconstructionRevision() == 1, "Vault at " + pos);
            case "singulo:factory_monitor" -> h.assertTrue(be instanceof FactoryMonitorBlockEntity desk
                    && !desk.active() && desk.history().isEmpty()
                    && state.getValue(HorizontalDirectionalBlock.FACING) == Direction.WEST, "Desk at " + pos);
            case "singulo:ruin_relay" -> {
                h.assertTrue(be instanceof RuinRelayBlockEntity relay && !relay.active() && !saved.getBoolean("bulkheads_open")
                        && state.getValue(RuinRelayBlock.FORWARD) == Direction.WEST
                        && !state.getValue(RuinRelayBlock.MIRRORED), "Relay at " + pos);
                var peers = saved.getList("stations", Tag.TAG_LIST);
                var stations = new HashSet<BlockPos>();
                for (int i = 0; i < peers.size(); i++) stations.add(wired(pos, peers.getList(i)));
                h.assertTrue(stations.equals(STATIONS) && STATIONS.contains(pos)
                        && wired(pos, saved.getList("door", Tag.TAG_INT)).equals(at(31, 9, 53)), "Wiring at " + pos);
            }
        }
    }

    private static BlockPos wired(BlockPos pos, ListTag offset) {
        return pos.offset(-offset.getInt(2), offset.getInt(1), offset.getInt(0));
    }

    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void originalSunkenAntechamberKeepsWiringAndSeals(GameTestHelper h) throws IOException {
        h.assertTrue(Boolean.getBoolean("singulo.fabric.sunkenAntechamber")
                && Boolean.getBoolean("singulo.fabric.tierFourLoot"), "Dedicated tier-four profile required");
        var level = h.getLevel();
        dependencies(level);
        var bytes = original(getClass().getResourceAsStream("/fixtures/sunken_reactor_antechamber.nbt"), TEMPLATE);
        var root = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(64L << 20));
        var palette = root.getList("palette", Tag.TAG_COMPOUND);
        var blocks = root.getList("blocks", Tag.TAG_COMPOUND);
        h.assertTrue(palette.size() == 123 && blocks.size() == 74_283
                && root.getList("entities", Tag.TAG_COMPOUND).isEmpty(), "Unexpected fixture");
        var states = new BlockState[palette.size()];
        for (int i = 0; i < states.length; i++) states[i] = decode(h, palette.getCompound(i));

        var forced = Set.copyOf(level.getForcedChunks());
        var phase = System.getProperty("singulo.fabric.persistencePhase", "standard");
        switch (phase) {
            case "standard" -> placeFresh(h, root, blocks, states);
            case "reopen" -> loadSaved(h, blocks, states);
            default -> throw new IllegalStateException("Unexpected Sunken phase " + phase);
        }
        int entities = 0;
        for (int i = 0; i < blocks.size(); i++) {
            var block = blocks.getCompound(i);
            var pos = position(block);
            var state = states[block.getInt("state")];
            var actual = level.getBlockState(pos);
            if (actual != state) h.fail("Expected " + state + " at " + pos + ", found " + actual);
            if (state.hasBlockEntity()) {
                entity(h, state, pos, block, level.getBlockEntity(pos));
                entities++;
            }
        }
        for (int x = 30; x <= 32; x++) for (int y = 9; y <= 12; y++) {
            var state = level.getBlockState(at(x, y, 53));
            h.assertTrue(state.is(RuinRelayBlockEntity.BULKHEAD) && state.getValue(BulkheadBlock.WIRED)
                    && !state.getValue(BulkheadBlock.OPEN), "Unsealed bulkhead at " + at(x, y, 53));
        }
        h.assertTrue(entities == 34, "Incomplete live antechamber");
        h.assertTrue(forced.equals(level.getForcedChunks()), "Forced chunks changed during " + phase);
        System.out.println("SINGULO_SUNKEN_ANTECHAMBER phase=" + phase + " positions=" + blocks.size()
                + " blockEntities=" + entities + " gameTime=" + level.getGameTime());
        if (Boolean.getBoolean("singulo.fabric.sunkenEncounter")) {
            h.assertTrue(phase.equals("reopen"), "Encounter requires the saved template");
            SunkenRelayEncounter.start(h, STATIONS);
        } else {
            h.succeed();
        }
    }

    private static void loadSaved(GameTestHelper h, ListTag blocks, BlockState[] states) {
        var level = h.getLevel();
        // Read the saved region through the server's chunk IO before requesting any live chunks.
        // A missing chunk or missing BE must never be replaced with a newly generated default.
        var disk = new HashMap<BlockPos, String>();
        for (int x = 16; x < 23; x++) for (int z = 16; z < 21; z++) {
            var chunk = new ChunkPos(x, z);
            h.assertTrue(!level.getForcedChunks().contains(chunk.toLong()), "Forced Sunken chunk " + chunk);
            var tag = level.getChunkSource().chunkMap.read(chunk).join()
                    .orElseThrow(() -> new IllegalStateException("Missing saved chunk " + chunk));
            h.assertTrue(tag.getInt("xPos") == x && tag.getInt("zPos") == z
                    && "minecraft:full".equals(tag.getString("Status")), "Incomplete saved chunk " + chunk);
            var entries = tag.getList("block_entities", Tag.TAG_COMPOUND);
            for (int i = 0; i < entries.size(); i++) {
                var be = entries.getCompound(i);
                var pos = new BlockPos(be.getInt("x"), be.getInt("y"), be.getInt("z"));
                if (!BOUNDS.isInside(pos)) continue;
                String id = be.getString("id");
                h.assertTrue(new ChunkPos(pos).equals(chunk) && disk.put(pos, id) == null, "Invalid saved BE at " + pos);
                if (id.equals("singulo:sealed_container")) {
                    h.assertTrue("SEALED".equals(be.getString("Phase")) && be.getBoolean("Loot")
                            && be.getList("Items", Tag.TAG_COMPOUND).isEmpty(), "Saved seal at " + pos);
                } else if (id.equals("singulo:ruin_cache")) {
                    h.assertTrue(be.contains("filled", Tag.TAG_BYTE) && !be.getBoolean("filled")
                            && be.getList("Items", Tag.TAG_COMPOUND).isEmpty(), "Vault already rolled at " + pos);
                }
            }
        }
        h.assertTrue(disk.size() == 34, "Incomplete saved block entities");
        for (int i = 0; i < blocks.size(); i++) {
            var block = blocks.getCompound(i);
            var state = states[block.getInt("state")];
            if (!state.hasBlockEntity()) continue;
            var pos = position(block);
            var id = TYPES.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            h.assertTrue(id.equals(disk.remove(pos)), "Missing saved " + id + " at " + pos);
        }
        h.assertTrue(disk.isEmpty(), "Unexpected saved BE");
        for (int x = 16; x < 23; x++) for (int z = 16; z < 21; z++) level.getChunk(x, z);
        var core = at(31, 8, 30);
        h.assertTrue(PressureRoomSeal.wiredRoute(level, core) == PressureRoomSeal.Route.CLOSED
                && at(31, 9, 53).equals(PressureRoomSeal.gate(level, core, PressureRoomSeal.Room.SPHERE)),
                "Restored pressure room lost its closed gate");
    }

    private static void placeFresh(GameTestHelper h, CompoundTag root, ListTag blocks, BlockState[] states) {
        var level = h.getLevel();
        // No target chunk access or placement until every original BE has passed a detached load.
        int entities = 0, payloads = 0;
        for (int i = 0; i < blocks.size(); i++) {
            var block = blocks.getCompound(i);
            var pos = position(block);
            var state = states[block.getInt("state")];
            if (!BOUNDS.isInside(pos)) h.fail("Outside placement volume " + pos);
            if (block.contains("nbt")) {
                h.assertTrue(state.hasBlockEntity(), "Orphan NBT at " + pos);
                payloads++;
            }
            if (state.hasBlockEntity()) {
                var be = ((EntityBlock) state.getBlock()).newBlockEntity(pos, state);
                h.assertTrue(be != null, "Missing BE at " + pos);
                if (block.contains("nbt")) be.loadWithComponents(block.getCompound("nbt").copy(), level.registryAccess());
                entity(h, state, pos, block, be);
                entities++;
            }
        }
        h.assertTrue(entities == 34 && payloads == 18, "Incomplete BE preflight");

        var template = new StructureTemplate();
        template.load(BuiltInRegistries.BLOCK.asLookup(), root);
        var settings = new StructurePlaceSettings().setRotation(TURN).setKnownShape(true).setBoundingBox(BOUNDS);
        h.assertTrue(template.getBoundingBox(settings, ORIGIN).equals(BOUNDS), "Wrong transformed extents");
        // 7 x 5 chunks. Synchronous placement and inspection, no permanent tickets or forced chunks.
        for (int x = 16; x < 23; x++) for (int z = 16; z < 21; z++) level.getChunk(x, z);
        for (int i = 0; i < blocks.size(); i++) {
            var pos = position(blocks.getCompound(i));
            if (!level.isEmptyBlock(pos)) h.fail("Occupied target " + pos);
        }
        h.assertTrue(template.placeInWorld(level, ORIGIN, ORIGIN, settings, RandomSource.create(301L),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE), "Original template placement failed");
    }
}
