// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ShapesTest {
    @Test
    void fillSquareAndHole() {
        double[] outer = { 2, 2, 12, 2, 12, 12, 2, 12, 2, 2 };   // 10 x 10 cells
        double[] hole = { 5, 5, 9, 5, 9, 9, 5, 9, 5, 5 };         // 4 x 4
        AtomicInteger n = new AtomicInteger();
        Raster.fill(java.util.Arrays.asList(outer), 20, 20, (x, y) -> { n.incrementAndGet(); return 0; });
        assertEquals(100, n.get());
        n.set(0);
        Raster.fill(java.util.Arrays.asList(outer, hole), 20, 20, (x, y) -> { n.incrementAndGet(); return 0; });
        assertEquals(84, n.get(), "an island in a loch stays land");
        n.set(0);
        Raster.fill(java.util.Arrays.asList(new double[] { -5, -5, 30, -5, 30, 30, -5, 30, -5, -5 }), 20, 20, (x, y) -> { n.incrementAndGet(); return 0; });
        assertEquals(400, n.get(), "clipped to the grid");
    }

    @Test
    void thickLine() {
        AtomicInteger n = new AtomicInteger();
        Raster.line(new double[] { 0, 10, 20, 10 }, 1.0, 20, 20, (x, y) -> { assertTrue(Math.abs(y + 0.5 - 10) <= 1); n.incrementAndGet(); return 0; });
        assertEquals(40, n.get());
    }

    @Test
    void ringsJoin() {
        double[] a = { 0, 0, 0, 1, 1, 1 }, b = { 1, 1, 1, 0 }, c = { 0, 0, 1, 0 };   // c is backwards
        List<double[]> rings = Rings.join(java.util.Arrays.asList(a, b, c));
        assertEquals(1, rings.size());
        assertTrue(Rings.closed(rings.get(0)));
        assertEquals(10, rings.get(0).length);
        double[] r = Rings.reverse(new double[] { 1, 2, 3, 4 });
        assertArrayEquals(new double[] { 3, 4, 1, 2 }, r);
    }

    @Test
    void simplify() {
        double[] line = new double[202];
        for (int i = 0; i <= 100; i++) { line[2 * i] = i; line[2 * i + 1] = (i == 50) ? 10 : 0; }
        double[] s = Exports.simplify(line, 1);
        assertEquals(10, s.length, "straight runs collapse to the ends; the spike keeps its three points");
    }

    @Test
    void landClasses() {
        assertEquals(LandClass.WATER, LandClass.forTags(java.util.Collections.singletonMap("natural", "water")));
        assertEquals(LandClass.WOOD, LandClass.forTags(java.util.Collections.singletonMap("landuse", "forest")));
        assertEquals(LandClass.PARK, LandClass.forTags(java.util.Collections.singletonMap("leisure", "park")));
        assertNull(LandClass.forTags(java.util.Collections.singletonMap("amenity", "bench")));
        for (LandClass c : LandClass.values()) assertEquals(c, LandClass.of(c.code));
        assertTrue(LandClass.ROAD.layer() > LandClass.WATER.layer() && LandClass.WATER.layer() > LandClass.WOOD.layer());
    }
}
