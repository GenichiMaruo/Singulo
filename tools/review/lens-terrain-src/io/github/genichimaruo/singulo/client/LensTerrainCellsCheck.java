package io.github.genichimaruo.singulo.client;

import io.github.genichimaruo.singulo.client.LensTerrainCells.Cell;
import io.github.genichimaruo.singulo.client.LensTerrainCells.Lens;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Every translucent pixel is composited exactly once, and never before a lens behind it has been applied. */
public final class LensTerrainCellsCheck {
    private static int checks;

    private static void expect(String label, boolean ok) {
        if (!ok) throw new AssertionError(label);
        checks++;
    }

    private static int covering(List<Cell> cells, float x, float y, float depth) {
        int n = 0;
        for (Cell c : cells) {
            if (x > c.minX() && x < c.maxX() && y > c.minY() && y < c.maxY() && depth >= c.near() && depth < c.far()) n++;
        }
        return n;
    }

    private static boolean inside(Lens lens, float x, float y) {
        return x > lens.minX() && x < lens.maxX() && y > lens.minY() && y < lens.maxY();
    }

    private static void frame(Random random, int count) {
        List<Lens> lenses = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            float x = random.nextFloat(), y = random.nextFloat(), w = random.nextFloat() * .3F + .01F;
            lenses.add(new Lens(Math.max(0, x - w), Math.max(0, y - w), Math.min(1, x + w), Math.min(1, y + w), random.nextFloat()));
        }
        lenses.sort((a, b) -> Float.compare(b.depth(), a.depth()));
        var terrain = new LensTerrainCells(lenses);
        List<List<Cell>> steps = new ArrayList<>();
        // Light drawn before any lens, then each lens from the farthest, sometimes with light after it.
        steps.add(terrain.behind(0, lenses));
        for (int i = 0; i < count; i++) {
            steps.add(terrain.behindEach(List.of(lenses.get(i))));
            steps.add(random.nextBoolean() ? terrain.behind(lenses.get(i).depth(), lenses.subList(i + 1, count)) : List.of());
        }
        List<Cell> rest = terrain.rest();
        for (int sample = 0; sample < 400; sample++) {
            float x = random.nextFloat(), y = random.nextFloat(), depth = random.nextFloat();
            int total = covering(rest, x, y, depth), drawnAt = total == 1 ? steps.size() : -1;
            for (int s = 0; s < steps.size(); s++) {
                int n = covering(steps.get(s), x, y, depth);
                total += n;
                if (n > 0) drawnAt = s;
            }
            expect("composited exactly once, got " + total, total == 1);
            int area = 0;
            for (Cell c : rest) if (x > c.minX() && x < c.maxX() && y > c.minY() && y < c.maxY()) area++;
            expect("the last step covers the screen once, got " + area, area == 1);
            for (int i = 0; i < count; i++) {
                if (!inside(lenses.get(i), x, y)) continue;
                boolean before = drawnAt <= 1 + 2 * i;
                // With more lenses than MAX_LENSES a small one may leave glass behind it unbent, but never bends glass in front.
                if (depth < lenses.get(i).depth()) expect("glass in front of lens " + i + " stays unbent", !before);
                else if (count <= LensTerrainCells.MAX_LENSES) expect("glass behind lens " + i + " bends", before);
            }
        }
    }

    public static void main(String[] args) {
        expect("no lens: one full cell", new LensTerrainCells(List.of()).rest().equals(LensTerrainCells.EVERYTHING));
        var random = new Random(7);
        for (int round = 0; round < 300; round++) frame(random, round % 12);
        for (int round = 0; round < 10; round++) frame(random, LensTerrainCells.MAX_LENSES + 8);
        System.out.println("Lens terrain cells: " + checks + " checks passed");
    }
}
