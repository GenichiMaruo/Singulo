package io.github.genichimaruo.singulo.android;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.registry.SinguloComponents;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/**
 * アンドロイドの改良（0.24.0）。設計メモリに記録し（データコンポーネント {@code singulo:android_upgrades}）、そのメモリで印刷した
 * アンドロイドに写す。改良台で1段ずつ、項目を1つ選んで上げる（最大 {@link #MAX_TIER} 段）。
 * <p>
 * 改良が受け持つのは素体の基本の能力（体力・基礎攻撃力・走りの速さ）と武器の作りだけ。防御（装甲板）・技の待ち時間と大技の威力・
 * 特殊な効果（武装モジュール）・充電の量（バッテリーアップグレード）には触れない。
 */
public record AndroidUpgrades(int health, int attack, int speed, int weapon) {
    public static final AndroidUpgrades NONE = new AndroidUpgrades(0, 0, 0, 0);
    /** 改良の段数の上限。1〜3段は改良型アンドロイドキット、4〜6段はコラプサー・アンドロイドキットで印刷する。 */
    public static final int MAX_TIER = 6;
    /** 体力・基礎攻撃力・走りの速さを上げられる回数。 */
    public static final int STAT_MAX = 3;
    /** 1回ごとの上がり幅（素の値に対する割合）。 */
    public static final double HEALTH_STEP = 0.20, ATTACK_STEP = 0.15, SPEED_STEP = 0.10;
    /** 項目の番号（改良台のボタン）。 */
    public static final int HEALTH = 0, ATTACK = 1, SPEED = 2, WEAPON = 3, ITEMS = 4;
    /** 段数ごとに要るキット。 */
    public static final String KIT = "android_kit", IMPROVED_KIT = "improved_android_kit", COLLAPSAR_KIT = "collapsar_android_kit";

