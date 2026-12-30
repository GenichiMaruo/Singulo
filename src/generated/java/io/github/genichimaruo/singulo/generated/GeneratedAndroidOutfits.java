package io.github.genichimaruo.singulo.generated;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Generated from tools/android_outfits.py. */
public final class GeneratedAndroidOutfits {
    /** 体の部位 part に重ねる箱: 絵の場所、位置、大きさ、各面を広げる量、支点、回転（ラジアン）、下の端を外へ広げる量（右・左・前・後ろ）。 */
    public record Box(String part, int u, int v, float x, float y, float z, float w, float h, float d,
                      float growX, float growY, float growZ, float pivotX, float pivotY, float pivotZ,
                      float rotX, float rotY, float rotZ, float flareRight, float flareLeft, float flareFront, float flareBack) {}

    /** 腰から垂れる布（tools/android_outfits.py の Outfit.cloth）。columns・rows は絵のドット。 */
    public record Cloth(int u, int v, int columns, int rows, float top, float length, float halfX, float halfZ,
                        float flare, float settle, float pleat, float openFront, float swing, float over, int stars) {}

    /** hide: 隠す制服の部品（skirt・chest・shins など）。 */
    public record Outfit(List<Box> boxes, List<Cloth> cloths, Set<String> hide) {}

    public static final int WIDTH = 128, LAYER = 64;

