package io.github.genichimaruo.singulo.fabric.client;

import io.github.genichimaruo.singulo.fabric.Soundproofing;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** ワールドを調べるのはクライアントのメインスレッドだけ。音声スレッドへは計算済みの音量を渡す。 */
public final class PanelSoundOcclusion {
    private record Gain(float original, float applied) {}

    private final Map<SoundInstance, Gain> fixed = new IdentityHashMap<>();

    public float apply(float volume, SoundInstance sound) {
        if (volume <= 0 || sound.isRelative() || sound.getAttenuation() == SoundInstance.Attenuation.NONE
                || sound.getSource() == SoundSource.MUSIC) return volume;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread() || mc.level == null) return volume;
        float result = volumeAtCamera(mc, sound, volume);
        // 機械音などの TickableSoundInstance は毎 tick バニラが再計算する。
        // それ以外は再生時に決まった音量を保存する（getVolume を呼び直すと乱数で変わり得る）。
        if (!(sound instanceof TickableSoundInstance)) fixed.put(sound, new Gain(volume, result));
        return result;
    }

    private static float volumeAtCamera(Minecraft mc, SoundInstance sound, float original) {
        var camera = mc.gameRenderer.getMainCamera();
        if (!camera.isInitialized()) return original;
        return Soundproofing.volume(mc.level, camera.getPosition(), new Vec3(sound.getX(), sound.getY(), sound.getZ()), original);
    }

    /** 再生中に壁を置いたり、聞き手が移動したりしたときだけチャンネルの音量を書き換える。 */
    public void tick(Map<SoundInstance, ChannelAccess.ChannelHandle> channels) {
        if (fixed.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        fixed.entrySet().removeIf(entry -> {
            var channel = channels.get(entry.getKey());
            if (mc.level == null || channel == null || channel.isStopped()) return true;
            Gain gain = entry.getValue();
            float volume = volumeAtCamera(mc, entry.getKey(), gain.original);
            if (volume != gain.applied) {
                entry.setValue(new Gain(gain.original, volume));
                channel.execute(c -> c.setVolume(volume));
            }
            return false;
        });
    }

    public void clear() {
        fixed.clear();
    }
}
