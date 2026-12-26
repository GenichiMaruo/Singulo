package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cable.CableBlock;
import io.github.genichimaruo.singulo.construction.OpenPitPlan;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.forge.JetForgeBlockEntity;
import io.github.genichimaruo.singulo.genesis.GalaxyProjectorBlockEntity;
import io.github.genichimaruo.singulo.multiblock.Blueprints;
import io.github.genichimaruo.singulo.registry.SinguloBlocks;
import io.github.genichimaruo.singulo.registry.SinguloEntities;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PrioritizeChunkUpdates;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fluids.FluidStack;

/**
 * 開発専用ワールドでブロックエンティティの描画を確認する。設置も稼働値の設定もクライアント側だけ。
 * 実際のチャンクと描画パイプラインを使い、装置を生産できるかどうかは GameTest に任せる。
 */
@EventBusSubscriber(modid = Singulo.MODID, value = Dist.CLIENT)
public final class DynamicReview {
    static final String FILTER = System.getProperty("singulo.dynamic.filter", ".*");
    static final long START_TIME = Long.getLong("singulo.dynamic.time", 0L);
    static final Path OUTPUT = Path.of(System.getProperty("singulo.dynamic.path", "dynamic-frames"));
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_IMMEDIATE;
    static final BlockPos CENTER = new BlockPos(8, 265, 8);
    static final Set<BlockPos> placed = new LinkedHashSet<>();
    static final List<String> scenes = new ArrayList<>();
    static final Set<String> types = new LinkedHashSet<>();
    static final List<String> failed = new ArrayList<>();
    static final double[][] VIEWS = {{-21, 17}, {64, 37}, {161, 24}, {254, 12}};
    static final double[][] FORGE_VIEWS = {{-18, 11}, {27, 27}, {168, 16}, {225, 9}};
    static int ticks, frames, scene = -1, angle, setupTick, setupFrame, viewFrame;
    static boolean started, done;
    static volatile boolean ready;
    static Entity eye, target;
    static BlockEntity subject;
    static String label, name, id;
    static Vec3 focus;
    static double distance;
    static ClientLevel level;

    static {
        scenes.addAll(List.of("ANDROID_WORKBENCH:edge", "DRONE_PORT:edge", "FLUID_DRONE_PORT:edge"));
        for (var machine : Blueprints.Kind.values()) {
            scenes.add(machine.name() + ":idle");
            scenes.add(machine.name() + ":active");
        }
        for (String block : ("""
                ANDROID_WORKBENCH ADVANCED_ANDROID_WORKBENCH QUANTUM_ANDROID_WORKBENCH
                COPPER_WIRE SUPERCONDUCTING_CABLE TOPOLOGICAL_WIRE HORIZON_BUS
                FLUID_PIPE VACUUM_JACKETED_PIPE SUPERFLUID_CONDUIT HORIZON_DUCT
                LAB_RAYLEIGH_PANEL RAYLEIGH_PANEL ARTIFICIAL_SKY_PANEL
                SECURITY_CAMERA MOTION_CAMERA PANORAMIC_CAMERA CAMERA_MONITOR SPLIT_MONITOR
                KERAUNOS_TOWER SEALED_1 SEALED_2 SEALED_3 SEALED_4 LAB_DOOR WHITE_SLIDING_DOOR
                DRONE_PORT FLUID_DRONE_PORT FOOD_PRINTER HORIZON_VAULT LURE_BEACON BEAM_TURRET
                ANTI_AIR_LASER_TOWER JAMMER_TOWER GRAVITY_WELL_TRAP BLACK_HOLE_CHARGE
                FACTORY_LINE ECHO_PROJECTOR SEAL_CONSOLE WORMHOLE_MOUTH GALAXY_PROJECTOR GRAND_GALAXY_PROJECTOR
                GRAVITY_LIFT CONSTRUCTION_STATION OPEN_PIT_STATION CONSTRUCTION_SCANNER CONSTRUCTION_SCAFFOLD
                STANDBY_DOCK HOLO_SIGN ROGUE_BLACK_HOLE
                """).trim().split("\\s+")) {
            scenes.add(block + ":idle");
            scenes.add(block + ":active");
        }
        scenes.addAll(List.of("JET_FORGE:ignition", "JET_FORGE:core", "JET_FORGE:target", "GENESIS_ENGINE:forming", "PENROSE_REACTOR:ignition",
                "DEGENERATE_COMPACTOR:window", "CASIMIR_CAVITY:window", "DEGENERATE_FURNACE:window",
                "TIPLER_CYLINDER:window", "WORMHOLE_GENERATOR:window",
                "HORIZON_BUS:heavy", "HORIZON_BUS:sheath", "FLUID_PIPE:blocked", "GRAVITY_LIFT:reverse",
                "GRAVITY_LIFT:rings", "GRAVITY_LIFT:hex", "SEALED_4:opening", "DRONE_PORT:unloading",
                "WHITE_SLIDING_DOOR:sliding", "KERAUNOS_TOWER:bolt", "SHIELD_TOWER:charging", "SHIELD_TOWER:beam",
                "SHIELD_TOWER:column", "SHIELD_TOWER:overlap", "HOLO_SIGN:warning"));
        scenes.removeIf(it -> !it.matches(FILTER));
    }

