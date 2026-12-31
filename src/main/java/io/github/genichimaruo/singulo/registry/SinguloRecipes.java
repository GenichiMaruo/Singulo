package io.github.genichimaruo.singulo.registry;

import io.github.genichimaruo.singulo.Singulo;
import io.github.genichimaruo.singulo.recipe.AttireRecipe;
import io.github.genichimaruo.singulo.recipe.FacilityReconstructorRecipe;
import io.github.genichimaruo.singulo.recipe.MachineRecipe;
import io.github.genichimaruo.singulo.recipe.SmesUpgradeRecipe;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SinguloRecipes {
    public static final DeferredRegister<RecipeType<?>> TYPES = DeferredRegister.create(Registries.RECIPE_TYPE, Singulo.MODID);
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, Singulo.MODID);

    public static final Supplier<RecipeType<MachineRecipe>> MACHINE = TYPES.register("machine",
            () -> RecipeType.simple(Singulo.id("machine")));
    public static final Supplier<RecipeSerializer<MachineRecipe>> MACHINE_SERIALIZER = SERIALIZERS.register("machine",
            MachineRecipe.Serializer::new);

    public static final Supplier<RecipeSerializer<SmesUpgradeRecipe>> SMES_UPGRADE = SERIALIZERS.register("smes_upgrade", SmesUpgradeRecipe.Serializer::new);

    public static final Supplier<RecipeSerializer<FacilityReconstructorRecipe>> FACILITY_RECONSTRUCTOR =
            SERIALIZERS.register("facility_reconstructor", FacilityReconstructorRecipe.Serializer::new);
    /** プログラムカードの写し（0.26.0）。 */
    public static final Supplier<RecipeSerializer<io.github.genichimaruo.singulo.recipe.ProgramCardCopyRecipe>> PROGRAM_CARD_COPY =
            SERIALIZERS.register("program_card_copy", io.github.genichimaruo.singulo.recipe.ProgramCardCopyRecipe.Serializer::new);

    /** アンドロイドの装飾と服（1.0.0。アンドロイド仕立て台だけで作る）。 */
    public static final Supplier<RecipeType<AttireRecipe>> ATTIRE = TYPES.register("android_attire",
            () -> RecipeType.simple(Singulo.id("android_attire")));
    public static final Supplier<RecipeSerializer<AttireRecipe>> ATTIRE_SERIALIZER = SERIALIZERS.register("android_attire",
            AttireRecipe.Serializer::new);

    private SinguloRecipes() {}
}
