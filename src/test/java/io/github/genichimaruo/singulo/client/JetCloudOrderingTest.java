package io.github.genichimaruo.singulo.client;

import java.util.ArrayList;
import java.util.List;

/** The vanilla fallback and the early path must not draw twice. */
public final class JetCloudOrderingTest {
    public static void main(String[] args) {
        assertOrder(true, List.of("clouds", "jet"));
        assertOrder(false, List.of("jet", "clouds"));
    }

    private static void assertOrder(boolean early, List<String> expected) {
        var trace = new ArrayList<String>();
        var clouds = new JetCloudOrdering.DrawOnce(() -> trace.add("clouds"));
        if (early) clouds.run();
        trace.add("jet");
        clouds.run();
        if (!trace.equals(expected)) {
            throw new AssertionError("Expected " + expected + " but drew " + trace);
        }
    }
}
