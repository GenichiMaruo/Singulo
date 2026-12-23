package io.github.genichimaruo.singulo.generated;

import java.util.Map;

/** Generated from tools/androids.py. */
public final class GeneratedAndroidColors {
    /** 髪（明・影・深い影）と瞳（深・明）。 */
    public record Colors(int hair, int hairShade, int hairDeep, int iris, int irisLight) {}

    /** 型の名前（AndroidKind.id）→ 色。 */
    public static final Map<String, Colors> BY_KIND = Map.ofEntries(
            Map.entry("blade", new Colors(0xEEF1F7, 0xD0D7E5, 0xB2BCD0, 0x2880B6, 0x6ED6FA)),
            Map.entry("whip", new Colors(0x2C2A38, 0x201E2A, 0x14131C, 0x962878, 0xFA7AD2)),
            Map.entry("saber", new Colors(0xE2E6EE, 0xC0C6D4, 0xA0A6B6, 0xA86C1C, 0xFFD470)),
            Map.entry("axe", new Colors(0xBA6646, 0x964C32, 0x703624, 0x96341E, 0xFF9060)),
            Map.entry("gunner", new Colors(0xCCE4F6, 0xA8CAE8, 0x84A8D0, 0x1E768C, 0x78ECDE)),
            Map.entry("katana", new Colors(0x2C262E, 0x1E1A20, 0x120F14, 0x96142A, 0xFF6070)),
            Map.entry("spark", new Colors(0x4E525E, 0x3A3E48, 0x282B34, 0x8C7818, 0xFAF082)),
            Map.entry("shift", new Colors(0xC6EAC8, 0xA4D2AA, 0x80B48C, 0x288C78, 0x8CECD6)),
            Map.entry("medic", new Colors(0xF6D6DE, 0xE2BCC8, 0xC8A0B0, 0x288C68, 0x8CF6C8)),
            Map.entry("scythe", new Colors(0xF2F0F6, 0xDAD7E2, 0xACA7B8, 0x704E16, 0xF6C45C)),
            Map.entry("bit", new Colors(0x323A62, 0x242A4C, 0x181C36, 0x543EB0, 0xCCB0FF))
    );

    private GeneratedAndroidColors() {}
}
