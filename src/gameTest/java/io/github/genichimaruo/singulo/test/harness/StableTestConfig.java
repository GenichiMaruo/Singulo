package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.Singulo;

/** GameTest 中は設定ファイルの再読み込みを止める。-PtestClasses で絞った実行にも必ず入るように、テストのクラスから分けた。 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = Singulo.MODID)
public final class StableTestConfig {
    private StableTestConfig() {}

    /** 自動保存後の再読み込みで別のテストの一時設定を上書きしない。 */
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stabilizeGameTestConfig(net.minecraftforge.event.server.ServerStartedEvent event) throws java.io.IOException {
        if (!net.minecraftforge.gametest.ForgeGameTestHooks.isGametestServer()) return;
        for (var config : net.minecraftforge.fml.config.ConfigTracker.INSTANCE.configSets()
                .get(net.minecraftforge.fml.config.ModConfig.Type.SERVER)) {
            if (config.getModId().equals(Singulo.MODID)) {
                // 終了時に Forge が監視を解除する。ここでは通知先だけを差し替え、二重解除を避ける。
                com.electronwill.nightconfig.core.file.FileWatcher.defaultInstance().setWatch(config.getFullPath(), () -> {});
                Singulo.LOGGER.info("GameTests: disabled asynchronous config reloads for {}", config.getFileName());
            }
        }
    }
}
