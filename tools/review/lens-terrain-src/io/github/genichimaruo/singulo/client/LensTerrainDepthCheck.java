package io.github.genichimaruo.singulo.client;

public final class LensTerrainDepthCheck {
    private static int checks;

    private static void expect(String label, float expected, LensTerrainDepth plan) {
        if (Float.compare(expected, plan.cutoff()) != 0) {
            throw new AssertionError(label + ": expected " + expected + ", got " + plan.cutoff());
        }
        checks++;
    }

    public static void main(String[] args) {
        var plan = new LensTerrainDepth();
        expect("no sources", 1F, plan);
        plan.include(.7F, false, false);
        expect("unmodified source", 1F, plan);
        plan.include(Float.NaN, false, true);
        plan.include(-1F, true, false);
        plan.include(1F, false, true);
        expect("invalid depth ignored", 1F, plan);
        plan.include(.7F, false, true);
        expect("same-depth opt-in", .7F, plan);
        plan.include(.8F, false, true);
        expect("two distinct opt-in depths fall back", 1F, plan);
        plan.include(.9F, true, false);
        expect("mixed frame retains Jet cutoff", .9F, plan);
        plan.include(.85F, true, false);
        expect("nearest valid Jet retains priority", .85F, plan);

        plan = new LensTerrainDepth();
        plan.include(.72F, false, true);
        expect("single Penrose", .72F, plan);
        plan.include(.42F, false, false);
        expect("closer non-opted lens blocks new split", 1F, plan);

        plan = new LensTerrainDepth();
        plan.include(.91F, true, false);
        plan.include(.84F, false, false);
        expect("Jet-only split unchanged with unrelated world lens", .91F, plan);
        System.out.println("Lens terrain depth: " + checks + " checks passed");
    }
}
