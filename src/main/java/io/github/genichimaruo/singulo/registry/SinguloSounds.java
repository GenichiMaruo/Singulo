package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 効果音。名前・ファイル・字幕・聞こえる距離は tools/gen_data.py の SOUNDS（assets/singulo/sounds.json を作る）と同じ。
 * "_running" で終わるものは装置が動いている間のくり返し（クライアントの MachineSounds が鳴らす）。
 */
public final class SinguloSounds {
    public static final DeferredRegister<SoundEvent> REGISTER = DeferredRegister.create(Registries.SOUND_EVENT, Singulo.MODID);
    private static final Map<String, DeferredHolder<SoundEvent, SoundEvent>> BY_NAME = new HashMap<>();

    static final String[] NAMES = {
            "black_hole.ambient", "black_hole.formation", "black_hole.open",
            "kiln_running", "compressor_running", "electrolyzer_running", "archive_terminal_running",
            "precision_assembler_running", "catalytic_reactor_running", "cooling_tower_running", "particle_accelerator_running",
            "entanglement_synthesizer_running", "laser_cooler_running", "echo_resonator_running",
            "degenerate_compactor_running", "casimir_cavity_running", "time_crystal_incubator_running",
            "singularity_encapsulator_running", "thermoelectric_generator_running", "cryogenic_turbine_running",
            "quantum_heat_engine_running", "smes_cell_running", "muon_collector_running", "worldline_anchor_running",
            "advanced_worldline_anchor_running", "advanced_worldline_anchor_embed", "inertial_stabilizer_running",
            "degenerate_furnace_running", "degenerate_furnace_press", "shield_tower_running", "tipler_cylinder_running",
            "wormhole_generator_charge", "wormhole_generator_open", "wormhole_mouth_ambient", "wormhole_stabilizer_running",
            "halo_collector_running", "containment_tank_running", "suspension_reservoir_running", "pasta_accumulator_running", "tidal_spindle_running", "food_printer_running", "penrose_reactor_ignition", "probe_station_launch",
            "probe_station_return", "gravitational_wave_detector_ping", "multiblock_formed",
            "graviton_manipulator_active", "graviton_manipulator_charge", "graviton_manipulator_throw",
            "sealed_container.denied", "sealed_container.insert", "sealed_container.scan", "sealed_container.unlock",
            "sealed_container.vent", "sealed_container.open", "sealed_container.rise", "sealed_container.lock",
            "gravity_boots.wall_jump", "dimensional_pocket.open", "dimensional_pocket.close",
            "echo_sentinel.emerge", "echo_sentinel.ambient", "echo_sentinel.hurt", "echo_sentinel.bolt",
            "echo_sentinel.blink", "echo_sentinel.strike_windup", "echo_sentinel.strike", "echo_sentinel.lance_aim",
            "echo_sentinel.lance_fire", "echo_sentinel.circle_cast", "echo_sentinel.circle_erupt", "echo_sentinel.summon",
            "echo_sentinel.echo_vanish", "echo_sentinel.death_unravel", "echo_sentinel.death_shatter", "echo_projector.power_down",
            "gravity_remnant.emerge", "containment_tank.crack", "containment_tank.shatter", "gravity_remnant.ambient",
            "gravity_remnant.hurt", "gravity_remnant.debris_launch", "gravity_debris.impact", "gravity_remnant.shell_regrow",
            "gravity_remnant.lift", "gravity_remnant.slam", "gravity_remnant.well_loop", "gravity_remnant.death_collapse",
            "gravity_remnant.death_implode", "horizon_warden.emerge", "horizon_warden.phase", "horizon_warden.beam_charge",
            "horizon_warden.beam_fire", "horizon_warden.laser_loop", "horizon_warden.sweep", "horizon_warden.grip",
            "horizon_warden.shockwave", "horizon_warden.death", "horizon_warden.ambient", "horizon_warden.hurt", "guardian_core.awaken", "vault.unseal",
            "keraunos_tower.charge", "keraunos_tower.discharge", "keraunos_tower.mode", "impact_generator.absorb",
            "deep_sea_collector.collect", "void_collector.collect", "fulgurite.form",
            "ergosphere_leviathan.emerge", "ergosphere_leviathan.ambient", "ergosphere_leviathan.hurt", "ergosphere_leviathan.roar",
            "ergosphere_leviathan.dive", "ergosphere_leviathan.breath_charge", "ergosphere_leviathan.breath_fire",
            "ergosphere_leviathan.shed", "ergosphere_leviathan.death", "ergosphere_leviathan.implode",
            "ergosphere_leviathan.hatchling", "ergosphere_leviathan.rumble", "ergosphere_leviathan.swallow", "ergosphere_leviathan.whip",
            "ergosphere_leviathan.molt", "ergosphere_leviathan.coil", "ergosphere_leviathan.ascend", "ergosphere_leviathan.jet_charge",
            "ergosphere_leviathan.jet", "ergosphere_leviathan.storm",
            "last_archivist.emerge", "last_archivist.ambient", "last_archivist.hurt", "last_archivist.phase",
            "last_archivist.judgment_aim", "last_archivist.judgment_fire", "last_archivist.verdict", "last_archivist.collapse",
            "last_archivist.recall", "last_archivist.nova_charge", "last_archivist.nova", "last_archivist.death",
            "last_archivist.death_flash",
            "genesis.form", "genesis.ambient", "genesis.seed", "genesis.ignite", "genesis.surge", "genesis.alarm",
            "genesis.collapse", "genesis.lever", "genesis.birth_collapse", "genesis.big_bang", "genesis.sky", "genesis.synth",
            "foundry.emerge", "foundry.hurt", "foundry.arm_aim", "foundry.arm_grab", "foundry.press_aim", "foundry.press_slam",
            "foundry.conveyor_warn", "foundry.conveyor_flip", "foundry.laser_aim", "foundry.laser_fire", "foundry.print",
            "foundry.line_break", "foundry.enrage", "foundry.death",
            "android.power_down", "android.charge_start", "android.charged", "android.gunner_shot", "android.railgun_assemble", "android.railgun_charge",
            "android.railgun_fire", "android.ring_inflate", "ui.click",
            "android.katana_draw", "android.katana_sheathe", "android.katana_swing", "android.katana_step",
            "android.katana_iai_charge", "android.katana_iai_flash", "android.katana_iai_release",
            "android.spark_arc", "android.spark_palm", "android.spark_field", "android.spark_tenrai_charge", "android.spark_tenrai_strike",
            "android.spark_supply", "android.spark_link", "android.spark_play", "ergosphere_leviathan.memory_discharge",
            "ergosphere_leviathan.burst", "ergosphere_leviathan.rise", "ergosphere_leviathan.drone", "horizon_warden.drone", "echo_sentinel.drone", "gravity_remnant.drone", "foundry.drone", "last_archivist.drone", "black_hole.devour",
            "android.blade_cast", "android.tend", "android.sweep", "android.chatter", "android.thruster", "horizon_warden.bolt_hit", "last_archivist.floor_fade", "security_drone.sputter",
            "drone.rotor", "drone.jet", "drone.hover", "drone.print", "drone.print_start", "drone.printed", "drone.arm_retract", "drone.dismantle", "drone.phase", "drone_port.hatch_open", "drone_port.hatch_close", "drone_port.lift", "drone_port.clamp", "drone_port.pack", "drone_port.arrive",
            "foundry.online", "foundry.dying", "echo_sentinel.awake", "gravity_remnant.pulse", "last_archivist.dissolve", "last_archivist.inhale",
            "jet_forge.formed", "jet_forge.jet", "jet_forge.arc", "jet_forge.warning", "jet_forge.spool", "jet_forge.focus", "jet_forge.beam_start", "jet_forge.beam",
            "jet_forge.pulse", "jet_forge.finish", "jet_forge.cool", "jet_forge.collect",
            "android.shift_slash", "android.shift_thrust", "android.shift_shot", "android.shift_change", "android.shift_sanpen",
            "android.shift_tend",
            "nine_tails.drone", "nine_tails.ambient", "nine_tails.hurt", "nine_tails.emerge", "nine_tails.awaken", "nine_tails.cry",
            "nine_tails.tail_ready", "nine_tails.sweep", "nine_tails.slam", "nine_tails.dash", "nine_tails.lance", "nine_tails.lodged",
            "nine_tails.cannon", "nine_tails.shot", "nine_tails.mortar", "nine_tails.mortar_land", "nine_tails.beam", "nine_tails.scorch",
            "nine_tails.foxfire", "nine_tails.orb", "nine_tails.rays_charge", "nine_tails.rays_fire", "nine_tails.rays_hum",
            "nine_tails.well", "nine_tails.well_crush", "nine_tails.bell", "nine_tails.bell_ready", "nine_tails.bell_wave", "nine_tails.bell_impact",
            "nine_tails.tail_break", "nine_tails.stagger", "nine_tails.purge", "nine_tails.mask_break", "nine_tails.field_up",
            "nine_tails.field_down", "nine_tails.death", "nine_tails.shield", "nine_tails.shield_reflect",
    };

    static {
        for (String name : NAMES) {
            BY_NAME.put(name, REGISTER.register(name, () -> SoundEvent.createVariableRangeEvent(Singulo.id(name))));
        }
    }

    /** 稼働中のブラックホールのうなり（くり返し）。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_HOLE_AMBIENT = BY_NAME.get("black_hole.ambient");
    /** ブラックホールができる瞬間（リアクターの点火、ウォーデンの特異点）。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_HOLE_FORMATION = BY_NAME.get("black_hole.formation");

    private SinguloSounds() {}

    /** 名前で引く（NAMES にないものは例外）。 */
    public static SoundEvent get(String name) {
        DeferredHolder<SoundEvent, SoundEvent> h = BY_NAME.get(name);
        if (h == null) {
            throw new IllegalArgumentException("効果音がない: " + name);
        }
        return h.get();
    }

    /** ブロックの位置で、周りの全員に聞こえるように鳴らす（サーバー）。 */
    public static void playAt(Level level, BlockPos pos, String name, float volume, float pitch) {
        level.playSound(null, pos, get(name), SoundSource.BLOCKS, volume, pitch);
    }
}
