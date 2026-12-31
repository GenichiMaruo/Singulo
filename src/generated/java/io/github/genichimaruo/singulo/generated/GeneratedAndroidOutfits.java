package io.github.genichimaruo.singulo.generated;

import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/** Generated from tools/android_outfits.py. */
public final class GeneratedAndroidOutfits {
    /** 体の部位 part に重ねる箱: 絵の場所、位置、大きさ、各面を広げる量、支点、回転（ラジアン）、下の端を外へ広げる量（右・左・前・後ろ）。 */
    public record Box(String part, int u, int v, float x, float y, float z, float w, float h, float d,
                      float growX, float growY, float growZ, float pivotX, float pivotY, float pivotZ,
                      float rotX, float rotY, float rotZ, float flareRight, float flareLeft, float flareFront, float flareBack) {}

    /** 腰から垂れる布（tools/android_outfits.py の Outfit.cloth）。columns・rows は絵のドット。 */
    public record Cloth(int u, int v, int columns, int rows, float top, float length, float halfX, float halfZ,
                        float flare, float settle, float hem, float pleat, float openFront, float swing, float over, int stars, @Nullable Bells bells) {}

    /** 布の裾に下げる鈴: 絵の場所と、下げる所（列・段の組を並べたもの）。 */
    public record Bells(int u, int v, int[] at) {}

    /** hide: 隠す制服の部品（skirt・chest・shins など）。 */
    public record Outfit(List<Box> boxes, List<Cloth> cloths, Set<String> hide) {}

    public static final int WIDTH = 128, LAYER = 64;

