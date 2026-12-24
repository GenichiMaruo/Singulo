package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.generated.GeneratedSoundEvents;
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

    private static final Map<String, Integer> DISTANCES = new HashMap<>();

    static {
        for (int i = 0; i < GeneratedSoundEvents.IDS.size(); i++) {
            String name = GeneratedSoundEvents.IDS.get(i);
            int distance = GeneratedSoundEvents.DISTANCES.get(i);
            DISTANCES.put(name, distance);
            BY_NAME.put(name, REGISTER.register(name, () -> SoundEvent.createVariableRangeEvent(Singulo.id(name))));
        }
    }

    /**
     * 聞こえる距離まで届かせる。バニラの可変距離の音は、音量1以下だとサーバーが16ブロックまでしか送らず、
     * sounds.json の attenuation_distance を長くしても途中で途切れる。音量で伸びる距離（16×音量）はそのまま残す。
     * 26.1.2 の SoundEvent は継承できないので、SoundRangeMixin がここで決めた距離を使う。
     */
    public static float range(net.minecraft.resources.Identifier id, float range) {
        return Math.max(range, DISTANCES.getOrDefault(id.getPath(), 0));
    }

    /** 稼働中のブラックホールのうなり（くり返し）。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_HOLE_AMBIENT = BY_NAME.get("black_hole.ambient");
    /** ブラックホールができる瞬間（リアクターの点火、ウォーデンの特異点）。 */
    public static final DeferredHolder<SoundEvent, SoundEvent> BLACK_HOLE_FORMATION = BY_NAME.get("black_hole.formation");

    private SinguloSounds() {}

    /** 名前で引く（未登録の名前は例外）。 */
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
