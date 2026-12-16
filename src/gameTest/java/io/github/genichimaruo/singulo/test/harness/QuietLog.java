package io.github.genichimaruo.singulo.test.harness;

import io.github.genichimaruo.singulo.Singulo;
import java.util.function.Predicate;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.filter.AbstractFilter;

/**
 * 自動テストの画面出力を、失敗・警告・結果だけにする。読むのはほとんどAIエージェントなので、合格した分は文字を使わない。
 * <ul>
 *   <li>全テストを1件1文字で並べる本体の行（ログの98%を占めていた）は、どこにも出さない</li>
 *   <li>本体のふだんの記録（参加、進捗、テスト群の開始など）は logs/latest.log にだけ残す</li>
 * </ul>
 */
@EventBusSubscriber(modid = Singulo.MODID)
public final class QuietLog {
    private static final String RESULTS = GameTestServer.class.getName();

    @SubscribeEvent
    public static void start(ServerAboutToStartEvent event) {
        if (!(event.getServer() instanceof GameTestServer)) return;
        var results = (Logger) LogManager.getLogger(RESULTS);
        results.addFilter(deny(e -> e.getMessage().getFormattedMessage().matches("\\[[ _+xX]+]|=+")));
        if (results.getContext().getConfiguration().getAppender("Console") instanceof AbstractAppender console) {
            console.addFilter(deny(e -> e.getLevel().isLessSpecificThan(Level.INFO)
                    && e.getLoggerName().startsWith("net.minecraft.") && !e.getLoggerName().equals(RESULTS)));
        }
    }

    private static AbstractFilter deny(Predicate<LogEvent> unwanted) {
        return new AbstractFilter() {
            @Override
            public Result filter(LogEvent event) {
                return unwanted.test(event) ? Result.DENY : Result.NEUTRAL;
            }
        };
    }

    private QuietLog() {}
}
