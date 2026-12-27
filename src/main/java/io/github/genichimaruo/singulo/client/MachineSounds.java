package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.cosmic.CosmicChamberBlockEntity;
import io.github.genichimaruo.singulo.item.GravityGauntletItem;
import io.github.genichimaruo.singulo.item.GravitonManipulatorItem;
import io.github.genichimaruo.singulo.machine.AbstractMachineBlock;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.ClientTickEvent;

/**
 * 装置の動作音（クライアント）。近くで動いている（光っている）装置ごとに、その装置の音をくり返し鳴らす。
 * 止まる・壊れる・離れると消える。たくさん並んでもうるさくなりすぎないよう、近い MAX_LOOPS 台だけ鳴らす。
 * 潮汐紡糸機は紡いでいる間だけ動作音を鳴らし、それ以外は中のブラックホールのうなりを小さく鳴らす。
 * ワームホール生成器のためる音は、動き始めたときに1回だけ鳴らす（10秒）。
 * グラビトン・マニピュレーターの操作中とため中の音もここで鳴らす（自分のプレイヤーの手元から）。
 */
final class MachineSounds {
    /** 装置ごとの音・大きさ・くり返すか。キーはブロックの ID。 */
    private record Spec(String sound, float volume, boolean loop) {}

    private static final Map<String, Spec> BY_BLOCK = new HashMap<>();
    private static final int MAX_LOOPS = 12;
    private static final double RANGE = 24;
    /** 紡いでいない潮汐紡糸機: 動作音より小さい、中のブラックホールのうなり。 */
    private static final Spec IDLE_SPINDLE = new Spec("black_hole.ambient", 0.15F, true);
    private static final Map<BlockPos, MachineLoop> PLAYING = new HashMap<>();
    @Nullable
    private static HeldLoop active;
    @Nullable
    private static HeldLoop charge;

    static {
        put(0.7F, "kiln", "kiln_running");
        put(0.7F, "compressor", "compressor_running");
        put(0.7F, "electrolyzer", "electrolyzer_running");
        put(0.6F, "archive_terminal", "archive_terminal_running");
        put(0.7F, "precision_assembler", "precision_assembler_running");
        put(0.7F, "catalytic_reactor", "catalytic_reactor_running");
        put(1.0F, "cooling_tower_controller", "cooling_tower_running");
        put(1.0F, "accelerator_controller", "particle_accelerator_running");
        put(0.7F, "entanglement_synthesizer", "entanglement_synthesizer_running");
        put(0.7F, "laser_cooler", "laser_cooler_running");
        put(0.7F, "echo_resonator", "echo_resonator_running");
        put(1.0F, "degenerate_compactor_controller", "degenerate_compactor_running");
        put(1.0F, "casimir_cavity_controller", "casimir_cavity_running");
        put(0.7F, "time_crystal_incubator", "time_crystal_incubator_running");
        put(0.8F, "singularity_encapsulator", "singularity_encapsulator_running");
        put(0.5F, "thermoelectric_generator", "thermoelectric_generator_running");
        put(0.8F, "cryogenic_turbine", "cryogenic_turbine_running");
        put(0.7F, "muon_fusion_reactor", "quantum_heat_engine_running");
        put(0.5F, "hydrogen_fuel_cell", "electrolyzer_running");               // 電解槽の逆の反応なので、電解槽の音を借りる
        put(0.5F, "peltier_cooler", "thermoelectric_generator_running");      // 熱電素子どうし     // 触媒で動く発電機どうし、量子熱機関の音を借りる
        put(0.7F, "quantum_heat_engine", "quantum_heat_engine_running");
        put(0.5F, "smes_cell", "smes_cell_running");
        put(0.5F, "cosmic_muon_collector", "muon_collector_running");
        put(0.6F, "worldline_anchor", "worldline_anchor_running");
        put(0.8F, "advanced_worldline_anchor", "advanced_worldline_anchor_running");
        put(0.7F, "inertial_stabilizer", "inertial_stabilizer_running");
        put(1.0F, "degenerate_furnace_controller", "degenerate_furnace_running");
        put(1.0F, "shield_tower_core", "shield_tower_running");
        put(1.0F, "tipler_core", "tipler_cylinder_running");
        put(0.8F, "wormhole_stabilizer", "wormhole_stabilizer_running");
        put(0.7F, "halo_collector", "halo_collector_running");
        put(0.5F, "gravitational_containment_tank", "containment_tank_running");
        put(0.8F, "suspension_reservoir", "suspension_reservoir_running");
        put(0.9F, "pasta_accumulator", "pasta_accumulator_running");
        put(1.0F, "tidal_spindle", "tidal_spindle_running");
        put(0.6F, "food_printer", "food_printer_running");
        put(0.8F, "wormhole_mouth", "wormhole_mouth_ambient");
        BY_BLOCK.put("wormhole_generator_core", new Spec("wormhole_generator_charge", 1.2F, false));
    }

