package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.network.ProgramWatchPayload;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * 届いたプログラムの様子（0.26.0。{@link ProgramWatchPayload}）。開いている画面の1つだけを持ち、画面の番号が違えば使わない。
 * ワールドを出ると消す（{@link SinguloClient#clearWorldState}）。
 */
public final class ProgramWatch {
    @Nullable
    private static ProgramWatchPayload controller;
    private static int varsContainer = -1;
    private static List<String> vars = List.of();

    private ProgramWatch() {}

    public static void receive(ProgramWatchPayload payload) {
        if (payload.status() >= 0) controller = payload;
        varsContainer = payload.containerId();
        vars = payload.vars();
    }

    /** 制御ターミナルの様子（その画面のものがなければ null）。 */
    @Nullable
    static ProgramWatchPayload controller(int containerId) {
        return controller != null && controller.containerId() == containerId ? controller : null;
    }

    /** 変数の見張り（その画面のものがなければ空）。 */
    static List<String> vars(int containerId) {
        return varsContainer == containerId ? vars : List.of();
    }

    public static void clear() {
        controller = null;
        varsContainer = -1;
        vars = List.of();
    }
}