    public static final Codec<AndroidUpgrades> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("health", 0).forGetter(AndroidUpgrades::health),
            Codec.INT.optionalFieldOf("attack", 0).forGetter(AndroidUpgrades::attack),
            Codec.INT.optionalFieldOf("speed", 0).forGetter(AndroidUpgrades::speed),
            Codec.INT.optionalFieldOf("weapon", 0).forGetter(AndroidUpgrades::weapon)
    ).apply(i, AndroidUpgrades::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, AndroidUpgrades> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AndroidUpgrades::health, ByteBufCodecs.VAR_INT, AndroidUpgrades::attack,
            ByteBufCodecs.VAR_INT, AndroidUpgrades::speed, ByteBufCodecs.VAR_INT, AndroidUpgrades::weapon, AndroidUpgrades::new);

    private static final Identifier HEALTH_ID = Singulo.id("upgrade_health"), SPEED_ID = Singulo.id("upgrade_speed");

    public AndroidUpgrades {
        health = Mth.clamp(health, 0, STAT_MAX);
        attack = Mth.clamp(attack, 0, STAT_MAX);
        speed = Mth.clamp(speed, 0, STAT_MAX);
        weapon = Math.max(0, weapon);
    }

    /** 改良の段数（上げた回数の合計）。 */
    public int tier() {
        return health + attack + speed + weapon;
    }

    public boolean isNone() {
        return tier() == 0;
    }

    /** 項目の今の回数。 */
    public int level(int item) {
        return switch (item) {
            case HEALTH -> health;
            case ATTACK -> attack;
            case SPEED -> speed;
            case WEAPON -> weapon;
            default -> 0;
        };
    }

    /** 項目を上げられる回数（武器の改造は型ごと）。 */
    public static int cap(int item, AndroidKind kind) {
        return item == WEAPON ? kind.weaponLevels : item >= 0 && item < WEAPON ? STAT_MAX : 0;
    }

    /** 型 kind のメモリで、この項目をもう1回上げられるか。 */
    public boolean canRaise(int item, AndroidKind kind) {
        return tier() < MAX_TIER && level(item) < cap(item, kind);
    }

    /** 項目を1回上げたもの。 */
    public AndroidUpgrades raise(int item) {
        return new AndroidUpgrades(health + (item == HEALTH ? 1 : 0), attack + (item == ATTACK ? 1 : 0),
                speed + (item == SPEED ? 1 : 0), weapon + (item == WEAPON ? 1 : 0));
    }

    /** 与えるダメージの倍率（技ごとの値にかける）。 */
    public float attackMultiplier() {
        return (float) (1 + ATTACK_STEP * attack);
    }

    // ------------------------------------------------------------------ メモリとキット

    /** メモリに記録した改良（なければ {@link #NONE}）。 */
    public static AndroidUpgrades of(ItemStack memory) {
        return memory.isEmpty() ? NONE : memory.getOrDefault(SinguloComponents.ANDROID_UPGRADES.get(), NONE);
    }

    /** メモリに改良を記録する（改良がなければ消す。改良していないメモリと重ねられるように）。 */
    public static void set(ItemStack memory, AndroidUpgrades upgrades) {
        if (upgrades.isNone()) {
            memory.remove(SinguloComponents.ANDROID_UPGRADES.get());
        } else {
            memory.set(SinguloComponents.ANDROID_UPGRADES.get(), upgrades);
        }
    }

    /** 段数 tier のメモリで印刷するのに要るキットのアイテムID。 */
    public static String kitFor(int tier) {
        return tier <= 0 ? KIT : tier <= 3 ? IMPROVED_KIT : COLLAPSAR_KIT;
    }

    /** アンドロイドキット（3種類のどれか）か。 */
    public static boolean isAnyKit(ItemStack stack) {
        return kitTier(stack) >= 0;
    }

    /** キットの種類（0: アンドロイドキット、1: 改良型、2: コラプサー。キットでなければ -1）。 */
    public static int kitTier(ItemStack stack) {
        if (stack.isEmpty()) {
            return -1;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!Singulo.MODID.equals(id.getNamespace())) {
            return -1;
        }
        return switch (id.getPath()) {
            case KIT -> 0;
            case IMPROVED_KIT -> 1;
            case COLLAPSAR_KIT -> 2;
            default -> -1;
        };
    }

    /** このメモリで印刷するのに、このキットが合うか（段数で決まる1種類だけ）。 */
    public static boolean kitFits(ItemStack memory, ItemStack kit) {
        int need = kitIndex(of(memory).tier());
        return kitTier(kit) == need;
    }

    /** 段数で決まるキットの種類（{@link #kitTier} と同じ番号）。 */
    public static int kitIndex(int tier) {
        return tier <= 0 ? 0 : tier <= 3 ? 1 : 2;
    }

    // ------------------------------------------------------------------ アンドロイドへ写す

    /** 体力と走りの速さを属性の補正として付ける（保存される。付け直すと置き換える）。 */
    void applyAttributes(RuinAndroid android) {
        var max = android.getAttribute(Attributes.MAX_HEALTH);
        if (max != null) {
            max.removeModifier(HEALTH_ID);
            if (health > 0) {
                max.addPermanentModifier(new AttributeModifier(HEALTH_ID, HEALTH_STEP * health, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            }
        }
        var move = android.getAttribute(Attributes.MOVEMENT_SPEED);
        if (move != null) {
            move.removeModifier(SPEED_ID);
            if (speed > 0) {
                move.addPermanentModifier(new AttributeModifier(SPEED_ID, SPEED_STEP * speed, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            }
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("health", health);
        tag.putInt("attack", attack);
        tag.putInt("speed", speed);
        tag.putInt("weapon", weapon);
        return tag;
    }

    public static AndroidUpgrades load(@Nullable CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return NONE;
        }
        return new AndroidUpgrades(tag.getIntOr("health", 0), tag.getIntOr("attack", 0), tag.getIntOr("speed", 0), tag.getIntOr("weapon", 0));
    }
}
