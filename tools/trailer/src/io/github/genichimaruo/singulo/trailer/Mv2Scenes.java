package io.github.genichimaruo.singulo.trailer;

import java.util.ArrayList;
import java.util.List;

/** 第2作の撮影順。採掘場は同じ座標で各工程を撮る。 */
final class Mv2Scenes {
    private Mv2Scenes() {}

    static boolean isPit(String id) {
        return switch (id) {
            case "mv2_rim", "mv2_miners", "mv2_pit", "mv2_pit_mid", "mv2_pit_deep", "mv2_plan",
                    "mv2_build", "mv2_flight", "mv2_site", "mv2_site_done", "mv2_drop", "mv2_bridge",
                    "mv2_turret", "mv2_laser", "mv2_eclipse", "mv2_shield", "mv2_rest" -> true;
            default -> false;
        };
    }

    static List<TrailerScenes.Scene> all() {
        List<TrailerScenes.Scene> scenes = new ArrayList<>();
        scenes.add(new TrailerScenes.Scene("mv2_open", "エクリプスが見上げる人工の空", 18000, 30, 20, false, Mv2Garden::open));
        scenes.addAll(Mv2Pit.scenes());
        scenes.addAll(Mv2Forge.scenes());
        scenes.addAll(Mv2Raid.scenes());
        scenes.add(new TrailerScenes.Scene("mv2_garden", "雲海の庭まで引き、朝焼けに切り替える", 18000, 30, 20, false, Mv2Garden::reveal));
        scenes.add(new TrailerScenes.Scene("mv2_dawn", "桜越しに朝日を望む", 18000, 30, 20, false, Mv2Garden::dawn));
        return List.copyOf(scenes);
    }
}
