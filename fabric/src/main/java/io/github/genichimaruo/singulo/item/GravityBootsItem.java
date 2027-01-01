package io.github.genichimaruo.singulo.item;

import io.github.genichimaruo.singulo.fabric.SinguloFabric;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * 重力ブーツ（封印コンテナの量子錠から）。履いていると落下ダメージを受けない。
 * 空中で壁に触れてジャンプすると、壁を蹴って跳べる（着地までに {@link #WALL_JUMPS} 回。操作はクライアントの GravityBootsClient）。
 */
public class GravityBootsItem extends ArmorItem {
    public static final int WALL_JUMPS = 3;
    private static Holder<ArmorMaterial> material;
    public static final net.minecraft.sounds.SoundEvent WALL_JUMP_SOUND =
            net.minecraft.sounds.SoundEvent.createVariableRangeEvent(SinguloFabric.id("gravity_boots.wall_jump"));
    public static GravityBootsItem registerIsolated() {
        EnumMap<ArmorItem.Type, Integer> defense = new EnumMap<>(ArmorItem.Type.class);
        for (ArmorItem.Type t : ArmorItem.Type.values()) {
            defense.put(t, t == ArmorItem.Type.BOOTS ? 3 : 0);
        }
        material = Registry.registerForHolder(BuiltInRegistries.ARMOR_MATERIAL, SinguloFabric.id("gravity"),
                new ArmorMaterial(defense, 15, SoundEvents.ARMOR_EQUIP_NETHERITE, () -> Ingredient.EMPTY,
                        List.of(new ArmorMaterial.Layer(SinguloFabric.id("gravity"))), 2.0F, 0.0F));
        Registry.register(BuiltInRegistries.SOUND_EVENT, WALL_JUMP_SOUND.getLocation(), WALL_JUMP_SOUND);
        return Registry.register(BuiltInRegistries.ITEM, SinguloFabric.id("gravity_boots"),
                new GravityBootsItem(new Properties().rarity(net.minecraft.world.item.Rarity.RARE), 3));
    }

    private final int stage;

    private GravityBootsItem(Properties properties, int stage) {
        super(material, ArmorItem.Type.BOOTS, properties.durability(ArmorItem.Type.BOOTS.getDurability(40)));
        this.stage = stage;
    }

    public int stage() {
        return stage;
    }

    public static boolean wearing(LivingEntity entity) {
        return entity.getItemBySlot(EquipmentSlot.FEET).getItem() instanceof GravityBootsItem;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<net.minecraft.network.chat.Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        SinguloItem.addStageLine(tooltip, stage);
    }
}