    /** 服の見た目の種類（AndroidAccessoryItem.style）→ 形。 */
    public static final Map<String, Outfit> BY_STYLE = Map.ofEntries(
            Map.entry("long_skirt", new Outfit(
                    List.of(
                    new Box("hips", 40, 0, -3.5F, -4F, -2F, 7F, 1F, 4F, 0.24F, 0.12F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 12, -3.3F, 12F, 3.62F, 2.12F, 0.24F, 0.42F, 0.4F, 0.18F, 0F, 1F, 0F, 0, null)),
                    Set.of("skirt"))),
            Map.entry("maid_dress", new Outfit(
                    List.of(
                    new Box("torso", 80, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.24F, 0.08F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 98, 0, -3F, -8F, -1.5F, 6F, 2F, 3F, 0.36F, 0.2F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 116, 0, -0.5F, -7.4F, -2.45F, 1F, 1F, 1F, -0.05F, -0.05F, -0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 0, 14, -2F, -5.6F, -2.3F, 4F, 5F, 1F, 0.1F, 0F, -0.32F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 10, 14, -3F, -6.8F, -2F, 6F, 2F, 1F, -0.12F, -0.4F, -0.01F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.75F, 0F),
                    new Box("torso_bodice", 24, 14, -3F, -5.05F, -2F, 6F, 1F, 1F, -0.12F, 0.15F, 0.74F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.75F, 0F),
                    new Box("torso", 38, 14, 1.45F, -8F, -1.5F, 1F, 8F, 3F, -0.05F, 0.2F, 0.46F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 46, 14, 0F, -0.5F, -1.5F, 2F, 1F, 3F, 0F, -0.25F, 0.25F, 2.25F, -8F, 0F, 0F, 0F, 0.35F, 0F, 0F, 0F, 0F),
                    new Box("torso", 56, 14, -2.45F, -8F, -1.5F, 1F, 8F, 3F, -0.05F, 0.2F, 0.46F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 64, 14, -2F, -0.5F, -1.5F, 2F, 1F, 3F, 0F, -0.25F, 0.25F, -2.25F, -8F, 0F, 0F, 0F, -0.35F, 0F, 0F, 0F, 0F),
                    new Box("hips", 74, 14, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.42F, 0.12F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 96, 14, 0F, -1F, -0.5F, 3F, 2F, 1F, 0F, 0F, -0.1F, 0F, -2.2F, 2.75F, 0.1F, -0.25F, -0.18F, 0F, 0F, 0F, 0F),
                    new Box("hips", 104, 14, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0.15F, 0F, -0.3F, 0.7F, -1.8F, 2.9F, 0.34F, 0F, -0.2F, 0F, 0F, 0F, 0F),
                    new Box("hips", 108, 14, -3F, -1F, -0.5F, 3F, 2F, 1F, 0F, 0F, -0.1F, 0F, -2.2F, 2.75F, 0.1F, 0.25F, 0.18F, 0F, 0F, 0F, 0F),
                    new Box("hips", 116, 14, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0.15F, 0F, -0.3F, -0.7F, -1.8F, 2.9F, 0.34F, 0F, 0.2F, 0F, 0F, 0F, 0F),
                    new Box("hips", 120, 14, -0.5F, -2.9F, 2.5F, 1F, 1F, 1F, 0.12F, 0.25F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 0, 25, -1.5F, -0.9F, -1.5F, 3F, 3F, 3F, 0.28F, 0.1F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 12, 25, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.16F, 0.05F, 0.16F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 20, 25, -1.5F, -0.9F, -1.5F, 3F, 3F, 3F, 0.28F, 0.1F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 32, 25, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.16F, 0.05F, 0.16F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 40, 25, -1F, 0F, -1F, 2F, 5F, 2F, 0.12F, 0.02F, 0.12F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 48, 25, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 14, -2.3F, 13.4F, 3.7F, 2.2F, 0.23F, 0.6F, 0F, 0.14F, 0F, 1F, 0F, 0, null),
                    new Cloth(40, 0, 40, 10, -2.3F, 9.6F, 3.7F, 2.2F, 0.23F, 0.6F, 0F, 0F, -1.15F, 1F, 0.34F, 0, null)),
                    Set.of("chest", "skirt"))),
            Map.entry("sailor_uniform", new Outfit(
                    List.of(
                    new Box("torso", 40, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.3F, 0.05F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 58, 0, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.34F, 0.1F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 80, 0, -3F, -8F, -1.5F, 6F, 5F, 3F, 0.62F, 0.22F, 0.66F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 98, 0, -3F, -7F, -2F, 6F, 2F, 1F, 0.52F, -0.3F, 0.18F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.65F, 0F),
                    new Box("torso_bodice", 112, 0, -3F, -5.1F, -2F, 6F, 1F, 1F, 0.52F, 0.2F, 0.83F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.65F, 0F),
                    new Box("torso", 0, 11, -1F, -4.5F, -2.7F, 2F, 2F, 1F, 0F, -0.15F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 6, 11, -1F, 0F, -0.5F, 2F, 3F, 1F, 0F, 0F, -0.22F, 0.8F, -3.2F, -2.25F, -0.12F, 0F, -0.38F, 0F, 0F, 0F, 0F),
                    new Box("torso", 12, 11, -1F, 0F, -0.5F, 2F, 3F, 1F, 0F, 0F, -0.22F, -0.8F, -3.2F, -2.25F, -0.12F, 0F, 0.38F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 18, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.34F, 0.1F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 26, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.34F, 0.1F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 34, 11, -1F, 0F, -1F, 2F, 5F, 2F, 0.26F, 0.02F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 42, 11, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 7, -2.3F, 6.6F, 3.66F, 2.16F, 0.36F, 0.25F, 0F, 0.26F, 0F, 1F, 0F, 0, null)),
                    Set.of("chest", "skirt"))),
            Map.entry("hakama", new Outfit(
                    List.of(
                    new Box("torso", 40, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.32F, 0.06F, 0.32F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 58, 0, -3F, -8F, -1.5F, 6F, 5F, 3F, 0.42F, 0.14F, 0.44F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 76, 0, -3F, -7F, -2F, 6F, 2F, 1F, 0.3F, -0.3F, -0.04F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.65F, 0F),
                    new Box("torso_bodice", 90, 0, -3F, -5.1F, -2F, 6F, 1F, 1F, 0.3F, 0.2F, 0.61F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.65F, 0F),
                    new Box("torso", 104, 0, -3F, -3F, -1.5F, 6F, 3F, 3F, 0.52F, 0.1F, 0.52F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 0, 12, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.4F, 0.15F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 22, 12, -1F, -2.6F, -2.83F, 2F, 2F, 1F, 0F, -0.2F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 28, 12, 0F, -1F, -0.5F, 2F, 1F, 1F, 0F, 0.05F, -0.15F, 0.6F, -1.4F, -2.3F, 0F, 0F, 0.3F, 0F, 0F, 0F, 0F),
                    new Box("hips", 34, 12, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0F, 0F, -0.3F, 0.6F, -3.4F, -2.85F, -0.24F, 0F, -0.1F, 0F, 0F, 0F, 0F),
                    new Box("torso", 38, 12, -2F, -1F, -0.5F, 2F, 1F, 1F, 0F, 0.05F, -0.15F, -0.6F, -1.4F, -2.3F, 0F, 0F, -0.3F, 0F, 0F, 0F, 0F),
                    new Box("hips", 44, 12, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0F, 0F, -0.3F, -0.6F, -3.4F, -2.85F, -0.24F, 0F, 0.1F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 48, 12, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.42F, 0.1F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 56, 12, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.42F, 0.1F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 64, 12, -1F, 0F, -1F, 2F, 4F, 2F, 0.42F, 0.02F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 72, 12, -1F, -1F, 1F, 2F, 5F, 3F, 0.34F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 82, 12, -1F, 1.6F, 1F, 2F, 4F, 3F, 0.34F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 92, 12, -1.5F, 1F, -1.5F, 3F, 5F, 3F, 0.12F, 0F, 0.12F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 104, 12, -1.5F, 4F, -2.5F, 3F, 2F, 1F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 92, 12, -1.5F, 1F, -1.5F, 3F, 5F, 3F, 0.12F, 0F, 0.145F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 104, 12, -1.5F, 4F, -2.5F, 3F, 2F, 1F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 12, -2.3F, 11.6F, 3.3F, 1.8F, 0.24F, 0.45F, 0F, 0.34F, 0F, 1F, 0.5F, 0, null)),
                    Set.of("chest", "skirt"))),
            Map.entry("lab_coat", new Outfit(
                    List.of(
                    new Box("torso", 80, 0, -3F, -8F, -1.7F, 6F, 8F, 3F, 0.56F, 0.12F, 0.72F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 98, 0, -4F, -1F, -1F, 8F, 2F, 4F, 0.2F, 0.1F, -0.16F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 0, 11, -3F, -8F, -1.7F, 6F, 5F, 3F, 0.62F, 0.24F, 0.84F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 18, 11, 1.7F, -3.6F, -2.7F, 2F, 2F, 1F, -0.1F, 0F, -0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 24, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.4F, 0.18F, 0.4F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 32, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.4F, 0.18F, 0.4F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 40, 11, -1F, 0F, -1F, 2F, 5F, 2F, 0.32F, 0.02F, 0.32F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 48, 11, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 10, -2.5F, 9.6F, 3.72F, 2.4F, 0.27F, 0.2F, 0F, 0F, 0.42F, 1.25F, 0.62F, 0, null),
                    new Cloth(40, 0, 40, 10, -2.3F, 9.2F, 3.72F, 2.4F, 0.27F, 0.2F, 0F, 0F, 0.42F, 1.25F, -0.16F, 0, null)),
                    Set.of("skirt_tail"))),
            Map.entry("mechanic_overalls", new Outfit(
                    List.of(
                    new Box("torso", 0, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.24F, 0.04F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0.55F, 0.55F, 0.65F, 0.6F),
                    new Box("torso_bodice", 18, 0, -3F, -7F, -2F, 6F, 2F, 1F, 0.36F, -0.3F, -0.13F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.65F, 0F),
                    new Box("torso_bodice", 32, 0, -3F, -5F, -2F, 6F, 4F, 1F, 0.36F, 0.3F, 0.52F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.16F, 0F),
                    new Box("arm_r", 46, 0, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.06F, 0.02F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 54, 0, -3.5F, -3F, -2F, 7F, 3F, 4F, 0.42F, 0.05F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0.35F, 0.35F, 0.25F, 0.3F),
                    new Box("hips", 76, 0, -3.5F, -3.3F, -2F, 7F, 1F, 4F, 0.55F, 0.05F, 0.75F, 0F, 0F, 0F, 0F, 0F, 0F, 0.4F, 0.4F, 0.45F, 0.5F),
                    new Box("hips", 98, 0, -3.5F, -2.2F, -2F, 7F, 1F, 4F, 0.95F, 0.05F, 1.2F, 0F, 0F, 0F, 0F, 0F, 0F, -0.3F, -0.3F, -0.35F, -0.35F),
                    new Box("hips", 0, 11, -2.5F, -1.5F, 2.6F, 5F, 4F, 1F, 0.1F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.45F, 0.45F, 0F, 0.45F),
                    new Box("hips", 12, 11, -1F, -3.2F, -3.9F, 2F, 2F, 1F, 0.25F, 0.1F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 18, 11, -1F, 0F, -0.5F, 2F, 5F, 1F, -0.05F, 0F, 0.1F, 1F, -1.7F, -3.45F, -0.12F, 0F, -0.32F, 0.4F, 0.4F, 0.12F, 0.12F),
                    new Box("hips", 24, 11, -1F, 0F, -0.5F, 2F, 5F, 1F, -0.05F, 0F, 0.1F, -1F, -1.7F, -3.45F, -0.12F, 0F, 0.32F, 0.4F, 0.4F, 0.12F, 0.12F),
                    new Box("leg_l", 30, 11, -1.135F, 0F, -1.5F, 3F, 6F, 3F, 0.485F, 0.06F, 0.6F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.85F, 0.5F, 0.45F),
                    new Box("shin_l", 42, 11, -0.745F, -0.3F, -1.5F, 3F, 3F, 3F, 0.865F, 0.06F, 1F, 0F, 0F, 0F, 0F, 0F, 0F, -0.2F, 0.1F, 0.1F, 0.2F),
                    new Box("shin_l", 54, 11, -0.535F, 2.5F, -1.5F, 3F, 2F, 3F, 0.885F, 0.06F, 1.25F, 0F, 0F, 0F, 0F, 0F, 0F, -0.35F, -1.05F, -0.75F, -0.8F),
                    new Box("shin_l", 66, 11, -0.965F, 4.2F, -1.5F, 3F, 1F, 3F, 0.185F, 0.06F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.1F, 0.1F, 0.1F),
                    new Box("shin_l", 78, 11, -1.5F, 4F, -2.8F, 3F, 2F, 4F, 0F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.05F, 0.15F, 0.1F),
                    new Box("leg_r", 92, 11, -1.865F, 0F, -1.5F, 3F, 6F, 3F, 0.485F, 0.06F, 0.6F, 0F, 0F, 0F, 0F, 0F, 0F, 0.85F, 0F, 0.5F, 0.45F),
                    new Box("shin_r", 104, 11, -2.255F, -0.3F, -1.5F, 3F, 3F, 3F, 0.865F, 0.06F, 1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.1F, -0.2F, 0.1F, 0.2F),
                    new Box("shin_r", 116, 11, -2.465F, 2.5F, -1.5F, 3F, 2F, 3F, 0.885F, 0.06F, 1.25F, 0F, 0F, 0F, 0F, 0F, 0F, -1.05F, -0.35F, -0.75F, -0.8F),
                    new Box("shin_r", 0, 20, -2.035F, 4.2F, -1.5F, 3F, 1F, 3F, 0.185F, 0.06F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F, 0.1F, 0.05F, 0.1F, 0.1F),
                    new Box("shin_r", 12, 20, -1.5F, 4F, -2.8F, 3F, 2F, 4F, 0F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.05F, 0.15F, 0.1F),
                    new Box("forearm_l", 26, 20, -1F, 3F, -1F, 2F, 2F, 2F, 0.3F, 0.05F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(),
                    Set.of("chest", "shins", "skirt"))),
            Map.entry("hoodie_outfit", new Outfit(
                    List.of(
                    new Box("torso", 0, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.62F, 0.1F, 0.7F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 18, 0, -3.5F, -3F, -2F, 7F, 3F, 4F, 0.44F, 0.05F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 40, 0, -3F, -7F, -2F, 6F, 2F, 1F, 0.35F, -0.3F, 0.22F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.55F, 0F),
                    new Box("torso_bodice", 54, 0, -3F, -5.4F, -2F, 6F, 3F, 1F, 0.35F, -0.1F, 0.77F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.32F, 0F),
                    new Box("torso", 68, 0, -2F, -2.6F, -2.8F, 4F, 3F, 1F, 0.1F, 0F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 78, 0, -0.5F, -0.8F, -2F, 1F, 2F, 4F, 0.15F, 0F, 0.15F, 2.7F, -8F, -0.2F, 0F, -0.16F, 0.3F, 0F, 0F, 0F, 0F),
                    new Box("torso", 88, 0, -0.5F, 0F, -0.5F, 1F, 3F, 1F, -0.3F, 0F, -0.3F, 1F, -6.9F, -2.55F, -0.16F, 0F, -0.06F, 0F, 0F, 0F, 0F),
                    new Box("torso", 92, 0, -0.5F, -0.8F, -2F, 1F, 2F, 4F, 0.15F, 0F, 0.15F, -2.7F, -8F, -0.2F, 0F, 0.16F, -0.3F, 0F, 0F, 0F, 0F),
                    new Box("torso", 102, 0, -0.5F, 0F, -0.5F, 1F, 3F, 1F, -0.3F, 0F, -0.3F, -1F, -6.9F, -2.55F, -0.16F, 0F, 0.06F, 0F, 0F, 0F, 0F),
                    new Box("torso", 106, 0, -2.5F, -8.6F, 1.3F, 5F, 3F, 1F, 0.3F, 0.1F, 0.35F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 118, 0, -2F, -7.9F, -2.6F, 4F, 1F, 1F, 0.15F, 0.1F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 0, 11, 1.1F, -5.6F, -2.55F, 1F, 1F, 1F, 0.05F, 0.05F, -0.25F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 4, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.55F, 0.1F, 0.55F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 12, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.55F, 0.1F, 0.55F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 20, 11, -1F, 0F, -1F, 2F, 5F, 2F, 0.5F, 0F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 28, 11, -1F, 4.6F, -1F, 2F, 1F, 2F, 0.3F, 0.1F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 36, 11, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.26F, 0.1F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_r", 36, 11, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.26F, 0.115F, 0.285F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(),
                    Set.of("chest", "skirt"))),
            Map.entry("starry_dress", new Outfit(
                    List.of(
                    new Box("torso", 40, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.24F, 0.06F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 58, 0, -3F, -8F, -1.5F, 6F, 4F, 3F, 0.34F, 0.16F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 76, 0, -3F, -7F, -2F, 6F, 2F, 1F, -0.12F, -0.3F, -0.14F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.75F, 0F),
                    new Box("torso_bodice", 90, 0, -3F, -5.1F, -2F, 6F, 1F, 1F, -0.12F, 0.2F, 0.61F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.75F, 0F),
                    new Box("torso", 104, 0, -0.5F, -5.9F, -2.95F, 1F, 1F, 1F, 0.1F, 0.1F, -0.15F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 108, 0, -3F, -3F, -1.5F, 6F, 2F, 3F, 0.4F, 0.1F, 0.4F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 0, 16, -3.5F, -4F, -2F, 7F, 1F, 4F, 0.36F, 0.12F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 22, 16, -1.5F, -0.9F, -1.5F, 3F, 2F, 3F, 0.2F, 0.1F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 34, 16, -1F, -0.5F, -1F, 2F, 3F, 2F, 0.28F, 0F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 42, 16, -1.5F, -0.9F, -1.5F, 3F, 2F, 3F, 0.2F, 0.1F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 54, 16, -1F, -0.5F, -1F, 2F, 3F, 2F, 0.28F, 0F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 62, 16, -1F, 1.5F, -1F, 2F, 3F, 2F, 0.06F, 0.02F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 70, 16, -1F, 3F, -1F, 2F, 1F, 2F, 0.14F, 0F, 0.14F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 16, -3.3F, 14F, 3.68F, 2.2F, 0.31F, 0.4F, 0F, 0.2F, 0F, 1F, 0F, 26, null)),
                    Set.of("chest", "skirt"))),
            Map.entry("stage_outfit", new Outfit(
                    List.of(
                    new Box("torso", 0, 12, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.26F, 0.06F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 18, 12, -3F, -6.525F, -2F, 6F, 2F, 1F, -0.12F, -0.575F, -0.22F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.8F, 0F),
                    new Box("torso_bodice", 32, 12, -3F, -4.975F, -2F, 6F, 1F, 1F, -0.12F, 0.125F, 0.58F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.8F, 0F),
                    new Box("torso", 46, 12, -4F, -0.7F, -0.5F, 8F, 2F, 1F, -0.1F, -0.05F, -0.2F, 0.1F, -6.35F, -2.3F, 0F, 0F, 0.47F, 0F, 0F, 0.55F, 0.05F),
                    new Box("torso", 64, 12, -4F, -0.7F, -0.5F, 8F, 2F, 1F, -0.1F, -0.05F, -0.2F, 0.1F, -6.35F, 2F, 0F, 0F, 0.47F, 0F, 0F, 0.05F, 0.55F),
                    new Box("torso", 82, 12, 3F, -4.9F, -2F, 1F, 2F, 4F, -0.2F, -0.05F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.45F, 0.1F, 0.1F),
                    new Box("torso", 92, 12, -3.1F, -8.1F, -3.25F, 2F, 2F, 1F, -0.1F, -0.1F, -0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 98, 12, -2.6F, -7.6F, -3.3F, 1F, 1F, 1F, -0.1F, -0.1F, -0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 102, 12, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.4F, 0.12F, 0.4F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips_bow", 0, 23, -1.5F, 0.3F, -0.5F, 3F, 3F, 1F, -0.55F, 0F, 0.05F, 3.5F, -2.3F, -2.5F, 0.6085F, 0.1271F, -1.7508F, 0.7F, 0.7F, 0.3F, 0.3F),
                    new Box("hips_bow", 8, 23, -1.5F, 0.3F, -0.5F, 3F, 3F, 1F, -0.55F, 0F, 0.05F, 3.5F, -2.3F, -2.5F, -0.6085F, 0.1271F, 1.7508F, 0.7F, 0.7F, 0.3F, 0.3F),
                    new Box("hips_bow", 16, 23, -1F, -1F, -1F, 2F, 2F, 2F, -0.25F, -0.15F, -0.15F, 3.5F, -2.3F, -2.5F, 0F, -0.62F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 24, 23, -1F, -0.5F, -1F, 2F, 4F, 2F, 0.06F, 0.05F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 32, 23, -1F, 2.7F, -1F, 2F, 2F, 2F, 0.17F, 0.02F, 0.17F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 40, 23, -1F, 1.9F, -1F, 2F, 1F, 2F, 0.6F, 0F, 0.6F, 0F, 0F, 0F, 0F, 0F, 0F, -0.35F, -0.35F, -0.35F, -0.35F),
                    new Box("forearm_l", 48, 23, -1F, 0F, -1F, 2F, 5F, 2F, 0.15F, 0.02F, 0.15F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 56, 23, -1.5F, -0.9F, -1.5F, 3F, 2F, 3F, 0.2F, 0.1F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 68, 23, -1F, 1.1F, -1F, 2F, 1F, 2F, 0.45F, 0F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F, 0.35F, 0.35F, 0.35F, 0.35F),
                    new Box("arm_r", 76, 23, -1F, 1.5F, -1F, 2F, 3F, 2F, 0.06F, 0.05F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_r", 84, 23, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.02F, 0.05F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 96, 23, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.02F, 0.05F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 108, 23, -1.5F, 0F, -1.5F, 3F, 4F, 3F, 0.03F, 0.05F, 0.03F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 0, 32, -1.5F, 2.2F, -1.5F, 3F, 4F, 3F, 0.07F, 0.03F, 0.07F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 12, 32, -1.5F, 1.5F, -1.5F, 3F, 1F, 3F, 0.2F, 0F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0.4F, 0.4F, 0.4F, 0.4F),
                    new Box("leg_l", 24, 32, -1.5F, 1.2F, -1.5F, 3F, 1F, 3F, 0.24F, -0.25F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 36, 32, -1.5F, 0F, -1.5F, 3F, 5F, 3F, 0.09F, 0.05F, 0.09F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 48, 32, -1.5F, 3F, -1.5F, 3F, 2F, 3F, 0.09F, 0F, 0.09F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 60, 32, -1.5F, 2.8F, -1.5F, 3F, 1F, 3F, 0.12F, 0F, 0.12F, 0F, 0F, 0F, 0F, 0F, 0F, 0.3F, 0.3F, 0.3F, 0.3F),
                    new Box("shin_l", 72, 32, -1.5F, 4F, -1.5F, 3F, 2F, 3F, 0.13F, 0.02F, 0.13F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 84, 32, -1.5F, 5F, -2.5F, 3F, 1F, 1F, 0.1F, 0.03F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 92, 32, -1.5F, 4F, -1.5F, 3F, 2F, 3F, 0.155F, 0.045F, 0.155F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 104, 32, -1.5F, 5F, -2.5F, 3F, 1F, 1F, 0.125F, 0.055F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 12, -2.3F, 12F, 3.66F, 2.16F, 0.4F, 0.35F, 0F, 0.24F, 0F, 1.2F, 0F, 0, null),
                    new Cloth(40, 0, 40, 8, -2.3F, 8F, 3.66F, 2.16F, 0.4F, 0.35F, 0F, 0.24F, 0F, 1.2F, 0.42F, 0, null),
                    new Cloth(80, 0, 40, 11, -2.3F, 11F, 3.66F, 2.16F, 0.4F, 0.35F, 0F, 0F, 0F, 1.2F, 0.62F, 0, null)),
                    Set.of("chest", "skirt"))),
            Map.entry("harlequin_dress", new Outfit(
                    List.of(
                    new Box("torso", 88, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.26F, 0.06F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 106, 0, -3F, -7F, -2F, 6F, 2F, 1F, -0.12F, -0.3F, -0.22F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.75F, 0F),
                    new Box("torso_bodice", 0, 11, -3F, -5.1F, -2F, 6F, 1F, 1F, -0.12F, 0.2F, 0.53F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.75F, 0F),
                    new Box("torso", 14, 11, -0.5F, -6.6F, -2.85F, 1F, 1F, 1F, 0.14F, 0.14F, 0.14F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 18, 11, -0.5F, -4.6F, -2.85F, 1F, 1F, 1F, 0.14F, 0.14F, 0.14F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 22, 11, -0.5F, -2.6F, -2.6F, 1F, 1F, 1F, 0.14F, 0.14F, 0.14F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 26, 11, -3F, -8.35F, -1.5F, 6F, 1F, 3F, 0.2F, -0.1F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0.95F, 0.95F, 0.95F, 0.76F),
                    new Box("torso", 44, 11, -3F, -7.75F, -1.5F, 6F, 1F, 3F, 0.35F, -0.1F, 0.35F, 0F, 0F, 0F, 0F, 0F, 0F, 0.7F, 0.7F, 0.7F, 0.56F),
                    new Box("hips", 62, 11, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.38F, 0.12F, 0.38F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 84, 11, -0.5F, -3F, -2.75F, 1F, 1F, 1F, 0.05F, 0.05F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 88, 11, -1.5F, -1F, -1.5F, 3F, 2F, 3F, 0.35F, 0.05F, 0.35F, 0F, 0F, 0F, 0F, 0F, 0F, 0.45F, 0.45F, 0.45F, 0.45F),
                    new Box("arm_l", 100, 11, -1.5F, 1F, -1.5F, 3F, 2F, 3F, 0.8F, 0.02F, 0.8F, 0F, 0F, 0F, 0F, 0F, 0F, -0.65F, -0.65F, -0.65F, -0.65F),
                    new Box("arm_l", 112, 11, -1F, 2.9F, -1F, 2F, 1F, 2F, 0.3F, 0F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0.35F, 0.35F, 0.35F, 0.35F),
                    new Box("arm_l", 120, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.12F, 0.02F, 0.12F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 0, 18, -1F, 0F, -1F, 2F, 4F, 2F, 0.13F, 0.02F, 0.13F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 8, 18, -1F, 3.3F, -1F, 2F, 1F, 2F, 0.2F, 0F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0.45F, 0.45F, 0.45F, 0.45F),
                    new Box("arm_r", 16, 18, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.16F, 0.05F, 0.16F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 24, 18, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 36, 18, -1.2F, 0F, -1.5F, 3F, 3F, 3F, 0.42F, 0.05F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.5F, 0.45F, 0.45F),
                    new Box("leg_l", 48, 18, -1.2F, 3F, -1.5F, 3F, 1F, 3F, 0.62F, 0.02F, 0.85F, 0F, 0F, 0F, 0F, 0F, 0F, -0.25F, -0.55F, -0.7F, -0.7F),
                    new Box("leg_l", 60, 18, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.04F, 0.03F, 0.04F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 72, 18, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.06F, 0.05F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 84, 18, -1.5F, 4F, -1.5F, 3F, 2F, 3F, 0.13F, 0.02F, 0.13F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 96, 18, -1.5F, 5F, -2.5F, 3F, 1F, 1F, 0.1F, 0.03F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 104, 18, -1.5F, 2.3F, -1.5F, 3F, 2F, 3F, 0.42F, 0F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, -0.24F, -0.24F, -0.24F, -0.24F),
                    new Box("shin_l", 116, 18, -0.5F, 4.2F, -3F, 1F, 1F, 1F, 0.08F, 0.08F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_r", 0, 27, -1.8F, 0F, -1.5F, 3F, 3F, 3F, 0.42F, 0.05F, 0.53F, 0F, 0F, 0F, 0F, 0F, 0F, 0.5F, 0F, 0.45F, 0.45F),
                    new Box("leg_r", 12, 27, -1.8F, 3F, -1.5F, 3F, 1F, 3F, 0.62F, 0.02F, 0.88F, 0F, 0F, 0F, 0F, 0F, 0F, -0.55F, -0.25F, -0.7F, -0.7F),
                    new Box("leg_r", 24, 27, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.04F, 0.03F, 0.04F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 36, 27, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.06F, 0.05F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 48, 27, -1.5F, 4F, -1.5F, 3F, 2F, 3F, 0.155F, 0.045F, 0.155F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 60, 27, -1.5F, 5F, -2.5F, 3F, 1F, 1F, 0.125F, 0.055F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 68, 27, -1.5F, 2.3F, -1.5F, 3F, 2F, 3F, 0.45F, 0F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F, -0.24F, -0.24F, -0.24F, -0.24F),
                    new Box("shin_r", 80, 27, -0.5F, 4.2F, -3F, 1F, 1F, 1F, 0.08F, 0.08F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 8, -2.3F, 8F, 3.66F, 2.16F, 0.72F, 0.6F, 0F, 0F, 0F, 1.1F, 0F, 0, new Bells(40, 0, new int[]{2, 8, 7, 6, 12, 8, 17, 6, 22, 8, 27, 6, 32, 8, 37, 6})),
                    new Cloth(48, 0, 40, 5, -2.3F, 5F, 3.66F, 2.16F, 0.72F, 0.6F, 0F, 0F, 0F, 1F, -0.3F, 0, null)),
                    Set.of("chest", "skirt"))),
            Map.entry("winter_coat", new Outfit(
                    List.of(
                    new Box("torso", 0, 10, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.42F, 0.08F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_bodice", 18, 10, -3F, -7F, -2F, 6F, 2F, 1F, 0.2F, -0.3F, -0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.62F, 0F),
                    new Box("torso_bodice", 32, 10, -3F, -5F, -2F, 6F, 2F, 1F, 0.2F, 0.3F, 0.56F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, -0.36F, 0F),
                    new Box("torso", 46, 10, -1F, -3.9F, -2.95F, 2F, 1F, 1F, 0.1F, -0.12F, -0.15F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 52, 10, -1F, -2.1F, -2.6F, 2F, 1F, 1F, 0.1F, -0.12F, -0.15F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 58, 10, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.5F, 0.12F, 0.55F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_collar", 80, 10, -3F, -7.85F, -1.5F, 6F, 1F, 3F, 0.8F, 0.15F, 0.95F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso_collar", 98, 10, -0.5F, -7.85F, -2.95F, 1F, 1F, 1F, 0F, 0F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 102, 10, -0.5F, 0F, -0.5F, 1F, 2F, 1F, -0.3F, 0.2F, -0.3F, 1.7F, -6.75F, -2.2F, -0.42F, 0F, -0.12F, 0F, 0F, 0F, 0F),
                    new Box("torso", 106, 10, -0.5F, -0.15F, -0.5F, 1F, 1F, 1F, 0.1F, 0.1F, 0.1F, 1.96F, -4.74F, -3.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 110, 10, -0.5F, 0F, -0.5F, 1F, 1F, 1F, -0.3F, 0.2F, -0.3F, -1.7F, -6.75F, -2.2F, -0.42F, 0F, 0.12F, 0F, 0F, 0F, 0F),
                    new Box("torso", 114, 10, -0.5F, -0.15F, -0.5F, 1F, 1F, 1F, 0.1F, 0.1F, 0.1F, -1.84F, -5.65F, -2.69F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 0, 21, -2.5F, -7.2F, 1.4F, 5F, 3F, 1F, 0.2F, 0.1F, 0.35F, 0F, 0F, 0F, 0F, 0F, 0F, -0.5F, -0.5F, 0F, 0.15F),
                    new Box("arm_l", 12, 21, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.42F, 0.12F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 20, 21, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.42F, 0.12F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 28, 21, -1F, 0F, -1F, 2F, 3F, 2F, 0.42F, 0.02F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 36, 21, -1F, 2.5F, -1F, 2F, 1F, 2F, 0.78F, 0.12F, 0.78F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 44, 21, -1F, 3.4F, -1F, 2F, 2F, 2F, 0.34F, 0.02F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 52, 21, -0.5F, 3.6F, -1.9F, 1F, 1F, 1F, -0.05F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 56, 21, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 68, 21, -1F, 3.6F, -1F, 2F, 1F, 2F, 0.8F, 0.1F, 0.8F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 76, 21, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.05F, 0.03F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 88, 21, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.07F, 0.05F, 0.07F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 100, 21, -1.38F, 3F, -1.5F, 3F, 3F, 3F, 0.24F, 0.03F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 112, 21, -1.38F, 4F, -2.5F, 3F, 2F, 1F, 0.2F, 0.02F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 0, 30, -1.28F, 2.2F, -1.5F, 3F, 1F, 3F, 0.42F, 0.12F, 0.55F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 12, 30, 1F, 3.5F, -2.1F, 1F, 1F, 1F, 0.08F, 0.08F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_r", 16, 30, -1.5F, 0F, -1.5F, 3F, 6F, 3F, 0.05F, 0.03F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 28, 30, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.07F, 0.05F, 0.07F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 40, 30, -1.62F, 3F, -1.5F, 3F, 3F, 3F, 0.24F, 0.06F, 0.29F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 52, 30, -1.62F, 4F, -2.5F, 3F, 2F, 1F, 0.2F, 0.05F, 0.11F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 60, 30, -1.72F, 2.2F, -1.5F, 3F, 1F, 3F, 0.42F, 0.12F, 0.58F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 72, 30, -2F, 3.5F, -2.1F, 1F, 1F, 1F, 0.08F, 0.08F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 10, -2.3F, 8.4F, 3.8F, 2.35F, 0.42F, 0.35F, 0F, 0.07F, 0F, 1.1F, 0F, 0, null),
                    new Cloth(40, 0, 40, 10, -2.3F, 10F, 3.8F, 2.35F, 0.42F, 0.35F, 0F, 0F, 0F, 1.1F, -0.3F, 0, null),
                    new Cloth(80, 0, 40, 10, -2.3F, 8.8F, 3.8F, 2.35F, 0.42F, 0.35F, 0F, 0F, 0F, 1.1F, 0.38F, 0, null)),
                    Set.of("chest", "skirt")))
    );

    private GeneratedAndroidOutfits() {}
}
