package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.Singulo;

/** GameTest 中は設定ファイルの監視を止める。-PtestClasses で絞った実行にも必ず入るように、テストのクラスから分けた。 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = Singulo.MODID)
public final class StableTestConfig {
    private StableTestConfig() {}

    /** ConfigValue.set() auto-saves; a delayed file watcher reload can undo another test's temporary setting. */
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stabilizeGameTestConfig(net.minecraftforge.event.server.ServerStartedEvent event) throws java.io.IOException {
        if (!net.minecraftforge.gametest.ForgeGameTestHooks.isGametestServer()) return;
        for (var config : net.minecraftforge.fml.config.ConfigTracker.INSTANCE.configSets()
                .get(net.minecraftforge.fml.config.ModConfig.Type.SERVER)) {
            if (config.getModId().equals(Singulo.MODID)) {
                com.electronwill.nightconfig.core.file.FileWatcher.defaultInstance().removeWatch(config.getFullPath());
                Singulo.LOGGER.info("GameTests: disabled asynchronous config watching for {}", config.getFileName());
            }
        }
    }
}
