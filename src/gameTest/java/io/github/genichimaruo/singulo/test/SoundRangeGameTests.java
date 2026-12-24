package io.github.genichimaruo.singulo.test;

import com.google.gson.JsonParser;
import io.github.genichimaruo.singulo.registry.SinguloSounds;
import io.github.genichimaruo.singulo.test.harness.TestScope;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import io.github.genichimaruo.singulo.test.harness.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import io.github.genichimaruo.singulo.test.harness.GameTestHolder;
import io.github.genichimaruo.singulo.test.harness.PrefixGameTestTemplate;

/** 効果音が、sounds.json に書いた「聞こえる距離」までサーバーから届くことの確認。 */
@GameTestHolder("singulo")
@PrefixGameTestTemplate(false)
public final class SoundRangeGameTests {
    private static final String EMPTY = "empty";

    private SoundRangeGameTests() {}

    /** 全部の効果音: 小さい音量でも設定した距離まで届き、大きい音量で届く距離はバニラより縮まない。 */
    @GameTest(template = EMPTY)
    public static void everySoundReachesItsConfiguredDistance(GameTestHelper helper) throws Exception {
        List<String> wrong = new ArrayList<>();
        try (var in = SinguloSounds.class.getResourceAsStream("/assets/singulo/sounds.json")) {
            var sounds = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String name : sounds.keySet()) {
                float distance = sounds.getAsJsonObject(name).getAsJsonArray("sounds").get(0).getAsJsonObject()
                        .get("attenuation_distance").getAsFloat();
                SoundEvent sound = SinguloSounds.get(name);
                if (sound.getRange(0.5F) != Math.max(16, distance) || sound.getRange(6) != Math.max(16 * 6, distance)) {
                    wrong.add(name + " " + distance + " -> " + sound.getRange(0.5F) + "/" + sound.getRange(6));
                }
            }
        }
        helper.assertTrue(wrong.isEmpty(), "届く距離が設定と違う効果音 " + wrong.size() + " 件: " + wrong.stream().limit(5).toList());
        helper.succeed();
    }

    /** 実際の送信: 聞こえる距離24のレールガンの組み上げ音は、20ブロック先の人に届き、30ブロック先の人には送らない。 */
    @GameTest(template = EMPTY)
    public static void quietSoundIsSentUpToItsDistance(GameTestHelper helper) {
        ServerPlayer player = TestScope.loggedInPlayer(helper, "sound-range");
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        helper.assertTrue(sent(helper, player, at, 20) == 1, "20ブロック先へ組み上げ音が届かない");
        helper.assertTrue(sent(helper, player, at, 30) == 0, "設定した距離の外へ組み上げ音を送った");
        helper.succeed();
    }

    private static long sent(GameTestHelper helper, ServerPlayer player, Vec3 at, double distance) {
        SoundEvent sound = SinguloSounds.get("android.railgun_assemble");
        player.setPos(at.add(0, distance, 0));
        var out = ((EmbeddedChannel) player.connection.getConnection().channel()).outboundMessages();
        out.clear();
        helper.getLevel().playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, 0.8F, 1);
        return out.stream().filter(p -> p instanceof ClientboundSoundPacket s && s.getSound().value() == sound).count();
    }
}