    /** 服の見た目の種類（AndroidAccessoryItem.style）→ 形。 */
    public static final Map<String, Outfit> BY_STYLE = Map.ofEntries(
            Map.entry("long_skirt", new Outfit(
                    List.of(
                    new Box("hips", 40, 0, -3.5F, -4F, -2F, 7F, 1F, 4F, 0.24F, 0.12F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 12, -3.3F, 12F, 3.62F, 2.12F, 0.25F, 0.55F, 0.16F, 0F, 1F, 0F, 0)),
                    Set.of("skirt"))),
            Map.entry("maid_dress", new Outfit(
                    List.of(
                    new Box("torso", 80, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.24F, 0.08F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 98, 0, -3F, -8F, -1.5F, 6F, 2F, 3F, 0.36F, 0.2F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 116, 0, -0.5F, -7.3F, -2.35F, 1F, 1F, 1F, -0.05F, -0.05F, -0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 0, 14, -2F, -5.6F, -2.3F, 4F, 5F, 1F, 0.1F, 0F, -0.32F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 10, 14, 1.45F, -8F, -1.5F, 1F, 8F, 3F, -0.05F, 0.2F, 0.46F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 18, 14, 0F, -0.5F, -1.5F, 2F, 1F, 3F, 0F, -0.25F, 0.25F, 2.25F, -8F, 0F, 0F, 0F, 0.35F, 0F, 0F, 0F, 0F),
                    new Box("torso", 28, 14, -2.45F, -8F, -1.5F, 1F, 8F, 3F, -0.05F, 0.2F, 0.46F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 36, 14, -2F, -0.5F, -1.5F, 2F, 1F, 3F, 0F, -0.25F, 0.25F, -2.25F, -8F, 0F, 0F, 0F, -0.35F, 0F, 0F, 0F, 0F),
                    new Box("hips", 46, 14, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.42F, 0.12F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 68, 14, 0F, -1F, -0.5F, 3F, 2F, 1F, 0F, 0F, -0.1F, 0F, -2.2F, 2.75F, 0.1F, -0.25F, -0.18F, 0F, 0F, 0F, 0F),
                    new Box("hips", 76, 14, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0.15F, 0F, -0.3F, 0.7F, -1.8F, 2.9F, 0.34F, 0F, -0.2F, 0F, 0F, 0F, 0F),
                    new Box("hips", 80, 14, -3F, -1F, -0.5F, 3F, 2F, 1F, 0F, 0F, -0.1F, 0F, -2.2F, 2.75F, 0.1F, 0.25F, 0.18F, 0F, 0F, 0F, 0F),
                    new Box("hips", 88, 14, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0.15F, 0F, -0.3F, -0.7F, -1.8F, 2.9F, 0.34F, 0F, 0.2F, 0F, 0F, 0F, 0F),
                    new Box("hips", 92, 14, -0.5F, -2.9F, 2.5F, 1F, 1F, 1F, 0.12F, 0.25F, 0.05F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 96, 14, -1.5F, -0.9F, -1.5F, 3F, 3F, 3F, 0.28F, 0.1F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 108, 14, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.16F, 0.05F, 0.16F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 116, 14, -1.5F, -0.9F, -1.5F, 3F, 3F, 3F, 0.28F, 0.1F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 0, 25, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.16F, 0.05F, 0.16F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 8, 25, -1F, 0F, -1F, 2F, 5F, 2F, 0.12F, 0.02F, 0.12F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 16, 25, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 14, -2.3F, 13.4F, 3.7F, 2.2F, 0.23F, 0.6F, 0.14F, 0F, 1F, 0F, 0),
                    new Cloth(40, 0, 40, 10, -2.3F, 9.6F, 3.7F, 2.2F, 0.23F, 0.6F, 0F, -1.15F, 1F, 0.34F, 0)),
                    Set.of("chest", "skirt"))),
            Map.entry("sailor_uniform", new Outfit(
                    List.of(
                    new Box("torso", 40, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.3F, 0.05F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 58, 0, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.34F, 0.1F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 80, 0, -3F, -8F, -1.5F, 6F, 5F, 3F, 0.62F, 0.22F, 0.66F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 98, 0, -1F, -4.5F, -2.7F, 2F, 2F, 1F, 0F, -0.15F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 104, 0, -1F, 0F, -0.5F, 2F, 3F, 1F, 0F, 0F, -0.22F, 0.8F, -3.2F, -2.25F, -0.12F, 0F, -0.38F, 0F, 0F, 0F, 0F),
                    new Box("torso", 110, 0, -1F, 0F, -0.5F, 2F, 3F, 1F, 0F, 0F, -0.22F, -0.8F, -3.2F, -2.25F, -0.12F, 0F, 0.38F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 116, 0, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.34F, 0.1F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 0, 11, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.34F, 0.1F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 8, 11, -1F, 0F, -1F, 2F, 5F, 2F, 0.26F, 0.02F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_r", 16, 11, -1.5F, 0F, -1.5F, 3F, 1F, 3F, 0.02F, 0.06F, 0.02F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 7, -2.3F, 6.6F, 3.66F, 2.16F, 0.36F, 0.25F, 0.26F, 0F, 1F, 0F, 0)),
                    Set.of("chest", "skirt"))),
            Map.entry("hakama", new Outfit(
                    List.of(
                    new Box("torso", 40, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.32F, 0.06F, 0.32F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 58, 0, -3F, -8F, -1.5F, 6F, 5F, 3F, 0.42F, 0.14F, 0.44F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 76, 0, -3F, -3F, -1.5F, 6F, 3F, 3F, 0.52F, 0.1F, 0.52F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 94, 0, -3.5F, -3F, -2F, 7F, 1F, 4F, 0.4F, 0.15F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 116, 0, -1F, -2.6F, -2.83F, 2F, 2F, 1F, 0F, -0.2F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 122, 0, 0F, -1F, -0.5F, 2F, 1F, 1F, 0F, 0.05F, -0.15F, 0.6F, -1.4F, -2.3F, 0F, 0F, 0.3F, 0F, 0F, 0F, 0F),
                    new Box("hips", 0, 12, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0F, 0F, -0.3F, 0.6F, -3.4F, -2.85F, -0.24F, 0F, -0.1F, 0F, 0F, 0F, 0F),
                    new Box("torso", 4, 12, -2F, -1F, -0.5F, 2F, 1F, 1F, 0F, 0.05F, -0.15F, -0.6F, -1.4F, -2.3F, 0F, 0F, -0.3F, 0F, 0F, 0F, 0F),
                    new Box("hips", 10, 12, -0.5F, 0F, -0.5F, 1F, 5F, 1F, 0F, 0F, -0.3F, -0.6F, -3.4F, -2.85F, -0.24F, 0F, 0.1F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 14, 12, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.42F, 0.1F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 22, 12, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.42F, 0.1F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 30, 12, -1F, 0F, -1F, 2F, 4F, 2F, 0.42F, 0.02F, 0.42F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 38, 12, -1F, -1F, 1F, 2F, 5F, 3F, 0.34F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 48, 12, -1F, 1.6F, 1F, 2F, 4F, 3F, 0.34F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 58, 12, -1.5F, 1F, -1.5F, 3F, 5F, 3F, 0.12F, 0F, 0.12F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_l", 70, 12, -1.5F, 4F, -2.5F, 3F, 2F, 1F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 58, 12, -1.5F, 1F, -1.5F, 3F, 5F, 3F, 0.12F, 0F, 0.145F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("shin_r", 70, 12, -1.5F, 4F, -2.5F, 3F, 2F, 1F, 0.08F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 12, -2.3F, 11.6F, 3.3F, 1.8F, 0.24F, 0.45F, 0.34F, 0F, 1F, 0.5F, 0)),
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
                    new Cloth(0, 0, 40, 10, -2.5F, 9.6F, 3.72F, 2.4F, 0.27F, 0.2F, 0F, 0.42F, 1.25F, 0.62F, 0),
                    new Cloth(40, 0, 40, 10, -2.3F, 9.2F, 3.72F, 2.4F, 0.27F, 0.2F, 0F, 0.42F, 1.25F, -0.16F, 0)),
                    Set.of("skirt_tail"))),
            Map.entry("mechanic_overalls", new Outfit(
                    List.of(
                    new Box("torso", 0, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.24F, 0.04F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0.55F, 0.55F, 0.65F, 0.6F),
                    new Box("arm_r", 18, 0, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.06F, 0.02F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 26, 0, -3.5F, -3F, -2F, 7F, 3F, 4F, 0.42F, 0.05F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0.35F, 0.35F, 0.25F, 0.3F),
                    new Box("hips", 48, 0, -3.5F, -3.3F, -2F, 7F, 1F, 4F, 0.55F, 0.05F, 0.75F, 0F, 0F, 0F, 0F, 0F, 0F, 0.4F, 0.4F, 0.45F, 0.5F),
                    new Box("hips", 70, 0, -3.5F, -2.2F, -2F, 7F, 1F, 4F, 0.95F, 0.05F, 1.2F, 0F, 0F, 0F, 0F, 0F, 0F, -0.3F, -0.3F, -0.35F, -0.35F),
                    new Box("hips", 92, 0, -2.5F, -1.5F, 2.6F, 5F, 4F, 1F, 0.1F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.45F, 0.45F, 0F, 0.45F),
                    new Box("hips", 104, 0, -1F, -3.2F, -3.9F, 2F, 2F, 1F, 0.25F, 0.1F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 110, 0, -1F, 0F, -0.5F, 2F, 5F, 1F, -0.05F, 0F, 0.1F, 1F, -1.7F, -3.45F, -0.12F, 0F, -0.32F, 0.4F, 0.4F, 0.12F, 0.12F),
                    new Box("hips", 116, 0, -1F, 0F, -0.5F, 2F, 5F, 1F, -0.05F, 0F, 0.1F, -1F, -1.7F, -3.45F, -0.12F, 0F, 0.32F, 0.4F, 0.4F, 0.12F, 0.12F),
                    new Box("leg_l", 0, 11, -1.135F, 0F, -1.5F, 3F, 6F, 3F, 0.485F, 0.06F, 0.6F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0.85F, 0.5F, 0.45F),
                    new Box("shin_l", 12, 11, -0.745F, -0.3F, -1.5F, 3F, 3F, 3F, 0.865F, 0.06F, 1F, 0F, 0F, 0F, 0F, 0F, 0F, -0.2F, 0.1F, 0.1F, 0.2F),
                    new Box("shin_l", 24, 11, -0.535F, 2.5F, -1.5F, 3F, 2F, 3F, 0.885F, 0.06F, 1.25F, 0F, 0F, 0F, 0F, 0F, 0F, -0.35F, -1.05F, -0.75F, -0.8F),
                    new Box("shin_l", 36, 11, -0.965F, 4.2F, -1.5F, 3F, 1F, 3F, 0.185F, 0.06F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.1F, 0.1F, 0.1F),
                    new Box("shin_l", 48, 11, -1.5F, 4F, -2.8F, 3F, 2F, 4F, 0F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.05F, 0.15F, 0.1F),
                    new Box("leg_r", 62, 11, -1.865F, 0F, -1.5F, 3F, 6F, 3F, 0.485F, 0.06F, 0.6F, 0F, 0F, 0F, 0F, 0F, 0F, 0.85F, 0F, 0.5F, 0.45F),
                    new Box("shin_r", 74, 11, -2.255F, -0.3F, -1.5F, 3F, 3F, 3F, 0.865F, 0.06F, 1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.1F, -0.2F, 0.1F, 0.2F),
                    new Box("shin_r", 86, 11, -2.465F, 2.5F, -1.5F, 3F, 2F, 3F, 0.885F, 0.06F, 1.25F, 0F, 0F, 0F, 0F, 0F, 0F, -1.05F, -0.35F, -0.75F, -0.8F),
                    new Box("shin_r", 98, 11, -2.035F, 4.2F, -1.5F, 3F, 1F, 3F, 0.185F, 0.06F, 0.45F, 0F, 0F, 0F, 0F, 0F, 0F, 0.1F, 0.05F, 0.1F, 0.1F),
                    new Box("shin_r", 110, 11, -1.5F, 4F, -2.8F, 3F, 2F, 4F, 0F, 0F, 0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0.05F, 0.05F, 0.15F, 0.1F),
                    new Box("forearm_l", 0, 20, -1F, 3F, -1F, 2F, 2F, 2F, 0.3F, 0.05F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(),
                    Set.of("chest", "shins", "skirt"))),
            Map.entry("hoodie_outfit", new Outfit(
                    List.of(
                    new Box("torso", 0, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.62F, 0.1F, 0.7F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 18, 0, -3.5F, -3F, -2F, 7F, 3F, 4F, 0.44F, 0.05F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 40, 0, -2F, -2.6F, -2.8F, 4F, 3F, 1F, 0.1F, 0F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 50, 0, -0.5F, -0.8F, -2F, 1F, 2F, 4F, 0.15F, 0F, 0.15F, 2.7F, -8F, -0.2F, 0F, -0.16F, 0.3F, 0F, 0F, 0F, 0F),
                    new Box("torso", 60, 0, -0.5F, 0F, -0.5F, 1F, 3F, 1F, -0.3F, 0F, -0.3F, 1F, -6.9F, -2.5F, 0F, 0F, -0.06F, 0F, 0F, 0F, 0F),
                    new Box("torso", 64, 0, -0.5F, -0.8F, -2F, 1F, 2F, 4F, 0.15F, 0F, 0.15F, -2.7F, -8F, -0.2F, 0F, 0.16F, -0.3F, 0F, 0F, 0F, 0F),
                    new Box("torso", 74, 0, -0.5F, 0F, -0.5F, 1F, 3F, 1F, -0.3F, 0F, -0.3F, -1F, -6.9F, -2.5F, 0F, 0F, 0.06F, 0F, 0F, 0F, 0F),
                    new Box("torso", 78, 0, -2.5F, -8.6F, 1.3F, 5F, 3F, 1F, 0.3F, 0.1F, 0.35F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 90, 0, -2F, -7.9F, -2.6F, 4F, 1F, 1F, 0.15F, 0.1F, -0.1F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 100, 0, 1.1F, -5.6F, -2.55F, 1F, 1F, 1F, 0.05F, 0.05F, -0.25F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 104, 0, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.55F, 0.1F, 0.55F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 112, 0, -1F, -0.5F, -1F, 2F, 5F, 2F, 0.55F, 0.1F, 0.55F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 120, 0, -1F, 0F, -1F, 2F, 5F, 2F, 0.5F, 0F, 0.5F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 0, 11, -1F, 4.6F, -1F, 2F, 1F, 2F, 0.3F, 0.1F, 0.3F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_l", 8, 11, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.26F, 0.1F, 0.26F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("leg_r", 8, 11, -1.5F, 0F, -1.5F, 3F, 3F, 3F, 0.26F, 0.115F, 0.285F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(),
                    Set.of("chest", "skirt"))),
            Map.entry("starry_dress", new Outfit(
                    List.of(
                    new Box("torso", 40, 0, -3F, -8F, -1.5F, 6F, 8F, 3F, 0.24F, 0.06F, 0.24F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 58, 0, -3F, -8F, -1.5F, 6F, 4F, 3F, 0.34F, 0.16F, 0.34F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 76, 0, -0.5F, -5.9F, -2.35F, 1F, 1F, 1F, 0.1F, 0.1F, -0.25F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("torso", 80, 0, -3F, -3F, -1.5F, 6F, 2F, 3F, 0.4F, 0.1F, 0.4F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("hips", 98, 0, -3.5F, -4F, -2F, 7F, 1F, 4F, 0.36F, 0.12F, 0.36F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 0, 16, -1.5F, -0.9F, -1.5F, 3F, 2F, 3F, 0.2F, 0.1F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_l", 12, 16, -1F, -0.5F, -1F, 2F, 3F, 2F, 0.28F, 0F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 20, 16, -1.5F, -0.9F, -1.5F, 3F, 2F, 3F, 0.2F, 0.1F, 0.2F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 32, 16, -1F, -0.5F, -1F, 2F, 3F, 2F, 0.28F, 0F, 0.28F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("arm_r", 40, 16, -1F, 1.5F, -1F, 2F, 3F, 2F, 0.06F, 0.02F, 0.06F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F),
                    new Box("forearm_l", 48, 16, -1F, 3F, -1F, 2F, 1F, 2F, 0.14F, 0F, 0.14F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F, 0F)),
                    List.of(
                    new Cloth(0, 0, 40, 16, -3.3F, 14F, 3.68F, 2.2F, 0.31F, 0.4F, 0.2F, 0F, 1F, 0F, 26)),
                    Set.of("chest", "skirt")))
    );

    private GeneratedAndroidOutfits() {}
}