    private MachineSounds() {}

    static void reset() {
        Minecraft mc = Minecraft.getInstance();
        for (var sound : PLAYING.values()) mc.getSoundManager().stop(sound);
        PLAYING.clear();
        if (active != null) mc.getSoundManager().stop(active);
        if (charge != null) mc.getSoundManager().stop(charge);
        active = null; charge = null;
    }


    private static void put(float volume, String block, String sound) {
        BY_BLOCK.put(block, new Spec(sound, volume, true));
    }

    @Nullable
    private static Spec specOf(Level level, BlockPos pos, BlockState state) {
        if (!state.hasProperty(AbstractMachineBlock.LIT) || !state.getValue(AbstractMachineBlock.LIT)) {
            return null;
        }
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        Spec spec = Singulo.MODID.equals(id.getNamespace()) ? BY_BLOCK.get(id.getPath()) : null;
        return spec != null && idleSpindle(level, pos) != null ? IDLE_SPINDLE : spec;
    }

    /** 紡いでいない潮汐紡糸機なら、それを返す。 */
    @Nullable
    private static CosmicChamberBlockEntity idleSpindle(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CosmicChamberBlockEntity be
                && be.kind() == CosmicChamberBlockEntity.SPINDLE && !be.working() ? be : null;
    }

    static void onClientTick(ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (mc.level == null || player == null) {
            PLAYING.clear();
            active = null;
            charge = null;
            return;
        }
        tickHeld(mc, player);
        if (player.tickCount % 10 != 0) {
            return;
        }
        // 動いていない・離れた装置の音を止める（1回だけの音は、止まるまで鳴らし直さないよう覚えておく）
        PLAYING.entrySet().removeIf(e -> {
            BlockState state = mc.level.getBlockState(e.getKey());
            boolean keep = specOf(mc.level, e.getKey(), state) != null && e.getKey().distToCenterSqr(player.position()) <= (RANGE + 4) * (RANGE + 4);
            if (!keep) {
                mc.getSoundManager().stop(e.getValue());
                return true;
            }
            return false;
        });
        // 近くで動いている装置を、近い順に MAX_LOOPS 台まで鳴らす
        List<BlockPos> lit = new ArrayList<>();
        int r = (int) Math.ceil(RANGE / 16);
        int pcx = player.blockPosition().getX() >> 4;
        int pcz = player.blockPosition().getZ() >> 4;
        for (int cx = pcx - r; cx <= pcx + r; cx++) {
            for (int cz = pcz - r; cz <= pcz + r; cz++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) {
                    continue;
                }
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    BlockPos pos = be.getBlockPos();
                    if (pos.distToCenterSqr(player.position()) <= RANGE * RANGE && specOf(mc.level, pos, be.getBlockState()) != null) {
                        lit.add(pos);
                    }
                }
            }
        }
        lit.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(player.position())));
        for (int i = 0; i < Math.min(MAX_LOOPS, lit.size()); i++) {
            BlockPos pos = lit.get(i);
            MachineLoop playing = PLAYING.get(pos);
            Spec spec = specOf(mc.level, pos, mc.level.getBlockState(pos));
            if (spec == null) {
                continue;
            }
            if (playing != null && !playing.spec.equals(spec)) {
                mc.getSoundManager().stop(playing);
                playing = null;
            }
            if (playing == null || (spec.loop() && !mc.getSoundManager().isActive(playing))) {
                MachineLoop sound = new MachineLoop(pos, spec);
                PLAYING.put(pos, sound);
                mc.getSoundManager().play(sound);
            }
        }
    }

    /** 装置の位置から鳴る音。装置が止まる・壊れる・別のブロックになる・鳴らす音が変わると消える。 */
    private static final class MachineLoop extends AbstractTickableSoundInstance {
        private final BlockPos pos;
        private final Block block;
        private final Spec spec;

        MachineLoop(BlockPos pos, Spec spec) {
            super(SinguloSounds.get(spec.sound()), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.pos = pos;
            this.spec = spec;
            Level level = Minecraft.getInstance().level;
            this.block = level.getBlockState(pos).getBlock();
            this.looping = spec.loop();
            this.delay = 0;
            this.volume = spec.volume();
            this.attenuation = Attenuation.LINEAR;
            CosmicChamberBlockEntity spindle = spec == IDLE_SPINDLE ? idleSpindle(level, pos) : null;
            Vec3 at = spindle == null ? Vec3.atCenterOf(pos) : CosmicChamberRenderer.holeCenter(spindle);
            this.x = at.x;
            this.y = at.y;
            this.z = at.z;
        }

        @Override
        public void tick() {
            var level = Minecraft.getInstance().level;
            BlockState state = level == null ? null : level.getBlockState(pos);
            if (state == null || state.getBlock() != block || !spec.equals(specOf(level, pos, state))) {
                stop();
            }
        }
    }

    // ------------------------------------------------------------------ グラビトン・マニピュレーター

    /** 左クリックで操っている間の音と、右クリックでためている間の音（ためるほど高くなる）。 */
    private static void tickHeld(Minecraft mc, LocalPlayer player) {
        boolean holding = mc.screen == null && player.getMainHandItem().getItem() instanceof GravitonManipulatorItem;
        boolean cooldown = holding && player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem());
        boolean operating = holding && !cooldown && mc.options.keyAttack.isDown();
        boolean charging = holding && !cooldown && mc.options.keyUse.isDown() && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof GravitonManipulatorItem m
                && m.mode(player.getMainHandItem()) == GravityGauntletItem.Mode.LEVITATE;
        active = keep(mc, active, operating, "graviton_manipulator_active", 0.7F);
        charge = keep(mc, charge, charging, "graviton_manipulator_charge", 0.8F);
    }

    @Nullable
    private static HeldLoop keep(Minecraft mc, @Nullable HeldLoop loop, boolean on, String sound, float volume) {
        if (on && (loop == null || !mc.getSoundManager().isActive(loop))) {
            loop = new HeldLoop(sound, volume);
            mc.getSoundManager().play(loop);
        } else if (!on && loop != null) {
            loop.end();
            loop = null;
        }
        return loop;
    }

    /**
     * 自分のプレイヤーの手元から鳴る音。ため音は時間とともに高くなる（2秒でいちばん高い）。
     * 聞き手（カメラ）からの相対位置で鳴らす: 位置を毎tick追いかけるだけだと、動いている間は耳のほうが先に進み、
     * ごく近くの音源の向きが左右に振れて聞こえるため。
     */
    private static final class HeldLoop extends AbstractTickableSoundInstance {
        private final boolean rising;
        private int age;

        HeldLoop(String sound, float volume) {
            super(SinguloSounds.get(sound), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.rising = sound.endsWith("charge");
            this.looping = true;
            this.delay = 0;
            this.volume = volume;
            this.pitch = rising ? 0.8F : 1.0F;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.x = 0;
            this.y = 0;
            this.z = 0;
        }

        void end() {
            stop();
        }

        @Override
        public void tick() {
            if (Minecraft.getInstance().player == null) {
                stop();
                return;
            }
            age++;
            if (rising) {
                this.pitch = 0.8F + 0.8F * Math.min(1, age / (float) GravitonManipulatorItem.MAX_CHARGE);
            }
        }
    }
}
