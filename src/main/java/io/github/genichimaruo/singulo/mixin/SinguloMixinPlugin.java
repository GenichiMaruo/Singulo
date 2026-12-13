package io.github.genichimaruo.singulo.mixin;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Keep the optional, version-specific renderer hooks out of Mixin preprocessing when their ABI is absent. */
public final class SinguloMixinPlugin implements IMixinConfigPlugin {
    private static final String CHUNK = "net.caffeinemc.mods.sodium.client.render.chunk.";

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (!mixinClassName.equals("io.github.genichimaruo.singulo.mixin.SodiumRayleighRebuildMixin")) {
            return true;
        }
        // Sodium 0.8 uses integer flags and revisits skipped pending work itself.
        // Read bytecode through Mixin without defining Sodium classes:
        // require = 0 only affects injection lookup, after Mixin has already resolved the old enum.
        var bytecode = MixinService.getService().getBytecodeProvider();
        try {
            var section = bytecode.getClassNode(CHUNK + "RenderSection");
            boolean legacy = section.methods.stream().anyMatch(method -> method.name.equals("getPendingUpdate")
                    && method.desc.equals("()L" + CHUNK.replace('.', '/') + "ChunkUpdateType;"));
            if (!legacy) return false;
            bytecode.getClassNode(CHUNK + "ChunkUpdateType");
            return true;
        } catch (ClassNotFoundException | IOException ignored) {
            return false;
        }
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
