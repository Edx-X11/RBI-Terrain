// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain.app;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import xyz.etworks.rbiterrain.BlockPlan;
import xyz.etworks.rbiterrain.Generator;
import xyz.etworks.rbiterrain.TerrainModel;

class AppTest {
    @TempDir Path dir;

    private static void near(double lat, double lon, String text) {
        double[] p = Gazetteer.point(text);
        assertTrue(p != null, text);
        assertEquals(lat, p[0], 1e-6);
        assertEquals(lon, p[1], 1e-6);
    }

    @Test void coordinatesAndMapLinksAreUnderstood() {
        near(56.19, -4.633, "56.19, -4.633");
        near(56.19, -4.633, "56.19 -4.633");
        near(56.19, -4.633, "56.19° N, 4.633° W");
        near(-33.96, 18.41, "33.96 S 18.41 E");
        near(56.19, -4.633, "https://www.openstreetmap.org/#map=14/56.19/-4.633");
        near(56.19, -4.633, "https://www.openstreetmap.org/?mlat=56.19&mlon=-4.633#map=5/1/2".replace("#map=5/1/2", ""));
        near(56.19, -4.633, "https://www.google.com/maps/@56.19,-4.633,14z");
        near(56.19, -4.633, "https://maps.apple.com/?ll=56.19,-4.633");
        near(56.19, -4.633, "geo:56.19,-4.633");
        assertNull(Gazetteer.point("Ben Lomond"));
        assertNull(Gazetteer.point("91, 0"));
        assertNull(Gazetteer.point(""));
    }

    @Test void everyPlaceIsSomewhereAndCanBeFound() {
        List<Gazetteer.Spot> all = Gazetteer.all();
        assertTrue(all.size() > 120);
        for (Gazetteer.Spot s : all) {
            assertTrue(Math.abs(s.lat) < 84 && Math.abs(s.lon) <= 180 && s.km >= 0.5 && s.km <= 40, s.name);
            assertTrue(Gazetteer.find(s.name).contains(s), s.name);
        }
        assertEquals("Görlitz", Gazetteer.find("gorlitz").get(0).name);
        assertEquals("Ben Lomond", Gazetteer.find("ben l").get(0).name);
    }

    @Test void onlineAnswersAreRead() {
        List<Gazetteer.Spot> l = Gazetteer.answers("[{\"lat\":\"55.9883\",\"lon\":\"-4.5806\",\"name\":\"Alexandria\",\"display_name\":\"Alexandria, West Dunbartonshire, Scotland\",\"boundingbox\":[\"55.97\",\"56.0\",\"-4.60\",\"-4.56\"]}]");
        assertEquals("Alexandria", l.get(0).name);
        assertEquals("West Dunbartonshire, Scotland", l.get(0).where);
        assertTrue(l.get(0).km > 2 && l.get(0).km < 6);
    }

    @Test void whatIsDrawnIsWhereThePickerSaysItIs() {
        TerrainModel m = Generator.make(Generator.Style.HIGHLANDS, 200, 2000, 300, 0.2, 3, (a, b) -> {}, () -> false);
        Scene s = new Scene(m);
        Camera c = new Camera();
        c.y = m.groundAt(0, 0);
        Renderer.Frame f = new Renderer.Frame(320, 200);
        for (int k = 0; k < 2; k++) {
            if (k == 1) { BlockPlan.Options o = new BlockPlan.Options(); o.metresPerBlock = 5; s.trees = o.trees = false; s.blocks(new BlockPlan(m, o, -2048, 2047, 0)); } else s.trees = false;
            for (double pitch : new double[] { 15, 45, 85 }) {
                c.pitch = pitch;
                new Renderer().draw(s, c, f, 2, () -> false);
                // The middle of the picture looks at the middle of the land, unless a hill is in the way.
                double[] p = f.world(0.5, 0.5);
                assertTrue(p != null);
                assertEquals(m.groundAt(p[0], -p[2]), p[1], k == 0 ? 6 : 14);
                double[] back = f.screen(p[0], p[1], p[2]);
                assertEquals(0.5, back[0], 0.01);
                assertEquals(0.5, back[1], 0.01);
            }
        }
    }

    @Test void theSmallestAndOddestLandsDraw() {
        for (int[] size : new int[][] { { 2, 2 }, { 33, 2 }, { 34, 65 }, { 300, 7 } }) {
            TerrainModel m = new TerrainModel("Small", xyz.etworks.rbiterrain.GeoBox.around(0, 0, size[0] * 10, size[1] * 10), 10, size[0], size[1]);
            Scene s = new Scene(m);
            for (double hour = 5; hour <= 21; hour += 4) { s.hour = hour; s.light(); }
            new Renderer().draw(s, new Camera(), new Renderer.Frame(64, 48), 2, () -> false);
            s.refresh(0, 0, size[0] - 1, size[1] - 1);
        }
    }

    @Test void aHeightPictureOpens() throws Exception {
        BufferedImage i = new BufferedImage(40, 30, BufferedImage.TYPE_USHORT_GRAY);
        i.getRaster().setSample(5, 6, 0, 65535);
        ImageIO.write(i, "png", dir.resolve("hill.png").toFile());
        TerrainModel m = Studio.picture(dir.resolve("hill.png"), 400, 10, 90);
        assertEquals("hill", m.name);
        assertEquals(100f, m.heightAt(5, 6));
        assertEquals(10f, m.heightAt(6, 6));
        assertEquals(10, m.cell, 1e-9);
    }

    @Test void aLandLeftBehindIsFoundAndOneInUseIsnt() throws Exception {
        TerrainModel m = Generator.make(Generator.Style.FLAT, 32, 320, 10, 0, 1, (a, b) -> {}, () -> false);
        Recovery open = new Recovery(dir);
        open.keep(m);
        for (int i = 0; i < 100 && java.nio.file.Files.list(dir).noneMatch(p -> p.toString().endsWith(".rbiterrain")); i++) Thread.sleep(50);
        assertNull(new Recovery(dir).left());
        // One whose window is gone: the copy is there, and nobody holds its lock.
        java.nio.file.Files.copy(java.nio.file.Files.list(dir).filter(p -> p.toString().endsWith(".rbiterrain")).findFirst().get(), dir.resolve("old.rbiterrain"));
        java.nio.file.Files.write(dir.resolve("old.lock"), new byte[0]);
        Recovery next = new Recovery(dir);
        assertEquals("old.rbiterrain", next.left().getFileName().toString());
        next.forget(next.left());
        assertNull(next.left());
        open.done();
        next.done();
        assertEquals(0L, java.nio.file.Files.list(dir).filter(p -> p.toString().endsWith(".rbiterrain")).count());
    }

    @Test void placeLinksAreReadCarefully() {
        PlaceLink p = PlaceLink.parse("rbiterrain:56.19,-4.633?km=9&name=Ben%20Lomond");
        assertEquals(56.19, p.lat, 1e-9);
        assertEquals(-4.633, p.lon, 1e-9);
        assertEquals(9, p.km, 1e-9);
        assertEquals("Ben Lomond", p.name);
        assertEquals(40, PlaceLink.parse("rbiterrain://1,2?km=99999").km, 1e-9);
        assertEquals(6, PlaceLink.parse("rbiterrain:1,2?km=NaN&name=%zz").km, 1e-9);
        for (String bad : new String[] { "rbiterrain:91,0", "rbiterrain:", "https://x/1,2", "rbiterrain:1,2;rm", "places" }) assertNull(PlaceLink.parse(bad));
    }
}
