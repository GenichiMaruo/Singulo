package io.github.genichimaruo.singulo.mixin;

import io.github.genichimaruo.singulo.recipe.ModpackRecipePacks;
import java.util.Arrays;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.repository.ServerPacksSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ServerPacksSource.class)
abstract class RecipePackSourceMixin {
    @ModifyArg(method = "createPackRepository(Ljava/nio/file/Path;Lnet/minecraft/world/level/validation/DirectoryValidator;)Lnet/minecraft/server/packs/repository/PackRepository;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/packs/repository/PackRepository;<init>([Lnet/minecraft/server/packs/repository/RepositorySource;)V"))
    private static RepositorySource[] singulo$recipePacks(RepositorySource[] original) {
        var sources = Arrays.copyOf(original, original.length + 1);
        sources[original.length] = ModpackRecipePacks::register;
        return sources;
    }
}