    static BlockState state(BlockState s, String key, String value) {
        var prop = s.getBlock().getStateDefinition().getProperty(key);
        return prop == null ? s : property(s, prop, value);
    }

    static <T extends Comparable<T>> BlockState property(BlockState s, Property<T> p, String value) {
        return p.getValue(value).map(v -> s.setValue(p, v)).orElse(s);
    }

    static void put(BlockPos at, BlockState s) {
        placed.add(at.immutable());
        level.setBlock(at, s, FLAGS);
    }

    static Field field(Object owner, String name) throws ReflectiveOperationException {
        Class<?> c = owner.getClass();
        while (c != null) {
            try {
                var field = c.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(owner.getClass().getSimpleName()+"."+name);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    static void values(BlockEntity be, Object... kv) throws ReflectiveOperationException {
        for (int i = 0; i < kv.length; i += 2) {
            Field f = field(be, (String) kv[i]);
            Object value = kv[i + 1];
            if (f.getType().isEnum() && value instanceof String) value = Enum.valueOf((Class) f.getType(), value.toString());
            f.set(be, value);
        }
    }

    static Block block(String key) throws ReflectiveOperationException {
        if (key.startsWith("SEALED_")) return SinguloBlocks.SEALED_CONTAINERS.get(Integer.parseInt(key.substring(7)) - 1).get();
        return (Block) ((java.util.function.Supplier<?>) SinguloBlocks.class.getField(key).get(null)).get();
    }

    static void point(double x, double y, double z, double d) {
        focus = Vec3.atCenterOf(CENTER).add(x, y, z);
        distance = d;
    }

    static void build(String sceneName) throws Exception {
        for (var p : placed) level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
        placed.clear();
        if (target != null) {
            level.removeEntity(target.getId(), Entity.RemovalReason.DISCARDED);
            target = null;
        }
        ShapeCache.clear();
        String[] parts = sceneName.split(":");
        name = parts[0];
        label = parts[1];
        boolean on = !label.equals("idle");
        boolean wide = name.equals("JET_FORGE") && !label.equals("core") && !label.equals("target");
        Minecraft.getInstance().options.fov().set(wide ? 78 : 50);
        Blueprints.Kind kind = null;
        for (var k : Blueprints.Kind.values()) if (k.name().equals(name)) kind = k;
        point(0, 0, 0, 2.35);
        int floorY = -1;
        int floor = 3;
        AABB foundation = null;
        if (kind != null) {
            var blueprint = Blueprints.layout(kind, CENTER, Direction.NORTH, kind.defaultSize());
            AABB box = new AABB(CENTER);
            for (var entry : blueprint.entrySet()) {
                if (entry.getValue().isAir()) continue;
                BlockState s = state(entry.getValue(), "formed", "true");
                if (entry.getKey().equals(CENTER)) {
                    boolean lit = on && !(kind == Blueprints.Kind.JET_FORGE && label.equals("ignition"));
                    s = state(s, "lit", Boolean.toString(lit));
                }
                put(entry.getKey(), s);
                box = box.minmax(new AABB(entry.getKey()));
            }
            foundation = box;
            focus = box.getCenter();
            distance = Math.max(Math.max(box.getXsize(), box.getZsize()) * 1.35, box.getYsize() * 1.70);
            floorY = (int) box.minY - CENTER.getY() - 1;
            floor = 10;
            switch (name) {
                case "DEGENERATE_COMPACTOR", "CASIMIR_CAVITY", "WORMHOLE_GENERATOR" -> distance = 10.5;
                case "JET_FORGE" -> {
                    distance = 36;
                    if (label.equals("core")) point(0, 8, -5, 20);
                    if (label.equals("target")) point(24, 8, -5, 13);
                }
                case "GENESIS_ENGINE" -> point(0, 3.4, 0, 14);
                case "PARTICLE_ACCELERATOR" -> distance *= 1.23;
                case "COOLING_TOWER" -> {focus = focus.add(0, 1, 0); distance *= 1.2; }
                case "SHIELD_TOWER" -> {
                    distance *= 1.3;
                    if (label.equals("column") || label.equals("overlap")) point(0, 11, -2, 33);
                }
            }
            if (label.equals("window")) distance = 4.4;
        } else {
            BlockState s = state(state(block(name).defaultBlockState(), "facing", "south"), "lit", Boolean.toString(on));
            if (name.equals("CONSTRUCTION_SCAFFOLD") && on) s = state(s, "rails", "15");
            if (name.equals("ARTIFICIAL_SKY_PANEL")) s = state(s, "facing", "down");
            if (name.equals("GRAVITY_LIFT")) s = state(state(s, "facing", "up"), "reverse", Boolean.toString(label.equals("reverse")));
            if (name.endsWith("_DOOR")) {
                s = state(state(s, "half", "lower"), "open", Boolean.toString(on));
                put(CENTER.above(), state(s, "half", "upper"));
                point(0, 0.5, 0, 4.4);
            }
            put(CENTER, s);
            if (name.endsWith("_PANEL")) {
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) put(CENTER.offset(x, 0, z), s);
                floorY = -6;
                point(0, 0, 0, 6.5);
            }
            if (on && (name.equals("CAMERA_MONITOR") || name.equals("SPLIT_MONITOR"))) {
                BlockPos camera = CENTER.north(13);
                put(camera.west(), Blocks.IRON_BLOCK.defaultBlockState());
                put(camera, state(block("SECURITY_CAMERA").defaultBlockState(), "facing", "east"));
                for (int x = 0; x < 5; x++) {
                    put(camera.east(4).north(x - 2), (x == 2 ? Blocks.DIAMOND_BLOCK : x < 2 ? Blocks.GOLD_BLOCK :
                            Blocks.REDSTONE_BLOCK).defaultBlockState());
                }
                if (name.equals("CAMERA_MONITOR")) {
                    put(CENTER.east(), s);
                    put(CENTER.west(), block("CAMERA_CONTROLLER").defaultBlockState());
                    values(level.getBlockEntity(CENTER.west()), "cameraPos", camera);
                    point(0, 0, 0, 4.4);
                } else {
                    var split = level.getBlockEntity(CENTER);
                    var sources = (BlockPos[])field(split, "sources").get(split);
                    for (int i = 0; i<4; i++) sources[i] = camera;
                }
                CameraDisplays.clear();
            }
            switch (name) {
                case "COPPER_WIRE", "SUPERCONDUCTING_CABLE", "TOPOLOGICAL_WIRE", "HORIZON_BUS",
                     "FLUID_PIPE", "VACUUM_JACKETED_PIPE", "SUPERFLUID_CONDUIT", "HORIZON_DUCT" -> {
                    for (int x = -1; x <= 1; x++) {
                        BlockState linked = state(state(s, "west", Boolean.toString(x>-1)), "east", Boolean.toString(x<1));
                        put(CENTER.offset(x, 0, 0), CableBlock.withStraight(linked));
                    }
                    point(0, 0, 0, 4.1);
                }
                case "GRAVITY_LIFT" -> point(0, 2, 0, 8.7);
                case "ROGUE_BLACK_HOLE" -> {floorY = -6; floor = 11; point(0, 0, 0, 12); }
                case "WORMHOLE_MOUTH" -> point(0, 1.9, 0, 10);
                case "SEAL_CONSOLE" -> {
                    point(0, 1.65, 0, 7.8);
                    for (int x = -5; x <= 5; x++) for (int y = 0; y <= 7; y++)
                        put(CENTER.offset(x, y, -10), ((x + y)%2 == 0 ? Blocks.CALCITE : Blocks.BLACKSTONE).defaultBlockState());
                }
                case "KERAUNOS_TOWER" -> point(0, 1, -1, 7);
                case "GRAND_GALAXY_PROJECTOR" -> point(0, 1.8, 0, 8);
                case "GALAXY_PROJECTOR" -> point(0, 0.45, 0, 3.25);
                case "CONSTRUCTION_STATION", "CONSTRUCTION_SCANNER" -> point(0, 1, -1, 8.2);
                case "CONSTRUCTION_SCAFFOLD" -> point(0, 0.6, 0, 3.8);
                case "OPEN_PIT_STATION" -> {
                    if (on) {
                        point(0, 1, -5, 16);
                        floor = 10;
                    }
                }
                case "DRONE_PORT", "FLUID_DRONE_PORT", "ANDROID_WORKBENCH", "ADVANCED_ANDROID_WORKBENCH", "QUANTUM_ANDROID_WORKBENCH",
                     "SEALED_1", "SEALED_2", "SEALED_3", "SEALED_4", "FOOD_PRINTER", "STANDBY_DOCK" -> point(0, 0.4, 0, 3.5);
                case "FACTORY_LINE", "ECHO_PROJECTOR" -> {
                    point(1, 1.4, -1, 9);
                    if (on) {
                        target = (name.equals("FACTORY_LINE") ? SinguloEntities.FOUNDRY_OVERSEER.get() : SinguloEntities.ECHO_SENTINEL.get()).create(level);
                        target.moveTo(CENTER.getX()+3.5, CENTER.getY(), CENTER.getZ()-2.5, 30, 0);
                        target.setNoGravity(true);
                        level.addEntity(target);
                    }
                }
                case "LURE_BEACON", "JAMMER_TOWER", "ANTI_AIR_LASER_TOWER", "BEAM_TURRET", "GRAVITY_WELL_TRAP", "BLACK_HOLE_CHARGE" -> point(0, 0.5, 0, 4.5);
            }
        }
        if (label.equals("edge")) point(0, 1.69, 0, 2);
        int west = -floor, east = floor, north = -floor, south = floor;
        if (foundation != null) {
            west = Math.min(west, (int) foundation.minX - CENTER.getX() - 2);
            east = Math.max(east, (int) foundation.maxX - CENTER.getX() + 1);
            north = Math.min(north, (int) foundation.minZ - CENTER.getZ() - 2);
            south = Math.max(south, (int) foundation.maxZ - CENTER.getZ() + 1);
        }
        for (int x = west; x <= east; x++) for (int z = north; z <= south; z++) {
            var pos = CENTER.offset(x, floorY, z);
            if (placed.contains(pos)) continue;
            put(pos, (((x == west || x == east) && z%4 == 0) || ((z == north || z == south) && x%4 == 0) ? Blocks.SEA_LANTERN :
                    (x + z)%2 == 0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE).defaultBlockState());
        }
        subject = level.getBlockEntity(CENTER);
        if (subject == null) throw new IllegalStateException("Missing entity for " + sceneName);
        id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(subject.getType()).getPath();
        if (Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(subject) == null)
            throw new IllegalStateException("Missing renderer for " + sceneName);
        types.add(id);
        if (on) {
            configure();
        } else {
            switch (id) {
                case "open_pit_station" -> values(subject, "outline", false);
                case "sealed_container" -> values(subject, "phase", "SEALED");
                case "reactor_core_controller" -> values(subject, "formed", true, "state", "DORMANT");
                case "genesis_core" -> values(subject, "formed", true, "stage", 1);
                case "shield_tower_core", "tipler_core" -> values(subject, "formed", true, "axis", CENTER.north(2));
                case "jet_forge_core" -> values(subject, "formed", true, "back", Direction.NORTH);
                case "cosmic_chamber" -> values(subject, "status", 0);
            }
        }
        if (label.equals("active") && (name.equals("KERAUNOS_TOWER") || name.equals("SHIELD_TOWER"))) {
            if (!ChargeMotion.check(level, subject, name.equals("KERAUNOS_TOWER") ? "chargeStart" : "activatedAt"))
                failed.add(sceneName + ":motion");
            configure();
        }
        if (label.equals("active")) {
            if (id.equals("tipler_core") && !ChargeMotion.checkCylinder(subject)) failed.add(sceneName + ":winding");
            String clock = switch (id) {
                case "beam_turret", "anti_air_laser_tower" -> "clientTurnedAt";
                case "jammer_tower", "gravity_well_trap" -> "clientSpunAt";
                case "black_hole_charge" -> "spunAt";
                default -> null;
            };
            if (clock != null && !ChargeMotion.checkClock(level, subject, clock)) failed.add(sceneName + ":clock");
        }
        Singulo.LOGGER.info("SINGULO_DYNAMIC begin {} type={} center={} distance={} tick={}", sceneName, id, focus, distance, level.getGameTime());
    }

    @SuppressWarnings("unchecked")
    static void configure() throws Exception {
        long now = level.getGameTime();
        BlockEntity b = subject;
        boolean ignition = label.equals("ignition");
        switch (id) {
            case "android_workbench" -> values(b, "shown", new ItemStack(Items.DIAMOND_PICKAXE));
            case "cable", "fluid_pipe" -> {
                for (int x = -1; x <= 1; x++) {
                    BlockEntity pipe = level.getBlockEntity(CENTER.offset(x, 0, 0));
                    int in = x > -1 ? 1 << Direction.WEST.get3DDataValue() : 0;
                    int out = x < 1 ? 1 << Direction.EAST.get3DDataValue() : 0;
                    if (id.equals("cable")) {
                        long flow = switch (label) {
                            case "heavy" -> 1_500_000_000L;
                            case "sheath" -> 500_000_000L;
                            default -> Math.min(16_000L, ((CableBlock)pipe.getBlockState().getBlock()).capacity());
                        };
                        values(pipe, "shownFlow", flow, "shownIn", in, "shownOut", out, "shownDist", x + 1);
                    } else values(pipe, "visualState", label.equals("blocked") ? 2 : 1, "inMask", in, "outMask", out, "visualAmount", 1000L,
                            "visualFluid", new FluidStack(Fluids.WATER, 1000));
                }
            }
            case "security_camera" -> values(b, "yaw", 35, "pitch", 22);
            case "keraunos_tower" -> values(b, "target", CENTER.north(3).above(), "chargeStart", label.equals("bolt") ? -1L : now - 29, "boltAt", label.equals("bolt") ? now - 2 : -1000L);
            case "seal_console" -> values(b, "warden", level.players().get(0).getUUID());
            case "sealed_container" -> {
                values(b, "phase", label.equals("opening")?"UNSEALING":"OPEN", "phaseStart", now - 51);
                var items = (List<ItemStack>)field(b, "shown").get(b);
                items.clear(); items.add(new ItemStack(Items.AMETHYST_SHARD)); items.add(new ItemStack(Items.DIAMOND));
            }
            case "sliding_door" -> {
                float slide = label.equals("sliding") ? 0.5F : 1F;
                for (int dy : new int[]{0, 1})
                    values(level.getBlockEntity(CENTER.above(dy)), "slide", slide, "previous", slide, "started", true);
            }
            case "drone_port", "fluid_drone_port" -> values(b, "anim", label.equals("unloading") ? 2 : 1, "animStart", now - 31, "animTier", 1,
                    "animCrate", CargoDroneRenderer.crate(1));
            case "food_printer" -> values(b, "printing", 0, "progress", 40);
            case "horizon_vault" -> values(b, "type", new ItemStack(Items.DIAMOND), "count", 1864000L);
            case "lure_beacon" -> values(b, "clientCoreStage", 3, "stage", 3, "preview", true, "zoneRadius", 4);
            case "beam_turret", "anti_air_laser_tower", "jammer_tower" -> values(b, "clientShotAt", now - 2,
                    "clientShotTo", Vec3.atCenterOf(CENTER).add(1, 1.1, 2), "clientPulseAt", now - 3);
            case "gravity_well_trap" -> values(b, "sprungAt", now - 9, "clientWaveAt", now - 6);
            case "black_hole_charge" -> values(b, "fuse", 65);
            case "reactor_core_controller" -> values(b, "formed", true, "state", ignition?"IGNITING":"RUNNING",
                    "mass", 80D, "spin", .7D, "ignitionElapsed", 194, "ignitionTicks", 126, "ignitionCharged", true);
            case "shield_tower_core" -> {
                boolean wide = label.equals("column") || label.equals("overlap");
                int age = switch (label) {
                    case "charging" -> 17;
                    case "beam" -> 37;
                    case "column" -> 40;
                    case "overlap" -> 49;
                    default -> 97;
                };
                values(b, "formed", true, "shownProtection", wide ? 4 : 5, "shownRadius", wide ? 14 : 7,
                        "axis", CENTER.north(2), "activatedAt", now - age);
            }
            case "wormhole_mouth" -> values(b, "size", 5, "traversable", true, "clientPassage", 2);
            case "tipler_core" -> values(b, "formed", true, "running", true, "spin", 0.85F, "axis", CENTER.north(2));
            case "genesis_core" -> values(b, "formed", true, "stage", label.equals("forming") ? 3 : 5,
                    "galaxySeed", 1889L, "galaxyTraits", 512);
            case "galaxy_projector" -> {
                if (!((GalaxyProjectorBlockEntity)b).has()) ((GalaxyProjectorBlockEntity)b).choose(1889, name.startsWith("GRAND") ? 512 : 0);
            }
            case "gravity_lift" -> values(b, "length", 5, "style", label.equals("hex") ? 2 : label.equals("rings") ? 1 : 0);
            case "construction_station" -> values(b, "running", true, "layer", 2, "supplied", true, "syncedBounds", new AABB(CENTER.above()).inflate(2, 1, 2));
            case "open_pit_station" -> values(b, "running", true, "shaft", CENTER.east(), "shaftHeight", 3,
                    "settings", new OpenPitPlan.Settings(8, 8, 8, 1, 0), "layer", CENTER.getY()-1);
            case "construction_scanner" -> values(b, "bounds", new AABB(CENTER.above()).inflate(2, 1, 2), "started", now - 17, "ticks", 50);
            case "standby_dock" -> values(b, "occupied", true, "linked", level.players().get(0).getUUID());
            case "holo_sign" -> values(b, "text", "RC2", "status", label.equals("warning")?"WARN":"IDLE",
                    "line", Component.literal("Supply  72%"), "energy", 72, "progress", 53);
            case "jet_forge_core" -> {
                // 炉心の点火中はまだ加工が始まっていない。加工中は形成済みの炉心で素材を照射する。
                values(b, "formed", true, "back", Direction.NORTH);
                if (ignition) {
                    values(b, "bh", JetForgeBlockEntity.BH_IGNITING, "hold", JetForgeBlockEntity.IGNITING,
                            "ignitionLeft", 126, "ignitionElapsed", 194, "ignitionCharged", true);
                } else {
                    values(b, "bh", JetForgeBlockEntity.BH_ACTIVE, "clientCore", true, "phase", JetForgeBlockEntity.IRRADIATE,
                            "working", new ItemStack(Items.IRON_INGOT), "result", new ItemStack(Items.GOLD_INGOT),
                            "phaseTicks", 42, "irradiateTicks", 100);
                }
            }
            case "cosmic_chamber" -> {
                var chamber = (CosmicChamberBlockEntity)b;
                values(b, "status", 0, "core", true, "lastIn", 51000, "lastOut", 42000,
                    "stored", chamber.capacity()*3 / 4, "reserved", new ItemStack(Items.DIAMOND), "progress", 60, "duration", 120);
                if (name.equals("SUSPENSION_RESERVOIR") && chamber.tank().isEmpty())
                    chamber.tank().setFluid(new FluidStack(Fluids.WATER, chamber.tankCapacity()*3 / 4));
            }
            case "wormhole_generator_core" -> values(b, "clientReady", true, "core", CENTER.north(2).above());
            case "rogue_black_hole" -> values(b, "spin", .9D);
        }
    }

    static void moveCamera() {
        var angles = name.equals("JET_FORGE") ? FORGE_VIEWS[angle] : VIEWS[angle];
        boolean straight = label.equals("edge") || label.equals("window");
        double heading = straight ? 90 * angle : angles[0];
        double a = Math.toRadians(heading);
        double y = straight ? 0 : angles[1];
        if (name.endsWith("_PANEL")) y = angle == 0 ? 68 : angle == 1 ? -60 : angle == 2 ? -28 : 14;
        if (name.equals("PARTICLE_ACCELERATOR")) y += 21;
        double p = Math.toRadians(y);
        Vec3 v = focus.add(distance * Math.cos(p)*Math.sin(a), distance * Math.sin(p), distance * Math.cos(p)*Math.cos(a));
        eye.moveTo(v.x, v.y - eye.getEyeHeight(), v.z, (float) (180 - heading), (float) y);
        eye.xo = eye.xOld = v.x;
        eye.yo = eye.yOld = v.y - eye.getEyeHeight();
        eye.zo = eye.zOld = v.z;
        eye.yRotO = eye.getYRot();
        eye.xRotO = eye.getXRot();
    }

    static void next(Minecraft mc) throws ReflectiveOperationException {
        while (++scene < scenes.size()) {
            try {
                build(scenes.get(scene)); angle = 0; setupTick = ticks; setupFrame = viewFrame = frames;
                moveCamera();
                return;
            } catch (Exception e) {
                failed.add(scenes.get(scene));
                Singulo.LOGGER.error("SINGULO_DYNAMIC failed {}", scenes.get(scene), e);
            }
        }
        if (scenes.isEmpty()) failed.add("no matching scenes");
        if (FILTER.equals(".*")) {
            // 後から描画器が増えても、撮影対象の追加漏れに気づけるようにする。
            var dispatcher = mc.getBlockEntityRenderDispatcher();
            var all = (java.util.Map<?, ?>) field(dispatcher, "renderers").get(dispatcher);
            for (var type : all.keySet()) {
                var key = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey((BlockEntityType<?>) type);
                if (key != null && key.getNamespace().equals(Singulo.MODID) && !types.contains(key.getPath()))
                    failed.add("missing " + key);
            }
        }
        Singulo.LOGGER.info("SINGULO_DYNAMIC {} scenes={} types={} failed={} seen={}",
                failed.isEmpty()?"PASS":"INCOMPLETE", scenes.size(), types.size(), failed, types);
        done = true;
        mc.setCameraEntity(mc.player);
        mc.stop();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
        if (done || System.getProperty("singulo.dynamic.path") == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen
                && Files.isRegularFile(mc.gameDirectory.toPath().resolve(".dynamic-review-copy"))) {
            for (var child : mc.screen.children())
                if (child instanceof net.minecraft.client.gui.components.Button bt && bt.isActive()
                        && bt.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents label
                        && label.getKey().equals("selectWorld.backupJoinSkipButton")) { bt.onPress(); return; }
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null) return;
        level = mc.level;
        if (++ticks == 1) {
            AnimationTimeCheck.check();
            Files.createDirectories(OUTPUT);
            mc.getWindow().setWindowed(720, 480); mc.options.hideGui = true;
            mc.options.prioritizeChunkUpdates().set(PrioritizeChunkUpdates.NEARBY);
            mc.options.cloudStatus().set(CloudStatus.OFF); mc.options.fov().set(50);
        }
        if (ticks == 40) {
            var server = mc.getSingleplayerServer();
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            server.execute(()->{
                var world = server.overworld();
                world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                if (START_TIME > 0) server.getWorldData().overworldData().setGameTime(START_TIME);
                world.setDayTime(5200); world.setWeatherParameters(48000, 0, false, false);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(world, 8.5, 265, 8.5, 180, 0);
                ready = true;
            });
        }
        if (ticks%500 == 0) Singulo.LOGGER.info("SINGULO_DYNAMIC running {} idx={} frames={}", ticks, scene, frames);
        if (ticks>36000) throw new IllegalStateException("timeout");
        if (!ready || ticks<92 || mc.screen != null || level.getDayTime() != 5200 || !level.hasChunkAt(CENTER)) return;
        if (level.getGameTime() < START_TIME) return;
        if (!started) {
            started = true;
            eye = EntityType.MARKER.create(level);
            mc.setCameraEntity(eye);
            next(mc);
        }
        if (done) return;
        if (!label.equals("idle")) configure();
        moveCamera();
    }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
        if (!started || done) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        frames++;
        if (name.endsWith("_MONITOR") && frames - setupFrame < 23) return;
        // ブロックの再構築は最初の視点だけ待つ。以後はカメラの更新を確認してすぐに記録できる。
        boolean forge = name.equals("JET_FORGE");
        if (frames - viewFrame < (forge ? 3 : 1) || frames - setupFrame < (forge ? 12 : 6) || ticks - setupTick < 6) return;
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 dir = focus.subtract(camera.getPosition()).normalize();
        if (camera.getLookVector().dot(dir.toVector3f())<0.995F) throw new IllegalStateException("Missed camera "+camera.getLookVector()+" "+dir);
        if (label.equals("edge")) {
            var f = mc.levelRenderer.getFrustum();
            boolean body = f.isVisible(new AABB(CENTER));
            boolean above = f.isVisible(new AABB(CENTER.above()));
            boolean visible = net.minecraftforge.client.ClientHooks.isBlockEntityRendererVisible(
                    mc.getBlockEntityRenderDispatcher(), subject, f);
            Singulo.LOGGER.info("SINGULO_DYNAMIC edge {} body={} raised={} visible={}", name, body, above, visible);
            if (body || !above || !visible) failed.add(name+":edge-"+angle);
        }
        if (angle == 0 && label.equals("active") && subject instanceof CosmicChamberBlockEntity chamber
                && !ChargeMotion.checkChamberLight(chamber)) failed.add(name + ":light");
        var path = OUTPUT.resolve(name.toLowerCase(java.util.Locale.ROOT)+"-"+label+"-"+angle+".png");
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            if (forge) {
                // 描画範囲に入った直後は、発光部が外装に先行することがある。空だけのカットを記録しない。
                int dark = 0;
                for (int x = 0; x < image.getWidth(); x += 8) for (int y = 0; y < image.getHeight(); y += 8) {
                    int pixel = image.getPixelRGBA(x, y);
                    if ((pixel & 255) < 138 && ((pixel >> 8) & 255) < 138) dark++;
                }
                if (!mc.levelRenderer.isSectionCompiled(CENTER) || dark < 70) {
                    int waited = frames - viewFrame;
                    if (waited > 100) throw new IllegalStateException("Forge terrain missing " + path);
                    if (waited % 10 == 0) {
                        mc.levelRenderer.needsUpdate();
                        Singulo.LOGGER.info("SINGULO_DYNAMIC forge-wait {} frames={} dark={} sections={} distance={}",
                                path.getFileName(), waited, dark, mc.levelRenderer.countRenderedSections(),
                                mc.options.getEffectiveRenderDistance());
                    }
                    return;
                }
            }
            image.writeToFile(path);
        }
        Singulo.LOGGER.info("SINGULO_DYNAMIC captured {} {} {} {}", id, path.getFileName(), camera.getYRot(), camera.getXRot());
        viewFrame = frames;
        if (++angle == VIEWS.length) next(mc);
        else moveCamera();
    }
}
