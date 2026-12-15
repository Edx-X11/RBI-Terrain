// RBI Terrain tests, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class MathsTest {
    @Test
    void tilesRoundTrip() {
        for (double lat = -80; lat <= 80; lat += 7.3)
            for (double lon = -179; lon <= 179; lon += 11.1)
                for (int z : new int[] { 0, 5, 12, 15 }) {
                    assertEquals(lat, Tiles.lat(Tiles.y(lat, z), z), 1e-9);
                    assertEquals(lon, Tiles.lon(Tiles.x(lon, z), z), 1e-9);
                }
        assertEquals(156543.03, Tiles.metresPerPixel(0, 0), 0.01);
        assertEquals(0, Tiles.x(-180, 3), 1e-12);
        assertEquals(4, Tiles.y(0, 3), 1e-9);
        int z = Tiles.zoomFor(56, 20, 15);
        assertTrue(Tiles.metresPerPixel(56, z) <= 20 && Tiles.metresPerPixel(56, z - 1) > 20);
    }

    @Test
    void projectionIsMetres() {
        LocalProjection p = new LocalProjection(56.1, -4.6);
        assertEquals(0, p.x(-4.6), 1e-9);
        assertEquals(0, p.y(56.1), 1e-9);
        assertEquals(111_195, p.y(57.1), 1);                       // a degree of latitude
        assertEquals(111_195 * Math.cos(Math.toRadians(56.1)), p.x(-3.6), 1);
        assertEquals(-4.37, p.lon(p.x(-4.37)), 1e-12);
        assertEquals(56.3, p.lat(p.y(56.3)), 1e-12);
    }

    @Test
    void boxes() {
        GeoBox b = GeoBox.around(56.0, -4.6, 3000, 2000);
        assertEquals(3000, b.widthMetres(), 1);
        assertEquals(2000, b.heightMetres(), 1);
        assertEquals(b.overpass(), GeoBox.parse(b.overpass()).overpass());
        assertEquals(56.0, GeoBox.parse(b.overpass()).centreLat(), 1e-6);
        assertThrows(IllegalArgumentException.class, () -> new GeoBox(56, -4, 55, -3));
        assertThrows(IllegalArgumentException.class, () -> GeoBox.parse("1,2,3"));
        assertTrue(Places.get("loch-lomond").box().contains(56.1, -4.6));
        assertTrue(Places.get("Alexandria").box().contains(55.987, -4.583));
        assertThrows(IllegalArgumentException.class, () -> Places.get("atlantis"));
        double lomond = TerrainBuilder.autoCell(Places.get("loch-lomond").box(), 2048);
        assertTrue(lomond >= 15 && lomond <= 25 && lomond == Math.rint(lomond), "whole metres, about 20 m for the loch");
        assertEquals(2, TerrainBuilder.autoCell(Places.get("alexandria").box(), 2048), 1e-9);
    }

    @Test
    void terrariumEncoding() throws Exception {
        for (double h = -500; h < 4000; h += 37.25) {
            int rgb = Elevation.encode(h);
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            assertEquals(h, r * 256 + g + b / 256.0 - 32768, 1 / 256.0 + 1e-9);
        }
        byte[] png = Fixtures.tile(12, 2000, 1270, (lat, lon) -> 123.5);
        float[] t = Elevation.decode(png);
        for (float v : t) assertEquals(123.5, v, 0.01);
    }

    @Test
    void json() {
        Object v = Json.parse(" {\"a\": [1, 2.5, -3e2, true, false, null], \"s\": \"x\\\"y\\u00e9\\n\", \"o\": {}} ");
        assertEquals("{\"a\":[1,2.5,-300,true,false,null],\"s\":\"x\\\"yé\\n\",\"o\":{}}", Json.write(v));
        assertEquals("\"\\u003cb\\u003e\"", Json.write("<b>"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("{\"a\":1"));
        assertThrows(IllegalArgumentException.class, () -> Json.parse("[1,]x"));
        assertEquals("[1,2]", Json.write(new double[] { 1, 2 }));
    }

    @Test
    void numbersInTags() {
        assertEquals(12.5, TerrainBuilder.number("12,5 m"));
        assertEquals(7.0, TerrainBuilder.number("7"));
        assertNull(TerrainBuilder.number("tall"));
    }
}
