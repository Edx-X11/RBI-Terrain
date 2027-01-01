// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SculptTest {
    @TempDir Path dir;

    static TerrainModel made(Generator.Style s, int cells) { return Generator.make(s, cells, cells * 10, 400, 0.5, 42, (a, b) -> {}, () -> false); }

    @Test void everyStyleMakesSoundLandAndTheSameLandTwice() {
        for (Generator.Style s : Generator.Style.values()) {
            TerrainModel m = made(s, 96);
            for (float h : m.heights) assertTrue(!Float.isNaN(h) && Math.abs(h) < 2000);
            if (s != Generator.Style.FLAT) {
                assertTrue(m.max() - m.min() > 100, s + " is too flat");
                assertTrue(m.max() - m.min() < 900, s + " is too tall");
            }
        }
        assertArrayEquals(made(Generator.Style.HIGHLANDS, 96).heights, made(Generator.Style.HIGHLANDS, 96).heights);
    }

    @Test void brushesDoWhatTheySay() {
        TerrainModel m = made(Generator.Style.FLAT, 128);
        Brush.Stroke s = new Brush.Stroke();
        s.radius = 10;
        Brush.touch(m, s, 64, 64);
        assertTrue(m.heightAt(64, 64) > 10);
        assertEquals(10f, m.heightAt(64, 80));
        assertTrue(m.heightAt(64, 64) > m.heightAt(70, 64));
        s.tool = Brush.Tool.LOWER;
        Brush.touch(m, s, 64, 64);
        assertEquals(10, m.heightAt(64, 64), 0.001);
        s.tool = Brush.Tool.PAINT;
        s.paint = LandClass.SAND;
        Brush.touch(m, s, 0, 0);   // right on the corner
        assertEquals(LandClass.SAND, m.classAt(0, 0));
        assertEquals(LandClass.GRASS, m.classAt(20, 20));
        s.tool = Brush.Tool.FLATTEN;
        s.level = 50;
        for (int i = 0; i < 200; i++) Brush.touch(m, s, 64, 64);
        assertEquals(50, m.heightAt(64, 64), 0.5);
        float edge = m.heightAt(70, 64) - m.heightAt(74, 64);
        s.tool = Brush.Tool.SMOOTH;
        for (int i = 0; i < 20; i++) Brush.touch(m, s, 72, 64);
        assertTrue(Math.abs(m.heightAt(70, 64) - m.heightAt(74, 64)) < Math.abs(edge) + 0.01);
    }

    @Test void everyBrushStaysInsideItsBounds() {
        for (Brush.Tool t : Brush.Tool.values()) {
            TerrainModel m = made(Generator.Style.MOUNTAINS, 192);
            float[] before = m.heights.clone();
            byte[] cover = m.classes.clone();
            Brush.Stroke s = new Brush.Stroke();
            s.tool = t;
            s.radius = 9;
            s.strength = 1;
            s.level = 100;
            int[] b = Brush.bounds(m, s, 30.5, 90.5);
            Brush.touch(m, s, 30.5, 90.5);
            boolean any = false;
            for (int y = 0; y < m.height; y++)
                for (int x = 0; x < m.width; x++) {
                    int i = y * m.width + x;
                    boolean changed = before[i] != m.heights[i] || cover[i] != m.classes[i];
                    any |= changed;
                    if (changed) assertTrue(x >= b[0] && x <= b[2] && y >= b[1] && y <= b[3], t + " changed " + x + "," + y + " outside its bounds");
                }
            assertTrue(any || t == Brush.Tool.PAINT, t + " did nothing");
        }
    }

    @Test void undoAndRedoPutEverythingBack() {
        TerrainModel m = made(Generator.Style.HIGHLANDS, 150);
        History h = new History(m, 1 << 24);
        float[][] was = new float[6][];
        Brush.Stroke s = new Brush.Stroke();
        s.radius = 20;
        for (int i = 0; i < 5; i++) {
            was[i] = m.heights.clone();
            s.tool = Brush.Tool.values()[i];
            h.begin("Change " + i);
            for (int k = 0; k < 4; k++) {
                int[] b = Brush.bounds(m, s, 20 + i * 25, 30 + k * 30);
                h.touch(b[0], b[1], b[2], b[3]);
                Brush.touch(m, s, 20 + i * 25, 30 + k * 30);
            }
            h.end();
        }
        was[5] = m.heights.clone();
        for (int i = 4; i >= 0; i--) { assertEquals("Change " + i, h.undoName()); assertTrue(h.undo()); assertArrayEquals(was[i], m.heights); }
        assertFalse(h.undo());
        for (int i = 1; i <= 5; i++) { assertTrue(h.redo()); assertArrayEquals(was[i], m.heights); }
        assertFalse(h.redo());
    }

    @Test void waterFillsAHollowAndStopsAtItsRim() {
        TerrainModel m = made(Generator.Style.FLAT, 64);
        for (int y = 20; y < 30; y++) for (int x = 20; x < 30; x++) m.heights[y * 64 + x] = 2;
        assertEquals(100, Brush.flood(m, 25, 25, 6));
        assertEquals(LandClass.WATER, m.classAt(20, 20));
        assertEquals(6f, m.heightAt(29, 29));
        assertEquals(LandClass.GRASS, m.classAt(30, 25));
        assertEquals(0, Brush.flood(m, 5, 5, 6));
    }

    @Test void aSavedFileOpensTheSame() throws Exception {
        TerrainModel m = made(Generator.Style.ISLANDS, 80);
        m.buildings.add(new TerrainModel.Building(new double[] { 0, 0, 30, 0, 30, 20, 0, 20, 0, 0 }, 9, 3, "house", "Maddie's"));
        m.ways.add(new TerrainModel.Way(new double[] { -50, -50, 60, 70 }, "road", "residential", 6, "Main Street", false, false));
        Exports.writePackage(m, dir.resolve("a.rbiterrain"));
        TerrainModel r = PackageReader.read(dir.resolve("a.rbiterrain"));
        assertEquals(m.name, r.name);
        assertEquals(m.cell, r.cell, 1e-9);
        assertArrayEquals(m.heights, r.heights);
        assertTrue(Arrays.equals(m.classes, r.classes));
        assertEquals(1, r.buildings.size());
        assertEquals("Maddie's", r.buildings.get(0).name());
        assertEquals(9, r.buildings.get(0).heightM(), 0.01);
        assertEquals("Main Street", r.ways.get(0).name());
        assertEquals(m.credits, r.credits);
    }

    @Test void theSeaIsOnTheRightOfTheCoast() {
        GeoBox box = GeoBox.around(56, -5, 1000, 1000);
        TerrainModel m = new TerrainModel("Coast", box, 10, 100, 100);
        for (int i = 0; i < m.heights.length; i++) m.heights[i] = i % 100 < 50 ? 30 : -8;   // high ground in the west
        // Going north along the middle puts the sea in the east.
        Feature coast = new Feature(1, false, Feature.Kind.LAND, java.util.Collections.singletonMap("natural", "coastline"),
                java.util.Collections.singletonList(new double[] { box.south() - 0.001, -5, box.north() + 0.001, -5 }), false);
        TerrainBuilder.draw(m, LocalProjection.centredOn(box), java.util.Collections.singletonList(coast));
        assertEquals(LandClass.WATER, m.classAt(80, 50));
        assertEquals(0f, m.heightAt(80, 50));
        assertEquals(LandClass.GRASS, m.classAt(20, 50));
        assertEquals(30f, m.heightAt(20, 50));
    }

    @Test void stampsStayInsideTheirCircleAndDoWhatTheySay() {
        for (Stamp k : Stamp.values()) {
            TerrainModel m = made(Generator.Style.FLAT, 200);
            k.put(m, 90, 110, 60, 300, 40, 12345);
            float low = m.min(), high = m.max();
            for (int y = 0; y < 200; y++) for (int x = 0; x < 200; x++) if (Math.hypot(x + 0.5 - 90, y + 0.5 - 110) >= 60) assertEquals(10f, m.heightAt(x, y));
            if (k == Stamp.GLEN) { assertTrue(high <= 11 && low < -150, k + " " + low); continue; }
            assertTrue(high > (k == Stamp.CRATER ? 50 : 160) && high < 460, k + " " + high);
            if (k == Stamp.CRATER) assertTrue(m.heightAt(90, 110) < -150);
            if (k == Stamp.VOLCANO) assertTrue(m.heightAt(90, 110) < high - 30);
            // Nothing sudden at the edge.
            for (int a = 0; a < 360; a += 5) { int x = (int) (90 + Math.cos(Math.toRadians(a)) * 58), y = (int) (110 + Math.sin(Math.toRadians(a)) * 58); assertEquals(10, m.heightAt(x, y), 8); }
        }
    }

    @Test void unmappedGroundSuitsItsHeight() {
        GeoBox box = GeoBox.around(56.2, -4.6, 4000, 4000);
        TerrainModel m = new TerrainModel("Hill", box, 40, 100, 100);
        for (int i = 0; i < m.heights.length; i++) m.heights[i] = i / 100 * 8;   // 0 to 792 m, gently
        TerrainBuilder.draw(m, LocalProjection.centredOn(box), java.util.Collections.emptyList());
        assertEquals(LandClass.GRASS, m.classAt(50, 5));
        assertEquals(LandClass.HEATH, m.classAt(50, 90));
        for (byte b : m.classes) assertTrue(b >= 0);
    }

    @Test void waterRunsIntoWhatsDugBesideIt() {
        TerrainModel m = made(Generator.Style.FLAT, 120);
        for (int y = 0; y < 120; y++) for (int x = 0; x < 60; x++) { m.classes[y * 120 + x] = (byte) LandClass.WATER.code; m.heights[y * 120 + x] = 9; }
        Stamp.GLEN.put(m, 62, 60, 50, 80, 0, 5);
        int wet = 0;
        for (int y = 0; y < 120; y++)
            for (int x = 0; x < 119; x++) {
                if (m.classAt(x, y) != LandClass.WATER) continue;
                assertEquals(9f, m.heightAt(x, y));
                if (x >= 60) wet++;
                // No walls of water: dry ground beside it is never much lower.
                if (m.classAt(x + 1, y) != LandClass.WATER) assertTrue(m.heightAt(x + 1, y) > 8.9f);
            }
        assertTrue(wet > 100);
    }

    @Test void roadsAreGentleAndRiversRunDownhill() {
        double[] line = { 15, 20, 60, 80, 110, 60, 140, 130 };
        for (Route r : Route.values()) {
            TerrainModel m = made(Generator.Style.HIGHLANDS, 160);
            float[] was = m.heights.clone();
            double[] c = Route.curve(line), h = r.profile(m, c);
            if (r == Route.ROAD) for (int i = 1; i < h.length; i++) assertTrue(Math.abs(h[i] - h[i - 1]) <= m.cell * 0.5 / 8 + 1e-6);
            if (r == Route.RIVER) {
                double way = Math.signum(h[h.length - 1] - h[0]);
                for (int i = 1; i < h.length; i++) assertTrue((h[i] - h[i - 1]) * way >= -1e-9);
            }
            r.lay(m, line, 30);
            int[] b = r.bounds(m, line, 30);
            for (int y = 0; y < 160; y++) for (int x = 0; x < 160; x++) if (x < b[0] || y < b[1] || x > b[2] || y > b[3]) assertEquals(was[y * 160 + x], m.heightAt(x, y));
            LandClass on = m.classAt(60, 80);
            assertEquals(r == Route.ROAD ? LandClass.ROAD : r == Route.PATH ? LandClass.PATH : LandClass.WATER, on);
        }
    }

    @Test void copiedLandStampsBackTheSame() throws Exception {
        TerrainModel m = made(Generator.Style.FLAT, 200);
        Stamp.PEAK.put(m, 60, 60, 40, 200, 0, 9);
        double tall = PictureStamp.copy(m, 60, 60, 45, dir.resolve("hill.png"));
        assertTrue(tall > 80);
        PictureStamp p = PictureStamp.all(dir).get(0);
        assertEquals("hill", p.name);
        p.put(m, 140, 140, 45, tall, 0);
        for (int y = -30; y <= 30; y += 3) for (int x = -30; x <= 30; x += 3) assertEquals(m.heightAt(60 + x, 60 + y), m.heightAt(140 + x, 140 + y), 3);
        boolean refused = false;
        try { PictureStamp.copy(m, 20, 180, 10, dir.resolve("none.png")); } catch (java.io.IOException e) { refused = true; }
        assertTrue(refused);
    }
}
